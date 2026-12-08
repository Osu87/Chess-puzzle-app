package io.github.osu87.chesspuzzles.data.progress

import androidx.room.withTransaction
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What puzzle picking needs from the player's progress. */
interface PlayerProgress {

    /** The player's rating now. */
    suspend fun currentRating(): PlayerRating

    /** Every puzzle id with an attempt, of any origin. */
    suspend fun seenPuzzleIds(): Set<String>
}

/**
 * The player's progress, in front of [ProgressDatabase]. Everything else in the app goes through
 * here: flows for the screens, and plain reads and writes for the rest.
 *
 * The stored history always explains the stored rating: every rating change is written in the same
 * transaction as the attempt that caused it, and that attempt's `playerRatingAfter` is the new
 * rating.
 */
class ProgressRepository(private val database: ProgressDatabase) : AttemptRecorder, PlayerProgress {

    private val dao = database.dao()

    /** The player's rating, updated after every rated puzzle. */
    val rating: Flow<PlayerRating> = dao.ratingFlow().map { it?.toModel() ?: PlayerRating.NEW_PLAYER }

    /** Every attempt, oldest first. */
    val attempts: Flow<List<PuzzleAttempt>> = dao.attemptsFlow().map { rows -> rows.map { it.toModel() } }

    /**
     * The review list: puzzles failed and not solved since, oldest failure first. It is kept
     * whether or not reviews are switched on; the screens decide whether to show it.
     */
    val reviewItems: Flow<List<ReviewItem>> =
        attempts.map { ReviewItems.from(it) }.flowOn(Dispatchers.Default)

    /** The review list now: see [reviewItems]. */
    suspend fun currentReviewItems(): List<ReviewItem> =
        withContext(Dispatchers.Default) { ReviewItems.from(allAttempts()) }

    /** The attempts of one origin, oldest first (review puzzles, say). */
    fun attempts(origin: PuzzleOrigin): Flow<List<PuzzleAttempt>> =
        dao.attemptsByOriginFlow(ProgressCodes.code(origin)).map { rows -> rows.map { it.toModel() } }

    override suspend fun currentRating(): PlayerRating = dao.rating()?.toModel() ?: PlayerRating.NEW_PLAYER

    override suspend fun seenPuzzleIds(): Set<String> = dao.seenPuzzleIds().toHashSet()

    /** Every attempt, oldest first: for statistics and export. */
    suspend fun allAttempts(): List<PuzzleAttempt> = dao.attempts().map { it.toModel() }

    suspend fun attemptsByOrigin(origin: PuzzleOrigin): List<PuzzleAttempt> =
        dao.attemptsByOrigin(ProgressCodes.code(origin)).map { it.toModel() }

    override suspend fun recordResult(decided: DecidedResult): RecordedResult = record(decided)

    /**
     * [recordResult], with a hook that runs inside the transaction after the attempt is written and
     * before the rating is: tests throw from it to check that nothing is then kept.
     */
    internal suspend fun record(decided: DecidedResult, afterAttemptWritten: suspend () -> Unit = {}): RecordedResult =
        database.withTransaction {
            val before = currentRating()
            val after = AttemptRecording.ratingAfter(before, decided)
            val id = dao.insertAttempt(AttemptEntity.of(AttemptRecording.attempt(decided, after)))
            afterAttemptWritten()
            dao.setRating(PlayerRatingEntity.of(after))
            RecordedResult(id, before, after)
        }

    override suspend fun finishAttempt(attemptId: Long, finish: AttemptFinish) {
        dao.finishAttempt(attemptId, finish.tries, finish.hintUsed, finish.solutionShown, finish.completedAtEpochMs)
    }

    /**
     * Replaces all progress with [rating] and [attempts] (oldest first), in one transaction: for
     * importing an export file.
     */
    suspend fun replaceAll(rating: PlayerRating, attempts: List<PuzzleAttempt>) {
        database.withTransaction {
            dao.deleteAttempts()
            dao.deleteRating()
            dao.insertAttempts(attempts.map { AttemptEntity.of(it) })
            dao.setRating(PlayerRatingEntity.of(rating))
        }
    }
}
