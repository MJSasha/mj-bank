package dev.mjbank

import android.content.res.Resources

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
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
    val resources = LocalResources.current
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
                info = resources.getString(R.string.statement_count, rows.size)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = if (failure is FreedomSyncError) resources.getString(failure.messageResource, *failure.messageArgs) else resources.getString(R.string.statement_read_failed)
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
                        throw FreedomSyncError(R.string.zen_token_required)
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
                error = freedomError(resources, failure)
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
                    ?: throw FreedomSyncError(R.string.zen_connection_required)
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
                        if (previous.account != account.id) throw FreedomSyncError(R.string.use_original_account)
                        previous
                    } else {
                        val debit = row?.takeIf { it.currency == account.currency }
                            ?: throw FreedomSyncError(R.string.use_account_currency)
                        if (category.id != null && category.id !in current.expenseCategories) {
                            throw FreedomSyncError(R.string.category_changed)
                        }
                        if (purchase.merchant.isBlank()) inbox.capture(purchase)
                        FreedomAttempt(cursor, account.id, debit.amount, debit.id, category).also {
                            if (!inbox.startAttempt(purchase, it)) {
                                throw FreedomSyncError(R.string.reserve_row_failed)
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
                error = freedomError(resources, failure)
            } finally {
                info = listOfNotNull(
                    resources.getString(R.string.zen_saved_count, sent).takeIf { sent > 0 },
                    resources.getString(R.string.zen_review_count, skipped).takeIf { skipped > 0 },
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
            Header({ connectionOpen = false }, stringResource(R.string.connection))
            PageBody(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 620.dp).imePadding()) {
                error?.let { Text(it, status, color = colors.error) }
                SettingsGroup {
                    SettingsLink(Icons.Outlined.Notifications, stringResource(R.string.freedom_notifications),
                        if (hasAccess) stringResource(R.string.access_granted) else stringResource(R.string.grant_in_settings)) {
                        try {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        } catch (_: ActivityNotFoundException) {
                            error = resources.getString(R.string.grant_notification_access)
                        }
                    }
                }
                Text(stringResource(R.string.zenmoney), style = MaterialTheme.typography.titleMedium)
                SettingsGroup {
                    if (showToken || accounts == null) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (showToken) {
                                OutlinedTextField(tokenInput, { tokenInput = it }, modifier = Modifier.fillMaxWidth(),
                                    label = { Text(stringResource(R.string.zen_token)) }, visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    enabled = !busy, singleLine = true)
                            }
                            FilledTonalButton(::connect, Modifier.heightIn(min = 48.dp),
                                enabled = !busy && (tokenInput.isNotBlank() || hasToken && !showToken)) {
                                Text(if (busy) stringResource(R.string.loading) else if (showToken) stringResource(R.string.connect) else stringResource(R.string.load_accounts))
                            }
                        }
                    }
                    accounts?.let { loaded ->
                        if (loaded.accounts.isEmpty()) {
                            Box(Modifier.padding(16.dp)) { Hint(stringResource(R.string.no_expense_account)) }
                            TextButton(::connect, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                                enabled = !busy) { Text(stringResource(R.string.load_accounts)) }
                        } else {
                            SettingsLink(Icons.Outlined.AccountBalanceWallet, stringResource(R.string.debit_account),
                                selectedAccount?.let { "${it.name} · ${it.currency}" } ?: stringResource(R.string.choose_account),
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
                            enabled = !busy) { Text(stringResource(R.string.refresh_data)) }
                        TextButton({ showToken = true }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                            enabled = !busy) { Text(stringResource(R.string.replace_token)) }
                    }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Header(back, "Freedom Banker") {
            IconButton({ connectionOpen = true }) { Icon(Icons.Outlined.SettingsIcon, stringResource(R.string.connection_settings)) }
        }
        key(tab) {
            PageBody(Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 620.dp)) {
                Heading(stringResource(R.string.review_debits))
                if (selectedAccount != null) {
                    Hint(stringResource(R.string.zen_account, selectedAccount.name))
                } else if (tab != FreedomTab.Review || toSend.isEmpty()) {
                    TextButton({ connectionOpen = true }, Modifier.heightIn(min = 48.dp)) {
                        Text(when {
                            !hasToken -> stringResource(R.string.connect_zenmoney)
                            busy -> stringResource(R.string.loading_accounts)
                            else -> stringResource(R.string.check_connection)
                        })
                    }
                }
                if (!hasAccess && selectedAccount != null) {
                    TextButton({ connectionOpen = true }, Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.enable_notification_capture))
                    }
                }
                if (tab == FreedomTab.Review) {
                    val openFile = { picker.launch(arrayOf("application/pdf")) }
                    val label = if (importing) stringResource(R.string.reading_statement) else stringResource(R.string.load_pdf)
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
                    Text(if (from == null || until == null) stringResource(R.string.period_all_dates)
                        else if (from == until) from.label("d MMMM yyyy")
                        else "${from.label("dd.MM.yyyy")} — ${until.label("dd.MM.yyyy")}")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(stringResource(R.string.review_count, visiblePurchases.size + unpaired.size), tab == FreedomTab.Review) { tab = FreedomTab.Review }
                    Pill(stringResource(R.string.sent_count, visibleSent.size), tab == FreedomTab.Sent) { tab = FreedomTab.Sent }
                    Pill(stringResource(R.string.removed_count, hiddenCount), tab == FreedomTab.Removed) { tab = FreedomTab.Removed }
                }
                info?.let { Text(it, status, color = colors.onSurfaceVariant) }
                error?.let { Text(it, status, color = colors.error) }

                when (tab) {
                    FreedomTab.Review -> {
                        if (visiblePurchases.isEmpty() && unpaired.isEmpty()) {
                            val emptyTitle = if (visibleSent.isNotEmpty()) stringResource(R.string.review_complete) else stringResource(R.string.nothing_to_review)
                            SectionTitle(emptyTitle)
                            Hint(stringResource(R.string.choose_statement_or_period))
                        }
                        if (visiblePurchases.isNotEmpty()) {
                            SectionTitle(stringResource(R.string.purchases))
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
                                    SettingsLink(Icons.AutoMirrored.Outlined.ReceiptLong, purchase.merchant.ifBlank { stringResource(R.string.debit_without_notification) },
                                        listOfNotNull(debit ?: original, purchase.date.label(), when {
                                            matches.isNotEmpty() -> stringResource(R.string.check_duplicate)
                                            purchase.attempt != null -> stringResource(R.string.retry_send)
                                            matchedRow == null -> stringResource(R.string.choose_debit)
                                            purchase.merchant.isNotBlank() -> categoryName ?: stringResource(R.string.uncategorized)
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
                                                if (debit != null && debit != original) Hint(stringResource(R.string.purchase_amount, original))
                                                FreedomCategoryControl(category, accounts?.expenseCategories.orEmpty(),
                                                    enabled = attempt == null && !busy) { selected ->
                                                    categoryChoices = categoryChoices + (purchase.id to
                                                        FreedomCategoryChoice(selected, FreedomCategorySource.Manual))
                                                }
                                            }
                                            if (attempt != null) {
                                                Hint(stringResource(R.string.retry_debit, attempt.debit.formatted()))
                                            } else if (candidates.isEmpty()) {
                                                Hint(if (statement.isEmpty()) stringResource(R.string.import_for_debit)
                                                    else stringResource(R.string.no_matching_rows))
                                            } else {
                                                SectionTitle(stringResource(R.string.statement_debit))
                                                val free = candidates.filter { it.id !in occupied || it.id == paired?.id }
                                                free.take(candidateLimit).forEach { row ->
                                                    DebitChoice(row, row.id == paired?.id, true, !busy) {
                                                        choices = choices + (purchase.id to row.id)
                                                    }
                                                }
                                                if (free.isEmpty()) Hint(stringResource(R.string.rows_already_selected))
                                                if (candidateLimit < free.size) {
                                                    TextButton({ candidateLimit += 10 }, Modifier.heightIn(min = 48.dp)) {
                                                        Text(stringResource(R.string.more_rows))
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
                                                    Text(stringResource(R.string.retry_send))
                                                }
                                            }
                                            if (attempt == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (paired != null) {
                                                    TextButton({ choices = choices + (purchase.id to null) },
                                                        Modifier.heightIn(min = 48.dp), enabled = !busy) { Text(stringResource(R.string.clear_selection)) }
                                                }
                                                TextButton({ hide(purchase.id) }, Modifier.heightIn(min = 48.dp), enabled = !busy) {
                                                    Text(stringResource(R.string.remove_purchase))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (unpaired.isNotEmpty()) {
                            SectionTitle(stringResource(R.string.unmatched_rows), unpaired.size.toString())
                            Hint(stringResource(R.string.selected_without_category))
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
                                                    allSelected -> stringResource(R.string.clear_selection)
                                                    selectedAccount == null -> stringResource(R.string.select_all)
                                                    else -> stringResource(R.string.select_without_duplicates)
                                                })
                                            }
                                            if (selectedRows.isNotEmpty()) {
                                                TextButton({ hide(*selectedRows.map { it.id }.toTypedArray()) },
                                                    Modifier.heightIn(min = 48.dp), enabled = !busy) {
                                                    Text(stringResource(R.string.remove_selected))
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
                                            SettingsLink(Icons.AutoMirrored.Outlined.ReceiptLong, row.debitLabel(), stringResource(R.string.check_duplicate),
                                                expanded = reviewDuplicateRow == row.id) {
                                                reviewDuplicateRow = if (reviewDuplicateRow == row.id) null else row.id
                                            }
                                            if (reviewDuplicateRow == row.id) DuplicateActions(matches, !busy,
                                                keep = { hide(row.id) },
                                                send = { send(listOf(withoutPush to row), matches.mapTo(mutableSetOf()) { it.expense.id }) })
                                        }
                                    }
                                    if (unpairedLimit < unpaired.size) {
                                        TextButton({ unpairedLimit += 10 }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.more_rows)) }
                                    }
                                }
                            }
                        }
                    }
                    FreedomTab.Sent -> {
                        if (visibleSent.isEmpty()) Hint(stringResource(R.string.nothing_sent))
                        else SettingsGroup {
                            visibleSent.forEachIndexed { index, row ->
                                if (index > 0) SettingsLine()
                                Column(Modifier.padding(16.dp)) {
                                    Text(row.debitLabel())
                                    Hint(stringResource(R.string.statement_reference, row.reference))
                                }
                            }
                        }
                    }
                    FreedomTab.Removed -> {
                        if (hiddenCount == 0) Hint(stringResource(R.string.nothing_removed))
                        else SettingsGroup {
                            val removed = hiddenPurchases.map { it.id to it.merchant.ifBlank { stringResource(R.string.debit_without_notification) } } +
                                hiddenStatements.map { it.id to it.debitLabel() }
                            removed.forEachIndexed { index, (id, label) ->
                                if (index > 0) SettingsLine()
                                SettingsLink(Icons.Outlined.History, label, stringResource(R.string.return_to_review)) {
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
                            !hasToken -> stringResource(R.string.connect_zenmoney)
                            selectedAccount == null -> stringResource(R.string.choose_recording_account)
                            else -> stringResource(R.string.save_to_zenmoney_count, toSend.size)
                        })
                        }
                        if (selectedAccount != null && noCategory > 0) Hint(stringResource(R.string.uncategorized_count, noCategory))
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
                SectionTitle(stringResource(R.string.review_period))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(stringResource(R.string.all_dates), startDay == null) { selectPeriod(null, null) }
                    Pill(stringResource(R.string.this_month), startDay == today.withDayOfMonth(1).toEpochDay() &&
                        endDay == today.toEpochDay()) { selectPeriod(today.withDayOfMonth(1), today) }
                    val previous = java.time.YearMonth.from(today).minusMonths(1)
                    Pill(stringResource(R.string.last_month), startDay == previous.atDay(1).toEpochDay() &&
                        endDay == previous.atEndOfMonth().toEpochDay()) {
                        selectPeriod(previous.atDay(1), previous.atEndOfMonth())
                    }
                }
                DepositPeriodRow(startDay?.let(LocalDate::ofEpochDay), endDay?.let(LocalDate::ofEpochDay), today,
                    title = stringResource(R.string.choose_range), startLabel = stringResource(R.string.freedom_range_start), endLabel = stringResource(R.string.freedom_range_end), allowSameDay = true,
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
    val label = choice.id?.let(categories::get) ?: stringResource(R.string.uncategorized)
    Box {
        Column {
            Hint(stringResource(R.string.zen_category))
            if (enabled && categories.isNotEmpty()) {
                TextButton({ open = true }, Modifier.heightIn(min = 48.dp)) {
                    Text(label)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp))
                }
            } else {
                Text(label, Modifier.padding(top = 4.dp, bottom = 8.dp))
            }
            if (choice.source == FreedomCategorySource.History) Hint(stringResource(R.string.merchant_history))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.uncategorized)) }, onClick = { select(null); open = false })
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
            Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.remove_statement_row))
        }
    }
}

private fun FreedomStatementDebit.debitLabel() = "${amount.formatted()} $currency · ${date.label("d MMMM yyyy")}"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DuplicateActions(matches: List<FreedomDuplicate>, enabled: Boolean, keep: () -> Unit, send: () -> Unit) {
    Hint(if (matches.size == 1 && matches.first().corroborated) stringResource(R.string.zen_match) else stringResource(R.string.zen_possible_duplicate))
    matches.take(3).forEach { match ->
        val expense = match.expense
        Text(listOf(expense.date.label("d MMMM yyyy"), expense.merchant.ifBlank { stringResource(R.string.no_payee) }).joinToString(" · "))
    }
    if (matches.size > 3) Hint(stringResource(R.string.other_matches, matches.size - 3))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(keep, Modifier.heightIn(min = 48.dp), enabled = enabled) { Text(stringResource(R.string.already_recorded)) }
        TextButton(send, Modifier.heightIn(min = 48.dp), enabled = enabled) { Text(stringResource(R.string.save_separately)) }
    }
}

private fun freedomError(resources: Resources, error: Exception): String = when (error) {
    is FreedomSyncError -> resources.getString(error.messageResource, *error.messageArgs)
    is java.io.IOException -> resources.getString(R.string.zen_connection_failed)
    else -> resources.getString(R.string.zen_response_failed)
}
