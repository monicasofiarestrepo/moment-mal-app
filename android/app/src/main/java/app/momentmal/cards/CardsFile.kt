package app.momentmal.cards

import app.momentmal.content.UserDeck
import app.momentmal.data.UserCardEntity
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
@Serializable
data class CardsFile(
    val format: String = FORMAT,
    val version: Int = 1,
    val exportedAt: Long,
    val cards: List<CardJson>,
) {
    companion object {
        const val FORMAT = "momentmal-cards"
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true; explicitNulls = false }

        fun encode(cards: List<UserCardEntity>, exportedAt: Long): String =
            json.encodeToString(serializer(), CardsFile(exportedAt = exportedAt, cards = cards.sortedBy { it.createdAt }.map(CardJson::of)))

        /** Parses and validates; invalid entries are dropped. Throws on a file that isn't ours. */
        fun decode(text: String): List<UserCardEntity> {
            val f = json.decodeFromString(serializer(), text.removePrefix("﻿"))
            if (f.format != FORMAT) throw IllegalArgumentException("not a $FORMAT file: ${f.format}")
            return f.cards.mapNotNull { it.toEntity() }
        }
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
) {
    fun toEntity(): UserCardEntity? {
        val id = id.trim()
        if (!CardMerge.validId(id)) return null
        if (!deleted && (front.isBlank() || back.isBlank())) return null
        return UserCardEntity(
            id = id, front = front.trim(), back = back.trim(), notes = notes?.trim()?.ifEmpty { null },
            tags = UserCardEntity.joinTags(tags), source = source?.ifBlank { null },
            createdAt = createdAt, updatedAt = updatedAt, deleted = deleted,
        )
    }

    companion object {
        fun of(e: UserCardEntity) = CardJson(e.id, e.front, e.back, e.notes, e.tagList, e.source, e.createdAt, e.updatedAt, e.deleted)
    }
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
        val out = LinkedHashMap<String, UserCardEntity>()
        local.forEach { out[it.id] = it }
        val changed = mutableListOf<UserCardEntity>()
        var added = 0; var updated = 0; var deleted = 0
        // if the same id appears twice in the incoming list, the newest copy counts
        val newestIncoming = incoming.filter { validId(it.id) }.groupBy { it.id }.mapValues { (_, v) -> v.maxBy { it.updatedAt } }
        for ((id, inc) in newestIncoming) {
            val cur = out[id]
            when {
                cur == null -> {
                    out[id] = inc; changed += inc
                    if (!inc.deleted) added++
                }
                inc.updatedAt > cur.updatedAt && inc != cur -> {
                    out[id] = inc; changed += inc
                    when {
                        inc.deleted && !cur.deleted -> deleted++
                        !inc.deleted && cur.deleted -> added++
                        !inc.deleted -> updated++
                    }
                }
            }
        }
        val outdated = out.size != newestIncoming.size || out.any { (id, v) -> newestIncoming[id] != v }
        return Result(out.values.toList(), changed, outdated, added, updated, deleted)
    }
}

/** .zip export / import: `cards.json` (see [CardsFile]) + `README.txt`. */
object CardsZip {
    const val JSON = "cards.json"
    const val README_NAME = "README.txt"
    private const val MAX_JSON_BYTES = 32L * 1024 * 1024

    fun fileName(date: String) = "moment-mal-cards-$date.zip"

    /** Writes active cards only (tombstones are a sync detail). */
    fun write(out: OutputStream, cards: List<UserCardEntity>, exportedAt: Long) {
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(JSON))
            zip.write(CardsFile.encode(cards.filter { !it.deleted }, exportedAt).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(README_NAME))
            zip.write(README.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    fun read(input: InputStream): List<UserCardEntity> {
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
                    return CardsFile.decode(buf.toString(Charsets.UTF_8.name()))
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
          "version": 1,                  format version
          "exportedAt": 1765700000000,   milliseconds since 1970 (UTC)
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
              "deleted": false              true = deleted (kept so deletions can sync)
            }
          ]
        }

        Importing this .zip in Moment mal merges by id: a card is replaced only if the
        file's copy has a newer updatedAt. Learning progress is kept per card id
        ("<id>#qa"), so editing the text keeps your progress.
    """.trimIndent() + "\n"
}
