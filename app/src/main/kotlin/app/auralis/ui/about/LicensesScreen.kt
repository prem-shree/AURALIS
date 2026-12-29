/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.about

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.component.ValueRow
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.ui.common.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** @property asset full licence text under `assets/licenses` */
private data class Credit(val title: String, val text: String, val asset: String)

/** Kept in step with THIRD_PARTY_NOTICES.md. */
private val credits = listOf(
    Credit("Auralis", "GNU General Public License v3.0", "GPL-3.0.txt"),
    Credit("LibrePods", "Copyright (C) 2025 LibrePods contributors. Protocol research, message layouts, gesture thresholds and the way to open the control channel. GPL-3.0-or-later.", "GPL-3.0.txt"),
    Credit("CAPod", "Copyright (C) darken and contributors. Protocol documentation from labelled captures. GPL-3.0.", "GPL-3.0.txt"),
    Credit("AndroidX, Jetpack Compose, Material 3", "Copyright The Android Open Source Project. Apache License 2.0.", "Apache-2.0.txt"),
    Credit("Kotlin, kotlinx.coroutines", "Copyright JetBrains s.r.o. and contributors. Apache License 2.0.", "Apache-2.0.txt"),
    Credit("Doto", "Copyright 2024 The Doto Project Authors. SIL Open Font License 1.1.", "OFL-Doto.txt"),
    Credit("Geist", "Copyright 2024 The Geist Project Authors. SIL Open Font License 1.1.", "OFL-Geist.txt"),
)

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val asset = opened
    if (asset != null) {
        LicenseText(asset) { opened = null }
        return
    }
    Screen(stringResource(R.string.about_licenses), onBack = onBack) {
        Text(stringResource(R.string.licenses_intro), style = AuralisTheme.type.body, color = AuralisTheme.colors.contentMuted, modifier = Modifier.padding(horizontal = 4.dp))
        Panel {
            credits.forEachIndexed { index, credit ->
                if (index > 0) RowDivider()
                ValueRow(credit.title, value = null, description = credit.text, onClick = { opened = credit.asset })
            }
        }
        Text(stringResource(R.string.about_disclaimer), style = AuralisTheme.type.label, color = AuralisTheme.colors.contentMuted, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

@Composable
private fun LicenseText(asset: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val paragraphs by produceState(emptyList<String>(), asset) {
        value = withContext(Dispatchers.IO) {
            context.assets.open("licenses/$asset").bufferedReader().use { it.readText() }.split(Regex("\n{2,}"))
        }
    }
    Screen(asset.substringBeforeLast('.'), onBack = onBack) {
        Column {
            paragraphs.forEach {
                Text(it, style = AuralisTheme.type.caption.copy(fontFamily = FontFamily.Monospace), color = AuralisTheme.colors.contentMuted, modifier = Modifier.padding(vertical = 6.dp))
            }
        }
    }
}
