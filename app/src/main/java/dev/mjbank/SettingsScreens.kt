package dev.mjbank

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsScreen(theme: String, changeTheme: (String) -> Unit, allowed: Boolean,
    openPermission: () -> Unit, reminders: () -> Unit, updates: () -> Unit, archive: () -> Unit) {
    val themes = linkedMapOf("system" to "Системная", "light" to "Светлая", "dark" to "Тёмная")
    Column {
        Header()
        PageBody {
            Heading("Настройки")
            SectionTitle("Внешний вид")
            Panel {
                ChoiceRow("Тема", themes.getValue(theme), themes.values.toList()) { label ->
                    changeTheme(themes.entries.first { it.value == label }.key)
                }
            }
            SectionTitle("Вклады")
            Panel {
                InfoRow("Напоминания", "Для новых вкладов", Icons.Outlined.Notifications, reminders)
                Rule()
                InfoRow("Архив", "Закрытые вклады", Icons.Outlined.Archive, archive)
                if (!allowed) {
                    Rule()
                    InfoRow("Уведомления отключены", "Настройки Android", onClick = openPermission)
                }
            }
            SectionTitle("Приложение")
            Panel { InfoRow("Обновления", BuildConfig.VERSION_NAME, Icons.Outlined.SystemUpdate, updates) }
        }
    }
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
            Panel {
                InfoRow("Установленная версия", updates.versionName)
                Rule()
                SettingsToggle("Проверять автоматически", state.automatic, updates::automatic,
                    "Фоновая загрузка по безлимитной сети")
            }
            if (state.message.isNotEmpty()) Hint(state.message)
            if (state.checking) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.downloading) {
                val size = state.available?.size ?: 1L
                val progress = (state.downloaded.toFloat() / size).coerceIn(0f, 1f)
                LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
                Hint("Загружено ${(progress * 100).toInt()} %")
                OutlinedButton(updates::cancel) { Text("Отменить загрузку") }
            } else {
                Button({ updates.check() }, Modifier.fillMaxWidth(), enabled = !state.checking, shape = MaterialTheme.shapes.small) {
                    Text("Проверить обновления")
                }
                state.available?.let { update ->
                    SectionTitle("Версия ${update.versionName}")
                    if (state.ready == null) OutlinedButton(updates::download, Modifier.fillMaxWidth(), enabled = !state.checking) {
                        Text("Загрузить APK")
                    } else Button({
                        installError = ""
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            installError = "Разрешите установку для MJ Bank и снова нажмите «Установить APK»."
                            runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:${context.packageName}"))) }
                        } else scope.launch {
                            installing = true
                            val apk = withContext(Dispatchers.IO) { updates.readyFile() }
                            if (apk == null) installError = "APK не прошёл проверку. Проверьте обновления ещё раз."
                            else runCatching {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
                                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            }.onFailure { installError = "Не удалось открыть установщик Android." }
                            installing = false
                        }
                    }, Modifier.fillMaxWidth(), enabled = !installing) { Text("Установить APK") }
                }
            }
            if (installError.isNotBlank()) Text(installError, color = colors.error)
            TextButton({ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://github.com/$REPOSITORY/releases/latest"))) } }) { Text("Открыть GitHub Releases") }
        }
    }
}
