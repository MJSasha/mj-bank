package dev.mjbank

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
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
import dev.mjbase.ui.MjSettingsGroup
import dev.mjbase.ui.MjSettingsRow
import dev.mjbase.ui.updates.MjUpdateManager
import dev.mjbase.ui.updates.MjUpdatesRow
import dev.mjbase.ui.updates.MjUpdatesScreen

private val themes = linkedMapOf("system" to R.string.theme_system, "light" to R.string.theme_light, "dark" to R.string.theme_dark)

@Composable
internal fun SettingsScreen(theme: String, appearance: () -> Unit, allowed: Boolean,
    openPermission: () -> Unit, updater: MjUpdateManager, reminders: () -> Unit, updates: () -> Unit, archive: () -> Unit,
    zenmoneyEnabled: Boolean, zenmoney: () -> Unit, storage: () -> Unit) {
    Column {
        Header()
        PageBody {
            Heading(stringResource(R.string.settings))
            SettingsGroup {
                SettingsLink(Icons.Outlined.Palette, stringResource(R.string.theme), stringResource(themes.getValue(theme)), action = appearance)
                SettingsLine()
                SettingsLink(Icons.Outlined.Notifications, stringResource(R.string.reminders), stringResource(R.string.new_deposit_defaults), action = reminders)
                if (!allowed) {
                    SettingsLine()
                    SettingsLink(Icons.Outlined.NotificationsOff, stringResource(R.string.notification_permission_missing), stringResource(R.string.android_settings), action = openPermission)
                }
                SettingsLine()
                SettingsLink(Icons.Outlined.Archive, stringResource(R.string.archive), stringResource(R.string.closed_deposits), action = archive)
            }
            SettingsGroup {
                SettingsLink(Icons.Outlined.Sync, stringResource(R.string.zenmoney),
                    stringResource(if (zenmoneyEnabled) R.string.enabled else R.string.disabled), action = zenmoney)
            }
            SettingsGroup {
                SettingsLink(Icons.Outlined.Storage, stringResource(R.string.storage_and_cache),
                    stringResource(R.string.freedom_history_cache), action = storage)
            }
            MjUpdatesRow(updater, updates)
        }
    }
}

@Composable
internal fun ThemeSettingsScreen(theme: String, changeTheme: (String) -> Unit, back: () -> Unit) {
    Column {
        Header(back, stringResource(R.string.settings))
        PageBody {
            Heading(stringResource(R.string.theme))
            SettingsGroup {
                themes.entries.forEachIndexed { index, (value, label) ->
                    if (index > 0) SettingsLine()
                    val selected = theme == value
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .selectable(selected, role = Role.RadioButton, onClick = { changeTheme(value) })
                            .padding(horizontal = 16.dp, vertical = 8.dp),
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
    Column {
        Header(back, stringResource(R.string.settings))
        PageBody {
            Heading(stringResource(R.string.updates))
            MjUpdatesScreen(updates)
        }
    }
}
