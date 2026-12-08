package io.github.osu87.chesspuzzles.ui.packs

import androidx.lifecycle.ViewModel
import io.github.osu87.chesspuzzles.core.packs.PackEntry
import io.github.osu87.chesspuzzles.data.packs.PackManager
import io.github.osu87.chesspuzzles.data.packs.PacksState
import kotlinx.coroutines.flow.StateFlow

/**
 * The Packs screen's link to [PackManager]. Made when the screen opens, which is when the pack
 * index is read (the network); the work itself runs in the manager's scope, so a download goes
 * on if the player leaves the screen.
 */
class PacksViewModel(private val packs: PackManager) : ViewModel() {

    val state: StateFlow<PacksState> = packs.state

    init {
        packs.refresh()
    }

    fun refresh() {
        packs.refresh()
    }
    fun download(entry: PackEntry) = packs.download(entry)
    fun cancel() = packs.cancelDownload()
    fun delete(id: String) = packs.delete(id)
    fun dismissMessage() = packs.dismissMessage()
}
