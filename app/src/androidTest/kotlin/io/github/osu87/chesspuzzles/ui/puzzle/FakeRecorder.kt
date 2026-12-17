package io.github.osu87.chesspuzzles.ui.puzzle

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.progress.AttemptFinish
import io.github.osu87.chesspuzzles.data.progress.AttemptHistory
import io.github.osu87.chesspuzzles.data.progress.AttemptRecorder
import io.github.osu87.chesspuzzles.data.progress.AttemptRecording
import io.github.osu87.chesspuzzles.data.progress.DecidedResult
import io.github.osu87.chesspuzzles.data.progress.RecordedResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** Copied from the unit tests. The progress database in memory, with the same rating rules. Attempt ids are 1, 2, 3, .... */
internal class FakeRecorder(private val writeMillis: Long = 0) : AttemptRecorder, AttemptHistory {
    /** The rating as a flow, like `ProgressRepository.rating`. */
    val ratingFlow = MutableStateFlow(PlayerRating.NEW_PLAYER)
    var rating: PlayerRating
        get() = ratingFlow.value
        set(value) { ratingFlow.value = value }
    val attempts = mutableListOf<PuzzleAttempt>()
    var results = 0
    var finishes = 0

    override suspend fun recordResult(decided: DecidedResult): RecordedResult {
        if (writeMillis > 0) delay(writeMillis)
        results++
        val before = rating
        val after = AttemptRecording.ratingAfter(before, decided)
        attempts += AttemptRecording.attempt(decided, after)
        rating = after
        return RecordedResult(attempts.size.toLong(), before, after)
    }

    override suspend fun finishAttempt(attemptId: Long, finish: AttemptFinish) {
        if (writeMillis > 0) delay(writeMillis)
        finishes++
        val index = (attemptId - 1).toInt()
        attempts[index] = AttemptRecording.finished(attempts[index], finish)
    }

    /** How many times the history was read. */
    var historyReads = 0

    /** As the progress database: newest completion first, then the last written. */
    override suspend fun attemptBack(stepsBack: Int, excludingAttemptId: Long?): PuzzleAttempt? {
        historyReads++
        return attempts.withIndex()
            .filter { it.index + 1L != excludingAttemptId }
            .sortedWith(compareByDescending<IndexedValue<PuzzleAttempt>> { it.value.completedAtEpochMs }.thenByDescending { it.index })
            .getOrNull(stepsBack)?.value
    }

    /** Earlier puzzles from this history, of which only [onPhone] are on the phone. */
    fun lookBack(vararg onPhone: Puzzle): LookBackSource {
        val byId = onPhone.associateBy { it.id }
        return LookBackSource(this) { byId[it] }
    }
}
