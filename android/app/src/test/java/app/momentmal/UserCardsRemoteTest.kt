package app.momentmal

import app.momentmal.cards.CardsFile
import app.momentmal.cards.UserCardsRemote
import app.momentmal.data.UserCardEntity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Base64
import kotlin.concurrent.thread

/** Fake GitHub Contents API for user/cards.json (GET with sha + base64, PUT with sha check). */
class UserCardsRemoteTest {
    private lateinit var server: ServerSocket
    private val token = "test-token-not-real"

    // server state
    @Volatile private var fileText: String? = null
    @Volatile private var sha = 0
    @Volatile private var forcePutCode: Int? = null
    @Volatile private var concurrentEditOnce = false
    private val requests = mutableListOf<String>()
    private val putBodies = mutableListOf<JsonObject>()

    @Before fun start() {
        server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    val requestLine = reader.readLine() ?: return@use
                    val headers = generateSequence { reader.readLine()?.takeIf { it.isNotEmpty() } }.toList()
                    fun header(n: String) = headers.firstOrNull { it.startsWith("$n:", true) }?.substringAfter(":")?.trim()
                    val len = header("Content-Length")?.toInt() ?: 0
                    val body = CharArray(len).also { var r = 0; while (r < len) { val k = reader.read(it, r, len - r); if (k < 0) break; r += k } }.concatToString()
                    val (method, target) = requestLine.split(" ").let { it[0] to it[1] }
                    synchronized(requests) { requests += "$method $target" }
                    val path = target.substringBefore('?')
                    val (code, resp) = when {
                        header("Authorization") != "Bearer $token" -> 401 to "{}"
                        path != "/repos/me/content/contents/user/cards.json" -> 404 to "{}"
                        method == "GET" -> fileText?.let {
                            val b64 = Base64.getMimeEncoder().encodeToString(it.toByteArray()) // with line breaks, like GitHub
                            200 to """{"sha":"s$sha","encoding":"base64","content":${Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(b64))}}"""
                        } ?: (404 to """{"message":"Not Found"}""")
                        method == "PUT" -> put(Json.parseToJsonElement(body) as JsonObject)
                        else -> 405 to "{}"
                    }
                    val bytes = resp.toByteArray()
                    val out = s.getOutputStream()
                    out.write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes)
                    out.flush()
                }
            }
        }
    }

    private fun put(body: JsonObject): Pair<Int, String> {
        forcePutCode?.let { return it to """{"message":"Resource not accessible by personal access token"}""" }
        if (concurrentEditOnce) {
            concurrentEditOnce = false
            // someone else pushed in between: new remote card, new sha
            fileText = CardsFile.encode(listOf(card("my-other", updated = 50)), 1)
            sha++
        }
        val given = (body["sha"] as? JsonPrimitive)?.content
        if (fileText != null && given == null) return 422 to """{"message":"sha wasn't supplied"}"""
        if (fileText != null && given != "s$sha") return 409 to """{"message":"does not match"}"""
        synchronized(putBodies) { putBodies += body }
        fileText = String(Base64.getDecoder().decode((body["content"] as JsonPrimitive).content))
        sha++
        return 201 to """{"content":{"sha":"s$sha"}}"""
    }

    @After fun stop() = server.close()

    private fun remote() = UserCardsRemote("http://127.0.0.1:${server.localPort}")

    private fun card(id: String, back: String = "A $id", updated: Long = 1, deleted: Boolean = false) =
        UserCardEntity(id = id, front = "Q $id", back = back, createdAt = 1, updatedAt = updated, deleted = deleted)

    /** In-memory "database" for sync(). */
    private class Local(initial: List<UserCardEntity>) {
        val rows = initial.associateBy { it.id }.toMutableMap()
        suspend fun all() = rows.values.toList()
        suspend fun save(list: List<UserCardEntity>) { list.forEach { rows[it.id] = it } }
    }

    @Test fun pullOfMissingFileIsEmpty() {
        val r = remote().pull("me/content", "main", token)
        assertTrue(r.cards.isEmpty())
        assertNull(r.sha)
    }

    @Test fun pushCreatesThenUpdatesWithSha() {
        val api = remote()
        api.push("me/content", "main", token, listOf(card("my-a")), sha = null, now = 7)
        val first = putBodies.single()
        assertEquals("Update my cards from Moment mal", (first["message"] as JsonPrimitive).content)
        assertEquals("main", (first["branch"] as JsonPrimitive).content)
        assertFalse("sha" in first)

        val pulled = api.pull("me/content", "main", token)
        assertEquals(listOf("my-a"), pulled.cards.map { it.id })
        api.push("me/content", "main", token, pulled.cards + card("my-b"), sha = pulled.sha, now = 8)
        assertEquals(pulled.sha, (putBodies.last()["sha"] as JsonPrimitive).content)
        assertEquals(listOf("my-a", "my-b"), api.pull("me/content", "main", token).cards.map { it.id })
        assertTrue(requests.all { it.startsWith("GET /repos/me/content/contents/user/cards.json?ref=main") || it == "PUT /repos/me/content/contents/user/cards.json" })
    }

    @Test fun syncCarriesTopics() = runBlocking {
        val remoteTopic = app.momentmal.data.UserTopicEntity("tchem", "Química", null, 1, 4)
        fileText = CardsFile.encode(listOf(card("my-r", updated = 2).copy(topicId = "tchem")), 1, listOf(remoteTopic))
        val local = Local(listOf(card("my-l", updated = 3)))
        val topics = mutableMapOf("tart" to app.momentmal.data.UserTopicEntity("tart", "Arte", null, 1, 2))
        val r = remote().sync(
            "me/content", "main", token, { local.all() }, { local.save(it) },
            localTopics = { topics.values.toList() }, saveTopics = { l -> l.forEach { topics[it.id] = it } },
        )
        assertTrue(r.pushed)
        assertEquals(setOf("tart", "tchem"), topics.keys)
        assertEquals("tchem", local.rows["my-r"]!!.topicId)
        val pushed = CardsFile.decodeAll(fileText!!)
        assertEquals(setOf("tart", "tchem"), pushed.topics.map { it.id }.toSet())
        // a rename alone is enough to push
        topics["tart"] = topics["tart"]!!.copy(name = "Historia del arte", updatedAt = 9)
        val again = remote().sync(
            "me/content", "main", token, { local.all() }, { local.save(it) },
            localTopics = { topics.values.toList() }, saveTopics = { l -> l.forEach { topics[it.id] = it } },
        )
        assertTrue(again.pushed)
        assertEquals("Historia del arte", CardsFile.decodeAll(fileText!!).topics.first { it.id == "tart" }.name)
    }

    @Test fun syncMergesBothWays() = runBlocking {
        fileText = CardsFile.encode(listOf(card("my-a", back = "remote newer", updated = 10), card("my-r", updated = 2)), 1)
        val local = Local(listOf(card("my-a", back = "local older", updated = 5), card("my-l", updated = 3)))
        val r = remote().sync("me/content", "main", token, { local.all() }, { local.save(it) })
        assertTrue(r.pushed)
        assertEquals("remote newer", local.rows["my-a"]!!.back)
        assertTrue("my-r" in local.rows)
        val remoteIds = CardsFile.decode(fileText!!).map { it.id }.toSet()
        assertEquals(setOf("my-a", "my-r", "my-l"), remoteIds)

        // second sync: nothing to do, no push
        val before = putBodies.size
        val again = remote().sync("me/content", "main", token, { local.all() }, { local.save(it) })
        assertFalse(again.pushed)
        assertEquals(before, putBodies.size)
    }

    @Test fun deletionsTravelAsTombstones() = runBlocking {
        fileText = CardsFile.encode(listOf(card("my-a", updated = 1), card("my-b", updated = 1)), 1)
        val local = Local(listOf(card("my-a", updated = 1), card("my-b", updated = 9, deleted = true)))
        remote().sync("me/content", "main", token, { local.all() }, { local.save(it) })
        val remoteCards = CardsFile.decode(fileText!!).associateBy { it.id }
        assertTrue(remoteCards["my-b"]!!.deleted)

        // and the other way round
        fileText = CardsFile.encode(listOf(card("my-a", updated = 20, deleted = true)) + remoteCards.values.filter { it.id != "my-a" }, 1)
        remote().sync("me/content", "main", token, { local.all() }, { local.save(it) })
        assertTrue(local.rows["my-a"]!!.deleted)
    }

    @Test fun conflictIsRetriedOnce() = runBlocking {
        fileText = CardsFile.encode(listOf(card("my-r")), 1)
        concurrentEditOnce = true
        val local = Local(listOf(card("my-l", updated = 3)))
        val r = remote().sync("me/content", "main", token, { local.all() }, { local.save(it) })
        assertTrue(r.pushed)
        assertTrue("my-other" in local.rows) // picked up by the retry pull
        // my-r was already pulled locally in the first attempt and has no tombstone, so it stays
        assertEquals(setOf("my-other", "my-l", "my-r"), CardsFile.decode(fileText!!).map { it.id }.toSet())
    }

    @Test fun forbiddenExplainsTokenPermission() {
        forcePutCode = 403
        try {
            remote().push("me/content", "main", token, listOf(card("my-a")), null, 1)
            fail()
        } catch (e: UserCardsRemote.RemoteException) {
            assertEquals(UserCardsRemote.Kind.FORBIDDEN, e.kind)
            assertTrue(e.message!!.contains("Contents: Read and write"))
            assertFalse(e.message!!.contains(token))
        }
    }

    @Test fun badTokenAndMissingRepo() {
        try { remote().pull("me/content", "main", "wrong"); fail() } catch (e: UserCardsRemote.RemoteException) {
            assertEquals(UserCardsRemote.Kind.TOKEN, e.kind)
            assertFalse(e.message!!.contains("wrong"))
        }
        // GET of a missing repo is indistinguishable from a missing file (404 → empty); PUT reports it
        try { remote().push("me/nope", "main", token, listOf(card("my-a")), null, 1); fail() } catch (e: UserCardsRemote.RemoteException) {
            assertEquals(UserCardsRemote.Kind.NOT_FOUND, e.kind)
        }
    }

    @Test fun offlineIsReported() {
        val port = server.localPort
        server.close()
        try { UserCardsRemote("http://127.0.0.1:$port", timeoutMs = 2_000).pull("me/content", "main", token); fail() } catch (e: UserCardsRemote.RemoteException) {
            assertEquals(UserCardsRemote.Kind.OFFLINE, e.kind)
        }
    }
}
