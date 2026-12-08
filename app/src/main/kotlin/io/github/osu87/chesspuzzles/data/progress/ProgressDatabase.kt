package io.github.osu87.chesspuzzles.data.progress

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * The player's progress: the rating and every puzzle attempt. Unlike the puzzle database it lives
 * in the normal database folder, so Auto Backup (v0.7.0) takes it.
 *
 * A schema change needs a new [version] and a migration; Room writes each version's schema to
 * `app/schemas/`, which is kept in git.
 */
@Database(entities = [PlayerRatingEntity::class, AttemptEntity::class], version = 1, exportSchema = true)
abstract class ProgressDatabase : RoomDatabase() {

    abstract fun dao(): ProgressDao

    companion object {
        const val FILE_NAME = "progress.db"

        fun open(context: Context, name: String = FILE_NAME): ProgressDatabase =
            Room.databaseBuilder(context.applicationContext, ProgressDatabase::class.java, name).build()
    }
}

/** Time order: by completion time, then by the order the rows were written. */
private const val TIME_ORDER = "ORDER BY completed_at, id"

@Dao
interface ProgressDao {

    @Query("SELECT * FROM player_rating WHERE id = ${PlayerRatingEntity.SINGLE_ROW}")
    suspend fun rating(): PlayerRatingEntity?

    @Query("SELECT * FROM player_rating WHERE id = ${PlayerRatingEntity.SINGLE_ROW}")
    fun ratingFlow(): Flow<PlayerRatingEntity?>

    @Upsert
    suspend fun setRating(rating: PlayerRatingEntity)

    @Query("DELETE FROM player_rating")
    suspend fun deleteRating()

    @Insert
    suspend fun insertAttempt(attempt: AttemptEntity): Long

    @Insert
    suspend fun insertAttempts(attempts: List<AttemptEntity>)

    @Query("SELECT * FROM attempts WHERE id = :id")
    suspend fun attempt(id: Long): AttemptEntity?

    @Query(
        "UPDATE attempts SET tries = :tries, hint_used = :hintUsed, solution_shown = :solutionShown, " +
            "completed_at = :completedAt WHERE id = :id",
    )
    suspend fun finishAttempt(id: Long, tries: Int, hintUsed: Boolean, solutionShown: Boolean, completedAt: Long)

    @Query("SELECT * FROM attempts $TIME_ORDER")
    suspend fun attempts(): List<AttemptEntity>

    @Query("SELECT * FROM attempts $TIME_ORDER")
    fun attemptsFlow(): Flow<List<AttemptEntity>>

    @Query("SELECT * FROM attempts WHERE origin = :origin $TIME_ORDER")
    suspend fun attemptsByOrigin(origin: String): List<AttemptEntity>

    @Query("SELECT * FROM attempts WHERE origin = :origin $TIME_ORDER")
    fun attemptsByOriginFlow(origin: String): Flow<List<AttemptEntity>>

    @Query("SELECT DISTINCT puzzle_id FROM attempts")
    suspend fun seenPuzzleIds(): List<String>

    @Query("DELETE FROM attempts")
    suspend fun deleteAttempts()
}
