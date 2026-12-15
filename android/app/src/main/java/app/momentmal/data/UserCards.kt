package app.momentmal.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * A flashcard the user wrote (or imported) on the phone.
 * [id] is the note id ("my-…"); the reviewable card id is "<id>#qa" (see CardDef).
 * Deleted cards stay as tombstones ([deleted] = true) so the deletion can be synced.
 */
@Serializable
@Entity(tableName = "user_card", indices = [Index("updatedAt"), Index("topicId")])
data class UserCardEntity(
    @PrimaryKey val id: String,
    val front: String,
    val back: String,
    val notes: String? = null,
    /** Comma-separated, lowercase-ish free tags ("" = none). */
    val tags: String = "",
    /** Where the card came from, e.g. "anki:Spanish verbs"; null = written in the app. */
    val source: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /**
     * The topic ([UserTopicEntity.id]) the card belongs to. Added in DB v4; cards written before
     * topics existed (and files without a topic) belong to [DEFAULT_TOPIC].
     */
    @ColumnInfo(defaultValue = DEFAULT_TOPIC)
    val topicId: String = DEFAULT_TOPIC,
) {
    val tagList: List<String> get() = splitTags(tags)

    companion object {
        /** Id of the topic every pre-topics card moved into ("My cards"); its deck id stays "mine". */
        const val DEFAULT_TOPIC = "default"

        fun splitTags(s: String): List<String> = s.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        fun joinTags(tags: List<String>): String = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",")
    }
}

@Dao
interface UserCardDao {
    @Query("SELECT * FROM user_card WHERE deleted = 0 ORDER BY updatedAt DESC")
    fun observeActive(): Flow<List<UserCardEntity>>

    @Query("SELECT * FROM user_card WHERE deleted = 0 ORDER BY createdAt")
    suspend fun active(): List<UserCardEntity>

    /** Including tombstones (for sync / merge). */
    @Query("SELECT * FROM user_card")
    suspend fun all(): List<UserCardEntity>

    @Query("SELECT * FROM user_card WHERE deleted = 0 AND topicId = :topicId")
    suspend fun activeIn(topicId: String): List<UserCardEntity>

    @Query("SELECT * FROM user_card WHERE id = :id")
    suspend fun get(id: String): UserCardEntity?

    @Upsert
    suspend fun upsert(card: UserCardEntity)

    @Upsert
    suspend fun upsertAll(cards: List<UserCardEntity>)
}

/**
 * A topic of the user's own cards ("Art history", "Chemistry"). Each topic is its own deck
 * in the catalog (see [app.momentmal.content.UserDeck.deckId]). Deleted topics stay as
 * tombstones so the deletion can sync, like cards.
 */
@Serializable
@Entity(tableName = "user_topic")
data class UserTopicEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** Optional single emoji shown before the name. */
    val emoji: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
)

@Dao
interface UserTopicDao {
    @Query("SELECT * FROM user_topic WHERE deleted = 0 ORDER BY createdAt")
    fun observeActive(): Flow<List<UserTopicEntity>>

    @Query("SELECT * FROM user_topic WHERE deleted = 0 ORDER BY createdAt")
    suspend fun active(): List<UserTopicEntity>

    /** Including tombstones (for sync / merge). */
    @Query("SELECT * FROM user_topic")
    suspend fun all(): List<UserTopicEntity>

    @Query("SELECT * FROM user_topic WHERE id = :id")
    suspend fun get(id: String): UserTopicEntity?

    @Upsert
    suspend fun upsert(topic: UserTopicEntity)

    @Upsert
    suspend fun upsertAll(topics: List<UserTopicEntity>)
}

/** SQL of the 3 → 4 migration (topics), kept pure so a JVM test can run it against a v3 database. */
object TopicsMigration {
    val SQL = listOf(
        "CREATE TABLE IF NOT EXISTS `user_topic` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `emoji` TEXT, " +
            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        // existing cards keep their ids (progress is keyed by "<id>#qa") and land in the default topic
        "ALTER TABLE `user_card` ADD COLUMN `topicId` TEXT NOT NULL DEFAULT '${UserCardEntity.DEFAULT_TOPIC}'",
        "CREATE INDEX IF NOT EXISTS `index_user_card_topicId` ON `user_card` (`topicId`)",
    )

    /** Creates the default topic only when there already are cards. Bound argument: its localized name. */
    const val DEFAULT_TOPIC_SQL =
        "INSERT OR IGNORE INTO `user_topic` (`id`, `name`, `emoji`, `createdAt`, `updatedAt`, `deleted`) " +
            "SELECT '${UserCardEntity.DEFAULT_TOPIC}', ?, NULL, MIN(`createdAt`), MIN(`createdAt`), 0 FROM `user_card` HAVING COUNT(*) > 0"
}
