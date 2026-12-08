"""Export puzzles from the starter database as TSV for the :core tests.

    uv run --no-project python -I export_puzzles.py fixture <starter_puzzles.sqlite> fixture.tsv --ids fixture_extra_ids.txt
    uv run --no-project python -I export_puzzles.py all     <starter_puzzles.sqlite> <out.tsv>

`fixture` writes the small set that is committed as `fixture.tsv` and replayed by
PuzzleFixtureTest. `all` writes every puzzle, for the opt-in StarterSetSweepTest; that file is
large and stays out of git.

The database is opened read-only. Columns are those of the `puzzles` table, without `id`;
`game_url` keeps the database's short form (no `https://lichess.org/`).

The fixture is picked to cover what the chess code has to get right. Puzzles are visited in a
fixed shuffled order (by the SHA-1 of their id, so the result is the same on every run) and one is
kept whenever it fills a quota that is still open:

- every theme, and every solution length;
- every 100-point rating band;
- en passant, each of the four castlings, promotion to each piece and capturing promotions, both
  by the solver and by the opponent, and a mate given by each of those;
- starting positions that carry an en passant square;
- puzzles listed with `--ids` (one id per line). The committed fixture was built with
  `--ids fixture_extra_ids.txt`: puzzles whose last move has several mating moves, which this
  script cannot find without knowing the rules of chess (StarterSetSweepTest's report lists them),
  and a few that Lichess has tagged sparsely or oddly.
"""

import argparse
import hashlib
import sqlite3
import sys
from collections import Counter
from pathlib import Path

COLUMNS = (
    "puzzle_id", "fen", "moves", "rating", "rating_deviation",
    "popularity", "nb_plays", "themes", "opening_tags", "game_url",
)

PER_THEME = 3
PER_LENGTH = 4
PER_RATING_BAND = 2
PER_SPECIAL_MOVE = 4
PER_SPECIAL_MATE = 3
PER_START_EN_PASSANT = 4
EXTRA_UNDER_PROMOTION = 8


def special_moves(fen: str, moves: list[str]) -> set[str]:
    """Names the special moves in a line: en passant, castling and promotion, and who makes them.

    Follows the pieces on a bare board without checking any rules, which is enough to recognise
    these moves in lines that are known to be legal.
    """
    board: dict[tuple[int, int], str] = {}
    for row, text in enumerate(fen.split()[0].split("/")):
        file = 0
        for char in text:
            if char.isdigit():
                file += int(char)
            else:
                board[(file, 7 - row)] = char
                file += 1

    found: set[str] = set()
    for index, move in enumerate(moves):
        who = "opponent" if index % 2 == 0 else "solver"
        last = index == len(moves) - 1
        origin = (ord(move[0]) - 97, int(move[1]) - 1)
        target = (ord(move[2]) - 97, int(move[3]) - 1)
        piece = board.pop(origin)
        kinds = []

        if piece in "Pp" and origin[0] != target[0] and target not in board:
            del board[(target[0], origin[1])]
            kinds.append("enPassant")

        if piece in "Kk" and abs(origin[0] - target[0]) == 2:
            kingside = target[0] > origin[0]
            board[(5 if kingside else 3, origin[1])] = board.pop((7 if kingside else 0, origin[1]))
            colour = "white" if piece == "K" else "black"
            kinds.append(f"castle-{colour}-{'kingside' if kingside else 'queenside'}")

        if len(move) == 5:
            kinds.append(f"promotion-{move[4]}")
            if target in board:
                kinds.append("promotion-capture")
            piece = move[4].upper() if piece == "P" else move[4]

        board[target] = piece
        for kind in kinds:
            found.add(f"{who}:{kind}")
            if last:
                found.add(f"last:{kind}")
    return found


def quotas_for(row: sqlite3.Row) -> list[tuple[str, int]]:
    """The quotas a puzzle counts towards, each with its size."""
    moves = row["moves"].split()
    themes = row["themes"].split()
    quotas = [(f"theme:{theme}", PER_THEME) for theme in themes]
    quotas.append((f"length:{len(moves)}", PER_LENGTH))
    band = min(max(row["rating"] // 100, 4), 28)
    quotas.append((f"rating:{band}", PER_RATING_BAND))
    if row["fen"].split()[3] != "-":
        quotas.append(("start:enPassant", PER_START_EN_PASSANT))
    if "underPromotion" in themes:
        quotas.append(("extra:underPromotion", EXTRA_UNDER_PROMOTION))
    for special in special_moves(row["fen"], moves):
        if special.startswith("last:"):
            if "mate" in themes:
                quotas.append((f"mate-by:{special[5:]}", PER_SPECIAL_MATE))
        else:
            quotas.append((special, PER_SPECIAL_MOVE))
    return quotas


def pick_fixture(rows: list[sqlite3.Row], wanted_ids: set[str]) -> list[sqlite3.Row]:
    filled: Counter[str] = Counter()
    picked = []
    for row in sorted(rows, key=lambda r: hashlib.sha1(r["puzzle_id"].encode()).hexdigest()):
        quotas = quotas_for(row)
        if row["puzzle_id"] in wanted_ids or any(filled[name] < size for name, size in quotas):
            picked.append(row)
            for name, _ in quotas:
                filled[name] += 1
    missing = wanted_ids - {row["puzzle_id"] for row in picked}
    if missing:
        sys.exit(f"Not in the database: {sorted(missing)}")
    return sorted(picked, key=lambda r: r["puzzle_id"])


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("mode", choices=("fixture", "all"))
    parser.add_argument("database", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--ids", type=Path, help="fixture only: a file of puzzle ids to include, one per line")
    args = parser.parse_args()

    connection = sqlite3.connect(f"{args.database.resolve().as_uri()}?mode=ro", uri=True)
    connection.row_factory = sqlite3.Row
    rows = connection.execute(f"SELECT {', '.join(COLUMNS)} FROM puzzles ORDER BY puzzle_id").fetchall()
    connection.close()

    if args.mode == "fixture":
        wanted = set(args.ids.read_text(encoding="utf-8").split()) if args.ids else set()
        rows = pick_fixture(rows, wanted)

    with args.output.open("w", encoding="utf-8", newline="\n") as out:
        out.write("\t".join(COLUMNS) + "\n")
        for row in rows:
            out.write("\t".join(str(row[column]) for column in COLUMNS) + "\n")
    print(f"Wrote {len(rows)} puzzles, {args.output.stat().st_size:,} bytes, to {args.output}")


if __name__ == "__main__":
    main()
