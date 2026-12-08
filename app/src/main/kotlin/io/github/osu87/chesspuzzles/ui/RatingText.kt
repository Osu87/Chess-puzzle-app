package io.github.osu87.chesspuzzles.ui

import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import kotlin.math.roundToInt

/** How ratings are written on screen. Always "rating", never "Elo": it is Glicko-2. */
object RatingText {

    /**
     * Proposed: like Lichess, a rating whose deviation is at least this is provisional, and is
     * shown with a question mark ("1500?").
     */
    const val PROVISIONAL_DEVIATION = 110.0

    fun isProvisional(rating: PlayerRating): Boolean = rating.deviation >= PROVISIONAL_DEVIATION

    /** The whole number shown for [rating]. */
    fun points(rating: Double): Int = rating.roundToInt()

    /** "1523", or "1523?" while provisional. */
    fun of(rating: PlayerRating): String = points(rating.rating).toString() + if (isProvisional(rating)) "?" else ""

    /**
     * The change from [before] to [after] as the player sees it: the difference of the two numbers
     * shown, so it always adds up. "+8", "−12" (a real minus sign) or "±0".
     */
    fun change(before: PlayerRating, after: PlayerRating): String {
        val difference = points(after.rating) - points(before.rating)
        return when {
            difference > 0 -> "+$difference"
            difference < 0 -> "−${-difference}"
            else -> "±0"
        }
    }
}
