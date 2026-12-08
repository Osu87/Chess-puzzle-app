package io.github.osu87.chesspuzzles.ui.practice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The two halves of the practice list. */
enum class PracticeTab { THEMES, OPENINGS }

/**
 * What the practice screen draws.
 *
 * @property loading The catalogue is being read.
 * @property failed The catalogue could not be read.
 * @property rows The list to show: the search results while [query] isn't blank, otherwise the
 *   rows of [tab].
 * @property expanded The opening families shown open (their tags).
 */
data class PracticeUiState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val query: String = "",
    val tab: PracticeTab = PracticeTab.THEMES,
    val expanded: Set<String> = emptySet(),
    val rows: List<PracticeRow> = emptyList(),
) {
    /** True while search results are shown instead of the tabs. */
    val searching: Boolean get() = query.isNotBlank()
}

/**
 * Runs the theme and opening list: loads the catalogue once (through [load], which caches it for
 * the app run), and answers the search box, the tabs and opening and closing families. It lives
 * across rotation and while a practice session is open on top of it, so the list comes back as
 * the player left it.
 */
class PracticeViewModel(private val load: suspend () -> PracticeCatalogue) : ViewModel() {

    private val _state = MutableStateFlow(PracticeUiState())
    val state: StateFlow<PracticeUiState> = _state.asStateFlow()

    private var catalogue: PracticeCatalogue? = null

    init {
        retry()
    }

    /** Reads the catalogue, unless it is already here. */
    fun retry() {
        if (catalogue != null) return
        _state.value = _state.value.copy(loading = true, failed = false)
        viewModelScope.launch {
            catalogue = try {
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, failed = true)
                return@launch
            }
            update { it.copy(loading = false) }
        }
    }

    fun setQuery(query: String) = update { it.copy(query = query) }

    fun selectTab(tab: PracticeTab) = update { it.copy(tab = tab) }

    /** Opens a closed opening family, or closes an open one. */
    fun toggleFamily(familyTag: String) = update {
        it.copy(expanded = if (familyTag in it.expanded) it.expanded - familyTag else it.expanded + familyTag)
    }

    private fun update(change: (PracticeUiState) -> PracticeUiState) {
        val next = change(_state.value)
        val current = catalogue
        _state.value = if (current == null) {
            next
        } else {
            next.copy(
                rows = when {
                    next.searching -> current.search(next.query)
                    next.tab == PracticeTab.THEMES -> current.themeRows()
                    else -> current.openingRows(next.expanded)
                },
            )
        }
    }
}
