# Chess puzzles app

An offline Android app for solving chess puzzles from the Lichess puzzle database, with a Glicko-2
rating, practice by theme, statistics and backups. [TODO.md](TODO.md) is the plan: work through it
milestone by milestone, and treat each item's "Done when" line as the test for finishing it.

## Status

- Repo: https://github.com/Osu87/Chess-puzzle-app (public since 2026-12-09: everything committed or
  pushed is public, so keep private details out of files and commit messages).
- Layout: a Gradle project at the root with two modules. `:core` is plain Kotlin/JVM (package
  `io.github.osu87.chesspuzzles.core`, tests on JUnit 5). `:app` is the Android app (package
  `io.github.osu87.chesspuzzles`, tests on JUnit 4). Versions live in `gradle/libs.versions.toml`.
  The data and build scripts (`build_sqlite.py`, `build_starter_set.py`, `build_stockfish.py`,
  `build_pack.py`) sit at the root.
- `:core` packages: `model`, `chess` (hides chesslib: the app never imports it), `puzzle` (the
  solving state machine), `rating`, `picker`, `stats`, `themes`, `engine` (UCI), `backup`, `packs`.
  `:app` packages: `data.puzzles`, `data.progress`, `data.settings`, `ui.board`, `ui.home`,
  `ui.puzzle` ("Previous puzzle" reads the history through `LookBackSource` and never writes),
  `ui.practice` (theme and opening list), `ui.review` (review list), `ui.stats`
  (statistics screen and the Canvas rating graph: puzzles or dates along the bottom, the choice in
  `Settings.graphAxis`; positions and labels are plain Kotlin in `RatingChart` and `DateTicks`),
  `ui.settings`, `data.engine` (runs Stockfish:
  `StockfishEngine` owns the process and drives `core.engine.EngineSession`), `ui.analysis` (the
  analysis board after a puzzle, `AnalysisMoves` for the puzzle line and the player's side line),
  `ui.feedback` (move and capture sounds with `SoundPool`, and haptic feedback), `ui.about` (the
  About screen, built from `assets/pieces/index.json` and `assets/sounds/index.json`, and the
  licence texts in `assets/licenses/`), `ui.theme` (light/dark, accent colours, Material You),
  `data.backup` (`ProgressBackups`: export and import files in `core.backup.ProgressExportFormat`,
  and the safety copy written before an import; the Settings part is `ui.settings.BackupSection`),
  `data.packs` (downloadable puzzle packs: `PackManager` with the screen's state, `PackDownloads`
  for the index and installing, `PackFiles` for the folder, `PackSource` for the index address),
  `ui.packs` (Settings > Puzzle packs). Read a package's KDoc before changing or reusing it.
- Puzzles come from `CombinedPuzzleDatabase` (`AppContainer.puzzleSources`): the starter set plus
  every installed pack, each a read-only `SqlitePuzzleDatabase` (packs opened with `openPack`,
  which checks `PRAGMA user_version` and `meta.pack_id`). Packs live in
  `noBackupFilesDir/puzzles/packs/<id>.<sha256>.sqlite`: not in Auto Backup or the export file.
- Network: INTERNET is the app's only permission (`AppStartsTest` checks it). Only `data.packs`
  uses the network, and only when the Packs screen opens, on its "Try again", or for a download.
  Release builds allow HTTPS only (`res/xml/network_security_config.xml`, and `UrlConnectionHttp`
  refuses `http://`); debug builds also allow HTTP (`src/debug/res/xml/`). The index address is
  the build value `BuildConfig.PACK_INDEX_URL`, from `packIndexUrl` in `gradle.properties`:
  `https://raw.githubusercontent.com/Osu87/Chess-puzzle-app/packs/packs.json`, the repo's `packs`
  branch. `-PpackIndexUrl=https://...` replaces it for one build, `-PpackIndexUrl=` leaves it empty
  (the Packs screen then says no pack source is set up). Debug builds also have a test address
  field on the Packs screen, kept in `datastore/pack_source.preferences_pb` (not backed up). No
  test may use the built-in address or reach the real host: tests set their own source
  (`PackSource.replaceBuiltInForTest`, the test address, `TinyHttpServer`).
- Publishing or updating packs: build them with `build_pack.py` (into `data/packs/`, with
  `packs.json`). Commit `packs.json` and the `.sqlite.gz` files to the `packs` branch (an orphan
  branch holding only the packs, a README and `.gitattributes`) from a separate clone or
  `git worktree`, never from this working tree, and push. The index and the files go together in
  one commit: the app checks each file's sizes and SHA-256 against the index, so a mismatch fails
  the download. raw.githubusercontent.com caches for about five minutes (`max-age=300`), so a
  change shows up after that. Never merge `packs` into `main`.
- Every board takes its look from the settings: pass `pieceSet = settings.pieceSet()` and
  `theme = settings.boardTheme()` (`ui.settings.BoardLook`) to each `ChessBoard`. Board themes are
  listed in `BoardThemes`; the wood theme's grain is drawn in code (`BoardWood.kt`), with no image
  files. A theme or piece-set id, and a `BoardPlacement` key (Settings > Board > Board position:
  `top`, `centre`, `bottom`), and an `ArrowGesture` key (`arrow_gesture`: `hold`, `double_tap`,
  `both`), is saved in DataStore and export files: never rename one. A new piece set needs its
  owner-approved licence, its folder and `index.json` entry, and its id in
  `PieceSetCatalog.SHIPPED_IDS` (a unit test checks they match).
- Arrows (v1.0.0): `ChessBoard` takes them only when given an `arrowStart` (the puzzle and
  analysis boards pass `settings.arrowStart()` and `rememberArrowStartFeedback`); every other board
  takes none. The arrow set and the gesture state machine are plain Kotlin in
  `ui.board.BoardArrows` (`ArrowGestures`, JVM-tested); `ChessBoard.kt` feeds it touches, using the
  system long-press and double-tap times, and never delays a tap or a drag. Arrows live in
  `ChessBoardState`, are cleared whenever the position changes, and are never saved or reported.
  Tests read them from the `BoardTestTags.Arrows` node (`BoardSemantics`).
- Settings are read before the first frame (`MainActivity` draws nothing until then), so the app
  never flashes the wrong colours. Settings changes go through `SettingsRepository.apply`. Only
  owner-approved assets may ship: the five piece sets and two sounds listed in TODO.md. The vibration
  is `View.performHapticFeedback` (no `VIBRATE` permission; it follows the phone's touch-feedback
  setting).
- The progress database (Room) is at version 2: v0.4.0 added the saved daily, weekly and monthly
  counts (`period_counts`, plus `period_counts_basis` with the time zone they were built for).
  Every write that adds or changes an attempt must go through `ProgressRepository`, which updates
  the counts in the same transaction, or rebuilds them when the zone changed. A schema change
  needs a version bump, a migration and a test in `ProgressMigrationTest`; `app/schemas/` is in git.
- Backups (v0.7.0): Auto Backup takes only `databases/progress.db` (Android adds its `-wal` by
  itself: don't list it, or it is backed up twice) and `files/datastore/settings.preferences_pb`,
  listed in `res/xml/backup_rules.xml` (Android 6-11) and `res/xml/data_extraction_rules.xml`
  (12+, cloud and device transfer): keep the two the same, and add any new file the player would
  miss. Import replaces through `ProgressRepository.replaceAll`, after a safety copy in
  `files/backups/`. The settings' names in an export file are their DataStore keys: never rename one.
- To check Auto Backup on the emulator: Backup Manager is off there and uses Google's transport.
  Note both (`adb shell bmgr enabled`, `adb shell bmgr list transports`), then
  `bmgr enable true`, `bmgr transport com.android.localtransport/.LocalTransport`,
  `bmgr backupnow io.github.osu87.chesspuzzles`, `pm clear io.github.osu87.chesspuzzles`,
  `bmgr restore 1 io.github.osu87.chesspuzzles` (1 is the local set from `bmgr list sets`), or
  uninstall and `installDebug` (restored at install). `adb shell setprop
  log.tag.BackupXmlParserLogging VERBOSE` logs which files the rules pick. Afterwards put the
  transport back (`bmgr transport com.google.android.gms/.backup.BackupTransportService`) and
  `bmgr enable false`. Don't change the emulator's Google account.
- Debug builds have Settings > "Replace progress with a made-up history" (`MadeUpHistory`), to see
  the statistics with months of data on an emulator. It deletes the progress on that device.
- A tag is a `PracticeTag(kind, name)`: the puzzle database's `tags` table is unique on (kind,
  name), not name, so pick through `PuzzleDatabase.source(kind)` rather than by name alone.
- On the device the puzzle database is copied from the assets to `noBackupFilesDir/puzzles/`, and
  copied again only when the shipped file's hash changes.
- Licence: the app is GPL version 3 or later, `GPL-3.0-or-later` (**Decided** 2026-12-09; the
  copyright line and the source address are still **Proposed**). It is stated in `LICENSE` (an
  exact copy of `assets/licenses/GPL-3.0.txt`; a unit test checks they match) and at the top of
  the About screen, from `AboutData.AppLicense` (the wording, copyright line and source address
  are each kept only there).
  Anything new that ships in the app must be GPLv3-compatible and still needs the owner's
  approval. Whoever gets the app must be able to get its full source, build scripts included
  (`build_*.py`, Gradle files): the public repo offers it, so keep everything needed to build it
  there.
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

3. Build the starter set that ships in the app (about 25 seconds):

   ```
   uv run --no-project python -I build_starter_set.py
   ```

   It writes `app/src/main/assets/starter_puzzles.sqlite` (53.6 MB, gitignored: a fresh clone has
   no puzzles in the app until this is run) and refreshes
   `core/src/test/resources/starter_set_tags.json` (committed). `--verify <file>` checks a built
   file.

Starter database (`PRAGMA user_version` = 1): 200,000 puzzles, 8,000 in each of 25 rating bands.
Tables `puzzles` (as below, plus `id` in rating order; no `daily_date`; `game_url` is stored without
the `https://lichess.org/` prefix; `opening_tags` is `''` when there are none), `tags` (themes and
openings; an opening's `family` is its family tag, and a family's own row has `family` = `name`),
`puzzle_tags` (`tag_id`, `rating`, `puzzle_rowid`) and `meta`. `opening_tags` is always the family
followed by one variation. Take the family from `tags.family`, never from the name: family names
can be prefixes of each other. Open the file read-only with plain `SQLiteDatabase`, never through
Room and never in WAL mode. Android 8.0 has an old SQLite, so app queries can't use window
functions.

Source table `puzzles` in `data/lichess_puzzles.sqlite` (indexes on `puzzle_id` and `rating`):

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
- `ANDROID_HOME` is `%LOCALAPPDATA%\Android\Sdk`, with platforms `android-37.0` and `android-37.2`
  (added by hand on 2026-12-08: current Compose needs compileSdk 37.1 or later), build-tools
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
  installed. A platform also needs a `package.xml` before Gradle can see it: copy a sibling
  platform's and change the path, api-level, extension-level and display name. `avdmanager` works.
- Claude Code's shells may not have `JAVA_HOME` or `ANDROID_HOME` set. Set `JAVA_HOME` in the
  command (`export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`); `local.properties`
  (gitignored) gives Gradle the SDK path.
- Emulator: `Medium_Phone_API_37.0` (Android 17, API 37, x86_64, Google Play), accelerated by
  WHPX. Start it without a window, wait for boot, and stop it afterward:

  ```
  emulator -avd Medium_Phone_API_37.0 -no-window -no-audio -no-snapshot-save
  adb wait-for-device
  adb shell getprop sys.boot_completed   # 1 when booted
  adb emu kill
  ```

- Test packs on the emulator: build them with `build_pack.py --slice 1 2` (into `data/packs/`),
  then serve that folder bound to 127.0.0.1 only and tunnel it with adb. Android 17 doesn't let an
  app targeting API 37 reach `10.0.2.2` without the `ACCESS_LOCAL_NETWORK` permission, which the
  app doesn't ask for; loopback is allowed:

  ```
  python -m http.server 8000 --bind 127.0.0.1     # in data/packs, in the background
  adb reverse tcp:8000 tcp:8000
  ```

  Then enter `http://127.0.0.1:8000/packs.json` under Settings > Puzzle packs > Test pack source.
  Stop the server and run `adb reverse --remove-all` afterward. A shell `nc` through `adb reverse`
  gets no answer when it half-closes (that's adb, not the server). Port 8765 can't be bound here.
  The instrumented tests (`PackDownloadTest`, `PacksInAppTest`) run their own tiny server on
  127.0.0.1 inside the test process (`TinyHttpServer`), so they need none of this.
  `connectedDebugAndroidTest` installs over the app without clearing it, so packs downloaded by
  hand are still there during the tests: a test about the starter set's own contents opens the
  starter file itself (as `PracticeTagsTest` does), not `appContainer.puzzleDatabase`.
- Python 3.13 and uv are installed for the data scripts. Gradle comes from the project's wrapper
  (`gradlew`), so it isn't installed separately.

## Technical choices

- Native Android: Kotlin, Jetpack Compose, Gradle Kotlin DSL (**Decided**).
- Two separate databases. The puzzle database is read-only, shipped as an asset and left out of
  Auto Backup. The progress database (Room, `data.progress`, `databases/progress.db`) holds the
  player's data and is backed up. Its schemas are exported to `app/schemas/` (in git): a schema
  change needs a new version and a migration. Every rating change is written in the same
  transaction as the attempt that caused it (`ProgressRepository.recordResult`), so the stored
  history always explains the stored rating.
- Stockfish runs on the device (**Decided**), talked to over UCI.
  **Decided**: `build_stockfish.py` builds Stockfish from source with the Android NDK for
  `arm64-v8a` (phones) and `x86_64` (the emulator), and the app ships it as a native library so
  Android lets it run. The official releases were checked on 2026-12-08: they have Android builds
  for ARM only, so both are built from source. Pinned to Stockfish 19 (`sf_19`) with its network
  `nn-1a298aa575a0.nnue` embedded, which makes each binary about 100 MB.

  ```
  uv run --no-project python -I build_stockfish.py
  ```

  About 50 seconds from scratch. It writes `app/src/main/jniLibs/<abi>/libstockfish.so`
  (gitignored) and keeps its cache in `stockfish-build/`. A correct build prints
  `Nodes searched: 2497913` for `bench`. Stockfish 19 exits on an illegal move or a bad FEN, so
  only send it positions checked by chesslib. The emulator can also run the `arm64-v8a` binary
  through ARM translation: a useful check, but not a phone test (checked for v0.5.0: it finds a
  mate in 1).
- Stockfish ships as `app/src/main/jniLibs/<abi>/libstockfish.so`, so run `build_stockfish.py`
  before building the app on a fresh clone (a build without it has no engine: the analysis screen
  then says Stockfish could not be started). `packaging.jniLibs.useLegacyPackaging = true` in
  `app/build.gradle.kts` makes Android extract it to `applicationInfo.nativeLibraryDir`, the only
  app folder a program may run from; the app starts it with `ProcessBuilder` from there. Both ABIs
  make the debug APK about 200 MB. **Decided**: `gradlew assembleDebug -Pabi=arm64-v8a` packages
  one ABI only (a phone build: 120 MB instead of 201 MB). Switching between the two can trip
  KSP's "Number of loaded files in snapshots differs": delete `app/build/kspCaches` and build again.
- The engine runs only while the analysis screen is on screen (`LifecycleStartEffect`): leaving it
  or pressing Home quits it (`quit`, then kill after a second). Check by hand with
  `adb shell ps -A | grep -i stockfish`, which should print nothing then.
- chesslib 1.3.7 (Apache 2.0, from JitPack) gives the chess rules. It pulls in commons-lang3
  (Apache 2.0).
- `:core` is compiled against the Java 11 API so that nothing newer than Android 8.0 offers slips
  in. `gradlew :app:lintDebug` catches calls to Android APIs newer than 26 in `:app`.
- Room schemas are exported to `app/schemas/` and belong in git.
- Keep chess logic, the Glicko-2 calculation, puzzle picking and the statistics in plain Kotlin
  with JVM unit tests, separate from the UI, so they can be tested without an emulator.
- Generated files (the starter puzzle set, Stockfish binaries) stay out of git and are rebuilt by
  a script, the same way as the puzzle database.

## Build and test

From the repo root, with `JAVA_HOME` set (`.\gradlew.bat` in PowerShell):

```
./gradlew assembleDebug                  # build the debug app
./gradlew test                           # unit tests in :core and :app, no emulator needed
./gradlew installDebug                   # install on the running emulator or phone
adb shell am start -n io.github.osu87.chesspuzzles/.MainActivity
./gradlew connectedDebugAndroidTest      # instrumented tests; uninstalls the app afterward
```

- Never run two Gradle builds at once in the same folder. The daemon heap is 2 GB
  (`gradle.properties`) because the emulator shares the PC's 16 GB.
- compileSdk is 37.2 and targetSdk 37. `ndkVersion` in `app/build.gradle.kts` must match the
  installed NDK.
- On Windows, commit `gradlew` with `git add --chmod=+x gradlew` so it stays executable.
- In Git Bash, prefix `adb shell` commands that take device paths (`/sdcard/...`) with
  `MSYS_NO_PATHCONV=1`, or the path is rewritten into a Windows one.
- `gradlew --stop` stops every Gradle daemon on the PC, including one another agent is using.
- In `.gitignore`, root-only folders need a leading `/` (`/data/`), or they also hide source
  packages of the same name.

## Working rules

- Call the player's rating "rating", not "Elo": it's Glicko-2.
- Run the unit tests before every commit. Check UI work on an Android emulator; the owner tests
  the feel on their phone.
- Tag each milestone in TODO.md as its version (e.g. `v0.1.0`) once every item in it is done.
