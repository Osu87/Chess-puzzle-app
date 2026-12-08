package io.github.osu87.chesspuzzles.core.rating

import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * A player's Glicko-2 rating, on the usual scale where a new player is 1500.
 *
 * The three numbers belong together: store all three after every puzzle (they are the
 * `playerRatingAfter`, `playerDeviationAfter` and `playerVolatilityAfter` of a `PuzzleAttempt`)
 * and pass all three back in for the next update.
 *
 * @property rating The number shown to the player.
 * @property deviation How uncertain [rating] is (the "RD"). The player's real strength is very
 *   likely within two deviations of the rating.
 * @property volatility How erratic the player's results are (σ). Only the calculation uses it.
 */
data class PlayerRating(
    val rating: Double,
    val deviation: Double,
    val volatility: Double,
) {
    init {
        require(rating.isFinite()) { "rating must be a finite number, was $rating" }
        require(deviation.isFinite() && deviation > 0.0) { "deviation must be positive, was $deviation" }
        require(volatility.isFinite() && volatility > 0.0) { "volatility must be positive, was $volatility" }
    }

    companion object {
        /** A player who has no rated puzzle yet: rating 1500, deviation 350, volatility 0.06. */
        val NEW_PLAYER = PlayerRating(rating = 1500.0, deviation = 350.0, volatility = 0.06)
    }
}

/**
 * One game of a rating period, for [Glicko2.afterRatingPeriod].
 *
 * @property score 1.0 for a win, 0.5 for a draw, 0.0 for a loss.
 */
data class RatedGame(
    val opponentRating: Double,
    val opponentDeviation: Double,
    val score: Double,
) {
    init {
        require(opponentRating.isFinite()) { "opponentRating must be a finite number, was $opponentRating" }
        require(opponentDeviation.isFinite() && opponentDeviation >= 0.0) {
            "opponentDeviation must not be negative, was $opponentDeviation"
        }
        require(score in 0.0..1.0) { "score must be between 0 and 1, was $score" }
    }
}

/**
 * The Glicko-2 rating system, as described in Mark Glickman's "Example of the Glicko-2 system"
 * (glicko.net/glicko/glicko2.pdf, version of 22 March 2022), including its volatility iteration.
 *
 * The app calls [afterPuzzle] once for every rated puzzle (origin `RATED` or `THEME`), and not at
 * all for a review puzzle, whose rating stays as it was:
 *
 * ```
 * val before = lastAttempt?.let {
 *     PlayerRating(it.playerRatingAfter, it.playerDeviationAfter, it.playerVolatilityAfter)
 * } ?: PlayerRating.NEW_PLAYER
 * val after = Glicko2.afterPuzzle(before, puzzle.rating, puzzle.ratingDeviation, result)
 * ```
 *
 * Nothing here limits the rating itself or the volatility, and the deviation does not grow while
 * the player is away: the plan doesn't ask for any of that.
 */
object Glicko2 {
    /** The system constant τ: how fast the volatility may change. 0.5 is the standard value. */
    const val TAU = 0.5

    /** Decided: [afterPuzzle] never leaves the player's deviation below this. */
    const val MIN_DEVIATION = 50.0

    /**
     * Proposed: [afterPuzzle] never leaves the player's deviation above this, the deviation of a
     * new player. Without it the deviation creeps upward, by the volatility each time, whenever a
     * result says almost nothing (a win against a puzzle rated thousands of points lower).
     */
    const val MAX_DEVIATION = 350.0

    /** Rating points per unit of the internal Glicko-2 scale. */
    private const val SCALE = 173.7178

    /** The rating that is 0 on the internal scale. */
    private const val BASE_RATING = 1500.0

    /** Convergence tolerance of the volatility iteration (ε in the paper). */
    private const val EPSILON = 0.000001

    /** Safety stops for the iteration. The paper reports 19 steps at most in 10,000 runs. */
    private const val MAX_ITERATIONS = 200
    private const val MAX_BRACKET_STEPS = 1000

    /** Keeps the expected score away from exactly 0 or 1, where the formulas divide by zero. */
    private const val MIN_EXPECTED_SCORE = 1e-10

    /**
     * The player's rating after one puzzle: a rating period with a single game, in which the puzzle
     * is the opponent. The puzzle's own rating never changes.
     *
     * @param player The rating before the puzzle.
     * @param puzzleRating The puzzle's rating from the puzzle database.
     * @param puzzleRatingDeviation The puzzle's rating deviation from the puzzle database.
     * @param result How the first try went; its [PuzzleResult.score] is the game's score.
     * @return The new rating, with a deviation from [MIN_DEVIATION] to [MAX_DEVIATION].
     */
    fun afterPuzzle(
        player: PlayerRating,
        puzzleRating: Int,
        puzzleRatingDeviation: Int,
        result: PuzzleResult,
    ): PlayerRating {
        val game = RatedGame(puzzleRating.toDouble(), puzzleRatingDeviation.toDouble(), result.score)
        val updated = afterRatingPeriod(player, listOf(game))
        return updated.copy(deviation = updated.deviation.coerceIn(MIN_DEVIATION, MAX_DEVIATION))
    }

    /**
     * The general Glicko-2 update: the player's rating after a rating period in which all of
     * [games] count as played at the same time. This is the algorithm exactly as in the paper, so
     * the deviation limits of [afterPuzzle] are **not** applied.
     *
     * With no games only the deviation changes: it grows by the volatility (step 6 of the paper).
     *
     * @param tau The system constant τ.
     */
    fun afterRatingPeriod(
        player: PlayerRating,
        games: List<RatedGame>,
        tau: Double = TAU,
    ): PlayerRating {
        require(tau.isFinite() && tau > 0.0) { "tau must be positive, was $tau" }

        // Step 2: onto the Glicko-2 scale.
        val mu = (player.rating - BASE_RATING) / SCALE
        val phi = player.deviation / SCALE
        val sigma = player.volatility

        if (games.isEmpty()) {
            return player.copy(deviation = SCALE * sqrt(phi * phi + sigma * sigma))
        }

        // Steps 3 and 4: the variance v of the rating from these games alone, and the sum that
        // both the improvement Δ and the new rating are built from.
        var inverseV = 0.0
        var outcomeSum = 0.0
        for (game in games) {
            val gj = g(game.opponentDeviation / SCALE)
            val expected = expectedScore(mu, (game.opponentRating - BASE_RATING) / SCALE, gj)
            inverseV += gj * gj * expected * (1.0 - expected)
            outcomeSum += gj * (game.score - expected)
        }
        val v = 1.0 / inverseV
        val delta = v * outcomeSum

        // Step 5: the new volatility.
        val newSigma = newVolatility(delta, phi, v, sigma, tau)

        // Steps 6 and 7: the new deviation and rating.
        val phiStar = sqrt(phi * phi + newSigma * newSigma)
        val newPhi = 1.0 / sqrt(1.0 / (phiStar * phiStar) + 1.0 / v)
        val newMu = mu + newPhi * newPhi * outcomeSum

        // Step 8: back to the usual scale.
        return PlayerRating(
            rating = SCALE * newMu + BASE_RATING,
            deviation = SCALE * newPhi,
            volatility = newSigma,
        )
    }

    /** g(φ) of the paper: how much an opponent's uncertain rating weakens the game's evidence. */
    internal fun g(phi: Double): Double = 1.0 / sqrt(1.0 + 3.0 * phi * phi / (PI * PI))

    /**
     * E(μ, μj, φj) of the paper: the score expected against an opponent, between 0 and 1.
     *
     * @param gOpponent [g] of the opponent's deviation.
     */
    internal fun expectedScore(mu: Double, opponentMu: Double, gOpponent: Double): Double {
        val expected = 1.0 / (1.0 + exp(-gOpponent * (mu - opponentMu)))
        return expected.coerceIn(MIN_EXPECTED_SCORE, 1.0 - MIN_EXPECTED_SCORE)
    }

    /** Step 5 of the paper: solves f(x) = 0 for x = ln(σ'²) with the Illinois algorithm. */
    private fun newVolatility(delta: Double, phi: Double, v: Double, sigma: Double, tau: Double): Double {
        val a = ln(sigma * sigma)
        val deltaSquared = delta * delta
        val phiSquared = phi * phi

        fun f(x: Double): Double {
            val ex = exp(x)
            val denominator = phiSquared + v + ex
            return ex * (deltaSquared - phiSquared - v - ex) / (2.0 * denominator * denominator) -
                (x - a) / (tau * tau)
        }

        // The paper's A and B: two values of x chosen so that the solution lies between them.
        var endA = a
        var endB: Double
        if (deltaSquared > phiSquared + v) {
            endB = ln(deltaSquared - phiSquared - v)
        } else {
            var k = 1
            while (f(a - k * tau) < 0.0 && k < MAX_BRACKET_STEPS) k++
            endB = a - k * tau
        }

        var fA = f(endA)
        var fB = f(endB)
        var iterations = 0
        while (abs(endB - endA) > EPSILON && iterations < MAX_ITERATIONS) {
            iterations++
            val difference = fB - fA
            if (difference == 0.0) break
            val endC = endA + (endA - endB) * fA / difference
            val fC = f(endC)
            if (!fC.isFinite()) break
            if (fC * fB <= 0.0) {
                endA = endB
                fA = fB
            } else {
                fA /= 2.0
            }
            endB = endC
            fB = fC
        }
        return exp(endA / 2.0)
    }
}
