package app.momentmal.cards

import app.momentmal.data.UserCardEntity
import app.momentmal.data.UserTopicEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * Pushes / pulls the user's cards as `user/cards.json` in the configured content repo
 * (GitHub Contents API). Lives outside `decks/` and `manifest.json`, so content sync and
 * validation never see it. The token is only sent in the Authorization header, never logged.
 */
class UserCardsRemote(
    private val apiBase: String = "https://api.github.com",
    private val timeoutMs: Int = 15_000,
) {
    enum class Kind { TOKEN, FORBIDDEN, NOT_FOUND, CONFLICT, INVALID, HTTP, OFFLINE }

    /** [message] never contains the token. */
    class RemoteException(message: String, val kind: Kind, val code: Int? = null) : Exception(message)

    data class Remote(val cards: List<UserCardEntity>, val sha: String?, val topics: List<UserTopicEntity> = emptyList())

    data class SyncResult(val merge: CardMerge.Result, val pushed: Boolean, val topicMerge: LwwMerge.Result<UserTopicEntity>? = null)

    /** Reads `user/cards.json`; a missing file is an empty remote (sha = null). */
    fun pull(repo: String, branch: String, token: String): Remote {
        val (code, body) = request("GET", contentsUrl(repo, branch, withRef = true), token, null, ACCEPT_JSON)
        when (code) {
            200 -> {}
            404 -> return Remote(emptyList(), null)
            else -> fail(code, "GET")
        }
        val obj = runCatching { json.parseToJsonElement(body) as JsonObject }
            .getOrElse { throw RemoteException("Unexpected response from GitHub", Kind.INVALID) }
        val sha = (obj["sha"] as? JsonPrimitive)?.content
        val encoded = (obj["content"] as? JsonPrimitive)?.content.orEmpty()
        val text = if (encoded.isNotBlank()) {
            String(Base64.getMimeDecoder().decode(encoded), Charsets.UTF_8)
        } else {
            // files > 1 MB come without inline content: fetch the raw bytes
            val (c2, raw) = request("GET", contentsUrl(repo, branch, withRef = true), token, null, ACCEPT_RAW)
            if (c2 != 200) fail(c2, "GET")
            raw
        }
        if (text.isBlank()) return Remote(emptyList(), sha)
        val data = runCatching { CardsFile.decodeAll(text) }
            .getOrElse { throw RemoteException("$PATH is invalid: ${it.message}", Kind.INVALID) }
        return Remote(data.cards, sha, data.topics)
    }

    /** Creates or replaces `user/cards.json`. [sha] = the version being replaced (null = new file). Returns the new sha. */
    fun push(
        repo: String, branch: String, token: String, cards: List<UserCardEntity>, sha: String?, now: Long,
        topics: List<UserTopicEntity> = emptyList(),
    ): String? {
        val content = Base64.getEncoder().encodeToString(CardsFile.encode(cards, now, topics).toByteArray(Charsets.UTF_8))
        val body = buildJsonObject {
            put("message", COMMIT_MESSAGE)
            put("content", content)
            put("branch", branch)
            if (sha != null) put("sha", sha)
        }.toString()
        val (code, resp) = request("PUT", contentsUrl(repo, branch, withRef = false), token, body, ACCEPT_JSON)
        if (code != 200 && code != 201) fail(code, "PUT")
        return runCatching {
            val o = json.parseToJsonElement(resp) as JsonObject
            ((o["content"] as? JsonObject)?.get("sha") as? JsonPrimitive)?.content
        }.getOrNull()
    }

    /**
     * Pull → merge (newer updatedAt wins, tombstones included) → [saveLocal] → push when the
     * remote is behind. Topics merge the same way (and are saved before the cards that use them).
     * A concurrent change (409/422) is retried once with a fresh pull.
     */
    suspend fun sync(
        repo: String, branch: String, token: String,
        local: suspend () -> List<UserCardEntity>,
        saveLocal: suspend (List<UserCardEntity>) -> Unit,
        now: () -> Long = System::currentTimeMillis,
        localTopics: suspend () -> List<UserTopicEntity> = { emptyList() },
        saveTopics: suspend (List<UserTopicEntity>) -> Unit = {},
    ): SyncResult {
        var attempt = 0
        while (true) {
            val remote = pull(repo, branch, token)
            val topicMerge = TopicMerge.merge(localTopics(), remote.topics)
            if (topicMerge.changedLocal.isNotEmpty()) saveTopics(topicMerge.changedLocal)
            val merge = CardMerge.merge(local(), remote.cards)
            if (merge.changedLocal.isNotEmpty()) saveLocal(merge.changedLocal)
            if (!merge.incomingOutdated && !topicMerge.incomingOutdated) return SyncResult(merge, pushed = false, topicMerge)
            try {
                push(repo, branch, token, merge.merged, remote.sha, now(), topicMerge.merged)
                return SyncResult(merge, pushed = true, topicMerge)
            } catch (e: RemoteException) {
                if (e.kind != Kind.CONFLICT || attempt++ >= 1) throw e
            }
        }
    }

    private fun contentsUrl(repo: String, branch: String, withRef: Boolean): String {
        val base = "$apiBase/repos/${repo.trim().trim('/')}/contents/$PATH"
        return if (withRef) "$base?ref=${java.net.URLEncoder.encode(branch, "UTF-8")}" else base
    }

    private fun fail(code: Int, method: String): Nothing = when (code) {
        401 -> throw RemoteException("Token invalid or expired", Kind.TOKEN, code)
        403 -> throw RemoteException("No access: the token needs \"Contents: Read and write\"", Kind.FORBIDDEN, code)
        404 -> throw RemoteException("Repository or branch not found (or no access)", Kind.NOT_FOUND, code)
        409, 422 -> throw RemoteException("$PATH changed on GitHub meanwhile", Kind.CONFLICT, code)
        else -> throw RemoteException("GitHub answered $code for $method $PATH", Kind.HTTP, code)
    }

    private fun request(method: String, url: String, token: String, body: String?, accept: String): Pair<Int, String> {
        val c = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Accept", accept)
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "MomentMal")
                if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
            }
        } catch (e: IOException) {
            throw RemoteException("No connection: ${e.message}", Kind.OFFLINE)
        }
        try {
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to text
        } catch (e: IOException) {
            throw RemoteException("No connection: ${e.message}", Kind.OFFLINE)
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val PATH = "user/cards.json"
        const val COMMIT_MESSAGE = "Update my cards from Moment mal"
        private const val ACCEPT_JSON = "application/vnd.github+json"
        private const val ACCEPT_RAW = "application/vnd.github.raw+json"
        private val json = Json { ignoreUnknownKeys = true }
    }
}
