package io.github.osu87.chesspuzzles.data.progress

import androidx.room.withTransaction
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.core.stats.PeriodCounts
import java.time.ZoneId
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

/** The attempt history read backwards, for "Previous puzzle". Reads only. */
interface AttemptHistory {

    /**
     * The attempt [stepsBack] places before the newest (0 = the newest), by completion time, of any
     * origin, leaving out the attempt [excludingAttemptId] (the puzzle on screen's own, if it has
     * one). Null when there are not that many.
     */
    suspend fun attemptBack(stepsBack: Int, excludingAttemptId: Long?): PuzzleAttempt?
}

/**
 * The player's progress, in front of [ProgressDatabase]. Everything else in the app goes through
 * here: flows for the screens, and plain reads and writes for the rest.
 *
 * The stored history always explains the stored rating: every rating change is written in the same
 * transaction as the attempt that caused it, and that attempt's `playerRatingAfter` is the new
 * rating.
 *
 * The saved daily, weekly and monthly counts ([periodCounts]) always equal a rebuild from the
 * attempts in the phone's time zone: every write that adds or changes an attempt changes them in
 * the same transaction, and when they were saved for another time zone (or not yet saved, right
 * after the upgrade to database version 2) that write rebuilds them instead. See [SavedCounts].
 *
 * @param zone The phone's time zone, read at every write; tests pass a fixed one.
 */
class ProgressRepository(
    private val database: ProgressDatabase,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : AttemptRecorder, PlayerProgress, AttemptHistory {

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

    /**
     * The saved counts of puzzles done per day, week and month. They may be for an old time zone
     * until the next write or [refreshCounts].
     */
    val periodCounts: Flow<PeriodCounts> = dao.periodCountsFlow().map { SavedCounts.fromRows(it) }

    /** The saved counts now: see [periodCounts]. */
    suspend fun currentPeriodCounts(): PeriodCounts = SavedCounts.fromRows(dao.periodCounts())

    /** Rebuilds the saved counts if they were saved for another time zone, or never. */
    suspend fun refreshCounts() {
        database.withTransaction {
            val basis = CountsBasis(zone())
            if (!basis.matches(dao.countsBasis())) rebuildCounts(basis)
        }
    }

    override suspend fun currentRating(): PlayerRating = dao.rating()?.toModel() ?: PlayerRating.NEW_PLAYER

    override suspend fun seenPuzzleIds(): Set<String> = dao.seenPuzzleIds().toHashSet()

    /** Every attempt, oldest first: for statistics and export. */
    suspend fun allAttempts(): List<PuzzleAttempt> = dao.attempts().map { it.toModel() }

    suspend fun attemptsByOrigin(origin: PuzzleOrigin): List<PuzzleAttempt> =
        dao.attemptsByOrigin(ProgressCodes.code(origin)).map { it.toModel() }

    override suspend fun attemptBack(stepsBack: Int, excludingAttemptId: Long?): PuzzleAttempt? =
        if (stepsBack < 0) null else dao.attemptBack(stepsBack, excludingAttemptId ?: -1L)?.toModel()

    override suspend fun recordResult(decided: DecidedResult): RecordedResult = record(decided)

    /**
     * [recordResult], with a hook that runs inside the transaction after the attempt and the saved
     * counts are written and before the rating is: tests throw from it to check that nothing is
     * then kept.
     */
    internal suspend fun record(decided: DecidedResult, afterAttemptWritten: suspend () -> Unit = {}): RecordedResult =
        database.withTransaction {
            val before = currentRating()
            val after = AttemptRecording.ratingAfter(before, decided)
            val attempt = AttemptRecording.attempt(decided, after)
            val id = dao.insertAttempt(AttemptEntity.of(attempt))
            keepCounts(removed = null, added = attempt)
            afterAttemptWritten()
            dao.setRating(PlayerRatingEntity.of(after))
            RecordedResult(id, before, after)
        }

    override suspend fun finishAttempt(attemptId: Long, finish: AttemptFinish) {
        database.withTransaction {
            val before = dao.attempt(attemptId)?.toModel() ?: return@withTransaction
            dao.finishAttempt(attemptId, finish.tries, finish.hintUsed, finish.solutionShown, finish.completedAtEpochMs)
            // Finishing moves the completion time, which may now fall on another day.
            keepCounts(removed = before, added = AttemptRecording.finished(before, finish))
        }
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
            rebuildCounts(CountsBasis(zone()))
        }
    }

    /**
     * Inside a write transaction, after the attempt rows are written: changes the saved counts by
     * [removed] → [added], or rebuilds them when they were saved for another basis.
     */
    private suspend fun keepCounts(removed: PuzzleAttempt?, added: PuzzleAttempt?) {
        val basis = CountsBasis(zone())
        if (!basis.matches(dao.countsBasis())) {
            rebuildCounts(basis)
            return
        }
        for (change in SavedCounts.changes(removed, added, basis)) {
            val changed = dao.addToCount(change.kind.code, change.period, change.delta)
            if (changed == 0 && change.delta > 0) {
                dao.insertCounts(listOf(PeriodCountEntity(change.kind.code, change.period, change.delta)))
            }
        }
        dao.deleteEmptyCounts()
    }

    /** Inside a transaction: replaces the saved counts with a rebuild from every attempt. */
    private suspend fun rebuildCounts(basis: CountsBasis) {
        dao.deleteCounts()
        dao.insertCounts(SavedCounts.rows(SavedCounts.rebuild(allAttempts(), basis)))
        dao.setCountsBasis(basis.toEntity())
    }
}
