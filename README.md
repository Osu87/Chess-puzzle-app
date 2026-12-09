# Puzzle packs for the Chess Puzzles app

This branch holds only the downloadable puzzle packs and their index, `packs.json`. The app
downloads them from here; the code is on the `main` branch.

- `packs.json` lists the packs: name, number of puzzles, rating range, sizes and the SHA-256 of
  each unpacked file.
- `more-N.sqlite.gz` is pack N: up to 8,000 more puzzles in each of the 25 rating bands, the next
  most popular after the packs before it. No puzzle is in two packs or in the app's built-in set.

The puzzles come from the Lichess puzzle database (https://database.lichess.org/#puzzles),
released under Creative Commons CC0. The packs are built with `build_pack.py` on `main`.
