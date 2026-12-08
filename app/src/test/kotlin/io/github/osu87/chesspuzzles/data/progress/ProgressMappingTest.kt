package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.Glicko2
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProgressMappingTest {

    private val attempt = PuzzleAttempt(
        puzzleId = "00sHx",
        completedAtEpochMs = 1_796_000_000_123,
        tries = 3,
        result = PuzzleResult.LOSS,
        hintUsed = true,
        solutionShown = false,
        origin = PuzzleOrigin.THEME,
        originTag = "fork",
        puzzleRating = 1480,
        puzzleRatingDeviation = 76,
        themes = listOf("fork", "middlegame", "short"),
        openingTags = listOf("Sicilian_Defense", "Sicilian_Defense_Najdorf_Variation"),
        playerRatingAfter = 1523.456789012345,
        playerDeviationAfter = 61.2,
        playerVolatilityAfter = 0.059987654321,
    )

    @Test
    fun anAttemptGoesToARowAndBackUnchanged() {
        val row = AttemptEntity.of(attempt, id = 7)
        assertEquals(7, row.id)
        assertEquals("loss", row.result)
        assertEquals("theme", row.origin)
        assertEquals("fork middlegame short", row.themes)
        assertEquals(attempt, row.toModel())
    }

    @Test
    fun emptyListsAndNoTagSurvive() {
        val plain = attempt.copy(themes = emptyList(), openingTags = emptyList(), originTag = null, origin = PuzzleOrigin.REVIEW)
        val row = AttemptEntity.of(plain)
        assertEquals("", row.themes)
        assertEquals(plain, row.toModel())
    }

    @Test
    fun everyEnumHasItsOwnCode() {
        for (result in PuzzleResult.entries) assertEquals(result, ProgressCodes.result(ProgressCodes.code(result)))
        for (origin in PuzzleOrigin.entries) assertEquals(origin, ProgressCodes.origin(ProgressCodes.code(origin)))
        assertEquals(listOf("win", "draw", "loss"), PuzzleResult.entries.map(ProgressCodes::code))
        assertEquals(listOf("rated", "theme", "review"), PuzzleOrigin.entries.map(ProgressCodes::code))
        assertFailsWith<IllegalStateException> { ProgressCodes.result("WIN") }
    }

    @Test
    fun theRatingRowHoldsAllThreeNumbers() {
        val rating = PlayerRating(1612.25, 88.5, 0.0601)
        assertEquals(rating, PlayerRatingEntity.of(rating).toModel())
        assertEquals(PlayerRatingEntity.SINGLE_ROW, PlayerRatingEntity.of(rating).id)
    }
}

class AttemptRecordingTest {

    private val puzzle = Puzzle(
        id = "abcde", fen = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1", moves = listOf("b8a8", "h1h8"), rating = 1600,
        ratingDeviation = 75, popularity = 90, plays = 100, themes = listOf("mate", "mateIn1"),
        openingTags = emptyList(), gameUrl = "",
    )

    private fun decided(result: PuzzleResult, origin: PuzzleOrigin = PuzzleOrigin.RATED, tag: String? = null) =
        DecidedResult(puzzle, result, tries = 1, hintUsed = false, solutionShown = false, origin, tag, atEpochMs = 42)

    @Test
    fun aRatedPuzzleMovesTheRatingByGlicko2() {
        val before = PlayerRating.NEW_PLAYER
        for (result in PuzzleResult.entries) {
            assertEquals(
                Glicko2.afterPuzzle(before, 1600, 75, result),
                AttemptRecording.ratingAfter(before, decided(result)),
            )
        }
        assertTrue(AttemptRecording.ratingAfter(before, decided(PuzzleResult.WIN)).rating > 1500)
        assertTrue(AttemptRecording.ratingAfter(before, decided(PuzzleResult.LOSS)).rating < 1500)
        assertEquals(
            Glicko2.afterPuzzle(before, 1600, 75, PuzzleResult.WIN),
            AttemptRecording.ratingAfter(before, decided(PuzzleResult.WIN, PuzzleOrigin.THEME, "mate")),
            "theme puzzles count like normal ones",
        )
    }

    @Test
    fun aReviewPuzzleLeavesTheRatingAlone() {
        val before = PlayerRating(1700.0, 90.0, 0.06)
        for (result in PuzzleResult.entries) {
            assertEquals(before, AttemptRecording.ratingAfter(before, decided(result, PuzzleOrigin.REVIEW)))
        }
    }

    @Test
    fun theAttemptCopiesThePuzzleAndTheRatingAfter() {
        val after = PlayerRating(1555.5, 300.0, 0.06)
        val attempt = AttemptRecording.attempt(decided(PuzzleResult.DRAW, PuzzleOrigin.THEME, "mate"), after)
        assertEquals("abcde", attempt.puzzleId)
        assertEquals(42, attempt.completedAtEpochMs)
        assertEquals(PuzzleResult.DRAW, attempt.result)
        assertEquals("mate", attempt.originTag)
        assertEquals(1600, attempt.puzzleRating)
        assertEquals(75, attempt.puzzleRatingDeviation)
        assertEquals(listOf("mate", "mateIn1"), attempt.themes)
        assertEquals(1555.5, attempt.playerRatingAfter)
        assertEquals(300.0, attempt.playerDeviationAfter)
        assertNull(AttemptRecording.attempt(decided(PuzzleResult.WIN, PuzzleOrigin.RATED, "mate"), after).originTag)

        val finished = AttemptRecording.finished(attempt, AttemptFinish(tries = 4, hintUsed = true, solutionShown = true, completedAtEpochMs = 99))
        assertEquals(attempt.copy(tries = 4, hintUsed = true, solutionShown = true, completedAtEpochMs = 99), finished)
    }
}
