"""Build downloadable puzzle packs and the index the app reads to offer them.

Usage:
    uv run --no-project python -I build_pack.py --slice 1 2 [--src FILE] [--out DIR] [--starter FILE]
    uv run --no-project python -I build_pack.py --index-only [--out DIR] [--starter FILE]

Defaults, in this script's folder: --src data/lichess_puzzles.sqlite, --out data/packs/ (gitignored),
--starter app/src/main/assets/starter_puzzles.sqlite.

A pack is "more of the same" as the starter set. Within each of the 25 rating bands the puzzles are
ranked exactly as build_starter_set.py ranks them (rating deviation of 90 or less first, then most
popular, most played, puzzle_id). The starter set is ranks 1-8,000 of every band; pack N ("--slice N")
is ranks N*8,000+1 to (N+1)*8,000, so `--slice 1` is ranks 8,001-16,000 and `--slice 2` is
16,001-24,000. A band that runs out contributes what it has (the top bands are small), and an empty
slice is not written. Because the ranking is a fixed total order, no puzzle can be in two packs or
in a pack and the starter set; the index step checks that anyway.

Each pack is written with build_starter_set.py's own writer (same schema, tags and meta, plus
meta.pack_description), checked with its general verifier, and gzip-compressed:

    <out>/more-<N>.sqlite.gz     pack_id "more-<N>", pack_name "More puzzles <N>"
    <out>/packs.json             lists every *.sqlite.gz in <out>

packs.json is rebuilt from the .sqlite.gz files that are in the folder, after unpacking and
verifying each one, so the folder can be uploaded anywhere as it is, or served locally (for
example `python -m http.server -d data/packs`). The pack locations in it are bare file names,
which the app resolves against the index's own URL. Format (read by core.packs.PackIndexFormat):

    {"format": "chess-puzzles-packs", "formatVersion": 1, "packs": [
      {"id", "name", "description", "puzzleCount", "minRating", "maxRating", "schemaVersion",
       "file", "compressedSize", "uncompressedSize", "sha256"}, ...]}

`sha256` is of the uncompressed database: the app checks it after gunzipping.
"""

import argparse
import gzip
import hashlib
import importlib.util
import json
import os
import re
import shutil
import sqlite3
import sys
import tempfile
import time
from collections import Counter
from contextlib import closing

ROOT = os.path.dirname(os.path.abspath(__file__))


def _load_starter_module():
    """Import build_starter_set.py from this folder by its path (python -I leaves the folder off sys.path)."""
    path = os.path.join(ROOT, "build_starter_set.py")
    spec = importlib.util.spec_from_file_location("build_starter_set", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


starter = _load_starter_module()

DEFAULT_SRC = starter.DEFAULT_SRC
DEFAULT_OUT = os.path.join(ROOT, "data", "packs")
DEFAULT_STARTER = starter.DEFAULT_DST

INDEX_FORMAT = "chess-puzzles-packs"
INDEX_FORMAT_VERSION = 1
INDEX_NAME = "packs.json"
PACK_SUFFIX = ".sqlite.gz"
GZIP_LEVEL = 9


def pack_meta(slice_no: int) -> dict[str, str]:
    first = slice_no * starter.PER_BAND + 1
    last = (slice_no + 1) * starter.PER_BAND
    return {
        "pack_id": f"more-{slice_no}",
        "pack_name": f"More puzzles {slice_no}",
        "pack_description": (
            f"Up to {starter.PER_BAND:,} more puzzles in each of the {starter.BANDS} rating bands, "
            f"the next most popular after the starter set (ranks {first:,}-{last:,})."
        ),
    }


# --- Choosing the puzzles -------------------------------------------------------------------


def choose_slices(src: str, slices: list[int]) -> dict[int, list[tuple]]:
    """Rows (PUZZLE_COLUMNS) of each requested slice, in one pass over the source database.

    The ORDER BY must stay the same as in build_starter_set.choose_starter_puzzles.
    """
    per_band = starter.PER_BAND
    low, high = min(slices) * per_band, (max(slices) + 1) * per_band
    con = starter.open_read_only(src)
    rows = con.execute(
        f"""
        SELECT place, {starter.PUZZLE_COLUMNS}
        FROM (
            SELECT rowid AS source_rowid,
                   ROW_NUMBER() OVER (
                       PARTITION BY {starter.BAND_SQL}
                       ORDER BY rating_deviation > {starter.PREFERRED_MAX_RD},
                                popularity DESC, nb_plays DESC, puzzle_id
                   ) AS place
            FROM puzzles
        )
        JOIN puzzles ON puzzles.rowid = source_rowid
        WHERE place > {low} AND place <= {high}
        """
    ).fetchall()
    con.close()
    chosen = {s: [] for s in slices}
    for place, *puzzle in rows:
        s = (place - 1) // per_band
        if s in chosen:
            chosen[s].append(tuple(puzzle))
    return chosen


# --- Files ----------------------------------------------------------------------------------


def sha256_of(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as fh:
        for block in iter(lambda: fh.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def gzip_file(src: str, dst: str) -> None:
    """Compress src to dst. No name or time in the gzip header, so the same database gives the same bytes."""
    with open(src, "rb") as fin, open(dst, "wb") as raw:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw, compresslevel=GZIP_LEVEL, mtime=0) as fout:
            shutil.copyfileobj(fin, fout, 1 << 20)


def gunzip_file(src: str, dst: str) -> None:
    with gzip.open(src, "rb") as fin, open(dst, "wb") as fout:
        shutil.copyfileobj(fin, fout, 1 << 20)


def build_pack(slice_no: int, puzzles: list[tuple], out: str) -> str:
    """Write, verify and compress one pack; returns the path of the .sqlite.gz."""
    meta = pack_meta(slice_no)
    tmp = os.path.join(out, meta["pack_id"] + ".sqlite.building")
    starter.write_puzzle_db(tmp, puzzles, meta)
    problems = list(starter.puzzle_db_problems(tmp))
    if problems:
        for problem in problems:
            print(f"  FAILED: {problem}")
        sys.exit(f"Verification failed: {tmp} is kept to look at")
    final = os.path.join(out, meta["pack_id"] + PACK_SUFFIX)
    gzip_file(tmp, final + ".tmp")
    os.replace(final + ".tmp", final)
    print(f"  {meta['pack_id']}: {len(puzzles):,} puzzles, {starter.size_mb(tmp)} -> "
          f"{starter.size_mb(final)} compressed")
    starter.remove_with_journals(tmp)
    return final


def print_slice_table(chosen: dict[int, list[tuple]]) -> None:
    slices = sorted(chosen)
    counts = {s: Counter(starter.band_of(p[starter.RATING]) for p in chosen[s]) for s in slices}
    print(f"  {'Band':<12}" + "".join(f" {'more-' + str(s):>9}" for s in slices))
    for band in range(starter.BANDS):
        print(f"  {starter.band_name(band):<12}" + "".join(f" {counts[s][band]:>9,}" for s in slices))
    print(f"  {'total':<12}" + "".join(f" {len(chosen[s]):>9,}" for s in slices))


# --- The index ------------------------------------------------------------------------------


def read_ids(con: sqlite3.Connection) -> set[str]:
    return {row[0] for row in con.execute("SELECT puzzle_id FROM puzzles")}


def pack_order(name: str) -> tuple:
    """Sort key that lists packs by number, so more-2 comes before more-10."""
    return tuple(int(part) if part.isdigit() else part for part in re.split(r"(\d+)", name))


def build_index(out: str, starter_db: str | None) -> list[dict]:
    """Unpack and check every pack in `out`, then write `out/packs.json` listing them all."""
    names = sorted((n for n in os.listdir(out) if n.endswith(PACK_SUFFIX)), key=pack_order)
    starter_ids = set()
    if starter_db and os.path.isfile(starter_db):
        with closing(starter.open_read_only(starter_db)) as con:
            starter_ids = read_ids(con)
    else:
        print(f"  NOTE: no starter set at {starter_db}: overlap with it is not checked")

    entries = []
    owner = {}  # puzzle_id -> pack id, to prove that no puzzle is in two packs
    problems = []
    with tempfile.TemporaryDirectory(dir=out) as scratch:
        for name in names:
            path = os.path.join(out, name)
            unpacked = os.path.join(scratch, name[: -len(".gz")])
            try:
                gunzip_file(path, unpacked)
            except (OSError, EOFError) as error:
                problems.append(f"{name}: can't be unpacked: {error}")
                continue
            try:
                found = [f"{name}: {p}" for p in starter.puzzle_db_problems(unpacked)]
            except sqlite3.Error as error:
                found = [f"{name}: can't be read as a puzzle database: {error}"]
            if found:
                problems += found
                continue
            with closing(starter.open_read_only(unpacked)) as con:
                meta = dict(con.execute("SELECT key, value FROM meta"))
                count, low, high = con.execute("SELECT COUNT(*), MIN(rating), MAX(rating) FROM puzzles").fetchone()
                ids = read_ids(con)
            pack_id = meta["pack_id"]
            if name != pack_id + PACK_SUFFIX:
                problems.append(f"{name}: meta pack_id is {pack_id!r}, so the file should be {pack_id}{PACK_SUFFIX}")
            if pack_id == starter.STARTER_PACK["pack_id"]:
                problems.append(f"{name}: a pack can't have the starter set's id")
            in_starter = ids & starter_ids
            if in_starter:
                problems.append(f"{name}: {len(in_starter):,} puzzles are also in the starter set, "
                                f"e.g. {sorted(in_starter)[:3]}")
            for puzzle_id in ids:
                other = owner.setdefault(puzzle_id, pack_id)
                if other != pack_id:
                    problems.append(f"{name}: puzzle {puzzle_id} is also in {other}")
                    break
            entries.append({
                "id": pack_id,
                "name": meta["pack_name"],
                "description": meta.get("pack_description", ""),
                "puzzleCount": count,
                "minRating": low,
                "maxRating": high,
                "schemaVersion": int(meta["schema_version"]),
                "file": name,
                "compressedSize": os.path.getsize(path),
                "uncompressedSize": os.path.getsize(unpacked),
                "sha256": sha256_of(unpacked),
            })
    if problems:
        for problem in problems:
            print(f"  FAILED: {problem}")
        sys.exit(f"Not writing {INDEX_NAME}: the packs in {out} have problems")

    index = {"format": INDEX_FORMAT, "formatVersion": INDEX_FORMAT_VERSION, "packs": entries}
    path = os.path.join(out, INDEX_NAME)
    with open(path + ".tmp", "w", encoding="utf-8", newline="\n") as fh:
        json.dump(index, fh, indent=2, ensure_ascii=False)
        fh.write("\n")
    os.replace(path + ".tmp", path)
    print(f"Index: {len(entries)} packs, every one verified, no puzzle in two packs"
          f"{' or in the starter set' if starter_ids else ''} -> {path}")
    return entries


# --- Command line ---------------------------------------------------------------------------


def main() -> None:
    parser = argparse.ArgumentParser(description="Build downloadable puzzle packs and packs.json.")
    parser.add_argument("--slice", type=int, nargs="+", metavar="N",
                        help="packs to build: N=1 is ranks 8,001-16,000 of each band, N=2 the next 8,000...")
    parser.add_argument("--src", default=DEFAULT_SRC, help="the full puzzle database (default: %(default)s)")
    parser.add_argument("--out", default=DEFAULT_OUT, help="folder for the packs and packs.json (default: %(default)s)")
    parser.add_argument("--starter", default=DEFAULT_STARTER,
                        help="the starter set, to check that no pack repeats its puzzles (default: %(default)s)")
    parser.add_argument("--index-only", action="store_true", help="only rebuild packs.json from the packs in --out")
    args = parser.parse_args()
    if not args.index_only and not args.slice:
        parser.error("give --slice N [N ...] or --index-only")
    if args.slice and min(args.slice) < 1:
        parser.error("slice 0 is the starter set; packs start at 1")

    t0 = time.time()
    os.makedirs(args.out, exist_ok=True)
    if not args.index_only:
        slices = sorted(set(args.slice))
        chosen = choose_slices(args.src, slices)
        print(f"Chose puzzles for slices {slices} from {args.src} ({time.time() - t0:.0f}s)")
        print_slice_table(chosen)
        for s in slices:
            if chosen[s]:
                build_pack(s, chosen[s], args.out)
            else:
                print(f"  more-{s}: no puzzles left at these ranks, not written")
    t1 = time.time()
    build_index(args.out, args.starter)
    print(f"Done in {time.time() - t0:.0f}s (index {time.time() - t1:.0f}s)")


if __name__ == "__main__":
    main()
