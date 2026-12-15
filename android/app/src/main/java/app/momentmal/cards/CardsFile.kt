package app.momentmal.cards

import app.momentmal.content.UserDeck
import app.momentmal.data.UserCardEntity
import app.momentmal.data.UserTopicEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The portable format of the user's cards, used by the .zip export and by GitHub sync
 * (`user/cards.json`). Documented in [CardsZip.README].
 */
/** Everything the portable format carries: cards and their topics (tombstones included for sync). */
data class UserCardsData(val cards: List<UserCardEntity>, val topics: List<UserTopicEntity> = emptyList())

@Serializable
data class CardsFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: Long,
    /** Since version 2. Files without it put every card in the default topic. */
    val topics: List<TopicJson> = emptyList(),
    val cards: List<CardJson>,
) {
    companion object {
        const val FORMAT = "momentmal-cards"
        const val VERSION = 2
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true; explicitNulls = false }

        fun encode(cards: List<UserCardEntity>, exportedAt: Long, topics: List<UserTopicEntity> = emptyList()): String =
            json.encodeToString(
                serializer(),
                CardsFile(
                    exportedAt = exportedAt,
                    topics = topics.sortedBy { it.createdAt }.map(TopicJson::of),
                    cards = cards.sortedBy { it.createdAt }.map(CardJson::of),
                ),
            )

        fun encode(data: UserCardsData, exportedAt: Long): String = encode(data.cards, exportedAt, data.topics)

        /** Parses and validates; invalid entries are dropped. Throws on a file that isn't ours. */
        fun decode(text: String): List<UserCardEntity> = decodeAll(text).cards

        /** Cards and topics. Cards without a (valid) topic go to the default topic. */
        fun decodeAll(text: String): UserCardsData {
            val f = json.decodeFromString(serializer(), text.removePrefix("\uFEFF"))
            if (f.format != FORMAT) throw IllegalArgumentException("not a $FORMAT file: ${f.format}")
            return UserCardsData(f.cards.mapNotNull { it.toEntity() }, f.topics.mapNotNull { it.toEntity() })
        }
    }
}

@Serializable
data class TopicJson(
    val id: String,
    val name: String,
    val emoji: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
) {
    fun toEntity(): UserTopicEntity? {
        val id = id.trim()
        if (!UserDeck.validTopicId(id)) return null
        if (!deleted && name.isBlank()) return null
        return UserTopicEntity(id, name.trim(), emoji?.trim()?.ifEmpty { null }, createdAt, updatedAt, deleted)
    }

    companion object {
        fun of(t: UserTopicEntity) = TopicJson(t.id, t.name, t.emoji, t.createdAt, t.updatedAt, t.deleted)
    }
}

@Serializable
data class CardJson(
    val id: String,
    val front: String,
    val back: String,
    val notes: String? = null,
    val tags: List<String> = emptyList(),
    val source: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** Topic id (since version 2); missing = default topic. */
    val topic: String? = null,
) {
    fun toEntity(): UserCardEntity? {
        val id = id.trim()
        if (!CardMerge.validId(id)) return null
        if (!deleted && (front.isBlank() || back.isBlank())) return null
        return UserCardEntity(
            id = id, front = front.trim(), back = back.trim(), notes = notes?.trim()?.ifEmpty { null },
            tags = UserCardEntity.joinTags(tags), source = source?.ifBlank { null },
            createdAt = createdAt, updatedAt = updatedAt, deleted = deleted,
            topicId = topic?.trim()?.takeIf { UserDeck.validTopicId(it) } ?: UserCardEntity.DEFAULT_TOPIC,
        )
    }

    companion object {
        fun of(e: UserCardEntity) = CardJson(e.id, e.front, e.back, e.notes, e.tagList, e.source, e.createdAt, e.updatedAt, e.deleted, e.topicId)
    }
}

/** Generic last-writer-wins merge by id (newer updatedAt wins; ties keep local; deletions are tombstones). */
object LwwMerge {
    data class Result<T>(
        val merged: List<T>,
        val changedLocal: List<T>,
        val incomingOutdated: Boolean,
        val added: Int,
        val updated: Int,
        val deleted: Int,
    )

    fun <T> merge(
        local: List<T>, incoming: List<T>,
        id: (T) -> String, updatedAt: (T) -> Long, deleted: (T) -> Boolean, valid: (T) -> Boolean,
    ): Result<T> {
        val out = LinkedHashMap<String, T>()
        local.forEach { out[id(it)] = it }
        val changed = mutableListOf<T>()
        var added = 0; var updated = 0; var removed = 0
        // if the same id appears twice in the incoming list, the newest copy counts
        val newestIncoming = incoming.filter(valid).groupBy(id).mapValues { (_, v) -> v.maxBy(updatedAt) }
        for ((key, inc) in newestIncoming) {
            val cur = out[key]
            when {
                cur == null -> {
                    out[key] = inc; changed += inc
                    if (!deleted(inc)) added++
                }
                updatedAt(inc) > updatedAt(cur) && inc != cur -> {
                    out[key] = inc; changed += inc
                    when {
                        deleted(inc) && !deleted(cur) -> removed++
                        !deleted(inc) && deleted(cur) -> added++
                        !deleted(inc) -> updated++
                    }
                }
            }
        }
        val outdated = out.size != newestIncoming.size || out.any { (k, v) -> newestIncoming[k] != v }
        return Result(out.values.toList(), changed, outdated, added, updated, removed)
    }
}

/** Topics merge like cards. */
object TopicMerge {
    fun merge(local: List<UserTopicEntity>, incoming: List<UserTopicEntity>): LwwMerge.Result<UserTopicEntity> =
        LwwMerge.merge(local, incoming, { it.id }, { it.updatedAt }, { it.deleted }, { UserDeck.validTopicId(it.id) })
}

/** Merge by id: the newer [UserCardEntity.updatedAt] wins; ties keep the local copy. Deletions travel as tombstones. */
object CardMerge {
    data class Result(
        /** Everything after the merge, tombstones included. */
        val merged: List<UserCardEntity>,
        /** Rows that must be written locally. */
        val changedLocal: List<UserCardEntity>,
        /** True when the merged set differs from what [incoming] holds (the remote needs a push). */
        val incomingOutdated: Boolean,
        val added: Int,
        val updated: Int,
        val deleted: Int,
    )

    private val ID = Regex("^${UserDeck.ID_PREFIX}[A-Za-z0-9_-]{1,64}$")

    /** User ids must start with "my-" so they can never collide with content ids. */
    fun validId(id: String) = ID.matches(id)

    fun merge(local: List<UserCardEntity>, incoming: List<UserCardEntity>): Result {
        val r = LwwMerge.merge(local, incoming, { it.id }, { it.updatedAt }, { it.deleted }, { validId(it.id) })
        return Result(r.merged, r.changedLocal, r.incomingOutdated, r.added, r.updated, r.deleted)
    }
}

/** .zip export / import: `cards.json` (see [CardsFile]) + `README.txt`. */
object CardsZip {
    const val JSON = "cards.json"
    const val README_NAME = "README.txt"
    private const val MAX_JSON_BYTES = 32L * 1024 * 1024

    fun fileName(date: String) = "moment-mal-cards-$date.zip"

    /** Writes active cards only (tombstones are a sync detail). */
    fun write(out: OutputStream, cards: List<UserCardEntity>, exportedAt: Long, topics: List<UserTopicEntity> = emptyList()) {
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(JSON))
            zip.write(CardsFile.encode(cards.filter { !it.deleted }, exportedAt, topics.filter { !it.deleted }).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(README_NAME))
            zip.write(README.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    fun read(input: InputStream): List<UserCardEntity> = readAll(input).cards

    fun readAll(input: InputStream): UserCardsData {
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (!e.isDirectory && e.name.substringAfterLast('/') == JSON) {
                    val buf = ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val n = zip.read(chunk)
                        if (n < 0) break
                        buf.write(chunk, 0, n)
                        if (buf.size() > MAX_JSON_BYTES) throw IOException("$JSON is too large")
                    }
                    return CardsFile.decodeAll(buf.toString(Charsets.UTF_8.name()))
                }
            }
        }
        throw IOException("no $JSON in the archive")
    }

    val README = """
        Moment mal - my cards
        =====================

        cards.json holds the flashcards you wrote in Moment mal (UTF-8 JSON):

        {
          "format": "momentmal-cards",   always this value
          "version": 2,                  format version
          "exportedAt": 1765700000000,   milliseconds since 1970 (UTC)
          "topics": [                    since version 2; each topic is its own deck
            {
              "id": "t3f2a9c0d1b7e",        stable id; "default" = My cards
              "name": "Chemistry",
              "emoji": "🧪",                optional
              "createdAt": 1765700000000,
              "updatedAt": 1765700000000,
              "deleted": false
            }
          ],
          "cards": [
            {
              "id": "my-3f2a9c0d1b7e4a55",  stable id, always starts with "my-"; never reuse it
              "front": "Question",          shown first
              "back": "Answer",             shown after flipping
              "notes": "Optional hint",     optional
              "tags": ["tag1", "tag2"],     optional
              "source": "anki:Deck name",   optional, where the card came from
              "createdAt": 1765700000000,
              "updatedAt": 1765700000000,   the newer copy wins when merging
              "deleted": false,             true = deleted (kept so deletions can sync)
              "topic": "t3f2a9c0d1b7e"      topic id; missing = "default" (My cards)
            }
          ]
        }

        Importing this .zip in Moment mal merges cards and topics by id: an entry is replaced only if the
        file's copy has a newer updatedAt. Learning progress is kept per card id
        ("<id>#qa"), so editing the text keeps your progress.
    """.trimIndent() + "\n"
}
