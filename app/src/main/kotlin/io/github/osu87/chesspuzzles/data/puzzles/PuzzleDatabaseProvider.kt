package io.github.osu87.chesspuzzles.data.puzzles

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Gets the puzzle database ready once per app run, in the background, and hands it out when it is.
 * The screens watch [status] to show "preparing puzzles" while the first launch copies the file.
 *
 * @param prepare Makes the database usable (copying it if need be) and opens it. Runs on [dispatcher].
 */
class PuzzleDatabaseProvider(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val prepare: suspend () -> PuzzleDatabase,
) {

    /** Where getting the database ready stands. */
    sealed interface Status {
        data object Preparing : Status
        data class Ready(val database: PuzzleDatabase) : Status
        data class Failed(val error: Throwable) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Preparing)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val mutex = Mutex()

    /** Starts getting the database ready, unless it is already ready or on its way. */
    fun start() {
        scope.launch(dispatcher) {
            mutex.withLock {
                if (_status.value is Status.Ready) return@withLock
                _status.value = Status.Preparing
                _status.value = try {
                    Status.Ready(prepare())
                } catch (e: Exception) {
                    Status.Failed(e)
                }
            }
        }
    }

    /**
     * The database, once it is ready: waits while it is being prepared.
     *
     * @throws Exception what went wrong, if preparing it failed.
     */
    suspend fun database(): PuzzleDatabase {
        return when (val settled = status.filter { it !is Status.Preparing }.first()) {
            is Status.Ready -> settled.database
            is Status.Failed -> throw settled.error
            Status.Preparing -> error("unreachable")
        }
    }
}
