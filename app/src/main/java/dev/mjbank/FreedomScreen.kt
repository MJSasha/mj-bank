package dev.mjbank

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FreedomScreen(sharedStatement: Uri?, statementHandled: (Uri) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val inbox = remember(context) { FreedomInbox(context) }
    val connection = remember(context) { FreedomConnection(context) }
    val scope = rememberCoroutineScope()
    var purchases by remember { mutableStateOf(inbox.pending()) }
    var statement by remember { mutableStateOf(inbox.statementRows()) }
    var hasAccess by remember { mutableStateOf(false) }
    var hasToken by remember { mutableStateOf(connection.hasToken) }
    var showToken by remember { mutableStateOf(!hasToken) }
    var tokenInput by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(connection.accountId) }
    var accounts by remember { mutableStateOf<ZenAccounts?>(null) }
    var pickingAccount by remember { mutableStateOf(false) }
    var activePurchase by remember { mutableStateOf<String?>(null) }
    var chosenStatement by remember { mutableStateOf<String?>(null) }
    var candidateLimit by remember { mutableIntStateOf(5) }
    var showUnpaired by remember { mutableStateOf(false) }
    var unpairedLimit by remember { mutableIntStateOf(10) }
    var checkedRows by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var pickedFile by remember { mutableStateOf<Uri?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(inbox) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != null && ':' !in key) purchases = inbox.pending()
        }
        inbox.prefs.registerOnSharedPreferenceChangeListener(listener)
        purchases = inbox.pending()
        onDispose { inbox.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LifecycleResumeEffect(context) {
        hasAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        onPauseOrDispose { }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pickedFile = it }
    val file = sharedStatement ?: pickedFile
    LaunchedEffect(file) {
        if (file == null) return@LaunchedEffect
        importing = true
        info = null
        error = null
        try {
            val rows = withContext(Dispatchers.IO) { readFreedomStatement(context, file) }
            if (inbox.enabled) {
                inbox.addStatement(rows)
                statement = inbox.statementRows()
                info = "Строк в выписке: ${rows.size}"
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = if (failure is FreedomSyncError) failure.message else "Не удалось прочитать PDF Freedom Banker."
        } finally {
            if (file == sharedStatement) statementHandled(file) else pickedFile = null
            importing = false
        }
    }

    fun connect() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val pasted = tokenInput.trim()
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val token = pasted.ifEmpty { connection.readToken().orEmpty() }
                    if (token.isEmpty() || token.any { it !in '!'..'~' } || token.length > 4096) {
                        throw FreedomSyncError("Вставь действующий токен Дзен-мани.")
                    }
                    FreedomZenmoney(token).accounts().also {
                        if (pasted.isNotEmpty()) connection.saveToken(token)
                    }
                }
                accounts = loaded
                hasToken = connection.hasToken
                tokenInput = ""
                showToken = false
                val defaultCurrency = statement.map { it.currency }.distinct().singleOrNull() ?: "KZT"
                accountId = loaded.accounts.firstOrNull { it.id == accountId }?.id
                    ?: loaded.accounts.singleOrNull { it.currency == defaultCurrency }?.id
                connection.accountId = accountId
                pickingAccount = accountId == null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = freedomError(failure)
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { if (hasToken) connect() }

    val selectedAccount = accounts?.accounts?.firstOrNull { it.id == accountId }
    fun send(entries: List<Pair<FreedomPurchase, FreedomStatementDebit?>>) {
        val account = selectedAccount ?: return
        val snapshot = accounts ?: return
        if (busy || !inbox.enabled) return
        busy = true
        info = null
        error = null
        scope.launch {
            var sent = 0
            try {
                val token = withContext(Dispatchers.IO) { connection.readToken() }
                    ?: throw FreedomSyncError("Подключи Дзен-мани.")
                val client = FreedomZenmoney(token)
                var cursor = snapshot.timestamp
                for ((purchase, row) in entries) {
                    if (!inbox.enabled) break
                    val instrument = snapshot.instruments[purchase.original.currency]
                    val previous = purchase.attempt
                    val attempt = if (previous != null) {
                        if (previous.account != account.id) throw FreedomSyncError("Выбери счёт, с которого начали отправку.")
                        previous
                    } else {
                        val debit = row?.takeIf { it.currency == account.currency }
                            ?: throw FreedomSyncError("Выбери строку выписки в валюте счёта.")
                        if (purchase.merchant.isBlank()) inbox.capture(purchase)
                        FreedomAttempt(cursor, account.id, debit.amount, debit.id).also {
                            if (!inbox.startAttempt(purchase, it)) {
                                throw FreedomSyncError("Не удалось закрепить строку выписки. Открой её снова.")
                            }
                            statement = inbox.statementRows()
                        }
                    }
                    val tag = purchase.original.category?.trim()?.lowercase()?.let(snapshot.expenseTags::get)
                    cursor = withContext(Dispatchers.IO) { client.send(purchase, attempt, account, instrument, tag) }
                    accounts = snapshot.copy(timestamp = cursor)
                    inbox.finish(purchase.id)
                    sent++
                }
                activePurchase = null
                chosenStatement = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = freedomError(failure)
            } finally {
                if (sent > 0) info = "Записано в Дзен-мани: $sent"
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header(back, "Настройки")
        PageBody(Modifier.imePadding()) {
            Heading("Freedom Banker")
            SettingsGroup {
                SettingsLink(Icons.Outlined.Notifications, "Уведомления Freedom Banker",
                    if (hasAccess) "Доступ открыт" else "Открыть доступ в настройках Android") {
                    try {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    } catch (_: ActivityNotFoundException) {
                        error = "Открой доступ к уведомлениям для MJ Bank в настройках Android."
                    }
                }
                SettingsLine()
                SettingsLink(Icons.AutoMirrored.Outlined.ReceiptLong, "Загрузить выписку", if (importing)
                    "Читаем PDF…" else "PDF из Freedom Banker") {
                    if (!importing && !busy) picker.launch(arrayOf("application/pdf"))
                }
            }

            Text("Дзен-мани", style = MaterialTheme.typography.titleMedium)
            SettingsGroup {
                if (showToken || accounts == null) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showToken) {
                            OutlinedTextField(tokenInput, { tokenInput = it }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("Токен Дзен-мани") }, visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                enabled = !busy, singleLine = true)
                        }
                        FilledTonalButton(::connect, Modifier.heightIn(min = 48.dp),
                            enabled = !busy && (tokenInput.isNotBlank() || hasToken && !showToken)) {
                            Text(if (busy) "Загрузка…" else if (showToken) "Подключить" else "Загрузить счета")
                        }
                    }
                }
                accounts?.let { loaded ->
                    if (loaded.accounts.isEmpty()) {
                        Box(Modifier.padding(16.dp)) { Hint("В Дзен-мани нет активного счёта для записи расходов.") }
                        TextButton(::connect, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                            enabled = !busy) { Text("Загрузить счета") }
                    } else {
                        SettingsLink(Icons.Outlined.AccountBalanceWallet, "Счёт списания",
                            selectedAccount?.let { "${it.name} · ${it.currency}" } ?: "Выбрать счёт",
                            expanded = pickingAccount) { if (!busy) pickingAccount = !pickingAccount }
                        if (pickingAccount) loaded.accounts.forEach { account ->
                            SettingsLink(Icons.Outlined.AccountBalanceWallet, account.name, account.currency) {
                                if (!busy) {
                                    accountId = account.id
                                    connection.accountId = account.id
                                    checkedRows = emptySet()
                                    chosenStatement = null
                                    pickingAccount = false
                                }
                            }
                        }
                    }
                }
                if (hasToken && !showToken) {
                    TextButton({ showToken = true }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                        enabled = !busy) { Text("Заменить токен") }
                }
            }
            val status = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            info?.let { Text(it, status, color = colors.onSurfaceVariant) }
            error?.let { Text(it, status, color = colors.error) }

            val available = remember(statement, selectedAccount) {
                statement.filter { selectedAccount == null || it.currency == selectedAccount.currency }
            }
            Text("Покупки из уведомлений", style = MaterialTheme.typography.titleMedium)
            if (purchases.isEmpty()) {
                Hint("Новые покупки появятся здесь после уведомления Freedom Banker.")
            } else {
                SettingsGroup {
                    purchases.forEachIndexed { index, purchase ->
                        if (index > 0) SettingsLine()
                        val expanded = activePurchase == purchase.id
                        SettingsLink(Icons.AutoMirrored.Outlined.ReceiptLong, purchase.merchant.ifBlank { "Списание без уведомления" },
                            listOfNotNull("${purchase.original.value.formatted()} ${purchase.original.currency}",
                                purchase.date.label(), purchase.original.category).joinToString(" · "),
                            expanded = expanded) {
                            activePurchase = if (expanded) null else purchase.id
                            chosenStatement = null
                            candidateLimit = 5
                        }
                        if (expanded) {
                            val candidates = remember(purchase, available, accounts) {
                                if (purchase.attempt == null) freedomCandidates(purchase, available, accounts?.rates.orEmpty())
                                else emptyList()
                            }
                            val picked = candidates.firstOrNull { it.id == chosenStatement }
                            val attempt = purchase.attempt
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (attempt != null) {
                                    Hint("Списание ${attempt.debit.formatted()} к повторной отправке.")
                                } else if (candidates.isEmpty()) {
                                    Hint(if (statement.isEmpty()) "Загрузи PDF, чтобы найти сумму списания."
                                        else "В выписке нет подходящих строк для этой покупки.")
                                } else {
                                    Hint("Проверь дату и сумму списания. Курс используется только для поиска пары.")
                                    candidates.take(candidateLimit).forEach { row ->
                                        DebitChoice(row, row.id == chosenStatement, true, !busy) { chosenStatement = row.id }
                                    }
                                    if (candidateLimit < candidates.size) {
                                        TextButton({ candidateLimit += 10 }, Modifier.heightIn(min = 48.dp)) {
                                            Text("Ещё строки")
                                        }
                                    }
                                }
                                if (picked != null || attempt != null) {
                                    Button({ send(listOf(purchase to picked)) }, Modifier.heightIn(min = 48.dp),
                                        enabled = !busy && selectedAccount != null) {
                                        Text(if (attempt == null) "Записать в Дзен-мани" else "Повторить отправку")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (statement.isNotEmpty()) {
                Text("Без подтверждённой пары", style = MaterialTheme.typography.titleMedium)
                SettingsGroup {
                    SettingsLink(Icons.AutoMirrored.Outlined.ReceiptLong, "Строки выписки", "Для записи без категории",
                        expanded = showUnpaired) { showUnpaired = !showUnpaired }
                    if (showUnpaired) {
                        val selected = available.filter { it.id in checkedRows }
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (available.isEmpty()) Hint("В выписке нет свободных строк в валюте выбранного счёта.")
                            available.take(unpairedLimit).forEach { row ->
                                DebitChoice(row, row.id in checkedRows, false, !busy) {
                                    checkedRows = if (row.id in checkedRows) checkedRows - row.id else checkedRows + row.id
                                }
                            }
                            if (unpairedLimit < available.size) {
                                TextButton({ unpairedLimit += 10 }, Modifier.heightIn(min = 48.dp)) { Text("Ещё строки") }
                            }
                            if (available.isNotEmpty()) {
                                Button({ send(selected.map { it.withoutPush() to it }) }, Modifier.heightIn(min = 48.dp),
                                    enabled = selected.isNotEmpty() && !busy && selectedAccount != null) {
                                    Text("Записать без категории")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebitChoice(row: FreedomStatementDebit, selected: Boolean, single: Boolean, enabled: Boolean, choose: () -> Unit) {
    val action = if (single) Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
    else Modifier.toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { choose() })
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(action).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (single) RadioButton(selected, onClick = null, enabled = enabled)
        else Checkbox(selected, onCheckedChange = null, enabled = enabled)
        Column {
            Text("${row.amount.formatted()} ${row.currency}")
            Hint(listOfNotNull(row.date.label("d MMMM yyyy"), row.merchant, "№ ${row.reference}").joinToString(" · "))
        }
    }
}

private fun freedomError(error: Exception): String = when (error) {
    is FreedomSyncError -> error.message.orEmpty()
    is java.io.IOException -> "Не удалось связаться с Дзен-мани. Проверь соединение и повтори."
    else -> "Не удалось обработать ответ Дзен-мани. Повтори попытку."
}
