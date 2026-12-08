package io.github.osu87.chesspuzzles.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.core.stats.PeriodCounts
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the statistics screen draws. */
sealed interface StatsUiState {
    /** The progress is still being read. */
    data object Loading : StatsUiState

    data class Ready(val summary: StatsSummary) : StatsUiState
}

/**
 * Runs the statistics screen: recomputes the [StatsSummary] on [computeOn] (off the main thread)
 * whenever an attempt, the saved counts or the rating changes, so the screen follows a puzzle
 * finished while it is open. On start it asks for the saved counts to be rebuilt if the phone's
 * time zone changed since they were saved ([refreshCounts]).
 *
 * @param zone The phone's time zone, and [now] the clock: both read at every recompute.
 */
class StatsViewModel(
    attempts: Flow<List<PuzzleAttempt>>,
    savedCounts: Flow<PeriodCounts>,
    rating: Flow<PlayerRating>,
    refreshCounts: suspend () -> Unit,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
    now: () -> Long = System::currentTimeMillis,
    computeOn: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    val state: StateFlow<StatsUiState> =
        combine(attempts, savedCounts, rating) { all, saved, current ->
            StatsSummary.of(all, saved, current, zone(), now())
        }
            .flowOn(computeOn)
            .map<StatsSummary, StatsUiState> { StatsUiState.Ready(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), StatsUiState.Loading)

    init {
        viewModelScope.launch {
            try {
                refreshCounts()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Only the recent-history bars use the saved counts; the rest is computed live.
            }
        }
    }

    private companion object {
        const val STOP_AFTER_MS = 5_000L
    }
}
