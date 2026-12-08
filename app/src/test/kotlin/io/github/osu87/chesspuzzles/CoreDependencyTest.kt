package io.github.osu87.chesspuzzles

import com.github.bhlangonijr.chesslib.Board
import kotlin.test.Test
import kotlin.test.assertEquals

/** Checks that :app sees the chess library that :core exposes. Runs on the PC (JUnit 4). */
class CoreDependencyTest {

    @Test
    fun `chesslib is available through the core module`() {
        assertEquals(20, Board().legalMoves().size)
    }
}
