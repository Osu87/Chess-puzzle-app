package io.github.osu87.chesspuzzles.core.rating

import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class Glicko2Test {

    // The worked example in Glickman's "Example of the Glicko-2 system" (22 March 2022).
    private val paperPlayer = PlayerRating(rating = 1500.0, deviation = 200.0, volatility = 0.06)
    private val paperGames = listOf(
        RatedGame(opponentRating = 1400.0, opponentDeviation = 30.0, score = 1.0),
        RatedGame(opponentRating = 1550.0, opponentDeviation = 100.0, score = 0.0),
        RatedGame(opponentRating = 1700.0, opponentDeviation = 300.0, score = 0.0),
    )

    @Test
    fun `reproduces the worked example of the paper`() {
        val after = Glicko2.afterRatingPeriod(paperPlayer, paperGames, tau = 0.5)

        // The paper prints r' = 1464.06, RD' = 151.52 and σ' = 0.05999. It rounds every intermediate
        // value to about four figures on the way, which is why its rating is 0.01 above the exact
        // result (1464.0507).
        assertEquals(1464.06, after.rating, 0.02)
        assertEquals(151.52, after.deviation, 0.01)
        assertEquals(0.05999, after.volatility, 0.00001)
    }

    @Test
    fun `matches an independent calculation of the worked example to many digits`() {
        val after = Glicko2.afterRatingPeriod(paperPlayer, paperGames)

        // From a separate implementation of the paper's formulas, at full double precision.
        assertEquals(1464.0506705393013, after.rating, 1e-6)
        assertEquals(151.51652412385727, after.deviation, 1e-6)
        assertEquals(0.059995984286488495, after.volatility, 1e-9)
    }

    @Test
    fun `g and E match the table of the worked example`() {
        val scale = 173.7178
        val expectedG = listOf(0.9955, 0.9531, 0.7242)
        val expectedE = listOf(0.639, 0.432, 0.303)

        paperGames.forEachIndexed { index, game ->
            val g = Glicko2.g(game.opponentDeviation / scale)
            val e = Glicko2.expectedScore(
                mu = (paperPlayer.rating - 1500.0) / scale,
                opponentMu = (game.opponentRating - 1500.0) / scale,
                gOpponent = g,
            )
            assertEquals(expectedG[index], g, 0.00005, "g for opponent ${index + 1}")
            assertEquals(expectedE[index], e, 0.0005, "E for opponent ${index + 1}")
        }
    }

    @Test
    fun `a rating period without games only widens the deviation`() {
        val after = Glicko2.afterRatingPeriod(paperPlayer, emptyList())

        assertEquals(paperPlayer.rating, after.rating)
        assertEquals(paperPlayer.volatility, after.volatility)
        // sqrt(φ² + σ²) on the Glicko-2 scale: 173.7178 · sqrt(1.1513² + 0.06²)
        assertEquals(200.2714, after.deviation, 0.0001)
    }

    @Test
    fun `a new player is 1500 with deviation 350 and volatility 0_06, and tau is 0_5`() {
        assertEquals(PlayerRating(1500.0, 350.0, 0.06), PlayerRating.NEW_PLAYER)
        assertEquals(0.5, Glicko2.TAU)
        assertEquals(50.0, Glicko2.MIN_DEVIATION)
    }

    @Test
    fun `a win raises the rating and a loss lowers it by the same amount against an equal puzzle`() {
        val player = PlayerRating(1500.0, 100.0, 0.06)

        val win = Glicko2.afterPuzzle(player, 1500, 80, PuzzleResult.WIN)
        val draw = Glicko2.afterPuzzle(player, 1500, 80, PuzzleResult.DRAW)
        val loss = Glicko2.afterPuzzle(player, 1500, 80, PuzzleResult.LOSS)

        assertTrue(win.rating > 1500.0, "a win must raise the rating, got ${win.rating}")
        assertTrue(loss.rating < 1500.0, "a loss must lower the rating, got ${loss.rating}")
        assertEquals(1500.0, draw.rating, 1e-9, "a draw against an equal puzzle changes nothing")
        assertEquals(win.rating - 1500.0, 1500.0 - loss.rating, 1e-9)
    }

    @Test
    fun `a draw gains against a stronger puzzle and costs against a weaker one`() {
        val player = PlayerRating(1500.0, 100.0, 0.06)

        val drawAgainstStronger = Glicko2.afterPuzzle(player, 1700, 80, PuzzleResult.DRAW)
        val drawAgainstWeaker = Glicko2.afterPuzzle(player, 1300, 80, PuzzleResult.DRAW)

        assertEquals(1513.49, drawAgainstStronger.rating, 0.01)
        assertEquals(1486.51, drawAgainstWeaker.rating, 0.01)
    }

    @Test
    fun `a win is always better than a draw and a draw better than a loss`() {
        val players = listOf(PlayerRating.NEW_PLAYER, PlayerRating(1234.5, 61.0, 0.059), PlayerRating(2400.0, 50.0, 0.04))
        val puzzleRatings = listOf(399, 900, 1500, 2100, 3313)

        for (player in players) {
            for (puzzleRating in puzzleRatings) {
                val win = Glicko2.afterPuzzle(player, puzzleRating, 86, PuzzleResult.WIN)
                val draw = Glicko2.afterPuzzle(player, puzzleRating, 86, PuzzleResult.DRAW)
                val loss = Glicko2.afterPuzzle(player, puzzleRating, 86, PuzzleResult.LOSS)
                val case = "player ${player.rating} against puzzle $puzzleRating"

                assertTrue(win.rating > player.rating, "a win must gain: $case")
                assertTrue(loss.rating < player.rating, "a loss must cost: $case")
                assertTrue(win.rating > draw.rating && draw.rating > loss.rating, "win > draw > loss: $case")
            }
        }
    }

    @Test
    fun `afterPuzzle is a rating period with one game scored by the result`() {
        val player = PlayerRating(1620.0, 120.0, 0.06)

        for (result in PuzzleResult.entries) {
            val expected = Glicko2.afterRatingPeriod(player, listOf(RatedGame(1700.0, 75.0, result.score)))
            assertEquals(expected, Glicko2.afterPuzzle(player, 1700, 75, result))
        }
    }

    @Test
    fun `a new player's first results move the rating a lot and make it more certain`() {
        val win = Glicko2.afterPuzzle(PlayerRating.NEW_PLAYER, 1500, 80, PuzzleResult.WIN)
        val loss = Glicko2.afterPuzzle(PlayerRating.NEW_PLAYER, 1500, 80, PuzzleResult.LOSS)

        assertEquals(1675.03, win.rating, 0.01)
        assertEquals(1324.97, loss.rating, 0.01)
        assertEquals(250.48, win.deviation, 0.01)
        assertEquals(250.48, loss.deviation, 0.01)
    }

    @Test
    fun `the same result moves a settled player less than an uncertain one`() {
        val uncertain = Glicko2.afterPuzzle(PlayerRating(1500.0, 300.0, 0.06), 1500, 80, PuzzleResult.WIN)
        val settled = Glicko2.afterPuzzle(PlayerRating(1500.0, 60.0, 0.06), 1500, 80, PuzzleResult.WIN)

        assertTrue(uncertain.rating - 1500.0 > 5 * (settled.rating - 1500.0))
    }

    @Test
    fun `a puzzle with an uncertain rating counts for less`() {
        val player = PlayerRating(1500.0, 100.0, 0.06)

        val againstCertain = Glicko2.afterPuzzle(player, 1500, 40, PuzzleResult.WIN)
        val againstUncertain = Glicko2.afterPuzzle(player, 1500, 300, PuzzleResult.WIN)

        assertTrue(againstCertain.rating > againstUncertain.rating)
        assertTrue(againstUncertain.rating > 1500.0)
    }

    @Test
    fun `beating a much weaker puzzle gains little and losing to it costs a lot`() {
        val player = PlayerRating(1500.0, 80.0, 0.06)

        val gain = Glicko2.afterPuzzle(player, 1000, 80, PuzzleResult.WIN).rating - 1500.0
        val cost = 1500.0 - Glicko2.afterPuzzle(player, 1000, 80, PuzzleResult.LOSS).rating

        assertEquals(2.08, gain, 0.01)
        assertEquals(33.84, cost, 0.01)
        assertTrue(cost > 10 * gain)
    }

    @Test
    fun `beating a much stronger puzzle gains a lot and losing to it costs little`() {
        val player = PlayerRating(1500.0, 80.0, 0.06)

        val gain = Glicko2.afterPuzzle(player, 2000, 80, PuzzleResult.WIN).rating - 1500.0
        val cost = 1500.0 - Glicko2.afterPuzzle(player, 2000, 80, PuzzleResult.LOSS).rating

        assertTrue(gain > 30.0, "gain was $gain")
        assertTrue(cost < 3.0, "cost was $cost")
    }

    @Test
    fun `the deviation never goes below 50`() {
        // With a low volatility the formulas alone would take the deviation under 50.
        val player = PlayerRating(1500.0, 50.0, 0.03)
        val unlimited = Glicko2.afterRatingPeriod(player, listOf(RatedGame(1500.0, 80.0, 1.0)))
        assertEquals(49.78, unlimited.deviation, 0.01)

        val after = Glicko2.afterPuzzle(player, 1500, 80, PuzzleResult.WIN)

        assertEquals(50.0, after.deviation)
        assertEquals(unlimited.rating, after.rating)
        assertEquals(unlimited.volatility, after.volatility)
    }

    @Test
    fun `a deviation that came in below 50 is raised to 50`() {
        val after = Glicko2.afterPuzzle(PlayerRating(1500.0, 20.0, 0.06), 1500, 80, PuzzleResult.LOSS)

        assertEquals(50.0, after.deviation)
    }

    @Test
    fun `the deviation never goes above 350`() {
        // A result that says almost nothing: the formulas alone only add the volatility.
        val unlimited = Glicko2.afterRatingPeriod(PlayerRating.NEW_PLAYER, listOf(RatedGame(3300.0, 80.0, 0.0)))
        assertTrue(unlimited.deviation > 350.0)

        val after = Glicko2.afterPuzzle(PlayerRating.NEW_PLAYER, 3300, 80, PuzzleResult.LOSS)

        assertEquals(350.0, after.deviation)
    }

    @Test
    fun `a long run of puzzles settles near the player's real strength`() {
        val random = Random(20261208)
        val strength = 1800.0
        var player = PlayerRating.NEW_PLAYER
        val settledRatings = ArrayList<Double>()

        repeat(3000) { index ->
            // Like the app: a puzzle within 100 of the current rating, from the database's range.
            val puzzleRating = (player.rating + random.nextInt(-100, 101)).roundToInt().coerceIn(399, 3313)
            val chanceToSolve = 1.0 / (1.0 + 10.0.pow((puzzleRating - strength) / 400.0))
            val result = when {
                random.nextDouble() >= chanceToSolve -> PuzzleResult.LOSS
                random.nextInt(10) == 0 -> PuzzleResult.DRAW // now and then with a hint
                else -> PuzzleResult.WIN
            }
            player = Glicko2.afterPuzzle(player, puzzleRating, 80, result)

            assertSensible(player, "after puzzle ${index + 1}")
            if (index >= 1000) settledRatings.add(player.rating)
        }

        // One puzzle in ten of the solved ones only scores half, so the rating settles a little
        // under the strength that decides whether a puzzle gets solved.
        val average = settledRatings.average()
        assertTrue(average in 1700.0..1830.0, "the average settled rating was $average")
        assertTrue(settledRatings.all { abs(it - average) < 200.0 }, "the rating strayed far from its average $average")
        assertTrue(player.deviation < 70.0, "the deviation was still ${player.deviation}")
    }

    @Test
    fun `extreme runs of results stay finite`() {
        val runs = mapOf<String, (Int) -> PuzzleResult>(
            "only losses" to { PuzzleResult.LOSS },
            "only wins" to { PuzzleResult.WIN },
            "only draws" to { PuzzleResult.DRAW },
            "win and loss in turn" to { if (it % 2 == 0) PuzzleResult.WIN else PuzzleResult.LOSS },
            "ten losses then ten wins" to { if (it / 10 % 2 == 0) PuzzleResult.LOSS else PuzzleResult.WIN },
        )

        for ((name, resultAt) in runs) {
            var player = PlayerRating.NEW_PLAYER
            repeat(5000) { index ->
                // The nearest puzzle the database has to the player's rating.
                val puzzleRating = player.rating.roundToInt().coerceIn(399, 3313)
                player = Glicko2.afterPuzzle(player, puzzleRating, 80, resultAt(index))
                assertSensible(player, "$name, after puzzle ${index + 1}")
            }
        }
    }

    @Test
    fun `a player who rises or falls is followed by the rating`() {
        // A player rated 1500 who really is 2000, and one who really is 1000.
        for ((strength, seed) in listOf(2000.0 to 1, 1000.0 to 2)) {
            val random = Random(seed)
            var player = PlayerRating(1500.0, 60.0, 0.06)
            repeat(400) {
                val puzzleRating = (player.rating + random.nextInt(-100, 101)).roundToInt()
                val chanceToSolve = 1.0 / (1.0 + 10.0.pow((puzzleRating - strength) / 400.0))
                val result = if (random.nextDouble() < chanceToSolve) PuzzleResult.WIN else PuzzleResult.LOSS
                player = Glicko2.afterPuzzle(player, puzzleRating, 80, result)
            }

            assertTrue(abs(player.rating - strength) < 150.0, "strength $strength, rating ${player.rating}")
        }
    }

    @Test
    fun `a result against a puzzle absurdly far away is still finite`() {
        val player = PlayerRating(1500.0, 200.0, 0.06)

        for (puzzleRating in listOf(-1_000_000, -20_000, 20_000, 1_000_000)) {
            for (result in PuzzleResult.entries) {
                assertSensible(Glicko2.afterPuzzle(player, puzzleRating, 80, result), "$result against $puzzleRating")
            }
        }
    }

    @Test
    fun `values that make no sense are refused`() {
        assertFailsWith<IllegalArgumentException> { PlayerRating(Double.NaN, 100.0, 0.06) }
        assertFailsWith<IllegalArgumentException> { PlayerRating(1500.0, 0.0, 0.06) }
        assertFailsWith<IllegalArgumentException> { PlayerRating(1500.0, 100.0, 0.0) }
        assertFailsWith<IllegalArgumentException> { RatedGame(1500.0, -1.0, 1.0) }
        assertFailsWith<IllegalArgumentException> { RatedGame(1500.0, 80.0, 1.5) }
        assertFailsWith<IllegalArgumentException> { Glicko2.afterRatingPeriod(PlayerRating.NEW_PLAYER, emptyList(), tau = 0.0) }
    }

    private fun assertSensible(player: PlayerRating, case: String) {
        assertTrue(player.rating.isFinite(), "rating is ${player.rating}: $case")
        assertTrue(player.deviation in 50.0..350.0, "deviation is ${player.deviation}: $case")
        assertTrue(player.volatility in 0.001..1.0, "volatility is ${player.volatility}: $case")
    }
}
