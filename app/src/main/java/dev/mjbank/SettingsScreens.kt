package dev.mjbank

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.mjbase.ui.MjDefaults
import dev.mjbase.ui.MjPreferenceCard
import dev.mjbase.ui.MjPreferenceCardGap
import dev.mjbase.ui.MjPreferenceDivider
import dev.mjbase.ui.MjPreferenceLink
import dev.mjbase.ui.MjSettingsGroup
import dev.mjbase.ui.MjSettingsRow
import dev.mjbase.ui.updates.MjUpdateManager
import dev.mjbase.ui.updates.MjUpdatesPage
import dev.mjbase.ui.updates.MjUpdatesPreferenceLink

private val themes = linkedMapOf("system" to R.string.theme_system, "light" to R.string.theme_light, "dark" to R.string.theme_dark)

@Composable
internal fun SettingsScreen(theme: String, appearance: () -> Unit, allowed: Boolean,
    openPermission: () -> Unit, updater: MjUpdateManager, reminders: () -> Unit, updates: () -> Unit, archive: () -> Unit,
    zenmoneyEnabled: Boolean, zenmoney: () -> Unit, storage: () -> Unit) {
    Column {
        Header()
        PageBody(Modifier.align(Alignment.CenterHorizontally).widthIn(max = MjDefaults.screenWidth)) {
            Heading(stringResource(R.string.settings))
            Column(verticalArrangement = Arrangement.spacedBy(MjPreferenceCardGap)) {
                MjPreferenceCard(stringResource(R.string.settings_app), Icons.Outlined.Info) {
                    MjPreferenceLink(stringResource(R.string.theme), stringResource(themes.getValue(theme)),
                        Icons.Outlined.Palette, appearance)
                    MjPreferenceDivider()
                    MjPreferenceLink(stringResource(R.string.storage_and_cache), stringResource(R.string.freedom_history_cache),
                        Icons.Outlined.Storage, storage)
                    MjPreferenceDivider()
                    MjUpdatesPreferenceLink(updater, updates)
                }
                MjPreferenceCard(stringResource(R.string.deposits), Icons.Outlined.AccountBalanceWallet) {
                    MjPreferenceLink(stringResource(R.string.reminders), stringResource(R.string.new_deposit_defaults),
                        Icons.Outlined.Notifications, reminders)
                    if (!allowed) {
                        MjPreferenceDivider()
                        MjPreferenceLink(stringResource(R.string.notification_permission_missing),
                            stringResource(R.string.android_settings), Icons.Outlined.NotificationsOff, openPermission)
                    }
                    MjPreferenceDivider()
                    MjPreferenceLink(stringResource(R.string.archive), stringResource(R.string.closed_deposits),
                        Icons.Outlined.Archive, archive)
                }
                MjPreferenceCard(stringResource(R.string.settings_integrations), Icons.Outlined.Sync) {
                    MjPreferenceLink(stringResource(R.string.zenmoney),
                        stringResource(if (zenmoneyEnabled) R.string.enabled else R.string.disabled),
                        Icons.Outlined.Sync, zenmoney)
                }
            }
        }
    }
}

@Composable
internal fun ThemeSettingsScreen(theme: String, changeTheme: (String) -> Unit, back: () -> Unit) {
    Column {
        Header(back, stringResource(R.string.settings))
        PageBody(Modifier.align(Alignment.CenterHorizontally).widthIn(max = MjDefaults.screenWidth)) {
            Heading(stringResource(R.string.theme))
            MjPreferenceCard(stringResource(R.string.settings_color_scheme), Icons.Outlined.Palette) {
                Column(Modifier.selectableGroup()) {
                    themes.entries.forEachIndexed { index, (value, label) ->
                        if (index > 0) MjPreferenceDivider()
                        val selected = theme == value
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = MjDefaults.primaryActionHeight)
                                .selectable(selected, role = Role.RadioButton, onClick = { changeTheme(value) })
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected, onClick = null)
                            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    MjSettingsGroup(content = content)
}

@Composable
internal fun SettingsLink(icon: ImageVector, title: String, subtitle: String, expanded: Boolean? = null,
    enabled: Boolean = true, action: () -> Unit) {
    MjSettingsRow(
        title, action, description = subtitle, icon = icon, enabled = enabled,
        trailing = {
            val chevron = when (expanded) {
                true -> Icons.Outlined.ExpandLess
                false -> Icons.Outlined.ExpandMore
                null -> Icons.Outlined.ChevronRight
            }
            Icon(chevron, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        },
    )
}

@Composable
internal fun SettingsLine() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outline.copy(alpha = .20f))
}

@Composable
internal fun UpdateScreen(updates: MjUpdateManager, back: () -> Unit) {
    MjUpdatesPage(updates, back, backLabel = stringResource(R.string.back))
}
