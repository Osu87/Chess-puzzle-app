# Chess puzzles app

An offline Android app for solving chess puzzles from the Lichess puzzle database, with a Glicko-2
rating, practice by theme, statistics and backups. [TODO.md](TODO.md) is the plan: work through it
milestone by milestone, and treat each item's "Done when" line as the test for finishing it.

## Status

- Repo: https://github.com/Osu87/Chess-puzzle-app (private). Only `build_sqlite.py`, `TODO.md`,
  this file and `.gitignore` exist so far: no Android project yet.
- Owner's decisions are marked **Decided** in TODO.md. Lines marked **Proposed** are defaults the
  owner has not confirmed yet: follow them, but don't present them as the owner's choice.
- Items marked **Owner only** need the owner (testing on their phone, licence acceptance, hosting).
  Don't block on them: finish everything else and list what's waiting.

## Puzzle data

`data/` is gitignored (too large for GitHub), so a fresh clone has no puzzle data. To recreate it:

1. Download `https://database.lichess.org/lichess_db_puzzle.csv.zst` (about 310 MB) into `data/`.
   The Lichess database is released under CC0, so it can be shipped in the app.
2. Build the SQLite database (about 1.4 GB, 6.2 million puzzles, takes a few minutes):

   ```
   uv run --no-project --with zstandard python -I build_sqlite.py data/lichess_db_puzzle.csv.zst data/lichess_puzzles.sqlite
   ```

Table `puzzles` (indexes on `puzzle_id` and `rating`):

| Column | Notes |
| --- | --- |
| `puzzle_id` | Lichess id, unique |
| `fen` | Position **before** the opponent's move |
| `moves` | UCI moves, space-separated. The first move is the opponent's: play it to reach the position the solver sees |
| `rating`, `rating_deviation` | Puzzle's Glicko-2 rating (399–3313) and RD (average about 86) |
| `popularity` | -100..100 |
| `nb_plays` | Number of plays on Lichess |
| `themes` | Space-separated theme tags |
| `opening_tags` | Space-separated, only for puzzles before move 20 |
| `game_url`, `daily_date` | Source game; Unix ms if it was a daily puzzle |

Puzzles per rating band are uneven: 100,000–520,000 per 100-point band between 400 and 2,500, but
only about 12,000 at 2,800–2,899 and under 10,000 in total above 2,900.

## Development environment (owner's PC, Windows 11)

Set up on 2026-12-08 and checked: the emulator boots.

- Android Studio 2026.2.3 in `C:\Program Files\Android\Android Studio`. Its bundled JDK (JBR,
  OpenJDK 25) is `JAVA_HOME`.
- `ANDROID_HOME` is `%LOCALAPPDATA%\Android\Sdk`, with platform `android-37`, build-tools
  36.0.0, platform-tools, the emulator, command-line tools 24.0, NDK r30 (`ndk;30.0.16248370`)
  and CMake 4.1.2 (with Ninja). The owner has accepted the SDK licence (`android-sdk-license`).
  The NDK was checked by building a C++ program for `arm64-v8a` and `x86_64` and running it on
  the emulator.
- `PATH` includes the JBR `bin`, `platform-tools`, `emulator` and `cmdline-tools\latest\bin`.
  A terminal opened before these were set doesn't see them: open a new one.
- Smart App Control is on. Don't turn it off: it's the owner's security setting. Because of it,
  `sdkmanager` doesn't work here: it's deprecated and hands off to Google's new `android` CLI,
  which Windows won't let load. To add another SDK package, either ask the owner to tick it in
  Android Studio > SDK Manager, or download it from Google's list
  (`https://dl.google.com/android/repository/repository2-3.xml`): check that it uses
  `android-sdk-license` (any other licence is the owner's to accept), verify the SHA-1 from the
  list, and unpack it to `%ANDROID_HOME%\<name>\<version>`. That's how the NDK and CMake were
  installed. `avdmanager` works.
- Emulator: `Medium_Phone_API_37.0` (Android 17, API 37, x86_64, Google Play), accelerated by
  WHPX. Start it without a window, wait for boot, and stop it afterward:

  ```
  emulator -avd Medium_Phone_API_37.0 -no-window -no-audio -no-snapshot-save
  adb wait-for-device
  adb shell getprop sys.boot_completed   # 1 when booted
  adb emu kill
  ```

- Python 3.13 and uv are installed for the data scripts. Gradle comes from the project's wrapper
  (`gradlew`), so it isn't installed separately.

## Technical choices

- Native Android: Kotlin, Jetpack Compose, Gradle Kotlin DSL (**Decided**).
- Two separate databases. The puzzle database is read-only, shipped as an asset and left out of
  Auto Backup. The progress database (Room) holds the player's data and is backed up.
- Stockfish runs on the device (**Decided**), talked to over UCI.
  **Proposed**: a script builds Stockfish from source with the Android NDK for `arm64-v8a`
  (phones) and `x86_64` (the emulator), and the app ships it as a native library so Android lets
  it run. First check whether the official Stockfish releases include Android builds for both;
  if they do, a script can download those instead. The NDK is installed either way.
- Keep chess logic, the Glicko-2 calculation, puzzle picking and the statistics in plain Kotlin
  with JVM unit tests, separate from the UI, so they can be tested without an emulator.
- Generated files (the starter puzzle set, Stockfish binaries) stay out of git and are rebuilt by
  a script, the same way as the puzzle database.

## Working rules

- Call the player's rating "rating", not "Elo": it's Glicko-2.
- Run the unit tests before every commit. Check UI work on an Android emulator; the owner tests
  the feel on their phone.
- Tag each milestone in TODO.md as its version (e.g. `v0.1.0`) once every item in it is done.
