"""Convert the Lichess puzzle export (lichess_db_puzzle.csv.zst) to SQLite.

Usage:
    uv run --no-project --with zstandard python -I build_sqlite.py data/lichess_db_puzzle.csv.zst data/lichess_puzzles.sqlite

The CSV is streamed straight out of the .zst file, so it is never written to disk uncompressed.
Note: FEN is the position *before* the opponent's move; play the first move in `moves`
to reach the position shown to the solver (see https://database.lichess.org/#puzzles).
"""

import csv
import io
import os
import sqlite3
import sys
import time

import zstandard

EXPECTED_HEADER = [
    "PuzzleId", "FEN", "Moves", "Rating", "RatingDeviation", "Popularity",
    "NbPlays", "Themes", "GameUrl", "OpeningTags", "DailyDate",
]

SCHEMA = """
CREATE TABLE puzzles (
    puzzle_id        TEXT    NOT NULL,
    fen              TEXT    NOT NULL,
    moves            TEXT    NOT NULL,  -- UCI, space-separated; first move is the opponent's
    rating           INTEGER NOT NULL,
    rating_deviation INTEGER NOT NULL,
    popularity       INTEGER NOT NULL,  -- -100..100
    nb_plays         INTEGER NOT NULL,
    themes           TEXT    NOT NULL,  -- space-separated theme tags
    game_url         TEXT    NOT NULL,
    opening_tags     TEXT,              -- space-separated, only for puzzles before move 20
    daily_date       INTEGER            -- Unix ms, only if it was a daily puzzle
)
"""

BATCH = 50_000


def size_mb(path: str) -> str:
    return f"{os.path.getsize(path) / 1_000_000:,.1f} MB"


def rows(reader):
    for r in reader:
        yield (
            r[0], r[1], r[2],
            int(r[3]), int(r[4]), int(r[5]), int(r[6]),
            r[7], r[8],
            r[9] or None,
            int(r[10]) if len(r) > 10 and r[10] else None,
        )


def main(src: str, dst: str) -> None:
    tmp = dst + ".building"
    if os.path.exists(tmp):
        os.remove(tmp)

    con = sqlite3.connect(tmp)
    con.execute("PRAGMA journal_mode = OFF")
    con.execute("PRAGMA synchronous = OFF")
    con.execute("PRAGMA page_size = 4096")
    con.execute(SCHEMA)

    t0 = time.time()
    with open(src, "rb") as fh:
        stream = zstandard.ZstdDecompressor().stream_reader(fh)
        reader = csv.reader(io.TextIOWrapper(stream, encoding="utf-8", newline=""))
        header = next(reader)
        if header != EXPECTED_HEADER:
            sys.exit(f"Unexpected CSV header: {header}")

        it = rows(reader)
        total = 0
        while True:
            batch = [row for _, row in zip(range(BATCH), it)]
            if not batch:
                break
            con.executemany("INSERT INTO puzzles VALUES (?,?,?,?,?,?,?,?,?,?,?)", batch)
            total += len(batch)
            if total % 1_000_000 < BATCH:
                print(f"  {total:,} rows ({time.time() - t0:.0f}s)", flush=True)
    con.commit()
    print(f"Loaded {total:,} rows in {time.time() - t0:.0f}s -> {size_mb(tmp)} (no indexes)")

    t1 = time.time()
    con.execute("CREATE UNIQUE INDEX idx_puzzles_id ON puzzles(puzzle_id)")
    con.commit()
    print(f"+ unique index on puzzle_id ({time.time() - t1:.0f}s) -> {size_mb(tmp)}")

    t1 = time.time()
    con.execute("CREATE INDEX idx_puzzles_rating ON puzzles(rating)")
    con.commit()
    print(f"+ index on rating ({time.time() - t1:.0f}s) -> {size_mb(tmp)}")

    con.execute("ANALYZE")
    con.commit()
    con.close()

    if os.path.exists(dst):
        os.remove(dst)
    os.replace(tmp, dst)
    print(f"Done: {dst} = {os.path.getsize(dst):,} bytes ({size_mb(dst)}), total {time.time() - t0:.0f}s")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
