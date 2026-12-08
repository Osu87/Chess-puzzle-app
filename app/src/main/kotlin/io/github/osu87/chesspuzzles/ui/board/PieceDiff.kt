package io.github.osu87.chesspuzzles.ui.board

import kotlin.math.abs

/*
 * Works out how to animate from one position to the next by comparing the two: the board is never
 * told which move was played. Plain Kotlin, so it is tested on the JVM.
 */

/** A piece that slides from [from] to [to]. [piece] is what is drawn on the way. */
internal data class Slide(val piece: Piece, val from: Square, val to: Square)

/** A [piece] that leaves the board from [square] (a capture): it fades out. */
internal data class Removal(val piece: Piece, val square: Square)

/** How the pieces get from one position to another. */
internal data class PositionDiff(val slides: List<Slide>, val removals: List<Removal>) {
    val isEmpty: Boolean get() = slides.isEmpty() && removals.isEmpty()
}

/**
 * Compares [old] and [new].
 *
 * - A piece missing from one square and an identical piece new on another become a [Slide]. With
 *   several candidates the nearest pairs are matched first, so in castling the king and the rook
 *   each slide to their own square.
 * - A pawn missing from the rank before its last one, with another piece of its colour new on the
 *   last rank at most one file away, is a promotion: the pawn slides there, and the new piece
 *   shows when it arrives. The reverse is a promotion being taken back: the pawn slides back.
 * - Any other piece that is gone is a [Removal], whether it stood on the square a slide ends on
 *   (a capture) or elsewhere (the pawn taken en passant). A piece that changes where it stands,
 *   with nothing sliding in, is simply replaced.
 * - A piece that is new and matches nothing (a capture taken back) just appears.
 */
internal fun diffPositions(old: BoardPosition, new: BoardPosition): PositionDiff {
    if (old == new) return PositionDiff(emptyList(), emptyList())

    val vanished = ArrayList<Square>()
    val appeared = ArrayList<Square>()
    for (index in 0 until 64) {
        val square = Square(index)
        val before = old[square]
        val after = new[square]
        if (before == after) continue
        if (before != null) vanished += square
        if (after != null) appeared += square
    }

    val slides = ArrayList<Slide>()
    val usedFrom = HashSet<Square>()
    val usedTo = HashSet<Square>()

    // Identical pieces, nearest pairs first.
    val pairs = ArrayList<Slide>()
    for (to in appeared) {
        for (from in vanished) {
            if (new[to] == old[from]) pairs += Slide(new.pieces.getValue(to), from, to)
        }
    }
    pairs.sortWith(compareBy({ distanceSquared(it.from, it.to) }, { it.to.index }, { it.from.index }))
    for (pair in pairs) {
        if (pair.from in usedFrom || pair.to in usedTo) continue
        slides += pair
        usedFrom += pair.from
        usedTo += pair.to
    }

    // Promotions, and promotions taken back. Either way it is the pawn that is seen sliding.
    for (to in appeared) {
        if (to in usedTo) continue
        val arriving = new.pieces.getValue(to)
        val lastRank = if (arriving.color == PieceColor.White) 7 else 0
        val pawnRank = if (arriving.color == PieceColor.White) 6 else 1
        val pawn = Piece(arriving.color, PieceType.Pawn)
        val from = when {
            // A piece appears on the last rank where a pawn was about to promote.
            arriving.type != PieceType.Pawn && arriving.type != PieceType.King && to.rank == lastRank ->
                vanished.filter { it !in usedFrom && old[it] == pawn && it.rank == pawnRank && abs(it.file - to.file) <= 1 }
            // A pawn appears where it stood before promoting, and a piece leaves the last rank.
            arriving.type == PieceType.Pawn && to.rank == pawnRank ->
                vanished.filter {
                    val leaving = old.pieces.getValue(it)
                    it !in usedFrom && leaving.color == arriving.color && leaving.type != PieceType.Pawn &&
                        leaving.type != PieceType.King && it.rank == lastRank && abs(it.file - to.file) <= 1
                }
            else -> emptyList()
        }.minByOrNull { abs(it.file - to.file) } ?: continue
        slides += Slide(pawn, from, to)
        usedFrom += from
        usedTo += to
    }

    val removals = ArrayList<Removal>()
    for (square in vanished) {
        if (square in usedFrom) continue
        val replacedInPlace = new[square] != null && square !in usedTo
        if (!replacedInPlace) removals += Removal(old.pieces.getValue(square), square)
    }

    return PositionDiff(slides, removals)
}

private fun distanceSquared(a: Square, b: Square): Int {
    val files = a.file - b.file
    val ranks = a.rank - b.rank
    return files * files + ranks * ranks
}
