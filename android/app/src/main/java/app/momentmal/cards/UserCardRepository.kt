package app.momentmal.cards

import app.momentmal.content.UserCard
import app.momentmal.content.UserDeck
import app.momentmal.data.UserCardDao
import app.momentmal.data.UserCardEntity
import kotlinx.coroutines.flow.Flow

/** The user's own cards. Every change calls [onChanged] so the cached catalog is rebuilt. */
class UserCardRepository(
    private val dao: () -> UserCardDao,
    private val onChanged: suspend () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun observeActive(): Flow<List<UserCardEntity>> = dao().observeActive()

    suspend fun active(): List<UserCardEntity> = dao().active()

    /** Including tombstones. */
    suspend fun all(): List<UserCardEntity> = dao().all()

    suspend fun get(id: String): UserCardEntity? = dao().get(id)

    /** Creates ([id] = null) or updates a card. Returns the saved row. */
    suspend fun save(id: String?, front: String, back: String, notes: String?, tags: String): UserCardEntity {
        val now = clock()
        val old = id?.let { dao().get(it) }
        val row = UserCardEntity(
            id = old?.id ?: UserDeck.newNoteId(),
            front = front.trim(),
            back = back.trim(),
            notes = notes?.trim()?.ifEmpty { null },
            tags = UserCardEntity.joinTags(UserCardEntity.splitTags(tags)),
            source = old?.source,
            createdAt = old?.createdAt ?: now,
            updatedAt = maxOf(now, (old?.updatedAt ?: 0) + 1),
            deleted = false,
        )
        dao().upsert(row)
        onChanged()
        return row
    }

    /** Marks the card deleted (kept as a tombstone so the deletion can sync). */
    suspend fun delete(id: String) {
        val old = dao().get(id) ?: return
        dao().upsert(old.copy(deleted = true, updatedAt = maxOf(clock(), old.updatedAt + 1)))
        onChanged()
    }

    suspend fun preview(parsed: ParsedDeck): ImportPreview =
        Dedup.preview(parsed, active().map { it.front to it.back })

    /** Adds new cards (already de-duplicated by [preview]). Returns how many were added. */
    suspend fun importDrafts(drafts: List<CardDraft>, sourcePrefix: String = "anki"): Int {
        if (drafts.isEmpty()) return 0
        val now = clock()
        val rows = drafts.mapIndexed { i, d ->
            UserCardEntity(
                id = UserDeck.newNoteId(), front = d.front, back = d.back, notes = d.notes,
                tags = UserCardEntity.joinTags(d.tags), source = d.deck?.let { "$sourcePrefix:$it" } ?: sourcePrefix,
                createdAt = now + i, updatedAt = now + i,
            )
        }
        dao().upsertAll(rows)
        onChanged()
        return rows.size
    }

    /** Merges cards from a file or GitHub (by id, newer updatedAt wins). */
    suspend fun merge(incoming: List<UserCardEntity>): CardMerge.Result {
        val r = CardMerge.merge(dao().all(), incoming)
        saveMerged(r.changedLocal)
        return r
    }

    suspend fun saveMerged(rows: List<UserCardEntity>) {
        if (rows.isEmpty()) return
        dao().upsertAll(rows)
        onChanged()
    }

    companion object {
        fun toCardDef(e: UserCardEntity) = UserCard(noteId = e.id, front = e.front, back = e.back, notes = e.notes, tags = e.tagList)
    }
}
