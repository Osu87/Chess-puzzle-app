package io.github.osu87.chesspuzzles.ui

import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import kotlin.test.Test
import kotlin.test.assertEquals

class RatingTextTest {

    private fun rating(value: Double, deviation: Double = 60.0) = PlayerRating(value, deviation, 0.06)

    @Test
    fun aProvisionalRatingHasAQuestionMark() {
        assertEquals("1500?", RatingText.of(PlayerRating.NEW_PLAYER))
        assertEquals("1500?", RatingText.of(rating(1500.0, 110.0)))
        assertEquals("1524", RatingText.of(rating(1523.5, 109.9)))
    }

    @Test
    fun theChangeIsTheDifferenceOfTheNumbersShown() {
        assertEquals("+8", RatingText.change(rating(1500.4), rating(1508.4)))
        // 1500.4 shows as 1500 and 1500.6 as 1501: the change shown is +1, so it adds up.
        assertEquals("+1", RatingText.change(rating(1500.4), rating(1500.6)))
        assertEquals("−12", RatingText.change(rating(1500.0), rating(1488.0)))
        assertEquals("±0", RatingText.change(rating(1500.0), rating(1500.2)))
    }
}
