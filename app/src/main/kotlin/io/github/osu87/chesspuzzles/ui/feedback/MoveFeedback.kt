package io.github.osu87.chesspuzzles.ui.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.Square
import java.util.concurrent.ConcurrentHashMap

/*
 * Sounds and a short vibration when a move is shown on a board. Both are switched on in Settings,
 * and both are off by default (TODO.md, Decided).
 *
 * The vibration is the view's haptic feedback, which needs no permission. Android plays it only
 * while the phone's own "touch feedback" setting is on.
 */

/** Which sound a move makes. */
enum class MoveSound { Move, Capture }

/** Works out whether a change of position is one move, and which sound it makes. */
object MoveSounds {

    /**
     * The sound for going from [before] to [after], where [lastMove] is the move [after] shows as
     * the last one; null if the change is not that one move being played. A new puzzle, a move
     * taken back, or stepping back through the moves is silent: then the last move's squares are
     * not the ones that changed, or far more changed than one move can.
     */
    fun of(before: BoardPosition?, after: BoardPosition, lastMove: BoardMove?): MoveSound? {
        if (before == null || lastMove == null || before == after) return null
        val changed = (before.pieces.keys + after.pieces.keys).filterTo(HashSet<Square>()) { before[it] != after[it] }
        // Castling changes four squares, en passant three, any other move two.
        if (changed.size > 4 || lastMove.from !in changed || lastMove.to !in changed) return null
        val mover = before[lastMove.from] ?: return null
        val landed = after[lastMove.to] ?: return null
        if (after[lastMove.from] != null || landed.color != mover.color) return null
        val captured = before[lastMove.to] != null || after.pieces.size < before.pieces.size
        return if (captured) MoveSound.Capture else MoveSound.Move
    }
}

/**
 * Plays the move and capture sounds (`res/raw/move.ogg` and `capture.ogg`, see
 * `assets/sounds/index.json`). Holds a [SoundPool]: call [release] when done with it.
 */
class MoveSoundPlayer(context: Context) {

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val loaded = ConcurrentHashMap.newKeySet<Int>()
    private val moveId: Int
    private val captureId: Int

    /** How many sounds were played or could not be (not yet loaded). For tests. */
    @Volatile
    var played = 0
        private set

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) loaded += sampleId }
        moveId = pool.load(context, R.raw.move, 1)
        captureId = pool.load(context, R.raw.capture, 1)
    }

    fun play(sound: MoveSound) {
        val id = if (sound == MoveSound.Capture) captureId else moveId
        played++
        // A sound asked for in the first moment, before it is loaded, is skipped.
        if (id !in loaded) return
        try {
            pool.play(id, VOLUME, VOLUME, 1, 0, 1f)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not play a move sound", e)
        }
    }

    fun release() {
        loaded.clear()
        pool.release()
    }

    private companion object {
        const val TAG = "MoveSoundPlayer"
        const val VOLUME = 0.8f
    }
}

/** The sound player for the screens inside [ProvideMoveSounds]; null while sounds are off. */
val LocalMoveSoundPlayer = staticCompositionLocalOf<MoveSoundPlayer?> { null }

/**
 * Makes a [MoveSoundPlayer] for [content] while [enabled], and releases it when sounds are turned
 * off or [content] goes away. While off there is no player at all.
 */
@Composable
fun ProvideMoveSounds(enabled: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val player = remember(enabled) { if (enabled) MoveSoundPlayer(context) else null }
    DisposableEffect(player) {
        onDispose { player?.release() }
    }
    CompositionLocalProvider(LocalMoveSoundPlayer provides player, content = content)
}

/**
 * Plays a sound, a vibration, or both, each time the board shows one more move: [position] with
 * [lastMove] as its last move. Put it next to the board, with the same values the board gets.
 */
@Composable
fun MoveFeedbackEffect(position: BoardPosition, lastMove: BoardMove?, sound: Boolean, vibration: Boolean) {
    val player = LocalMoveSoundPlayer.current
    val view = LocalView.current
    val previous = remember { PreviousPosition() }
    LaunchedEffect(position, lastMove) {
        val kind = MoveSounds.of(previous.value, position, lastMove)
        previous.value = position
        if (kind == null) return@LaunchedEffect
        if (sound) player?.play(kind)
        if (vibration) {
            view.performHapticFeedback(
                if (kind == MoveSound.Capture) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.KEYBOARD_TAP,
            )
        }
    }
}

private class PreviousPosition {
    var value: BoardPosition? = null
}

/**
 * What a board calls when the player starts an arrow on a piece (its `onArrowStart`): a short
 * vibration while [vibration] is on, the same haptic feedback as a long press. Nothing otherwise.
 */
@Composable
fun rememberArrowStartFeedback(vibration: Boolean): () -> Unit {
    val view = LocalView.current
    return remember(view, vibration) {
        { if (vibration) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    }
}
