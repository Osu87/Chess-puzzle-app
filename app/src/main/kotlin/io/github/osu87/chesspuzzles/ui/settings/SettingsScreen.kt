package io.github.osu87.chesspuzzles.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.data.settings.AccentColor
import io.github.osu87.chesspuzzles.data.settings.ArrowGesture
import io.github.osu87.chesspuzzles.data.settings.BoardPlacement
import io.github.osu87.chesspuzzles.data.settings.SettingChange
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.data.settings.ThemeMode
import io.github.osu87.chesspuzzles.ui.board.BoardHighlights
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.BoardTheme
import io.github.osu87.chesspuzzles.ui.board.BoardThemeSwatch
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.ChessBoard
import io.github.osu87.chesspuzzles.ui.board.Piece
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import io.github.osu87.chesspuzzles.ui.board.PieceType
import io.github.osu87.chesspuzzles.ui.board.Square
import io.github.osu87.chesspuzzles.ui.board.SvgPieceSet
import io.github.osu87.chesspuzzles.ui.theme.accentSwatch
import io.github.osu87.chesspuzzles.ui.theme.dynamicColorAvailable
import kotlinx.coroutines.launch

/** Test tags of the settings screen's parts. */
object SettingsTestTags {
    const val Coordinates = "settings-coordinates"
    const val Animations = "settings-animations"
    const val Reviews = "settings-reviews"
    const val Preview = "settings-preview"
    const val DynamicColor = "settings-dynamic-color"
    const val Sounds = "settings-sounds"
    const val Vibration = "settings-vibration"
    const val About = "settings-about"
    const val Packs = "settings-packs"
    const val BoardDemo = "settings-board-demo"
    const val SeedHistory = "settings-seed-history"
    const val SeedHistoryConfirm = "settings-seed-history-confirm"
    fun boardTheme(id: String) = "settings-board-theme-$id"
    fun pieceSet(id: String) = "settings-pieces-$id"
    fun mode(mode: ThemeMode) = "settings-mode-${mode.key}"
    fun boardPosition(placement: BoardPlacement) = "settings-board-position-${placement.key}"
    fun arrowGesture(gesture: ArrowGesture) = "settings-arrows-${gesture.key}"
    fun accent(accent: AccentColor) = "settings-accent-${accent.key}"
}

/**
 * The settings. Each change is saved at once, and every board (the preview here included) follows it.
 *
 * @param onChange saves one change
 * @param onAbout opens the About screen
 * @param onPacks Opens the puzzle packs, or null to leave the button out.
 * @param onBoardDemo Opens the board demo, or null to leave it out (release builds).
 * @param onSeedHistory Replaces all progress with a made-up history, after asking; null to leave
 *   it out (release builds).
 * @param backup The backup part (export and import, see [BackupSection]); null to leave it out.
 */
@Composable
fun SettingsScreen(
    settings: Settings,
    onChange: (SettingChange) -> Unit,
    onAbout: () -> Unit,
    onBoardDemo: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onSeedHistory: (suspend () -> Unit)? = null,
    backup: (@Composable () -> Unit)? = null,
    onPacks: (() -> Unit)? = null,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            SectionHeading(R.string.settings_section_board)
            PreviewBoard(settings)
            Label(R.string.settings_board_theme)
            BoardThemePicker(settings.boardThemeId) { onChange(SettingChange.BoardTheme(it)) }
            Label(R.string.settings_pieces)
            PieceSetPicker(settings) { onChange(SettingChange.PieceSet(it)) }
            SettingSwitch(
                label = stringResource(R.string.settings_coordinates),
                checked = settings.showCoordinates,
                onChange = { onChange(SettingChange.ShowCoordinates(it)) },
                tag = SettingsTestTags.Coordinates,
            )
            SettingSwitch(
                label = stringResource(R.string.settings_animations),
                checked = settings.animatePieces,
                onChange = { onChange(SettingChange.AnimatePieces(it)) },
                tag = SettingsTestTags.Animations,
            )
            Label(R.string.settings_board_position)
            BoardPositionPicker(settings.boardPlacement) { onChange(SettingChange.BoardPosition(it)) }
            Text(
                stringResource(R.string.settings_board_position_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Label(R.string.settings_arrows)
            ArrowGesturePicker(settings.arrowGesture) { onChange(SettingChange.DrawArrowsWith(it)) }
            Text(
                stringResource(R.string.settings_arrows_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            SectionHeading(R.string.settings_section_appearance)
            Label(R.string.settings_mode)
            ModePicker(settings.themeMode) { onChange(SettingChange.Mode(it)) }
            Label(R.string.settings_accent)
            val dynamicOn = settings.dynamicColor && dynamicColorAvailable()
            AccentPicker(settings.accent, enabled = !dynamicOn) { onChange(SettingChange.Accent(it)) }
            // Material You needs Android 12: before that the switch is not offered at all.
            if (dynamicColorAvailable()) {
                SettingSwitch(
                    label = stringResource(R.string.settings_dynamic_color),
                    detail = stringResource(R.string.settings_dynamic_color_detail),
                    checked = settings.dynamicColor,
                    onChange = { onChange(SettingChange.DynamicColor(it)) },
                    tag = SettingsTestTags.DynamicColor,
                )
            }

            SectionHeading(R.string.settings_section_feedback)
            SettingSwitch(
                label = stringResource(R.string.settings_sounds),
                detail = stringResource(R.string.settings_sounds_detail),
                checked = settings.sounds,
                onChange = { onChange(SettingChange.Sounds(it)) },
                tag = SettingsTestTags.Sounds,
            )
            SettingSwitch(
                label = stringResource(R.string.settings_vibration),
                detail = stringResource(R.string.settings_vibration_detail),
                checked = settings.vibration,
                onChange = { onChange(SettingChange.Vibration(it)) },
                tag = SettingsTestTags.Vibration,
            )

            SectionHeading(R.string.settings_section_puzzles)
            SettingSwitch(
                label = stringResource(R.string.settings_reviews),
                detail = stringResource(R.string.settings_reviews_detail),
                checked = settings.reviewsEnabled,
                onChange = { onChange(SettingChange.ReviewsEnabled(it)) },
                tag = SettingsTestTags.Reviews,
            )
            if (onPacks != null) {
                OutlinedButton(
                    onClick = onPacks,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag(SettingsTestTags.Packs),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.settings_packs))
                        Text(
                            stringResource(R.string.settings_packs_detail),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            if (backup != null) {
                SectionHeading(R.string.settings_section_backup)
                backup()
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            OutlinedButton(
                onClick = onAbout,
                modifier = Modifier.fillMaxWidth().testTag(SettingsTestTags.About),
            ) { Text(stringResource(R.string.settings_about)) }
            if (onBoardDemo != null) {
                OutlinedButton(
                    onClick = onBoardDemo,
                    modifier = Modifier.padding(top = 12.dp).testTag(SettingsTestTags.BoardDemo),
                ) { Text(stringResource(R.string.settings_board_demo)) }
            }
            if (onSeedHistory != null) SeedHistoryButton(onSeedHistory)
        }
    }
}

/** A position that shows the highlights: the last move (a capture) and a king in check. */
private val PreviewPosition = BoardPosition.fromFen("r1bqkb1r/pppp1Qpp/2n2n2/4p3/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 0 4")
private val PreviewHighlights = BoardHighlights(lastMove = BoardMove(Square("h5"), Square("f7")), check = Square("e8"))

/** A board in the chosen theme and pieces, which changes as soon as either does. */
@Composable
private fun PreviewBoard(settings: Settings) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 280.dp).fillMaxWidth().testTag(SettingsTestTags.Preview)) {
            ChessBoard(
                position = PreviewPosition,
                modifier = Modifier.fillMaxWidth(),
                highlights = PreviewHighlights,
                showCoordinates = settings.showCoordinates,
                animate = false,
                pieceSet = settings.pieceSet(),
                theme = settings.boardTheme(),
            )
        }
    }
}

@StringRes
fun boardThemeName(id: String): Int = when (id) {
    "wood" -> R.string.board_theme_wood
    "blue" -> R.string.board_theme_blue
    "green" -> R.string.board_theme_green
    "grey" -> R.string.board_theme_grey
    "purple" -> R.string.board_theme_purple
    "teal" -> R.string.board_theme_teal
    else -> R.string.board_theme_brown
}

@Composable
private fun BoardThemePicker(selectedId: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (theme in BoardThemes.all) {
            val name = stringResource(boardThemeName(theme.id))
            Choice(
                selected = theme.id == selectedId,
                onClick = { onPick(theme.id) },
                tag = SettingsTestTags.boardTheme(theme.id),
                label = name,
            ) {
                BoardThemeSwatch(theme, Modifier.size(52.dp))
            }
        }
    }
}

@Composable
private fun PieceSetPicker(settings: Settings, onPick: (String) -> Unit) {
    val context = LocalContext.current
    var names by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(context) {
        names = runCatching { PieceSetCatalog.load(context).sets.associate { it.id to it.name } }.getOrDefault(emptyMap())
    }
    val theme = settings.boardTheme()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (id in PieceSetCatalog.SHIPPED_IDS) {
            Choice(
                selected = id == settings.pieceSetId,
                onClick = { onPick(id) },
                tag = SettingsTestTags.pieceSet(id),
                label = names[id] ?: id.replaceFirstChar { it.uppercase() },
            ) {
                PieceSetSample(SvgPieceSet(id), theme)
            }
        }
    }
}

/** Two pieces of [set], a white knight and a black queen, on a light and a dark square. */
@Composable
private fun PieceSetSample(set: SvgPieceSet, theme: BoardTheme) {
    Row {
        for ((piece, light) in listOf(Piece(PieceColor.White, PieceType.Knight) to true, Piece(PieceColor.Black, PieceType.Queen) to false)) {
            Image(
                painter = set.painter(piece),
                contentDescription = null,
                modifier = Modifier
                    .size(32.dp)
                    .background(if (light) theme.lightSquare else theme.darkSquare),
            )
        }
    }
}

/** One option in a picker: a picture with its name under it, outlined while selected. */
@Composable
private fun Choice(
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    label: String,
    enabled: Boolean = true,
    picture: @Composable () -> Unit,
) {
    val outline = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .border(BorderStroke(if (selected) 3.dp else 1.dp, outline), RoundedCornerShape(10.dp))
            .padding(6.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .testTag(tag),
    ) {
        picture()
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ModePicker(selected: ThemeMode, onPick: (ThemeMode) -> Unit) {
    val modes = listOf(
        ThemeMode.System to R.string.settings_mode_system,
        ThemeMode.Light to R.string.settings_mode_light,
        ThemeMode.Dark to R.string.settings_mode_dark,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        for ((index, entry) in modes.withIndex()) {
            val (mode, label) = entry
            SegmentedButton(
                selected = mode == selected,
                onClick = { onPick(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                modifier = Modifier.testTag(SettingsTestTags.mode(mode)),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun BoardPositionPicker(selected: BoardPlacement, onPick: (BoardPlacement) -> Unit) {
    val choices = listOf(
        BoardPlacement.Top to R.string.settings_board_position_top,
        BoardPlacement.Centre to R.string.settings_board_position_centre,
        BoardPlacement.Bottom to R.string.settings_board_position_bottom,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        for ((index, entry) in choices.withIndex()) {
            val (placement, label) = entry
            SegmentedButton(
                selected = placement == selected,
                onClick = { onPick(placement) },
                shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                modifier = Modifier.testTag(SettingsTestTags.boardPosition(placement)),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun ArrowGesturePicker(selected: ArrowGesture, onPick: (ArrowGesture) -> Unit) {
    val choices = listOf(
        ArrowGesture.Hold to R.string.settings_arrows_hold,
        ArrowGesture.DoubleTap to R.string.settings_arrows_double_tap,
        ArrowGesture.Both to R.string.settings_arrows_both,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        for ((index, entry) in choices.withIndex()) {
            val (gesture, label) = entry
            SegmentedButton(
                selected = gesture == selected,
                onClick = { onPick(gesture) },
                shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                modifier = Modifier.testTag(SettingsTestTags.arrowGesture(gesture)),
            ) { Text(stringResource(label)) }
        }
    }
}

@StringRes
private fun accentName(accent: AccentColor): Int = when (accent) {
    AccentColor.Green -> R.string.accent_green
    AccentColor.Blue -> R.string.accent_blue
    AccentColor.Purple -> R.string.accent_purple
    AccentColor.Orange -> R.string.accent_orange
    AccentColor.Red -> R.string.accent_red
}

@Composable
private fun AccentPicker(selected: AccentColor, enabled: Boolean, onPick: (AccentColor) -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminanceBelowHalf()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (accent in AccentColor.entries) {
            val name = stringResource(accentName(accent))
            Choice(
                selected = accent == selected,
                onClick = { onPick(accent) },
                tag = SettingsTestTags.accent(accent),
                label = name,
                enabled = enabled,
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accentSwatch(accent, dark))
                        .semantics { contentDescription = name },
                )
            }
        }
    }
    if (!enabled) {
        Text(
            stringResource(R.string.settings_accent_dynamic),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun androidx.compose.ui.graphics.Color.luminanceBelowHalf(): Boolean =
    (0.2126f * red + 0.7152f * green + 0.0722f * blue) < 0.5f

@Composable
private fun SectionHeading(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun Label(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
    )
}

/** Debug builds only: asks, then replaces the progress with a made-up history. */
@Composable
private fun SeedHistoryButton(onSeedHistory: suspend () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    OutlinedButton(
        onClick = { asking = true },
        modifier = Modifier.padding(top = 12.dp).testTag(SettingsTestTags.SeedHistory),
    ) { Text(stringResource(if (done) R.string.settings_seed_history_done else R.string.settings_seed_history)) }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            text = { Text(stringResource(R.string.settings_seed_history_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        scope.launch {
                            onSeedHistory()
                            done = true
                        }
                    },
                    modifier = Modifier.testTag(SettingsTestTags.SeedHistoryConfirm),
                ) { Text(stringResource(R.string.settings_seed_history_go)) }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) { Text(stringResource(R.string.settings_seed_history_cancel)) }
            },
        )
    }
}

@Composable
private fun SettingSwitch(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    tag: String,
    detail: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .testTag(tag)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
