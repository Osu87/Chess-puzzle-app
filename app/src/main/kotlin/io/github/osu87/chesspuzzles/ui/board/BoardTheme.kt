package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsPropertyKey

/**
 * How a board looks: its squares, the colour of its coordinates and every highlight. The highlight
 * colours are painted over the squares, so give them some transparency; the marks for a wrong and
 * a correct move also use theirs, made solid, for the badge in the square's corner. Each theme
 * picks its own highlights so that they stay easy to see on its squares. [BoardThemes] lists the
 * themes the player can choose from.
 *
 * @property id the name the player's choice is saved under: never change it
 * @property texture what the squares are painted with: flat colour, or wood drawn in code
 * @property coordinateOnLight the colour of a letter or number on a light square
 * @property coordinateOnDark the colour of a letter or number on a dark square
 */
@Immutable
data class BoardTheme(
    val id: String,
    val lightSquare: Color,
    val darkSquare: Color,
    /** Both squares of the last move. */
    val lastMove: Color,
    /** The square of the piece the user has picked up or tapped. */
    val selected: Color,
    /** The dots and rings on the squares the selected piece can go to. */
    val destination: Color,
    /** The mark around the square under the finger during a drag. */
    val dragTarget: Color,
    /** The glow behind a king in check. */
    val check: Color,
    val hint: Color,
    val wrongMove: Color,
    val correctMove: Color,
    /**
     * The arrows the player draws, and the ring on the square an arrow starts from. See-through,
     * drawn over the pieces. Deep green unless that would sink into the squares.
     */
    val arrow: Color = DEFAULT_ARROW,
    val coordinateOnLight: Color = darkSquare,
    val coordinateOnDark: Color = lightSquare,
    val texture: BoardTexture = BoardTexture.Flat,
) {
    companion object {

        /** The arrows' colour on most themes: a deep green, 80% opaque. */
        val DEFAULT_ARROW = Color(0xCC15781B)

        /** The arrows' colour on the green and teal boards, where green would not stand out. */
        val ORANGE_ARROW = Color(0xCCE8590C)

        /** The default: a brown board. */
        val Brown = BoardTheme(
            id = "brown",
            lightSquare = Color(0xFFF0D9B5),
            darkSquare = Color(0xFFB58863),
            lastMove = Color(0x6E9BC700),
            selected = Color(0x8014551E),
            destination = Color(0x7014551E),
            dragTarget = Color(0x38000000),
            check = Color(0xFFE00000),
            hint = Color(0xA61E88E5),
            wrongMove = Color(0xB3D32F2F),
            correctMove = Color(0xB34C9A2A),
        )

        /**
         * Light maple and dark walnut, with grain drawn by the app itself ([BoardTexture.Wood]):
         * no picture files. [lightSquare] and [darkSquare] are the woods' middle shades.
         */
        val Wood = BoardTheme(
            id = "wood",
            lightSquare = Color(0xFFE4C391),
            darkSquare = Color(0xFF9C6638),
            lastMove = Color(0x709BC700),
            selected = Color(0x8814551E),
            destination = Color(0x7814551E),
            dragTarget = Color(0x40000000),
            check = Color(0xFFE00000),
            hint = Color(0xB01E88E5),
            wrongMove = Color(0xB8D32F2F),
            correctMove = Color(0xB84C9A2A),
            coordinateOnLight = Color(0xFF7A4A22),
            coordinateOnDark = Color(0xFFF3DDB8),
            texture = BoardTexture.Wood,
        )

        /** Grey-blue squares. The hint is orange: blue would vanish into them. */
        val Blue = BoardTheme(
            id = "blue",
            lightSquare = Color(0xFFDEE3E6),
            darkSquare = Color(0xFF8CA2AD),
            lastMove = Color(0x80CDD26A),
            selected = Color(0x8014551E),
            destination = Color(0x7014551E),
            dragTarget = Color(0x38000000),
            check = Color(0xFFE00000),
            hint = Color(0xB3F57C00),
            wrongMove = Color(0xB3D32F2F),
            correctMove = Color(0xB34C9A2A),
        )

        /** Cream and green. Selection and legal moves are dark blue, not green, to stand out. */
        val Green = BoardTheme(
            id = "green",
            lightSquare = Color(0xFFEEEED2),
            darkSquare = Color(0xFF769656),
            lastMove = Color(0x80F6F669),
            selected = Color(0x8C1B3F8B),
            destination = Color(0x7A1B3F8B),
            dragTarget = Color(0x38000000),
            check = Color(0xFFE00000),
            hint = Color(0xB31E88E5),
            wrongMove = Color(0xB3D32F2F),
            correctMove = Color(0xC02E7D32),
            arrow = ORANGE_ARROW,
        )

        /** Light and mid grey. */
        val Grey = BoardTheme(
            id = "grey",
            lightSquare = Color(0xFFE0E0E0),
            darkSquare = Color(0xFFA3A3A3),
            lastMove = Color(0x809BC700),
            selected = Color(0x8014551E),
            destination = Color(0x7014551E),
            dragTarget = Color(0x38000000),
            check = Color(0xFFE00000),
            hint = Color(0xB31E88E5),
            wrongMove = Color(0xB3D32F2F),
            correctMove = Color(0xB34C9A2A),
        )

        /** Lavender and purple. The last move is gold and the hint orange. */
        val Purple = BoardTheme(
            id = "purple",
            lightSquare = Color(0xFFE8E0F0),
            darkSquare = Color(0xFF9A86B5),
            lastMove = Color(0x80E8C547),
            selected = Color(0x8014551E),
            destination = Color(0x7014551E),
            dragTarget = Color(0x38000000),
            check = Color(0xFFE00000),
            hint = Color(0xB3F57C00),
            wrongMove = Color(0xB3D32F2F),
            correctMove = Color(0xB34C9A2A),
        )

        /** Pale and deep teal. The last move is gold, the selection indigo, the hint orange. */
        val Teal = BoardTheme(
            id = "teal",
            lightSquare = Color(0xFFD6EAE6),
            darkSquare = Color(0xFF5F9E96),
            lastMove = Color(0x80F2D04A),
            selected = Color(0x8C3A2A80),
            destination = Color(0x7A3A2A80),
            dragTarget = Color(0x38000000),
            check = Color(0xFFE00000),
            hint = Color(0xB3F57C00),
            wrongMove = Color(0xB3D32F2F),
            correctMove = Color(0xC02E7D32),
            arrow = ORANGE_ARROW,
        )
    }
}

/** What the squares of a [BoardTheme] are painted with. */
enum class BoardTexture {
    /** Plain colour. */
    Flat,

    /** Wood: each square a plank with its own grain, all drawn in code (see BoardWood.kt). */
    Wood,
}

/** The board themes the player can choose from, in the order they are offered. */
object BoardThemes {

    /** **Proposed** (not confirmed by the owner): seven themes, brown first and the default. */
    val all: List<BoardTheme> = listOf(
        BoardTheme.Brown,
        BoardTheme.Wood,
        BoardTheme.Blue,
        BoardTheme.Green,
        BoardTheme.Grey,
        BoardTheme.Purple,
        BoardTheme.Teal,
    )

    val Default: BoardTheme = BoardTheme.Brown

    /** Every theme's [BoardTheme.id]. */
    val ids: Set<String> = all.mapTo(LinkedHashSet()) { it.id }

    /** The theme saved as [id], or [Default] if there is none by that name. */
    fun byId(id: String?): BoardTheme = all.firstOrNull { it.id == id } ?: Default
}

/**
 * What to point out on the board. Everything is optional. The selected square and the squares the
 * selected piece can go to are not here: the board shows those itself.
 */
@Immutable
data class BoardHighlights(
    /** The move just played: both its squares are tinted. Only [BoardMove.from] and [BoardMove.to] are used. */
    val lastMove: BoardMove? = null,
    /** The square of a king that is in check. */
    val check: Square? = null,
    /** A square to draw the eye to: for a hint, the piece to move. */
    val hint: Square? = null,
    /** Marks a wrong move: the square the piece went to gets a red tint and a cross. */
    val wrongMove: Square? = null,
    /** Marks a correct move: the square the piece went to gets a green tint and a tick. */
    val correctMove: Square? = null,
) {
    companion object {

        /** Nothing highlighted. */
        val None = BoardHighlights()
    }
}

/** The test tags the board puts on its parts, for UI tests. */
object BoardTestTags {

    /** The board itself. */
    const val Board = "chess-board"

    /**
     * One square. Its content description says what is on it: "e4, white knight" or "e4, empty".
     * The selected square is marked selected, and a square the selected piece can go to has the
     * state description "legal move".
     */
    fun square(square: Square): String = "square-${square.name}"

    /** One of the four pieces in the promotion chooser, such as "promotion-queen". */
    fun promotion(type: PieceType): String = "promotion-${type.name.lowercase()}"

    /** The dimmed board behind the promotion chooser. Tapping it cancels the promotion. */
    const val PromotionCancel = "promotion-cancel"

    /**
     * The layer with the player's arrows, on a board that takes them. It carries
     * [BoardSemantics.Arrows] and, while one is being started, [BoardSemantics.ArrowFrom].
     */
    const val Arrows = "board-arrows"
}

/** What the board tells UI tests beyond its test tags. */
object BoardSemantics {

    /** The arrows on the board, oldest first, each as its two squares: "e2e4". */
    val Arrows = SemanticsPropertyKey<List<String>>("BoardArrows")

    /** The square an arrow is being started from, such as "e2"; not set while none is. */
    val ArrowFrom = SemanticsPropertyKey<String>("BoardArrowFrom")
}
