package io.github.osu87.chesspuzzles.ui.about

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.osu87.chesspuzzles.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Test tags of the About and licence screens. */
object AboutTestTags {
    const val Screen = "about-screen"
    const val Version = "about-version"
    const val LicenseText = "license-text"
    const val AppLicense = "about-app-license"
    const val AppLicenseOpen = "about-app-license-open"
    const val AppSource = "about-app-source"
    fun license(file: String) = "about-license-${file.substringAfterLast('/')}"
}

/**
 * The About screen: the app's name and version, its own licence ([AboutData.AppLicense]) with
 * the copyright line, a button to read the licence and the source address, then everything it
 * contains or uses with its author, credit and licence, and buttons that open each full licence
 * text.
 *
 * @param onLicense opens the licence text in this asset file
 */
@Composable
fun AboutScreen(versionName: String, onLicense: (file: String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var content by remember { mutableStateOf<AboutContent?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        try {
            content = AboutData.load(context)
        } catch (e: Exception) {
            Log.w("AboutScreen", "Could not read the credits", e)
            failed = true
        }
    }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .testTag(AboutTestTags.Screen),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.about_version, versionName),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag(AboutTestTags.Version),
            )
            Text(
                stringResource(R.string.about_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AppLicenseSection(onLicense)
            val shown = content
            if (shown == null) {
                if (failed) Text(stringResource(R.string.about_failed), color = MaterialTheme.colorScheme.error)
                return@Column
            }
            Section(stringResource(R.string.about_puzzles), shown.puzzles)
            Section(stringResource(R.string.about_engine), shown.engine)
            Section(stringResource(R.string.about_pieces), shown.pieceSets)
            Section(stringResource(R.string.about_sounds), shown.sounds)
            Section(stringResource(R.string.about_libraries), shown.libraries)

            Heading(stringResource(R.string.about_licenses))
            for (license in shown.licenses) {
                OutlinedButton(
                    onClick = { onLicense(license.file) },
                    modifier = Modifier.fillMaxWidth().testTag(AboutTestTags.license(license.file)),
                ) { Text(license.name) }
            }
        }
    }
}

/** The app's own licence, shown before anything is read, so it never depends on the index files. */
@Composable
private fun AppLicenseSection(onLicense: (file: String) -> Unit) {
    val license = AboutData.AppLicense
    Heading(stringResource(R.string.about_app_license_heading))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.testTag(AboutTestTags.AppLicense)) {
        Text(license.COPYRIGHT, style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.about_app_license, stringResource(R.string.app_name), license.NAME),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.about_app_warranty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Link(
            AboutLink(stringResource(R.string.about_app_source, AboutData.linkLabel(license.SOURCE_URL)), license.SOURCE_URL),
            Modifier.testTag(AboutTestTags.AppSource),
        )
        OutlinedButton(
            onClick = { onLicense(license.FILE) },
            modifier = Modifier.fillMaxWidth().testTag(AboutTestTags.AppLicenseOpen),
        ) { Text(stringResource(R.string.about_app_license_open)) }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp),
    )
}

@Composable
private fun Section(title: String, credits: List<AboutCredit>) {
    Heading(title)
    for ((index, credit) in credits.withIndex()) {
        if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Credit(credit)
    }
}

@Composable
private fun Credit(credit: AboutCredit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(credit.title, style = MaterialTheme.typography.titleSmall)
        for (line in credit.lines) Text(line, style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.about_license, credit.licenseName),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (link in credit.links) Link(link)
    }
}

/** A web address that opens in the browser. */
@Composable
private fun Link(link: AboutLink, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    Text(
        link.label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        textDecoration = TextDecoration.Underline,
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) {
                // Opens the browser. Needs no permission; a phone with no browser does nothing.
                try {
                    uriHandler.openUri(link.url)
                } catch (e: Exception) {
                    Log.w("AboutScreen", "No app to open ${link.url}", e)
                }
            }
            .padding(vertical = 8.dp),
    )
}

/** The full text of one licence, from the asset [file]. */
@Composable
fun LicenseScreen(file: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val missing = stringResource(R.string.about_license_missing)
    var text by remember(file) { mutableStateOf<String?>(null) }
    LaunchedEffect(file) {
        text = withContext(Dispatchers.IO) {
            runCatching { context.assets.open(file).bufferedReader().use { it.readText() } }.getOrNull()
        } ?: missing
    }
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(AboutData.licenseName(file), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 12.dp))
            SelectionContainer {
                Text(
                    text.orEmpty(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    softWrap = false,
                    modifier = Modifier.horizontalScroll(rememberScrollState()).testTag(AboutTestTags.LicenseText),
                )
            }
        }
    }
}
