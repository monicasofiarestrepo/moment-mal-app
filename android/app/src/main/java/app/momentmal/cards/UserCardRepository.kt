package app.momentmal.cards

import app.momentmal.content.UserCard
import app.momentmal.content.UserDeck
import app.momentmal.content.UserTopicInfo
import app.momentmal.data.UserCardDao
import app.momentmal.data.UserCardEntity
import app.momentmal.data.UserTopicDao
import app.momentmal.data.UserTopicEntity
import kotlinx.coroutines.flow.Flow

/**
 * The user's own cards and their topics. Every change calls [onChanged] so the cached catalog
 * is rebuilt. [defaultTopicName] names the default topic when it has to be (re)created.
 */
class UserCardRepository(
    private val dao: () -> UserCardDao,
    private val onChanged: suspend () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val topicDao: () -> UserTopicDao = { error("no topics") },
    private val defaultTopicName: () -> String = { "My cards" },
) {
    fun observeActive(): Flow<List<UserCardEntity>> = dao().observeActive()

    fun observeTopics(): Flow<List<UserTopicEntity>> = topicDao().observeActive()

    suspend fun active(): List<UserCardEntity> = dao().active()

    /** Including tombstones. */
    suspend fun all(): List<UserCardEntity> = dao().all()

    suspend fun get(id: String): UserCardEntity? = dao().get(id)

    suspend fun topics(): List<UserTopicEntity> = topicDao().active()

    /** Topics including tombstones. */
    suspend fun allTopics(): List<UserTopicEntity> = topicDao().all()

    /** Creates ([id] = null) or updates a card. [topicId] null keeps the card's topic (default topic for new cards). */
    suspend fun save(id: String?, front: String, back: String, notes: String?, tags: String, topicId: String? = null): UserCardEntity {
        val now = clock()
        val old = id?.let { dao().get(it) }
        val topic = topicId ?: old?.topicId ?: UserDeck.DEFAULT_TOPIC
        if (topic == UserDeck.DEFAULT_TOPIC) ensureDefaultTopic()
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
            topicId = topic,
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

    // ---------------------------------------------------------------- topics

    /** The default topic ("My cards"), created (or brought back) when missing. */
    suspend fun ensureDefaultTopic(): UserTopicEntity {
        val old = topicDao().get(UserDeck.DEFAULT_TOPIC)
        if (old != null && !old.deleted) return old
        val now = clock()
        val row = UserTopicEntity(
            id = UserDeck.DEFAULT_TOPIC, name = old?.name?.ifBlank { null } ?: defaultTopicName(), emoji = old?.emoji,
            createdAt = old?.createdAt ?: now, updatedAt = maxOf(now, (old?.updatedAt ?: 0) + 1),
        )
        topicDao().upsert(row)
        onChanged()
        return row
    }

    /** New topic; if an active topic with the same name exists, that one is returned instead. */
    suspend fun createTopic(name: String, emoji: String? = null): UserTopicEntity {
        val clean = TopicRules.cleanName(name)
        require(clean.isNotEmpty()) { "empty topic name" }
        TopicRules.findByName(topics(), clean)?.let { return it }
        val now = clock()
        val row = UserTopicEntity(UserDeck.newTopicId(), clean, TopicRules.cleanEmoji(emoji), now, now)
        topicDao().upsert(row)
        onChanged()
        return row
    }

    suspend fun renameTopic(id: String, name: String, emoji: String?) {
        val old = (if (id == UserDeck.DEFAULT_TOPIC) ensureDefaultTopic() else topicDao().get(id)) ?: return
        val clean = TopicRules.cleanName(name)
        if (clean.isEmpty()) return
        topicDao().upsert(old.copy(name = clean, emoji = TopicRules.cleanEmoji(emoji), deleted = false, updatedAt = maxOf(clock(), old.updatedAt + 1)))
        onChanged()
    }

    /**
     * Deletes a topic (tombstone). Its cards move to [moveTo] (keeping their ids and progress),
     * or are deleted too when [moveTo] is null.
     */
    suspend fun deleteTopic(id: String, moveTo: String?) {
        val old = topicDao().get(id)
        if (old == null && id != UserDeck.DEFAULT_TOPIC) return
        require(moveTo != id) { "cannot move into the topic being deleted" }
        val now = clock()
        val cards = if (id == UserDeck.DEFAULT_TOPIC) {
            // the default topic also holds cards whose topic is unknown
            val active = topics().map { it.id }.toSet()
            dao().active().filter { TopicRules.effectiveTopic(it, active) == UserDeck.DEFAULT_TOPIC }
        } else dao().activeIn(id)
        if (cards.isNotEmpty()) dao().upsertAll(
            cards.map { c ->
                val t = maxOf(now, c.updatedAt + 1)
                if (moveTo != null) c.copy(topicId = moveTo, updatedAt = t) else c.copy(deleted = true, updatedAt = t)
            },
        )
        if (old != null) topicDao().upsert(old.copy(deleted = true, updatedAt = maxOf(now, old.updatedAt + 1)))
        onChanged()
    }

    // ---------------------------------------------------------------- import / merge

    suspend fun preview(parsed: ParsedDeck): ImportPreview =
        Dedup.preview(parsed, active().map { it.front to it.back })

    /** Adds new cards (already de-duplicated by [preview]) to [topicId] (null = default topic). Returns how many were added. */
    suspend fun importDrafts(drafts: List<CardDraft>, sourcePrefix: String = "anki", topicId: String? = null): Int {
        if (drafts.isEmpty()) return 0
        val topic = topicId ?: UserDeck.DEFAULT_TOPIC
        if (topic == UserDeck.DEFAULT_TOPIC) ensureDefaultTopic()
        val now = clock()
        val rows = drafts.mapIndexed { i, d ->
            UserCardEntity(
                id = UserDeck.newNoteId(), front = d.front, back = d.back, notes = d.notes,
                tags = UserCardEntity.joinTags(d.tags), source = d.deck?.let { "$sourcePrefix:$it" } ?: sourcePrefix,
                createdAt = now + i, updatedAt = now + i, topicId = topic,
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

    /** Merges topics and cards (topics first, so cards land in known topics). */
    suspend fun merge(incoming: UserCardsData): CardMerge.Result {
        saveMergedTopics(TopicMerge.merge(topicDao().all(), incoming.topics).changedLocal)
        return merge(incoming.cards)
    }

    suspend fun saveMerged(rows: List<UserCardEntity>) {
        if (rows.isEmpty()) return
        dao().upsertAll(rows)
        // cards in the default topic, or in a topic we don't know, need the default topic to show up
        val active = topics().map { it.id }.toSet()
        if (rows.any { !it.deleted && TopicRules.effectiveTopic(it, active) == UserDeck.DEFAULT_TOPIC && UserDeck.DEFAULT_TOPIC !in active }) {
            ensureDefaultTopic()
        }
        onChanged()
    }

    suspend fun saveMergedTopics(rows: List<UserTopicEntity>) {
        if (rows.isEmpty()) return
        topicDao().upsertAll(rows)
        onChanged()
    }

    companion object {
        fun toCardDef(e: UserCardEntity) =
            UserCard(noteId = e.id, front = e.front, back = e.back, notes = e.notes, tags = e.tagList, topicId = e.topicId)

        fun toTopicInfo(t: UserTopicEntity) = UserTopicInfo(t.id, t.name, t.emoji)
    }
}

/** Pure topic helpers (unit-tested). */
object TopicRules {
    const val MAX_NAME = 60

    fun cleanName(name: String) = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME)

    /** Keeps at most a few code points (one emoji, possibly with modifiers); blank = none. */
    fun cleanEmoji(emoji: String?): String? {
        val t = emoji?.trim().orEmpty()
        if (t.isEmpty()) return null
        val end = t.offsetByCodePoints(0, minOf(t.codePointCount(0, t.length), 8))
        return t.substring(0, end)
    }

    fun findByName(topics: List<UserTopicEntity>, name: String): UserTopicEntity? {
        val n = cleanName(name)
        return topics.firstOrNull { !it.deleted && it.name.equals(n, ignoreCase = true) }
    }

    /** Active topic for each card; cards whose topic is missing/deleted count as the default topic. */
    fun effectiveTopic(card: UserCardEntity, activeTopicIds: Set<String>): String =
        if (card.topicId in activeTopicIds || UserDeck.contentDeckOf(card.topicId) != null) card.topicId else UserDeck.DEFAULT_TOPIC
}
