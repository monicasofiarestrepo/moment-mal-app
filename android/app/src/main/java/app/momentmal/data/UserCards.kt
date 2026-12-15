package app.momentmal.data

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
@Entity(tableName = "user_card", indices = [Index("updatedAt")])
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
) {
    val tagList: List<String> get() = splitTags(tags)

    companion object {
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

    @Query("SELECT * FROM user_card WHERE id = :id")
    suspend fun get(id: String): UserCardEntity?

    @Upsert
    suspend fun upsert(card: UserCardEntity)

    @Upsert
    suspend fun upsertAll(cards: List<UserCardEntity>)
}
