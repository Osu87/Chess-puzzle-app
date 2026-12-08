package io.github.osu87.chesspuzzles.core.chess

internal fun position(fen: String): Position = Position.fromFen(fen)

internal fun move(uci: String): Move = Move.fromUci(uci)

/** Reads moves in UCI form separated by spaces. */
internal fun moves(line: String): List<Move> = line.split(' ').filter { it.isNotEmpty() }.map(Move::fromUci)

/** Plays moves given in UCI form, one after another. */
internal fun Position.playUci(vararg ucis: String): Position = ucis.fold(this) { position, uci -> position.play(move(uci)) }

internal val WHITE_KING = Piece(Color.WHITE, PieceType.KING)
internal val WHITE_ROOK = Piece(Color.WHITE, PieceType.ROOK)
internal val WHITE_PAWN = Piece(Color.WHITE, PieceType.PAWN)
internal val BLACK_KING = Piece(Color.BLACK, PieceType.KING)
internal val BLACK_ROOK = Piece(Color.BLACK, PieceType.ROOK)
internal val BLACK_PAWN = Piece(Color.BLACK, PieceType.PAWN)
