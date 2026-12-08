"""Build the starter puzzle set that ships inside the app.

Usage:
    uv run --no-project python -I build_starter_set.py [src] [dst]
    uv run --no-project python -I build_starter_set.py --verify <file>

Defaults, in this script's folder: data/lichess_puzzles.sqlite ->
app/src/main/assets/starter_puzzles.sqlite (the output is gitignored, like the source).
The build also writes the list of themes and openings in the set to
core/src/test/resources/starter_set_tags.json (or `--manifest <file>`), which is committed:
a unit test uses it to check that every tag has a place in the app's theme groups.

The set is 200,000 puzzles: the 8,000 most popular in each of 25 rating bands (below 500,
500-599, ..., 2700-2799, 2800 and up). Puzzles with a rating deviation of 90 or less are taken
first; a band takes others only if it has fewer than 8,000 of those.

As in the source, `fen` is the position *before* the opponent's move: play the first move in
`moves` to reach the position shown to the solver.
"""

import argparse
import json
import os
import pathlib
import sqlite3
import sys
import time
from collections import Counter, defaultdict
from collections.abc import Iterator
from contextlib import closing
from datetime import datetime, timezone
from itertools import chain

ROOT = os.path.dirname(os.path.abspath(__file__))
DEFAULT_SRC = os.path.join(ROOT, "data", "lichess_puzzles.sqlite")
DEFAULT_DST = os.path.join(ROOT, "app", "src", "main", "assets", "starter_puzzles.sqlite")
DEFAULT_MANIFEST = os.path.join(ROOT, "core", "src", "test", "resources", "starter_set_tags.json")

# The selection
STARTER_PACK = {"pack_id": "starter", "pack_name": "Starter set"}
BANDS = 25
PER_BAND = 8_000
PREFERRED_MAX_RD = 90
# Band 0 is everything below 500, bands 1-23 are 500-599 ... 2700-2799, band 24 is 2800 and up.
BAND_SQL = f"MAX(0, MIN({BANDS - 1}, rating / 100 - 4))"


def band_of(rating: int) -> int:
    return max(0, min(BANDS - 1, rating // 100 - 4))



# The file format. The app reads exactly this schema: don't change it without changing the app.
SCHEMA_VERSION = 1
GAME_URL_PREFIX = "https://lichess.org/"
SOURCE = "Lichess puzzle database (CC0), https://database.lichess.org/#puzzles"
SCHEMA = f"""
PRAGMA user_version = {SCHEMA_VERSION};
CREATE TABLE puzzles (
  id               INTEGER PRIMARY KEY,
  puzzle_id        TEXT    NOT NULL UNIQUE,
  fen              TEXT    NOT NULL,            -- position BEFORE the opponent's first move
  moves            TEXT    NOT NULL,            -- UCI, space-separated; first move is the opponent's
  rating           INTEGER NOT NULL,
  rating_deviation INTEGER NOT NULL,
  popularity       INTEGER NOT NULL,
  nb_plays         INTEGER NOT NULL,
  themes           TEXT    NOT NULL,            -- space-separated
  opening_tags     TEXT    NOT NULL DEFAULT '', -- space-separated, '' when none
  game_url         TEXT    NOT NULL             -- WITHOUT the constant prefix "{GAME_URL_PREFIX}"
);
CREATE INDEX idx_puzzles_rating ON puzzles(rating);
CREATE TABLE tags (
  id           INTEGER PRIMARY KEY,
  name         TEXT    NOT NULL,
  kind         TEXT    NOT NULL CHECK (kind IN ('theme','opening')),
  family       TEXT,                -- openings only: the opening family tag; a family's own row has family = name
  puzzle_count INTEGER NOT NULL,
  UNIQUE (kind, name)
);
CREATE TABLE puzzle_tags (
  tag_id       INTEGER NOT NULL,
  rating       INTEGER NOT NULL,    -- copy of the puzzle's rating, so "tag X near rating R" is one index range scan
  puzzle_rowid INTEGER NOT NULL,    -- puzzles.id
  PRIMARY KEY (tag_id, rating, puzzle_rowid)
) WITHOUT ROWID;
CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID;
"""

# What a chosen puzzle is: one row in this order, as read from the source database.
PUZZLE_COLUMNS = (
    "puzzle_id, fen, moves, rating, rating_deviation, popularity, nb_plays, "
    "themes, opening_tags, game_url"
)
PUZZLE_ID, RATING, RATING_DEVIATION, POPULARITY, THEMES, OPENING_TAGS, GAME_URL = 0, 3, 4, 5, 7, 8, 9


def size_mb(path: str) -> str:
    return f"{os.path.getsize(path) / 1_000_000:,.1f} MB"


def open_read_only(path: str) -> sqlite3.Connection:
    if not os.path.isfile(path):
        sys.exit(f"No such file: {path}")
    return sqlite3.connect(pathlib.Path(path).resolve().as_uri() + "?mode=ro", uri=True)


def remove_with_journals(path: str) -> None:
    """Delete a database together with any journal files, which must never meet a new database."""
    for old in (path, path + "-journal", path + "-wal", path + "-shm"):
        if os.path.exists(old):
            os.remove(old)


def band_name(band: int) -> str:
    if band == 0:
        return "below 500"
    if band == BANDS - 1:
        return "2800 and up"
    return f"{400 + band * 100}-{499 + band * 100}"


# --- Choosing the puzzles -------------------------------------------------------------------


def choose_starter_puzzles(src: str) -> list[tuple]:
    """The starter selection: PER_BAND puzzles from each rating band, as PUZZLE_COLUMNS rows.

    Within a band the order is: rating deviation of PREFERRED_MAX_RD or less first, then most
    popular, then most played, then puzzle_id (only so that the result is always the same).
    """
    con = open_read_only(src)
    chosen = con.execute(
        f"""
        SELECT {PUZZLE_COLUMNS}
        FROM (
            SELECT rowid AS source_rowid,
                   ROW_NUMBER() OVER (
                       PARTITION BY {BAND_SQL}
                       ORDER BY rating_deviation > {PREFERRED_MAX_RD},
                                popularity DESC, nb_plays DESC, puzzle_id
                   ) AS place
            FROM puzzles
        )
        JOIN puzzles ON puzzles.rowid = source_rowid
        WHERE place <= {PER_BAND}
        """
    ).fetchall()
    con.close()
    return chosen


def print_band_table(puzzles: list[tuple]) -> None:
    """How each band was filled: the size of the fallback and the lowest popularity let in."""
    bands = defaultdict(list)
    for p in puzzles:
        bands[band_of(p[RATING])].append(p)
    print(f"  {'Band':<12} {'Puzzles':>7} {'RD > ' + str(PREFERRED_MAX_RD):>8} {'Lowest popularity':>18}")
    for band in range(BANDS):
        rows = bands[band]
        fallback = sum(p[RATING_DEVIATION] > PREFERRED_MAX_RD for p in rows)
        lowest = min((p[POPULARITY] for p in rows), default="-")
        print(f"  {band_name(band):<12} {len(rows):>7,} {fallback:>8,} {lowest:>18}")


# --- Writing a puzzle database --------------------------------------------------------------


def number_tags(puzzles: list[tuple]) -> tuple[list[tuple], list[tuple]]:
    """Work out the `tags` and `puzzle_tags` rows for puzzles stored with ids 1, 2, 3...

    `opening_tags` is the opening family followed by its variation ("Sicilian_Defense
    Sicilian_Defense_Najdorf_Variation"). A family's name can't be cut out of the variation's,
    because one family's name can start with another's (Kings_Gambit, Kings_Gambit_Accepted),
    so a variation's family is the tag it appears after.
    """
    themes = Counter()
    openings = Counter()
    families = set()
    seen_after = defaultdict(Counter)  # variation -> how often it follows each family
    for p in puzzles:
        themes.update(set(p[THEMES].split()))
        tags = (p[OPENING_TAGS] or "").split()
        openings.update(set(tags))
        if tags:
            families.add(tags[0])
            for variation in tags[1:]:
                seen_after[variation][tags[0]] += 1

    both = sorted(families & set(seen_after))
    if both:
        sys.exit(f"Opening tags used both as a family and as a variation: {both}")

    family_of = {name: name for name in families}
    for variation, counts in seen_after.items():
        # The most frequent family; the name only breaks a tie the same way every time.
        family_of[variation] = min(counts, key=lambda family: (-counts[family], family))
        if len(counts) > 1:
            print(f"  NOTE: {variation} appears with {len(counts)} families "
                  f"{dict(counts)}; using {family_of[variation]}")

    tags = [(name, "theme", None, themes[name]) for name in sorted(themes)]
    tags += [
        (name, "opening", family_of[name], openings[name])
        for name in sorted(openings, key=lambda name: (family_of[name], name))
    ]
    tag_rows = [(tag_id, *tag) for tag_id, tag in enumerate(tags, start=1)]
    tag_ids = {(kind, name): tag_id for tag_id, name, kind, _, _ in tag_rows}

    puzzle_tags = []
    for puzzle_rowid, p in enumerate(puzzles, start=1):
        for name in set(p[THEMES].split()):
            puzzle_tags.append((tag_ids["theme", name], p[RATING], puzzle_rowid))
        for name in set((p[OPENING_TAGS] or "").split()):
            puzzle_tags.append((tag_ids["opening", name], p[RATING], puzzle_rowid))
    puzzle_tags.sort()
    return tag_rows, puzzle_tags


def write_puzzle_db(path: str, puzzles: list[tuple], pack: dict[str, str]) -> None:
    """Write a puzzle database for the app at `path`, replacing any file already there.

    `puzzles` are PUZZLE_COLUMNS rows, however they were chosen. `pack` holds the meta values
    that describe this set (`pack_id`, `pack_name`); the rest of `meta` is filled in here.
    """
    for p in puzzles:
        if not p[GAME_URL].startswith(GAME_URL_PREFIX):
            sys.exit(f"game_url without the prefix {GAME_URL_PREFIX}: {p[GAME_URL]} (puzzle {p[PUZZLE_ID]})")

    # Stored in rating order, so the puzzles near any rating sit next to each other in the file.
    puzzles = sorted(puzzles, key=lambda p: (p[RATING], p[PUZZLE_ID]))
    tag_rows, puzzle_tags = number_tags(puzzles)

    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    remove_with_journals(path)

    con = sqlite3.connect(path)
    con.execute("PRAGMA page_size = 4096")
    con.execute("PRAGMA journal_mode = OFF")
    con.execute("PRAGMA synchronous = OFF")
    con.executescript(SCHEMA)

    con.executemany(
        f"INSERT INTO puzzles (id, {PUZZLE_COLUMNS}) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
        (
            (puzzle_rowid, *p[:OPENING_TAGS], p[OPENING_TAGS] or "", p[GAME_URL][len(GAME_URL_PREFIX):])
            for puzzle_rowid, p in enumerate(puzzles, start=1)
        ),
    )
    con.executemany("INSERT INTO tags (id, name, kind, family, puzzle_count) VALUES (?,?,?,?,?)", tag_rows)
    con.executemany("INSERT INTO puzzle_tags (tag_id, rating, puzzle_rowid) VALUES (?,?,?)", puzzle_tags)
    meta = {
        "schema_version": str(SCHEMA_VERSION),
        **pack,
        "puzzle_count": str(len(puzzles)),
        "built_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "source": SOURCE,
        "game_url_prefix": GAME_URL_PREFIX,
    }
    con.executemany("INSERT INTO meta (key, value) VALUES (?,?)", meta.items())
    con.commit()

    con.execute("ANALYZE")
    con.commit()
    con.execute("VACUUM")
    con.close()


def write_tag_manifest(db: str, path: str) -> None:
    """Write the themes and openings in a puzzle database as JSON, one tag per line.

    Themes are sorted by name. Openings are sorted by family, then name, which puts each
    family's own row (family = name) just before its variations.
    """
    con = open_read_only(db)
    themes = [
        {"name": name, "count": count}
        for name, count in con.execute(
            "SELECT name, puzzle_count FROM tags WHERE kind = 'theme' ORDER BY name")
    ]
    openings = [
        {"name": name, "family": family, "count": count}
        for name, family, count in con.execute(
            "SELECT name, family, puzzle_count FROM tags WHERE kind = 'opening' ORDER BY family, name")
    ]
    con.close()

    def lines(tags: list[dict]) -> str:
        return ",\n".join("    " + json.dumps(tag) for tag in tags)

    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        fh.write('{\n  "themes": [\n' + lines(themes) + '\n  ],\n')
        fh.write('  "openings": [\n' + lines(openings) + '\n  ]\n}\n')
    families = sum(tag["name"] == tag["family"] for tag in openings)
    print(f"Tags: {len(themes)} themes, {families} opening families, "
          f"{len(openings) - families} opening variations -> {path}")


# --- Checking a finished file ---------------------------------------------------------------


def puzzle_db_problems(path: str) -> Iterator[str]:
    """Everything wrong with a puzzle database written by write_puzzle_db; nothing if it is sound."""
    for suffix in ("-journal", "-wal", "-shm"):
        if os.path.exists(path + suffix):
            yield f"left-over file {path + suffix}"

    with closing(open_read_only(path)) as con:

        def one(sql: str):
            return con.execute(sql).fetchone()[0]

        integrity = [row[0] for row in con.execute("PRAGMA integrity_check")]
        if integrity != ["ok"]:
            lines = "\n".join(integrity).splitlines()
            yield f"integrity_check: {'; '.join(lines[:3])} ({len(lines):,} lines in all)"
            return
        for pragma, expected in (("user_version", SCHEMA_VERSION), ("page_size", 4096), ("freelist_count", 0)):
            if one(f"PRAGMA {pragma}") != expected:
                yield f"{pragma} is {one(f'PRAGMA {pragma}')}, expected {expected}"
        if one("PRAGMA journal_mode").lower() == "wal":
            yield "the file is in WAL mode"

        with closing(sqlite3.connect(":memory:")) as blank:
            blank.executescript(SCHEMA)
            schema_sql = "SELECT name, sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' ORDER BY name"
            if con.execute(schema_sql).fetchall() != blank.execute(schema_sql).fetchall():
                yield "the tables and indexes are not the ones in SCHEMA"
                return

        count = one("SELECT COUNT(*) FROM puzzles")
        if one("SELECT COUNT(DISTINCT puzzle_id) FROM puzzles") != count:
            yield "puzzle_id is not unique"
        if one(f"SELECT COUNT(*) FROM puzzles WHERE game_url LIKE '{GAME_URL_PREFIX}%'"):
            yield f"some game_url still start with {GAME_URL_PREFIX}"

        meta = dict(con.execute("SELECT key, value FROM meta"))
        expected_meta = {
            "schema_version": str(SCHEMA_VERSION),
            "puzzle_count": str(count),
            "source": SOURCE,
            "game_url_prefix": GAME_URL_PREFIX,
        }
        for key, value in expected_meta.items():
            if meta.get(key) != value:
                yield f"meta {key} is {meta.get(key)!r}, expected {value!r}"
        for key in ("pack_id", "pack_name", "built_at"):
            if not meta.get(key):
                yield f"meta {key} is missing"

        # Tags: work out again from the puzzles' own text which rows puzzle_tags must have.
        tags = con.execute("SELECT id, kind, name, family, puzzle_count FROM tags").fetchall()
        tag_ids = {(kind, name): tag_id for tag_id, kind, name, _, _ in tags}
        expected = set()
        unknown = set()
        families = set()
        seen_after = defaultdict(set)
        for puzzle_rowid, rating, themes, opening_tags in con.execute(
                "SELECT id, rating, themes, opening_tags FROM puzzles"):
            openings = opening_tags.split()
            if openings:
                families.add(openings[0])
                for variation in openings[1:]:
                    seen_after[variation].add(openings[0])
            for kind, names in (("theme", themes.split()), ("opening", openings)):
                for name in names:
                    if (kind, name) in tag_ids:
                        expected.add((tag_ids[kind, name], rating, puzzle_rowid))
                    else:
                        unknown.add((kind, name))
        if unknown:
            yield f"{len(unknown):,} tags used by puzzles are not in tags, e.g. {sorted(unknown)[:3]}"

        used = Counter(tag_id for tag_id, _, _ in expected)
        extra = 0
        for row in con.execute("SELECT tag_id, rating, puzzle_rowid FROM puzzle_tags"):
            if row in expected:
                expected.remove(row)
            else:
                extra += 1
        if expected:
            yield f"{len(expected):,} puzzle_tags rows are missing, e.g. (tag_id, rating, puzzle_rowid) = {min(expected)}"
        if extra:
            yield f"{extra:,} puzzle_tags rows match no tag of their puzzle, or have another rating than the puzzle"

        wrong_counts = []
        wrong_families = []
        for tag_id, kind, name, family, puzzle_count in tags:
            if puzzle_count != used[tag_id]:
                wrong_counts.append(f"{kind} {name} says {puzzle_count:,} but {used[tag_id]:,} puzzles have it")
            if kind == "theme":
                right_family = family is None
            elif name in families:
                right_family = family == name
            else:
                right_family = family in seen_after[name]
            if not right_family:
                wrong_families.append(f"{kind} {name} has {family!r}")
        if wrong_counts:
            yield f"{len(wrong_counts):,} tags have the wrong puzzle_count, e.g. {wrong_counts[0]}"
        if wrong_families:
            yield f"{len(wrong_families):,} tags have the wrong family, e.g. {wrong_families[0]}"


def starter_set_problems(path: str) -> Iterator[str]:
    """What stops a sound puzzle database from being the starter set; nothing if it is one."""
    with closing(open_read_only(path)) as con:
        count = con.execute("SELECT COUNT(*) FROM puzzles").fetchone()[0]
        if count != BANDS * PER_BAND:
            yield f"{count:,} puzzles, expected {BANDS * PER_BAND:,}"
        per_band = dict(con.execute(f"SELECT {BAND_SQL}, COUNT(*) FROM puzzles GROUP BY 1"))
        for band in range(BANDS):
            if per_band.get(band, 0) != PER_BAND:
                yield f"band {band_name(band)} has {per_band.get(band, 0):,} puzzles, expected {PER_BAND:,}"
        pack_id = dict(con.execute("SELECT key, value FROM meta")).get("pack_id")
        if pack_id != STARTER_PACK["pack_id"]:
            yield f"meta pack_id is {pack_id!r}, expected {STARTER_PACK['pack_id']!r}"


def verify(path: str) -> bool:
    """Check a finished starter database and print the result. True if everything passed."""
    problems = []
    try:
        for problem in chain(puzzle_db_problems(path), starter_set_problems(path)):
            problems.append(problem)
    except sqlite3.Error as error:
        problems.append(f"can't be read as a puzzle database: {error}")
    for problem in problems:
        print(f"  FAILED: {problem}")
    if not problems:
        print(f"Verified {path}: {BANDS * PER_BAND:,} puzzles, {PER_BAND:,} in each of {BANDS} bands, "
              f"puzzle_id unique, tags consistent, integrity ok, no journal files, "
              f"{os.path.getsize(path):,} bytes ({size_mb(path)})")
    return not problems


# --- Command line ---------------------------------------------------------------------------


def build(src: str, dst: str, manifest: str) -> None:
    t0 = time.time()
    puzzles = choose_starter_puzzles(src)
    print(f"Chose {len(puzzles):,} puzzles from {src} ({time.time() - t0:.0f}s)")
    print_band_table(puzzles)

    t1 = time.time()
    tmp = dst + ".building"
    write_puzzle_db(tmp, puzzles, STARTER_PACK)
    print(f"Wrote {tmp} ({time.time() - t1:.0f}s) -> {size_mb(tmp)}")

    # Checked before it replaces the old file, so a bad build never ends up in the app.
    if not verify(tmp):
        sys.exit(f"Verification failed: {tmp} is kept to look at, {dst} is untouched")
    remove_with_journals(dst)
    os.replace(tmp, dst)

    write_tag_manifest(dst, manifest)
    print(f"Done: {dst} = {os.path.getsize(dst):,} bytes ({size_mb(dst)}), total {time.time() - t0:.0f}s")


def main() -> None:
    parser = argparse.ArgumentParser(description="Build the starter puzzle set that ships inside the app.")
    parser.add_argument("src", nargs="?", default=DEFAULT_SRC, help="the full puzzle database (default: %(default)s)")
    parser.add_argument("dst", nargs="?", default=DEFAULT_DST, help="the starter database to write (default: %(default)s)")
    parser.add_argument("--manifest", default=DEFAULT_MANIFEST, metavar="FILE",
                        help="where to write the list of themes and openings (default: %(default)s)")
    parser.add_argument("--verify", metavar="FILE", help="only check a starter database that is already built")
    args = parser.parse_args()

    if args.verify:
        sys.exit(0 if verify(args.verify) else 1)
    build(args.src, args.dst, args.manifest)


if __name__ == "__main__":
    main()
