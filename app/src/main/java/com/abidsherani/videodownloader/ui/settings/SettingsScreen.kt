package com.abidsherani.videodownloader.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.abidsherani.videodownloader.R
import com.abidsherani.videodownloader.data.repository.ThemeMode
import com.abidsherani.videodownloader.data.repository.UserSettings
import com.abidsherani.videodownloader.permissions.PermissionHelper

@Composable
fun SettingsScreen(
    settings: UserSettings,
    onLanguageChange: (String) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onClearCache: () -> Unit
) {
    val context = LocalContext.current
    var cacheClearedMessage by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_language),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.languageCode == "en",
                onClick = { onLanguageChange("en") },
                label = { Text(stringResource(R.string.settings_lang_english)) }
            )
            FilterChip(
                selected = settings.languageCode == "ur",
                onClick = { onLanguageChange("ur") },
                label = { Text(stringResource(R.string.settings_lang_urdu)) }
            )
        }

        Text(
            text = stringResource(R.string.settings_theme),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.themeMode == ThemeMode.SYSTEM,
                onClick = { onThemeChange(ThemeMode.SYSTEM) },
                label = { Text(stringResource(R.string.settings_theme_system)) }
            )
            FilterChip(
                selected = settings.themeMode == ThemeMode.LIGHT,
                onClick = { onThemeChange(ThemeMode.LIGHT) },
                label = { Text(stringResource(R.string.settings_theme_light)) }
            )
            FilterChip(
                selected = settings.themeMode == ThemeMode.DARK,
                onClick = { onThemeChange(ThemeMode.DARK) },
                label = { Text(stringResource(R.string.settings_theme_dark)) }
            )
        }

        OutlinedButton(
            onClick = { context.startActivity(PermissionHelper.createOverlaySettingsIntent(context)) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.settings_overlay_perm))
        }

        OutlinedButton(
            onClick = {
                onClearCache()
                cacheClearedMessage = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.settings_clear_cache))
        }

        if (cacheClearedMessage) {
            Text(
                text = stringResource(R.string.settings_cache_cleared),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider()

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_about),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.about_footer),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Start
                )
            }
        }

        Text(
            text = stringResource(R.string.about_footer),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
