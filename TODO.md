# TODO

The plan, in the order to build it. Each milestone becomes a tagged version on GitHub once every
item in it is done. See [CLAUDE.md](CLAUDE.md) for the puzzle data and technical setup.

- **Decided**: the owner's choice.
- **Proposed**: a default the owner hasn't confirmed yet. Use it, and change it if the owner says so.
- **Owner only**: needs the owner; don't block on it.
- **Done when**: the check that says the item is finished.

## Done so far

- [x] Collect the puzzle data: Lichess puzzle database, converted to SQLite with `build_sqlite.py` (`data/lichess_puzzles.sqlite`, 6,217,718 puzzles)
- [x] Project is on GitHub: https://github.com/Osu87/Chess-puzzle-app (public since 2026-12-09), so every commit is saved there

## v0.1.0 First playable build

- [x] Set up the Android project
  - **Decided**: native Android, Kotlin with Jetpack Compose
  - **Decided**: app name "Chess Puzzles", package id `io.github.osu87.chesspuzzles` (permanent: changing it later makes it a different app), minimum Android 8.0 (API 26), target the latest stable API
  - **Decided**: chess rules (legal moves, check, mate, promotion) from the `chesslib` library rather than writing them. Confirm its licence (expected Apache 2.0) when adding it
  - Done when: `gradlew assembleDebug` and `gradlew test` pass, and the app opens on an emulator
- [x] Starter puzzle set, built into the app
  - **Decided**: about 200,000 puzzles, the most popular ones within each rating band, so every level gets enough
  - **Decided**: an even split in 100-point rating bands, with everything below 500 in the first band and everything from 2,800 up in the last (25 bands, 8,000 puzzles each). Rank by popularity, then number of plays. Prefer puzzles with a rating deviation of 90 or less, and fall back to the rest if a band runs short
  - **Decided**: a script `build_starter_set.py` reads `data/lichess_puzzles.sqlite` and writes the starter database into the app's assets; the file stays out of git. Drop `daily_date`, and add a theme table so theme searches are fast
  - Done when: the starter database has 200,000 puzzles, every band has 8,000, and the file is about 40–60 MB (tell the owner if it's over 80 MB)
- [x] Board you can move pieces on, by tapping or dragging
  - Done when: tap-tap and drag both move a piece; illegal moves are refused and the piece goes back
- [x] Play the opponent's first move automatically (the stored position is from before the opponent's move)
  - Done when: the puzzle opens with the board turned to the solver's side and the opponent's move is played and highlighted
- [x] Check each move against the solution, and let the app make the opponent's replies
  - Done when: a correct move is followed by the opponent's reply; a wrong move is marked, then taken back so the player can try again from the same position
- [x] Accept any checkmate on the last move, even if it differs from the stored solution, like Lichess does
  - Done when: a unit test with a puzzle whose final move has two mating moves accepts both
  - **Decided (confirmed 2026-12-08)**: any checkmate by the solver ends the puzzle as solved, at whichever move it comes (a mate ends the game, and Lichess does the same)
- [x] Pawn promotion choice
  - Done when: promoting shows a choice of queen, rook, bishop and knight; promoting to the wrong piece counts as a wrong move
- [x] Flip the board
- [x] Show or hide board coordinates
  - **Decided**: shown by default
- [x] Piece animations
  - **Decided**: on by default
- [x] Work offline
  - Done when: the app works in flight mode from the first launch
- [x] Until the rating system exists, pick random puzzles rated 1,400–1,600

## v0.2.0 Rating system

- [x] Rating system
  - **Decided**: Glicko-2, like Lichess, so it matches the puzzle ratings in the database
  - **Decided**: a new player starts at 1500
  - **Decided**: new player's rating deviation 350, volatility 0.06, τ 0.5 (the standard Glicko-2 values), and the deviation never goes below 50. Update the rating after every puzzle. The puzzle's own rating and deviation from the database are used as the opponent's, and puzzle ratings never change
  - **Decided (confirmed 2026-12-08)**: the deviation never goes above 350 either, the value a new player starts with
  - **Decided (confirmed 2026-12-08)**: the rating is shown with a "?" (for example "1523?") while its deviation is 110 or more
  - Done when: unit tests reproduce the worked example in Glickman's Glicko-2 paper, and a win, a draw and a loss each move the rating the right way
- [x] Result of each puzzle
  - **Decided**: only the first try counts. A wrong move is a loss for rating; the player can keep trying to finish the puzzle, but that doesn't change the rating again
  - **Decided**: solving with a hint counts as a draw (Glicko-2 result 0.5). "Show solution" counts as a loss
  - **Decided**: the worst thing that happened on the first try decides: a wrong move or "show solution" is a loss, otherwise a hint is a draw, otherwise it's a win
- [x] Hint button and "show solution"
  - **Decided**: the hint highlights the piece to move
  - **Decided (confirmed 2026-12-08)**: "show solution" plays one move every 800 ms
  - Done when: "show solution" plays the remaining moves one by one on the board
- [x] Pick the next puzzle using the player's rating
  - **Decided**: a random puzzle the player hasn't seen, rated within 100 of the player's rating; if none is left, widen by 100 at a time
  - Done when: a unit test shows no puzzle is ever repeated, and picked puzzles stay near the rating
- [x] Store completed puzzles
  - Number of tries each puzzle took. **Decided**: a wrong move is taken back and the player continues from that position; tries = wrong moves + 1
  - Player's rating after each puzzle (for the rating graph)
  - Date and time each puzzle was completed
  - Also store: the result (win, draw or loss), whether a hint or the solution was used, and how the puzzle was picked (rated, theme, review)
  - Done when: the progress database keeps all of this after the app is closed and opened again

## v0.3.0 More ways to practise

- [x] Pick puzzles by theme (forks, pins, mate in 2 and so on) or by opening
  - **Decided**: themes in groups (tactics, mates, endgames, game phases and so on) and openings grouped by family, with a search box. Theme and opening puzzles are picked near the player's rating and count for rating like normal puzzles
  - **Decided (confirmed 2026-12-08)**: opening names are shown without accents, as in the Lichess data (for example "Grunfeld Defense")
  - Done when: every theme and opening in the starter set appears in a group, and picking one gives only puzzles with that tag
- [x] Revisit puzzles you failed
  - **Decided**: a puzzle leaves the review list after one correct solve. Review puzzles don't change the player's rating
  - **Decided (confirmed 2026-12-08)**: a hint-assisted solve also takes a puzzle off the review list
  - [x] A setting to turn reviews of failed puzzles off (**Decided**)
    - **Decided (confirmed 2026-12-08)**: on by default. While it's off, the app doesn't offer review puzzles or show the review list, but failed puzzles are still recorded, so turning it back on brings them all back
    - Done when: with reviews off, no review puzzle or review button appears anywhere; turning it back on shows the puzzles failed in the meantime

## v0.4.0 Statistics screen

- [x] Graph of the player's rating
  - [x] A choice of what runs along the bottom of the graph: puzzles or dates (**Decided**, asked for on 2026-12-08)
    - **Proposed**: puzzles are shown first, as built in v0.4.0 (every puzzle gets the same room, so busy days don't bunch up), and the choice is remembered
    - **Proposed**: two buttons above the graph, "Puzzles" and "Dates". With dates, the labels are round dates (days, Mondays, first days of months or years, whichever gives up to about four or five that fit without overlapping) in the phone's language and time zone. Puzzles all done on one day get one label for that day; the starting rating sits at the first puzzle's time
    - Done when: switching redraws the graph straight away; with dates, each point sits at the time its puzzle was completed and the axis shows dates
  - **Proposed**: review puzzles are left out of the graph (they never change the rating)
- [x] Number of puzzles completed
- [x] Puzzles done today, this week and this month
  - **Decided (confirmed 2026-12-08)**: weeks start on Monday (ISO weeks), and review puzzles count as puzzles done
- [x] Save the daily, weekly and monthly counts so they can be used later
  - **Decided (confirmed 2026-12-08)**: the counts are saved for the phone's current time zone. If the phone moves to another time zone, they are rebuilt from the puzzles done, so past puzzles are then counted by the new zone's days (the same as the live numbers on the screen)
- [x] Success rate per theme, to show strengths and weaknesses
  - **Decided**: only themes with at least 10 puzzles done are shown, so a few puzzles don't give a misleading rate
  - **Decided (confirmed 2026-12-08)**: a success is a clean win: solved on the first try without a hint. Review puzzles are left out of the rates
- [x] Longest streak, and average tries per puzzle
  - **Decided**: a streak is puzzles solved in a row on the first try (wins). A hint solve, a wrong move or "show solution" breaks it; review puzzles don't count either way. Also show the current streak
  - **Decided (confirmed 2026-12-08)**: review puzzles are left out of the average tries
- Done when: unit tests check each number against a made-up history of puzzles, including weeks that cross into a new month or year

## v0.5.0 Stockfish analysis

- [x] A way to analyze puzzles afterward with Stockfish
  - **Decided**: Stockfish runs on the phone inside the app (works offline, shows best moves and evaluation)
  - **Decided (confirmed 2026-12-08)**: the analysis board opens on the position the player first saw (after the opponent's first move)
  - **Decided (confirmed 2026-12-08)**: an "Analyse with Stockfish" button appears once a puzzle is finished (solved, or its solution shown). The analysis board is turned to the player's side, and can step back to the position before the opponent's move. Analysing never changes the rating or the recorded attempt
  - **Decided (confirmed 2026-12-08)**: Stockfish runs with 2 threads and 64 MB of hash, and each search stops at depth 22
  - **Decided (confirmed 2026-12-08)**: the engine settings never go above 4 threads and 128 MB, and only the best line is shown. Depth 22 takes about 4 seconds on the emulator (not measured on a phone), and a fixed depth means an engine left alone stops by itself. It runs only while the analysis screen is on screen: leaving it, or pressing Home, quits it
  - **Decided (confirmed 2026-12-08)**: a forced mate is shown as "Mate in 3 for White" or "for Black"
  - **Decided (confirmed 2026-12-08)**: the evaluation is from White's point of view: pawns to one decimal (`+1.2`), and an evaluation bar beside the board with White's share at White's end
  - **Decided (confirmed 2026-12-08)**: moves the player makes on the board form one side line at a time
  - **Decided (confirmed 2026-12-08)**: a new move in the middle of the side line cuts it there, as on Lichess; "Back to the puzzle line" drops it. Either side may be moved, whichever is to move
  - **Decided (2026-12-09)**: the app is licensed under the GNU General Public License, version 3 or later (SPDX `GPL-3.0-or-later`: "either version 3 of the License, or (at your option) any later version"). Stockfish is GPLv3, so a published app has to be GPL anyway. Every component that ships was checked as compatible with GPL-3.0-or-later: Stockfish (GPLv3 or later), cburnett (GPLv2 or later), chessnut, chesslib, Commons Lang, AndroidSVG, AndroidX, Compose and Kotlin (Apache 2.0), fantasy and celtic (MIT), rhosgfx, the sounds and the puzzles (CC0). `LICENSE` at the root is the GPLv3 text, and Settings > About and licences states the app's licence, its copyright line and source address, and opens the full text
  - **Proposed**: the copyright line is "Copyright (C) 2026 Osu87"
  - **Proposed**: the source address shown is https://github.com/Osu87/Chess-puzzle-app. The owner made that repository public on 2026-12-09, so the source is offered there
  - Done when: after a puzzle, the analysis board shows the evaluation and best line, and the player can step through moves and try their own

## v0.6.0 Customization and feel

- [x] Board: about 6–8 preset themes (brown, blue, green, grey, wood textures and so on) (**Decided**)
  - **Proposed**: seven themes: brown (the default), wood, blue, green, grey, purple and teal. The wood look (maple and walnut planks with grain) is drawn in code, so it needs no image or licence. Each theme has its own highlight and coordinate colours, chosen so the last move, selection, legal moves, hint and check stay easy to see on it (a unit test checks the contrast)
- [x] Pieces: around 5 openly licensed sets used by Lichess (e.g. cburnett, merida, alpha, california, staunty) (**Decided**)
  - **Owner only**: approve each set's licence before it's included. The AI lists each licence and what it requires (for example credit in an About screen)
  - **Decided** (approved 2026-12-08): cburnett (GPLv2+), chessnut (Apache 2.0), rhosgfx (CC0), fantasy and celtic (both MIT). Left out: alpha, california and staunty are non-commercial only, and merida's GPL could not be traced to its author. The About screen credits each set and carries the GPL, Apache 2.0 and MIT texts
  - Done: all five sets can be picked in Settings, each shown with a white knight and a black queen. Settings > About and licences lists each set's author, licence and credit (Maurizio Monge for fantasy and celtic, with a link to RhosGFX's itch.io page), the puzzle database (CC0), Stockfish 19 (GPL v3 or later, with its source link), the sounds and the libraries, and opens every full licence text. The GPLv3 text (`assets/licenses/GPL-3.0.txt`) is the FSF's, unchanged. The app's own licence was added once the owner decided it (2026-12-09, see v0.5.0)
- [x] App background and UI: light, dark or follow the phone setting, plus a choice of accent colours, and optionally the Android 12+ wallpaper colours (Material You) (**Decided**)
  - **Proposed**: follow the phone by default; five accent colours (green, matching the launcher icon and the default, blue, purple, orange, red); wallpaper colours off by default, and the switch is shown only on Android 12 and later
- [x] Move sounds and vibration
  - **Decided**: openly licensed wooden piece sounds. Sounds and vibration are off by default
  - **Owner only**: approve the sound licence, as for the pieces
  - **Decided** (approved 2026-12-08): "Chess Puzzle Blitz SFX" by el_boss on Freesound (CC0): Piece Placement for moves and Piece Capture for captures. Lichess's standard sounds have no licence, so they are not used
  - **Proposed**: sounds and vibration each have their own switch. Every move shown on the puzzle and analysis boards sounds (the capture sound for captures, en passant included); a new puzzle, a move taken back and stepping back through the moves are silent. The vibration is Android's haptic feedback, which needs no extra permission and follows the phone's touch-vibration setting
  - **Owner only**: listen to the sounds and feel the vibration on your phone (the emulator has neither)
- Done when: every setting is kept after the app restarts, and changing one updates the board straight away
  - Done: checked by instrumented tests (a fresh repository on the same file, recreating the activity, the puzzle, analysis and preview boards changing at once) and by hand on the emulator after a force-stop

## v0.7.0 Backups

- [x] Android Auto Backup: progress is copied to Google Drive automatically and restored on a new phone (leave the puzzle database out)
  - Done when: `adb shell bmgr` backup and restore on an emulator brings the progress back
  - **Proposed**: Auto Backup and moving to a new phone take only the progress database and the settings; everything else (the puzzle database, the import safety copy, caches) is left out and rebuilt
  - Checked on the emulator with the local transport (2026-12-08): back up, clear the app's data, restore; and uninstall, reinstall (restored at install). Rating, every attempt and the settings came back, and the puzzle database was copied again from the assets
  - **Owner only**: a real backup to Google Drive and a restore on a new phone, which need a Google account
- [x] Export and import: a button to save progress to a file, and to load it back in
  - **Decided**: keep both backup methods. The export file is JSON, so it is readable
  - **Decided**: the file has a format version number, so older exports still load. Importing asks first, saves the current progress to a safety-copy file, then replaces the progress with the imported file
  - **Proposed**: Settings > Backup has "Save progress to a file" and "Load progress from a file" (the phone's own file picker, so no storage permission). The file also holds the settings, and loading puts them back too; the question before loading says so
  - **Proposed**: the safety copy is one file in the app's private storage (`files/backups/before-import.json`), replaced at each load and left out of Auto Backup. Settings then offers "Put back the progress from before the last load" (which asks first too)
  - **Proposed**: the picker offers every file, not only `.json` ones (files from cloud storage are often not marked as JSON); a file that isn't an export gets a clear message and changes nothing
  - Done when: export, clear the app's data, import, and every statistic matches

## v0.8.0 Downloadable puzzle packs

- [x] Optional extra puzzle packs to download in the app
  - **Decided**: the starter set stays in the app; packs add more puzzles
  - **Decided (2026-12-09)**: the packs are hosted in the app's own GitHub repository, which the owner made public for it. Ten packs are published (`more-1` to `more-10`, 1,883,065 puzzles, 185 MB to download)
  - **Proposed**: the packs sit on a separate `packs` branch of that repository (not on `main`, not in a Release) and are read through raw.githubusercontent.com: the index is https://raw.githubusercontent.com/Osu87/Chess-puzzle-app/packs/packs.json, with the pack files next to it
  - **Proposed**: that address is built into every build through `packIndexUrl` in `gradle.properties`; `-PpackIndexUrl=...` replaces it for one build. Tests never use it: they set their own source
  - Done when: a pack downloads, its puzzles are picked like the others, and the app still works offline afterward
  - Done: checked on the emulator (2026-12-08) with `more-1` served from the PC: downloaded with progress, 5 of the next 12 rated puzzles came from it, and in flight mode after a restart the app kept working, pack puzzles included (rated, and one opened from the review list). Instrumented tests download from a server inside the test: a good pack, a wrong checksum, a file larger than listed, not gzip, a cancelled download, a pack for a newer app, no space, a damaged or missing index, an update, deleting, and reopening after a restart
  - Done (2026-12-09): checked on the emulator against the real address, with the app's data cleared: the ten packs listed with their sizes and counts, `more-10` downloaded with progress (the host sends a Content-Length; the app doesn't use it, and a test without one found that the last progress report could be missed, now fixed), a cancelled download left nothing behind, rated puzzles then came from the pack too, and in flight mode after a restart the app kept working, pack puzzles included, while the Packs screen said there is no connection, with "Try again"
  - **Proposed**: Settings > Puzzle packs lists each pack with its size (download and on the phone), number of puzzles, rating range and status, with Download, Update, Delete and Cancel. One download at a time; it carries on if the player leaves the screen. Deleting asks first
  - **Proposed**: the app uses the network only when the Packs screen opens, on "Try again", and to download a pack; nothing is checked in the background. INTERNET is the only permission. Release builds use HTTPS only; debug builds also allow HTTP, for a test server
  - **Proposed**: a pack file listed in the index may be on another host than the index (an absolute URL in `file`), as GitHub Releases needs (its downloads redirect elsewhere); a relative `file` stays on the index's host
  - **Proposed**: a download is checked before it is used: its size must not pass the index's, the unpacked SHA-256 and size must match, and the file must open read-only as that pack in a schema this app reads. At least the pack's size plus 20 MB must be free first
  - **Proposed**: an installed pack is one file, `noBackupFilesDir/puzzles/packs/<id>.<sha256>.sqlite`, renamed into place in one step; partial downloads and old versions are removed at the next start. A pack file that can't be opened at start is deleted (it can be downloaded again)
  - **Proposed**: when a pack is deleted, or missing after a restore from backup (packs are not backed up), its puzzles stay in the history, statistics and rating graph and stay seen, so they are never offered again even after downloading it once more. They stay on the review list, marked "Not on this phone", and can't be opened there until the pack is back. The analysis of such a puzzle says it can't be found
  - **Proposed**: a puzzle that is in two sources is offered once (ids are merged); random picks are spread over the sources by how many puzzles each has in the range, so every puzzle has the same chance
  - **Proposed**: debug builds have a "Test pack source" field on the Packs screen; it is kept in its own file, outside Auto Backup and the export file

## v1.0.0 Ready for daily use

- [ ] **Owner only**: use the app on your phone for a while and list anything that feels wrong
- [ ] Fix what that turns up
  - [x] Show the player's current rating on the puzzle screen while solving (**Decided**, asked for on 2026-12-17)
    - Today the rating appears there only after a puzzle is finished, in the result line
    - **Proposed**: one line near the board, "Your rating: 1614", written as on Home (with "?" while the rating is still provisional). It is there from the start of the puzzle, on rated, theme and review puzzles alike, and changes to the new rating as soon as the puzzle is finished; the result line keeps showing the change
    - **Proposed**: the line is the first one under the board (beside it in landscape), above the status. It changes the moment the result is written, which for a loss is the first wrong move or "Show solution", not only at the end. The result line now gives only the result and the change ("Win +8"; on a review puzzle "Win · Review: your rating stays the same"), so the new rating is said once, on the rating line
    - Done when: the rating is on screen for the whole puzzle, matches the one on Home, and updates straight after a rated puzzle ends without leaving the screen
    - Done (2026-12-17): checked on the emulator: "Your rating: 1500?" before the first move, "1276?" straight after showing the solution, the same as Home afterwards
  - [x] A "Previous puzzle" button on the puzzle screen (**Decided**, asked for on 2026-12-17)
    - **Proposed**: it opens the puzzle done before the one on screen, as it ended: the final position with its result, the moves to step through and "Analyse with Stockfish". Looking at it is not a new attempt: it adds nothing to the history and never changes the rating
    - **Proposed**: pressing it again goes further back through the puzzles done, and "Next puzzle" comes forward again. A puzzle left unfinished to look back is kept as it was and is the one "Next puzzle" returns to; leaving it this way does not count as a try
    - **Proposed**: the button is off when there is no earlier puzzle, and when the earlier puzzle is from a pack that is no longer on the phone
    - Done when: from a new puzzle, "Previous puzzle" shows the last finished puzzle with its result, "Next puzzle" returns to the same unfinished puzzle, and the rating and the history are unchanged afterwards
    - **Proposed**: an attempt keeps no record of the player's own moves, so an earlier puzzle opens at the end of its stored line (a puzzle solved with another mate, or left after a loss, shows the stored ending too), with "An earlier puzzle, as it ended", its result as stored ("Result: Win", "Result: Loss (solution shown)") and no rating change. «, ‹, › and » under it step through the line, the opponent's first move included
    - **Proposed**: each attempt is one step back, so a puzzle done twice (a review) comes up twice. The puzzle on screen's own attempt, once it has one, is skipped, so "Previous puzzle" from a finished puzzle opens the one before it. A puzzle whose pack is gone turns the button off even if older ones are on the phone
    - **Proposed**: the buttons under the board are now "Previous puzzle", "Flip board" and "Next puzzle" in one row. While looking back, a step the puzzle left behind was waiting for (the opponent's move, taking back a wrong move, the rest of a solution being shown) still happens, unseen, and its writes go on as before
    - Done (2026-12-17): checked on the emulator with the made-up history: three steps back (a win, then two losses with the solution shown), "Analyse with Stockfish" from one, then "Next puzzle" three times returned to the same unfinished puzzle, pixel for pixel, with the rating unchanged
  - [x] A choice of where the empty space on the screen goes: at the bottom, at the top, or split so the board is centred (**Decided**, asked for on 2026-12-17)
    - Today the board sits at the top of the screen with its buttons under it, and what is left over is empty space at the bottom
    - **Proposed**: a setting under Settings > Board, "Board position: top / centre / bottom", top by default (as now, with the empty space at the bottom). Centre puts the board and its buttons together in the middle, with the same space above and below. Bottom moves them down against the bottom edge, with the empty space at the top, so they are easier to reach with a thumb. The board stays above its buttons in all three
    - **Proposed**: it applies to the puzzle screen and the analysis screen. It changes nothing in landscape, or when the content is taller than the screen and scrolls (a small screen or large text)
    - Done when: each of the three choices puts the free space where it says on both screens and nothing is cut off; the change shows straight away and is kept after the app restarts
    - **Proposed**: stored as `board_position` with the values `top`, `centre` and `bottom`, which never change; an export file from before has no value, and loading it leaves the setting as it is (the default on a new phone). The choice is three buttons in a row, with a line saying it applies only when the phone is upright
    - **Proposed**: at the centre or the bottom, the part under the board never gets shorter while the screen is open (it is kept at the tallest it has been), so the board doesn't jump each time a line of text or a button comes or goes. It moves up once, the first time the text under it is taller than before (at the end of the first puzzle), and then stays. On the analysis screen at the centre or bottom, the panel takes only the room it needs instead of reaching down to the bottom edge
    - Done (2026-12-17): checked on the emulator: top as before, centre and bottom on the puzzle screen and bottom on the analysis screen, the choice kept after closing and restarting the app
  - [x] Draw temporary arrows on the board to picture moves (**Decided**, asked for on 2026-12-17)
    - **Decided**: to draw an arrow the player first holds the piece down, or double-taps it, and then moves; a setting chooses which of these starts an arrow: hold, double tap, or both
    - **Proposed**: after the hold or the double tap, the next drag from that piece, or the next tap on a square, draws an arrow from the piece's square to that square instead of playing a move. A plain tap or an immediate drag still moves the piece exactly as before
    - **Proposed**: an arrow can start from any piece of either colour and point at any square, legal move or not, so replies and plans can be drawn too. Arrows are straight, see-through and drawn over the pieces, in a colour that shows on every board theme
    - **Proposed**: arrows are temporary: drawing the same arrow again removes it, and all of them go when a move is played on the board or another puzzle opens. They are never saved, and drawing one is not a move or a try and never affects the result or the rating
    - **Proposed**: they work on the puzzle board and the analysis board. The setting is under Settings > Board, "Draw arrows with: hold / double tap / both", both by default; there is no "off" choice
    - Done when: with each of the three settings, the chosen gesture draws an arrow and the other one does not; tapping and dragging still move pieces as before; arrows disappear when a move is played or the puzzle changes; the setting is kept after the app restarts
    - **Proposed**: a hold is a press kept still for the phone's long-press time (a press that moves before then is a drag, as before); a double tap is a second tap on the same piece going down within the phone's double-tap time of the first one coming up. Nothing waits for a second tap: the first does what a tap does at once (select or let go), and the second then starts the arrow instead. With "hold" only, a second tap does what it always did, and with "double tap" only a long press is a plain press
    - **Proposed**: once started, the piece's square gets a ring in the arrow colour and, if Vibration is on, the phone gives the long-press tick. The next touch draws the arrow to the square where it ends: a tap there, or a drag, which may start anywhere (not only on the piece). The hold itself may go on as a drag, with the arrow following the finger; letting go on the piece's own square leaves it ready for the next tap or drag. Tapping the ringed piece again, or letting go off the board, backs out
    - **Proposed**: arrows belong to the position on screen: they all go whenever it changes, for whatever reason (the player's move, the opponent's reply, a wrong move taken back, a step through the moves on the analysis board or while looking back, a new puzzle). A hint and turning the board round keep them; they turn with the board. A board that takes no moves (a finished puzzle, the opponent to move) still takes arrows; the Settings preview, Home and lists take none
    - **Proposed**: the colour is a see-through deep green (as on Lichess), and orange on the green and teal boards, where green would sink in; drawn over the pieces, under a piece that is sliding or dragged
    - **Proposed**: stored as `arrow_gesture` with the values `hold`, `double_tap` and `both`, which never change; an export file from before has no value, and loading it leaves the setting as it is. The choice is three buttons in a row, with a line saying how to draw and remove an arrow
    - Done (2026-12-17): checked on the emulator with `adb shell input`: holds (also going on as a drag), double taps, tap-tap and drag moves, a wrong move clearing the arrows, arrows on the analysis board, on the brown, grey and green boards in light and dark mode, and "hold" only and "double tap" only each ignoring the other gesture. The feel of the timings with a real finger is the owner's to try on the phone

## Versions

- [ ] Tag each milestone (e.g. `v0.1.0`) so it shows under Releases on GitHub
  - **Decided**: tag at milestones as listed above, and `v1.0.0` when it's ready for daily use. Bug fixes get `v0.1.1` and so on
