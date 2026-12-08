package io.github.osu87.chesspuzzles.core.themes

/**
 * The groups the themes are shown in, in display order.
 *
 * @property title The heading of the group.
 */
enum class ThemeGroup(val title: String) {
    TACTICAL_MOTIFS("Tactical motifs"),
    ADVANCED_TACTICS("Advanced tactics"),
    CHECKMATES("Checkmates"),
    MATE_PATTERNS("Mate patterns"),
    ENDGAMES("Endgames"),
    GAME_PHASES("Game phases"),
    SPECIAL_MOVES("Special moves"),
    GOALS("Goals"),
    PUZZLE_LENGTH("Puzzle length"),
    SOURCE_GAME("Source game"),

    /** Tags this catalogue doesn't know, for example themes Lichess adds later. */
    OTHER("Other"),
}

/**
 * A puzzle theme, ready to show.
 *
 * @property tag The Lichess theme tag as stored in the puzzle database, such as `mateIn2`.
 * @property name A readable name, such as "Mate in 2".
 * @property description One line explaining the theme. Empty for a tag in [ThemeGroup.OTHER].
 */
data class Theme(
    val tag: String,
    val name: String,
    val description: String,
    val group: ThemeGroup,
)

/** One group and its themes, in display order. */
data class ThemeSection(
    val group: ThemeGroup,
    val themes: List<Theme>,
)

/**
 * Names, descriptions and groups for the Lichess puzzle themes.
 *
 * It knows all 73 theme tags of the Lichess puzzle database (as of December 2026). A tag it
 * doesn't know still works everywhere: it gets a name made from the tag and lands in
 * [ThemeGroup.OTHER].
 */
object ThemeCatalogue {

    /** Every known theme: group by group in the order of [ThemeGroup], and in display order within a group. */
    val all: List<Theme> = buildList {
        fun group(group: ThemeGroup, vararg themes: Triple<String, String, String>) {
            for ((tag, name, description) in themes) add(Theme(tag, name, description, group))
        }
        fun theme(tag: String, name: String, description: String) = Triple(tag, name, description)

        group(
            ThemeGroup.TACTICAL_MOTIFS,
            theme("fork", "Fork", "One piece attacks two or more enemy pieces at the same time."),
            theme("pin", "Pin", "A piece cannot move without exposing a more valuable piece behind it."),
            theme("skewer", "Skewer", "A valuable piece is attacked and has to step aside, exposing the piece behind it."),
            theme("discoveredAttack", "Discovered attack", "A piece moves out of the way and uncovers an attack from the piece behind it."),
            theme("discoveredCheck", "Discovered check", "A piece moves out of the way and uncovers a check from the piece behind it."),
            theme("doubleCheck", "Double check", "Two pieces give check at once, so the king has to move."),
            theme("hangingPiece", "Hanging piece", "A piece is undefended, or defended too little, and can simply be taken."),
            theme("trappedPiece", "Trapped piece", "A piece has no safe square left to go to and is lost."),
            theme("capturingDefender", "Capture the defender", "Take the piece that guards something, then take what it was guarding."),
            theme("sacrifice", "Sacrifice", "Give up material now to get more back, or to mate, a few moves later."),
            theme("advancedPawn", "Advanced pawn", "A pawn far up the board, promoting or threatening to, is the key to the tactic."),
            theme("attackingF2F7", "Attacking f2 or f7", "An attack on the f2 or f7 pawn, the weak spot next to the king early in the game."),
            theme("exposedKing", "Exposed king", "The king has few defenders nearby, which often ends in mate."),
            theme("kingsideAttack", "Kingside attack", "An attack on a king that has castled on the kingside."),
            theme("queensideAttack", "Queenside attack", "An attack on a king that has castled on the queenside."),
        )
        group(
            ThemeGroup.ADVANCED_TACTICS,
            theme("attraction", "Attraction", "An exchange or sacrifice that pulls an enemy piece onto a square where it can be exploited."),
            theme("deflection", "Deflection", "A move that drags an enemy piece away from a job it was doing, such as guarding a key square."),
            theme("clearance", "Clearance", "A move, often with tempo, that empties a square, file or diagonal for another piece to use."),
            theme("interference", "Interference", "A piece is put between two enemy pieces to cut the link between them."),
            theme("intermezzo", "Intermezzo", "Before the expected move, play an in-between move with a threat the opponent must answer first."),
            theme("xRayAttack", "X-ray attack", "A piece attacks or defends a square through an enemy piece that stands in the way."),
            theme("collinearMove", "Collinear move", "Two opposing pieces face each other on a line, and one slides along that line instead of capturing."),
            theme("quietMove", "Quiet move", "A move without a check or capture that sets up a threat the opponent cannot stop."),
            theme("defensiveMove", "Defensive move", "A precise move, or several, needed to avoid losing material or the advantage."),
            theme("zugzwang", "Zugzwang", "The opponent has to move, and every move available makes their position worse."),
        )
        group(
            ThemeGroup.CHECKMATES,
            theme("mate", "Checkmate", "The solution ends in checkmate."),
            theme("mateIn1", "Mate in 1", "Give checkmate in one move."),
            theme("mateIn2", "Mate in 2", "Give checkmate in two moves."),
            theme("mateIn3", "Mate in 3", "Give checkmate in three moves."),
            theme("mateIn4", "Mate in 4", "Give checkmate in four moves."),
            theme("mateIn5", "Mate in 5 or more", "Work out a mating sequence of five moves or longer."),
        )
        group(
            ThemeGroup.MATE_PATTERNS,
            theme("backRankMate", "Back rank mate", "The king is mated on its home rank, boxed in by its own pieces."),
            theme("smotheredMate", "Smothered mate", "A knight mates a king that is completely surrounded by its own pieces."),
            theme("anastasiaMate", "Anastasia's mate", "A knight and a rook or queen trap the king between the edge of the board and one of its own pieces."),
            theme("arabianMate", "Arabian mate", "A knight and a rook work together to mate the king in a corner."),
            theme("balestraMate", "Balestra mate", "A bishop gives the mating check while a queen takes away the remaining escape squares."),
            theme("blindSwineMate", "Blind swine mate", "Two rooks working together mate a king confined to a two-by-two block of squares."),
            theme("bodenMate", "Boden's mate", "Two bishops on criss-crossing diagonals mate a king hemmed in by its own pieces."),
            theme("cornerMate", "Corner mate", "The king is shut in a corner by a rook or queen, and a knight gives the mate."),
            theme("doubleBishopMate", "Double bishop mate", "Two bishops on neighbouring diagonals mate a king hemmed in by its own pieces."),
            theme("dovetailMate", "Dovetail mate", "A queen mates the king next to it, whose only two escape squares are taken by its own pieces."),
            theme("epauletteMate", "Epaulette mate", "The king is mated with its own pieces on both squares beside it, like epaulettes on its shoulders."),
            theme("hookMate", "Hook mate", "A rook, a knight and a pawn mate the king, with an enemy pawn blocking its escape."),
            theme("killBoxMate", "Kill box mate", "A rook beside the king, backed by a queen that also covers the escape squares, mates inside a three-by-three box."),
            theme("morphysMate", "Morphy's mate", "A bishop gives the mating check while a rook keeps the king shut in."),
            theme("operaMate", "Opera mate", "A rook mates on the back rank, protected by a bishop."),
            theme("pillsburysMate", "Pillsbury's mate", "A rook gives the mating check while a bishop keeps the king shut in."),
            theme("swallowstailMate", "Swallow's tail mate", "A queen mates a king whose two retreat squares are taken by its own pieces, in a V shape."),
            theme("triangleMate", "Triangle mate", "A queen and a rook, each one square from the king and one square apart on a line, form a mating triangle."),
            theme("vukovicMate", "Vuković mate", "A rook backed by another piece gives the mate while a knight covers the king's escape squares."),
        )
        group(
            ThemeGroup.ENDGAMES,
            theme("pawnEndgame", "Pawn endgame", "An endgame with only kings and pawns."),
            theme("knightEndgame", "Knight endgame", "An endgame with only knights and pawns."),
            theme("bishopEndgame", "Bishop endgame", "An endgame with only bishops and pawns."),
            theme("rookEndgame", "Rook endgame", "An endgame with only rooks and pawns."),
            theme("queenEndgame", "Queen endgame", "An endgame with only queens and pawns."),
            theme("queenRookEndgame", "Queen and rook endgame", "An endgame with only queens, rooks and pawns."),
        )
        group(
            ThemeGroup.GAME_PHASES,
            theme("opening", "Opening", "A tactic from the first phase of the game, while the pieces are still coming out."),
            theme("middlegame", "Middlegame", "A tactic from the middle phase of the game, with most pieces still on the board."),
            theme("endgame", "Endgame", "A tactic from the last phase of the game, with few pieces left."),
        )
        group(
            ThemeGroup.SPECIAL_MOVES,
            theme("castling", "Castling", "Castling is part of the solution: the king goes to safety and the rook joins the attack."),
            theme("enPassant", "En passant", "A pawn takes an enemy pawn that has just passed it with a two-square move."),
            theme("promotion", "Promotion", "A pawn reaches the last rank and becomes a queen or another piece."),
            theme("underPromotion", "Underpromotion", "A pawn promotes to a knight, bishop or rook because a queen would be worse."),
        )
        group(
            ThemeGroup.GOALS,
            theme("equality", "Equality", "Come back from a lost position to a draw or a level game."),
            theme("advantage", "Advantage", "End up clearly better: roughly two to six pawns ahead by the engine's count."),
            theme("crushing", "Crushing", "Punish a blunder and end up winning: six pawns or more ahead by the engine's count."),
        )
        group(
            ThemeGroup.PUZZLE_LENGTH,
            theme("oneMove", "One-move puzzle", "The solution is a single move."),
            theme("short", "Short puzzle", "The solution is two moves long."),
            theme("long", "Long puzzle", "The solution is three moves long."),
            theme("veryLong", "Very long puzzle", "The solution is four moves or longer."),
        )
        group(
            ThemeGroup.SOURCE_GAME,
            theme("master", "Master games", "From a game in which at least one player holds a title."),
            theme("masterVsMaster", "Master vs master games", "From a game between two titled players."),
            theme("superGM", "Super GM games", "From a game played by one of the best players in the world."),
        )
    }

    private val byTag: Map<String, Theme> = all.associateBy { it.tag }

    /**
     * The theme for [tag]. Never fails: an unknown tag gives a theme in [ThemeGroup.OTHER] whose
     * name is made from the tag (`someNewTheme` becomes "Some new theme") and whose description
     * is empty.
     */
    fun theme(tag: String): Theme = byTag[tag] ?: Theme(tag, nameFromTag(tag), "", ThemeGroup.OTHER)

    /**
     * The given theme tags as groups for the theme list: groups in the order of [ThemeGroup],
     * themes in display order, groups without a theme left out. Unknown tags end up in a final
     * "Other" group, sorted by name.
     *
     * @param tags The theme tags to show, normally those the puzzle database has. The default is
     *   every known theme.
     */
    fun sections(tags: Collection<String> = byTag.keys): List<ThemeSection> {
        val wanted = tags.toSet()
        val known = all.filter { it.tag in wanted }
        val unknown = wanted.filterNot { it in byTag }.map { theme(it) }.sortedBy { it.name.lowercase() }
        return (known + unknown)
            .groupBy { it.group }
            .toSortedMap()
            .map { (group, themes) -> ThemeSection(group, themes) }
    }

    /** `someNewTheme` → "Some new theme", `mateIn6` → "Mate in 6". Words in capitals stay as they are. */
    private fun nameFromTag(tag: String): String {
        val words = themeTagWords(tag)
            .map { word -> if (word.length >= 2 && word.none { it.isLowerCase() }) word else word.lowercase() }
        if (words.isEmpty()) return tag.ifBlank { "Unnamed theme" }
        return words.joinToString(" ").replaceFirstChar { it.uppercase() }
    }
}

/** The words of a camelCase theme tag: `mateIn2` → `mate`, `In`, `2`; `superGM` → `super`, `GM`. */
internal fun themeTagWords(tag: String): List<String> =
    tag.replace('_', ' ').replace(CAMEL_CASE_BREAK, " ").split(' ').filter { it.isNotBlank() }

/**
 * Where a camelCase tag splits into words: before a capital or digit that follows a small letter,
 * and before a capital that follows a digit.
 */
private val CAMEL_CASE_BREAK = Regex("(?<=[a-z])(?=[A-Z0-9])|(?<=[0-9])(?=[A-Z])")
