package dev.mjbank

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val themes = linkedMapOf("system" to "Системная", "light" to "Светлая", "dark" to "Тёмная")

@Composable
internal fun SettingsScreen(theme: String, appearance: () -> Unit, allowed: Boolean,
    openPermission: () -> Unit, reminders: () -> Unit, updates: () -> Unit, archive: () -> Unit,
    freedomEnabled: Boolean, changeFreedom: (Boolean) -> Unit, freedom: () -> Unit) {
    Column {
        Header()
        PageBody {
            Heading("Настройки")
            SettingsGroup {
                SettingsLink(Icons.Outlined.Palette, "Тема", themes.getValue(theme), action = appearance)
                SettingsLine()
                SettingsLink(Icons.Outlined.Notifications, "Напоминания", "Для новых вкладов", action = reminders)
                if (!allowed) {
                    SettingsLine()
                    SettingsLink(Icons.Outlined.NotificationsOff, "Уведомления отключены", "Настройки Android", action = openPermission)
                }
                SettingsLine()
                SettingsLink(Icons.Outlined.Archive, "Архив", "Закрытые вклады", action = archive)
            }
            SettingsGroup {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    SettingsToggle("Интеграция с Freedom Banker", freedomEnabled, changeFreedom)
                }
                if (freedomEnabled) {
                    SettingsLine()
                    SettingsLink(Icons.AutoMirrored.Outlined.ReceiptLong, "Freedom Banker", "Покупки и выписки", action = freedom)
                }
            }
            SettingsGroup {
                SettingsLink(Icons.Outlined.SystemUpdate, "Обновления", "Версия ${BuildConfig.VERSION_NAME} · сборка ${BuildConfig.VERSION_CODE}", action = updates)
            }
        }
    }
}

@Composable
internal fun ThemeSettingsScreen(theme: String, changeTheme: (String) -> Unit, back: () -> Unit) {
    Column {
        Header(back, "Настройки")
        PageBody {
            Heading("Тема")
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
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surface) {
        Column(content = content)
    }
}

@Composable
internal fun SettingsLink(icon: ImageVector, title: String, subtitle: String, expanded: Boolean? = null, action: () -> Unit) {
    Surface(onClick = action, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = colors.onSurface)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Icon(when (expanded) { true -> Icons.Outlined.ExpandLess; false -> Icons.Outlined.ExpandMore; null -> Icons.Outlined.ChevronRight }, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun SettingsLine() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outline.copy(alpha = .20f))
}

@Composable
internal fun UpdateScreen(updates: UpdateManager, back: () -> Unit) {
    val state by updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installError by remember { mutableStateOf("") }
    var installing by remember { mutableStateOf(false) }
    Column {
        Header(back, "Настройки")
        PageBody {
            Heading("Обновления")
            SettingsGroup {
                Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).background(colors.primaryContainer, MaterialTheme.shapes.medium),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.SystemUpdate, null, Modifier.size(28.dp), tint = colors.onPrimaryContainer)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("MJ Bank", style = MaterialTheme.typography.titleLarge)
                        Hint("Установлена ${updates.versionName} · сборка ${updates.versionCode}")
                    }
                }
            }
            SettingsGroup {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Update, null, tint = colors.primary)
                        Text("Проверка обновлений", style = MaterialTheme.typography.titleMedium)
                    }
                    SettingsToggle("Проверять автоматически", state.automatic, updates::automatic,
                        "Фоновая загрузка по безлимитной сети")
                    Button({ updates.check() }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = !state.checking && !state.downloading, shape = MaterialTheme.shapes.small) {
                        if (state.checking) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (state.checking) "Проверяем…" else "Проверить обновления")
                    }
                }
            }
            SettingsGroup {
                SettingsLink(Icons.Outlined.OpenInNew, "GitHub Releases", "Все версии и APK") {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$REPOSITORY/releases"))) }
                        .onFailure { installError = "Не удалось открыть GitHub Releases." }
                }
            }
            Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.available?.let { update ->
                    SettingsGroup {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Доступна версия ${update.versionName}", style = MaterialTheme.typography.titleMedium)
                            if (state.downloading) {
                                val progress = (state.downloaded.toFloat() / update.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                                LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
                                Hint("Загружено ${(progress * 100).toInt()} %")
                                FilledTonalButton(updates::cancel, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = MaterialTheme.shapes.small) { Text("Отменить загрузку") }
                            } else if (state.ready == null) {
                                Button(updates::download, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    enabled = !state.checking, shape = MaterialTheme.shapes.small) { Text("Загрузить обновление") }
                            } else {
                                Button({
                                    installError = ""
                                    if (!context.packageManager.canRequestPackageInstalls()) {
                                        installError = "Разрешите установку для MJ Bank и снова нажмите «Установить APK»."
                                        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                            Uri.parse("package:${context.packageName}"))) }
                                    } else scope.launch {
                                        installing = true
                                        val apk = withContext(Dispatchers.IO) { updates.readyFile() }
                                        if (apk == null) installError = "APK не прошёл проверку. Загрузите его повторно."
                                        else runCatching {
                                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
                                            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                        }.onFailure { installError = "Не удалось открыть установщик Android." }
                                        installing = false
                                    }
                                }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !installing,
                                    shape = MaterialTheme.shapes.small) { Text("Установить APK") }
                                TextButton(updates::download, enabled = !installing, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                    Text("Загрузить повторно")
                                }
                            }
                        }
                    }
                }
                if (state.message.isNotBlank() || installError.isNotBlank()) {
                    Surface(color = colors.surfaceContainerHigh, shape = MaterialTheme.shapes.small) {
                        Row(Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                            Text(installError.ifBlank { state.message }, color = if (installError.isNotBlank()) colors.error else colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
