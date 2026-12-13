package dev.mjbank

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings as SettingsIcon
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun FreedomScreen(sharedStatement: Uri?, statementHandled: (Uri) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val inbox = remember(context) { FreedomInbox(context) }
    val connection = remember(context) { FreedomConnection(context) }
    val scope = rememberCoroutineScope()
    var purchases by remember { mutableStateOf(inbox.pending()) }
    var statement by remember { mutableStateOf(inbox.statementRows()) }
    var reservedStatement by remember { mutableStateOf(inbox.statementRows(used = true)) }
    var hidden by remember { mutableStateOf(inbox.hiddenIds()) }
    var tab by rememberSaveable { mutableStateOf(FreedomTab.Review) }
    var connectionOpen by rememberSaveable { mutableStateOf(false) }
    var periodOpen by rememberSaveable { mutableStateOf(false) }
    var startDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var endDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var hasAccess by remember { mutableStateOf(false) }
    var hasToken by remember { mutableStateOf(connection.hasToken) }
    var showToken by remember { mutableStateOf(!hasToken) }
    var tokenInput by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(connection.accountId) }
    var accounts by remember { mutableStateOf<ZenAccounts?>(null) }
    var pickingAccount by remember { mutableStateOf(false) }
    var activePurchase by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf(emptyMap<String, String?>()) }
    var categoryChoices by remember { mutableStateOf(emptyMap<String, FreedomCategoryChoice>()) }
    var reviewDuplicateRow by remember { mutableStateOf<String?>(null) }
    var candidateLimit by remember { mutableIntStateOf(5) }
    var unpairedLimit by remember { mutableIntStateOf(10) }
    var checkedRows by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var pickedFile by remember { mutableStateOf<Uri?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    BackHandler(connectionOpen) { connectionOpen = false }
    DisposableEffect(inbox) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != null && ':' !in key) {
                purchases = inbox.pending()
                reservedStatement = inbox.statementRows(used = true)
            }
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
        tab = FreedomTab.Review
        connectionOpen = false
        periodOpen = false
        importing = true
        info = null
        error = null
        try {
            val rows = withContext(Dispatchers.IO) { readFreedomStatement(context, file) }
            if (inbox.enabled) {
                inbox.addStatement(rows)
                statement = inbox.statementRows()
                startDay = rows.minOf { it.date }.toEpochDay()
                endDay = rows.maxOf { it.date }.toEpochDay()
                checkedRows = emptySet()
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
    val eligiblePurchases = remember(purchases, hidden) { purchases.filterNot { it.id in hidden } }
    val available = remember(statement, hidden, selectedAccount) {
        statement.filter { it.id !in hidden && (selectedAccount == null || it.currency == selectedAccount.currency) }
    }
    val suggested = remember(eligiblePurchases, available, accounts?.rates) {
        freedomSuggestions(eligiblePurchases, available, accounts?.rates.orEmpty())
    }
    val pairs = remember(suggested, choices, eligiblePurchases, available) {
        val availableById = available.associateBy { it.id }
        val eligibleIds = eligiblePurchases.filter { it.attempt == null }.mapTo(mutableSetOf()) { it.id }
        val manual = choices.mapNotNull { (id, debit) ->
            availableById[debit]?.takeIf { id in eligibleIds }?.let { id to it }
        }.toMap()
        val occupied = manual.values.mapTo(mutableSetOf()) { it.id }
        manual + suggested.filter { (id, row) -> id !in choices && row.id !in occupied }
    }
    fun inPeriod(date: LocalDate): Boolean {
        val day = date.toEpochDay()
        return (startDay == null || day >= requireNotNull(startDay)) && (endDay == null || day <= requireNotNull(endDay))
    }
    val visiblePurchases = eligiblePurchases.filter { inPeriod(it.date) || pairs[it.id]?.date?.let(::inPeriod) == true }
    val occupied = pairs.values.mapTo(mutableSetOf()) { it.id }
    val unpaired = available.filter { inPeriod(it.date) && it.id !in occupied }
    val pendingRows = remember(purchases) { purchases.mapNotNull { it.attempt?.statementId }.toSet() }
    val reservedById = remember(reservedStatement) { reservedStatement.associateBy { it.id } }
    val visibleSent = reservedStatement.filter { it.id !in pendingRows && inPeriod(it.date) }
    val duplicateIndex = remember(accounts) { FreedomDuplicates(accounts?.expenses?.values.orEmpty()) }
    val categoryHistory = remember(accounts) {
        FreedomCategoryHistory(accounts?.expenses?.values.orEmpty(), accounts?.expenseCategories.orEmpty())
    }
    fun categoryFor(purchase: FreedomPurchase): FreedomCategoryChoice =
        purchase.attempt?.category ?: categoryChoices[purchase.id]?.takeIf {
            it.id == null || accounts?.expenseCategories?.containsKey(it.id) == true
        } ?: categoryHistory.suggest(purchase)
            ?: FreedomCategoryChoice(null, FreedomCategorySource.Manual)

    fun duplicates(purchase: FreedomPurchase, row: FreedomStatementDebit): List<FreedomDuplicate> =
        selectedAccount?.let { duplicateIndex.find(it.id, purchase, row, accounts?.instruments.orEmpty()) }.orEmpty()

    val ready = visiblePurchases.mapNotNull { purchase ->
        pairs[purchase.id]?.takeIf { duplicates(purchase, it).isEmpty() }?.let { purchase to it }
    }
    val selectableRows = unpaired.filter { duplicates(it.withoutPush(), it).isEmpty() }
    val selectedRows = selectableRows.filter { it.id in checkedRows }
    val toSend = ready + selectedRows.map { it.withoutPush() to it }

    fun hide(vararg ids: String) {
        inbox.hide(*ids)
        hidden = inbox.hiddenIds()
        checkedRows = checkedRows - ids.toSet()
    }

    fun send(entries: List<Pair<FreedomPurchase, FreedomStatementDebit?>>, acknowledged: Set<String> = emptySet()) {
        val account = selectedAccount ?: return
        val snapshot = accounts ?: return
        if (busy || !inbox.enabled) return
        val categoryDecisions = entries.associate { (purchase, _) -> purchase.id to categoryFor(purchase) }
        busy = true
        info = null
        error = null
        scope.launch {
            var sent = 0
            var skipped = 0
            try {
                val token = withContext(Dispatchers.IO) { connection.readToken() }
                    ?: throw FreedomSyncError("Подключи Дзен-мани.")
                val client = FreedomZenmoney(token)
                val current = withContext(Dispatchers.IO) { client.refreshExpenses(snapshot) }
                accounts = current
                val found = FreedomDuplicates(current.expenses.values)
                var cursor = current.timestamp
                for ((purchase, row) in entries) {
                    if (!inbox.enabled) break
                    val instrument = snapshot.instruments[purchase.original.currency]
                    val previous = purchase.attempt
                    val category = categoryDecisions.getValue(purchase.id)
                    val candidate = row ?: previous?.statementId?.let(reservedById::get)
                    if (candidate != null &&
                        found.find(account.id, purchase, candidate, current.instruments).any { it.expense.id !in acknowledged }
                    ) {
                        skipped++
                        continue
                    }
                    val attempt = if (previous != null) {
                        if (previous.account != account.id) throw FreedomSyncError("Выбери счёт, с которого начали отправку.")
                        previous
                    } else {
                        val debit = row?.takeIf { it.currency == account.currency }
                            ?: throw FreedomSyncError("Выбери строку выписки в валюте счёта.")
                        if (category.id != null && category.id !in current.expenseCategories) {
                            throw FreedomSyncError("Категория изменилась в Дзен-мани. Проверь её перед записью.")
                        }
                        if (purchase.merchant.isBlank()) inbox.capture(purchase)
                        FreedomAttempt(cursor, account.id, debit.amount, debit.id, category).also {
                            if (!inbox.startAttempt(purchase, it)) {
                                throw FreedomSyncError("Не удалось закрепить строку выписки. Открой её снова.")
                            }
                            statement = inbox.statementRows()
                        }
                    }
                    cursor = withContext(Dispatchers.IO) { client.send(purchase, attempt, account, instrument, category.id) }
                    inbox.finish(purchase.id)
                    sent++
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = freedomError(failure)
            } finally {
                info = listOfNotNull(
                    "Записано в Дзен-мани: $sent".takeIf { sent > 0 },
                    "Нужно сверить с Дзен-мани: $skipped".takeIf { skipped > 0 },
                ).joinToString(". ").takeIf { it.isNotEmpty() }
                busy = false
            }
        }
    }

    val hiddenPurchases = purchases.filter { it.id in hidden && inPeriod(it.date) }
    val hiddenStatements = statement.filter { it.id in hidden && inPeriod(it.date) }
    val hiddenCount = hiddenPurchases.size + hiddenStatements.size
    val status = Modifier.semantics { liveRegion = LiveRegionMode.Polite }

    if (connectionOpen) {
        Column(Modifier.fillMaxSize()) {
            Header({ connectionOpen = false }, "Подключение")
            PageBody(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 620.dp).imePadding()) {
                error?.let { Text(it, status, color = colors.error) }
                SettingsGroup {
                    SettingsLink(Icons.Outlined.Notifications, "Уведомления Freedom Banker",
                        if (hasAccess) "Доступ открыт" else "Открыть доступ в настройках Android") {
                        try {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        } catch (_: ActivityNotFoundException) {
                            error = "Открой доступ к уведомлениям для MJ Bank в настройках Android."
                        }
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
                                        choices = emptyMap()
                                        pickingAccount = false
                                    }
                                }
                            }
                        }
                    }
                    if (hasToken && !showToken) {
                        TextButton(::connect, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                            enabled = !busy) { Text("Обновить данные") }
                        TextButton({ showToken = true }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                            enabled = !busy) { Text("Заменить токен") }
                    }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Header(back, "Freedom Banker") {
            IconButton({ connectionOpen = true }) { Icon(Icons.Outlined.SettingsIcon, "Настройки подключения") }
        }
        key(tab) {
            PageBody(Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 620.dp)) {
                Heading("Сверка списаний")
                if (selectedAccount != null) {
                    Hint("${selectedAccount.name} · Дзен-мани")
                } else if (tab != FreedomTab.Review || toSend.isEmpty()) {
                    TextButton({ connectionOpen = true }, Modifier.heightIn(min = 48.dp)) {
                        Text(when {
                            !hasToken -> "Подключить Дзен-мани"
                            busy -> "Загружаем счета…"
                            else -> "Проверить подключение"
                        })
                    }
                }
                if (!hasAccess && selectedAccount != null) {
                    TextButton({ connectionOpen = true }, Modifier.heightIn(min = 48.dp)) {
                        Text("Включить сбор уведомлений")
                    }
                }
                if (tab == FreedomTab.Review) {
                    val openFile = { picker.launch(arrayOf("application/pdf")) }
                    val label = if (importing) "Читаем выписку…" else "Загрузить PDF"
                    if (toSend.isEmpty()) {
                        Button(openFile, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && !importing) {
                            Text(label)
                        }
                    } else {
                        OutlinedButton(openFile, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && !importing) {
                            Text(label)
                        }
                    }
                }
                val from = startDay?.let(LocalDate::ofEpochDay)
                val until = endDay?.let(LocalDate::ofEpochDay)
                TextButton({ periodOpen = true }, Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (from == null || until == null) "Период: все даты"
                        else if (from == until) from.label("d MMMM yyyy")
                        else "${from.label("dd.MM.yyyy")} — ${until.label("dd.MM.yyyy")}")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("К сверке ${visiblePurchases.size + unpaired.size}", tab == FreedomTab.Review) { tab = FreedomTab.Review }
                    Pill("Отправлено ${visibleSent.size}", tab == FreedomTab.Sent) { tab = FreedomTab.Sent }
                    Pill("Убрано $hiddenCount", tab == FreedomTab.Removed) { tab = FreedomTab.Removed }
                }
                info?.let { Text(it, status, color = colors.onSurfaceVariant) }
                error?.let { Text(it, status, color = colors.error) }

                when (tab) {
                    FreedomTab.Review -> {
                        if (visiblePurchases.isEmpty() && unpaired.isEmpty()) {
                            val emptyTitle = if (visibleSent.isNotEmpty()) "Всё сверено" else "Нет строк к сверке"
                            SectionTitle(emptyTitle)
                            Hint("Загрузи выписку Freedom Banker или выбери другой период.")
                        }
                        if (visiblePurchases.isNotEmpty()) {
                            SectionTitle("Покупки")
                            SettingsGroup {
                                visiblePurchases.forEachIndexed { index, purchase ->
                                    if (index > 0) SettingsLine()
                                    val expanded = activePurchase == purchase.id
                                    val paired = pairs[purchase.id]
                                    val retry = purchase.attempt?.statementId?.let(reservedById::get)
                                    val matchedRow = paired ?: retry
                                    val matches = matchedRow?.let { duplicates(purchase, it) }.orEmpty()
                                    val category = categoryFor(purchase)
                                    val categoryName = category.id?.let { accounts?.expenseCategories?.get(it) }
                                    val debit = matchedRow?.let { "${it.amount.formatted()} ${it.currency}" }
                                    val original = "${purchase.original.value.formatted()} ${purchase.original.currency}"
                                    SettingsLink(Icons.AutoMirrored.Outlined.ReceiptLong, purchase.merchant.ifBlank { "Списание без уведомления" },
                                        listOfNotNull(debit ?: original, purchase.date.label(), when {
                                            matches.isNotEmpty() -> "Проверить дубль"
                                            purchase.attempt != null -> "Повторить отправку"
                                            matchedRow == null -> "Выбрать списание"
                                            purchase.merchant.isNotBlank() -> categoryName ?: "Без категории"
                                            else -> null
                                        }).joinToString(" · "),
                                        expanded = expanded) {
                                        activePurchase = if (expanded) null else purchase.id
                                        candidateLimit = 5
                                    }
                                    if (expanded) {
                                        val candidates = remember(purchase, available, accounts) {
                                            if (purchase.attempt == null) freedomCandidates(purchase, available, accounts?.rates.orEmpty())
                                            else emptyList()
                                        }
                                        val attempt = purchase.attempt
                                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (category.id != null || purchase.merchant.isNotBlank()) {
                                                if (debit != null && debit != original) Hint("Покупка на $original")
                                                FreedomCategoryControl(category, accounts?.expenseCategories.orEmpty(),
                                                    enabled = attempt == null && !busy) { selected ->
                                                    categoryChoices = categoryChoices + (purchase.id to
                                                        FreedomCategoryChoice(selected, FreedomCategorySource.Manual))
                                                }
                                            }
                                            if (attempt != null) {
                                                Hint("Списание ${attempt.debit.formatted()} к повторной отправке.")
                                            } else if (candidates.isEmpty()) {
                                                Hint(if (statement.isEmpty()) "Загрузи PDF, чтобы найти сумму списания."
                                                    else "В выписке нет подходящих строк для этой покупки.")
                                            } else {
                                                SectionTitle("Списание из выписки")
                                                val free = candidates.filter { it.id !in occupied || it.id == paired?.id }
                                                free.take(candidateLimit).forEach { row ->
                                                    DebitChoice(row, row.id == paired?.id, true, !busy) {
                                                        choices = choices + (purchase.id to row.id)
                                                    }
                                                }
                                                if (free.isEmpty()) Hint("Эти строки уже выбраны для других покупок.")
                                                if (candidateLimit < free.size) {
                                                    TextButton({ candidateLimit += 10 }, Modifier.heightIn(min = 48.dp)) {
                                                        Text("Ещё строки")
                                                    }
                                                }
                                            }
                                            if (matchedRow != null && matches.isNotEmpty()) {
                                                DuplicateActions(matches, !busy,
                                                    keep = { hide(purchase.id, matchedRow.id) },
                                                    send = { send(listOf(purchase to matchedRow), matches.mapTo(mutableSetOf()) { it.expense.id }) })
                                            } else if (attempt != null) {
                                                Button({ send(listOf(purchase to null)) }, Modifier.heightIn(min = 48.dp),
                                                    enabled = !busy && selectedAccount != null) {
                                                    Text("Повторить отправку")
                                                }
                                            }
                                            if (attempt == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (paired != null) {
                                                    TextButton({ choices = choices + (purchase.id to null) },
                                                        Modifier.heightIn(min = 48.dp), enabled = !busy) { Text("Снять выбор") }
                                                }
                                                TextButton({ hide(purchase.id) }, Modifier.heightIn(min = 48.dp), enabled = !busy) {
                                                    Text("Убрать покупку")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (unpaired.isNotEmpty()) {
                            SectionTitle("Строки без пары", unpaired.size.toString())
                            Hint("Выбранные строки будут записаны без категории.")
                            SettingsGroup {
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (selectableRows.isNotEmpty()) {
                                        val allSelected = selectedRows.size == selectableRows.size
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton({
                                                checkedRows = if (allSelected) emptySet() else selectableRows.mapTo(mutableSetOf()) { it.id }
                                            }, Modifier.heightIn(min = 48.dp), enabled = !busy) {
                                                Text(when {
                                                    allSelected -> "Снять выбор"
                                                    selectedAccount == null -> "Выбрать все"
                                                    else -> "Выбрать все без дублей"
                                                })
                                            }
                                            if (selectedRows.isNotEmpty()) {
                                                TextButton({ hide(*selectedRows.map { it.id }.toTypedArray()) },
                                                    Modifier.heightIn(min = 48.dp), enabled = !busy) {
                                                    Text("Убрать выбранные")
                                                }
                                            }
                                        }
                                    }
                                    unpaired.take(unpairedLimit).forEach { row ->
                                        val withoutPush = row.withoutPush()
                                        val matches = duplicates(withoutPush, row)
                                        if (matches.isEmpty()) {
                                            DebitChoice(row, row.id in checkedRows, false, !busy, remove = { hide(row.id) }) {
                                                checkedRows = if (row.id in checkedRows) checkedRows - row.id else checkedRows + row.id
                                            }
                                        } else {
                                            SettingsLink(Icons.AutoMirrored.Outlined.ReceiptLong, row.debitLabel(), "Проверить дубль",
                                                expanded = reviewDuplicateRow == row.id) {
                                                reviewDuplicateRow = if (reviewDuplicateRow == row.id) null else row.id
                                            }
                                            if (reviewDuplicateRow == row.id) DuplicateActions(matches, !busy,
                                                keep = { hide(row.id) },
                                                send = { send(listOf(withoutPush to row), matches.mapTo(mutableSetOf()) { it.expense.id }) })
                                        }
                                    }
                                    if (unpairedLimit < unpaired.size) {
                                        TextButton({ unpairedLimit += 10 }, Modifier.heightIn(min = 48.dp)) { Text("Ещё строки") }
                                    }
                                }
                            }
                        }
                    }
                    FreedomTab.Sent -> {
                        if (visibleSent.isEmpty()) Hint("В этом периоде ничего не отправлено.")
                        else SettingsGroup {
                            visibleSent.forEachIndexed { index, row ->
                                if (index > 0) SettingsLine()
                                Column(Modifier.padding(16.dp)) {
                                    Text(row.debitLabel())
                                    Hint("Строка выписки № ${row.reference}")
                                }
                            }
                        }
                    }
                    FreedomTab.Removed -> {
                        if (hiddenCount == 0) Hint("В этом периоде ничего не убрано.")
                        else SettingsGroup {
                            val removed = hiddenPurchases.map { it.id to it.merchant.ifBlank { "Списание без уведомления" } } +
                                hiddenStatements.map { it.id to it.debitLabel() }
                            removed.forEachIndexed { index, (id, label) ->
                                if (index > 0) SettingsLine()
                                SettingsLink(Icons.Outlined.History, label, "Вернуть в сверку") {
                                    if (!busy) {
                                        inbox.restore(id)
                                        hidden = inbox.hiddenIds()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (tab == FreedomTab.Review && toSend.isNotEmpty()) {
            Surface(Modifier.fillMaxWidth(), color = colors.surface) {
                Box(contentAlignment = Alignment.Center) {
                    Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val noCategory = toSend.count { (purchase, _) -> categoryFor(purchase).id == null }
                        Button({ if (selectedAccount == null) connectionOpen = true else send(toSend) },
                            Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && !importing) {
                        Text(when {
                            !hasToken -> "Подключить Дзен-мани"
                            selectedAccount == null -> "Выбрать счёт для записи"
                            else -> "Записать в Дзен-мани · ${toSend.size}"
                        })
                        }
                        if (selectedAccount != null && noCategory > 0) Hint("Без категории: $noCategory")
                    }
                }
            }
        }
    }
    if (periodOpen) {
        val today = LocalDate.now()
        fun selectPeriod(first: LocalDate?, last: LocalDate?) {
            startDay = first?.toEpochDay()
            endDay = last?.toEpochDay()
            checkedRows = emptySet()
            periodOpen = false
        }
        ModalBottomSheet(onDismissRequest = { periodOpen = false }, containerColor = colors.background) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Период сверки")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Все даты", startDay == null) { selectPeriod(null, null) }
                    Pill("Этот месяц", startDay == today.withDayOfMonth(1).toEpochDay() &&
                        endDay == today.toEpochDay()) { selectPeriod(today.withDayOfMonth(1), today) }
                    val previous = java.time.YearMonth.from(today).minusMonths(1)
                    Pill("Прошлый месяц", startDay == previous.atDay(1).toEpochDay() &&
                        endDay == previous.atEndOfMonth().toEpochDay()) {
                        selectPeriod(previous.atDay(1), previous.atEndOfMonth())
                    }
                }
                DepositPeriodRow(startDay?.let(LocalDate::ofEpochDay), endDay?.let(LocalDate::ofEpochDay), today,
                    title = "Выбрать диапазон", startLabel = "Начало", endLabel = "Конец", allowSameDay = true,
                    onChange = ::selectPeriod)
            }
        }
    }
}

private enum class FreedomTab { Review, Sent, Removed }

@Composable
internal fun FreedomCategoryControl(choice: FreedomCategoryChoice, categories: Map<String, String>, enabled: Boolean,
    select: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = choice.id?.let(categories::get) ?: "Без категории"
    Box {
        Column {
            Hint("Категория в Дзен-мани")
            if (enabled && categories.isNotEmpty()) {
                TextButton({ open = true }, Modifier.heightIn(min = 48.dp)) {
                    Text(label)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp))
                }
            } else {
                Text(label, Modifier.padding(top = 4.dp, bottom = 8.dp))
            }
            if (choice.source == FreedomCategorySource.History) Hint("По истории этого магазина")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Без категории") }, onClick = { select(null); open = false })
            categories.entries.sortedBy { it.value.lowercase() }.forEach { (id, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = { select(id); open = false })
            }
        }
    }
}

@Composable
private fun DebitChoice(row: FreedomStatementDebit, selected: Boolean, single: Boolean, enabled: Boolean,
    remove: (() -> Unit)? = null, choose: () -> Unit) {
    val action = if (single) Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
    else Modifier.toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { choose() })
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).then(action).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (single) RadioButton(selected, onClick = null, enabled = enabled)
            else Checkbox(selected, onCheckedChange = null, enabled = enabled)
            Column {
                Text("${row.amount.formatted()} ${row.currency}")
                Hint(listOfNotNull(row.date.label("d MMMM yyyy"), row.merchant, "№ ${row.reference}").joinToString(" · "))
            }
        }
        if (remove != null) IconButton(remove, Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), enabled = enabled) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Убрать строку выписки")
        }
    }
}

private fun FreedomStatementDebit.debitLabel() = "${amount.formatted()} $currency · ${date.label("d MMMM yyyy")}"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DuplicateActions(matches: List<FreedomDuplicate>, enabled: Boolean, keep: () -> Unit, send: () -> Unit) {
    Hint(if (matches.size == 1 && matches.first().corroborated) "Совпадение в Дзен-мани" else "Возможный дубль в Дзен-мани")
    matches.take(3).forEach { match ->
        val expense = match.expense
        Text(listOf(expense.date.label("d MMMM yyyy"), expense.merchant.ifBlank { "Без получателя" }).joinToString(" · "))
    }
    if (matches.size > 3) Hint("Других совпадений: ${matches.size - 3}")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(keep, Modifier.heightIn(min = 48.dp), enabled = enabled) { Text("Уже записано") }
        TextButton(send, Modifier.heightIn(min = 48.dp), enabled = enabled) { Text("Записать отдельно") }
    }
}

private fun freedomError(error: Exception): String = when (error) {
    is FreedomSyncError -> error.message.orEmpty()
    is java.io.IOException -> "Не удалось связаться с Дзен-мани. Проверь соединение и повтори."
    else -> "Не удалось обработать ответ Дзен-мани. Повтори попытку."
}
