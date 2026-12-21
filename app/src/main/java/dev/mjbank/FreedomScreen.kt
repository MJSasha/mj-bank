package dev.mjbank

import android.content.res.Resources

import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
internal fun FreedomScreen(
    sharedStatement: Uri?,
    statementHandled: (Uri) -> Unit,
    draft: FreedomReviewDraft,
    openSettings: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val inbox = remember(context) { FreedomInbox(context) }
    val connection = remember(context) { FreedomConnection(context) }
    val scope = rememberCoroutineScope()
    var purchases by remember { mutableStateOf(inbox.pending()) }
    var statement by remember { mutableStateOf(inbox.statementRows()) }
    var reservedStatement by remember { mutableStateOf(inbox.statementRows(used = true)) }
    var sentNotifications by remember { mutableStateOf(inbox.sentNotifications()) }
    var hidden by remember { mutableStateOf(inbox.hiddenIds()) }
    var tab by rememberSaveable { mutableStateOf(FreedomTab.Review) }
    var periodOpen by rememberSaveable { mutableStateOf(false) }
    var startDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var endDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var hasAccess by remember { mutableStateOf(false) }
    val hasToken = connection.hasToken
    var accountId by remember { mutableStateOf(connection.accountId) }
    var accounts by remember { mutableStateOf<ZenAccounts?>(null) }
    var cachedCategories by remember { mutableStateOf<Map<String, ZenCategory>?>(null) }
    var activePurchase by remember { mutableStateOf<String?>(null) }
    var reviewDuplicateRow by remember { mutableStateOf<String?>(null) }
    var candidateLimit by remember { mutableIntStateOf(5) }
    var unpairedLimit by remember { mutableIntStateOf(10) }
    var busy by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var pickedFile by rememberSaveable { mutableStateOf<Uri?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(inbox) {
        val handler = Handler(Looper.getMainLooper())
        val refresh = Runnable {
            purchases = inbox.pending()
            statement = inbox.statementRows()
            reservedStatement = inbox.statementRows(used = true)
            sentNotifications = inbox.sentNotifications()
            hidden = inbox.hiddenIds()
            val purchaseIds = purchases.mapTo(mutableSetOf()) { it.id }
            val statementIds = statement.mapTo(mutableSetOf()) { it.id }
            draft.choices = draft.choices.filter { (purchase, row) ->
                purchase in purchaseIds && (row == null || row in statementIds)
            }
            draft.checkedRows = draft.checkedRows.intersect(statementIds)
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            handler.removeCallbacks(refresh)
            handler.post(refresh)
        }
        inbox.prefs.registerOnSharedPreferenceChangeListener(listener)
        refresh.run()
        onDispose {
            inbox.prefs.unregisterOnSharedPreferenceChangeListener(listener)
            handler.removeCallbacks(refresh)
        }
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
        periodOpen = false
        importing = true
        info = null
        error = null
        try {
            val rows = withContext(Dispatchers.IO) { readFreedomStatement(context, file) }
            if (inbox.enabled) {
                val retained = withContext(Dispatchers.IO) { inbox.addStatement(rows) }
                if (retained.isNotEmpty()) {
                    statement = inbox.statementRows()
                    draft.checkedRows = emptySet()
                }
                info = listOfNotNull(
                    resources.getString(R.string.statement_count, retained.size).takeIf { retained.isNotEmpty() },
                    resources.getString(R.string.freedom_statement_expired, rows.size - retained.size)
                        .takeIf { retained.size < rows.size },
                ).joinToString(". ")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = if (failure is FreedomSyncError) resources.getString(failure.messageResource, *failure.messageArgs) else resources.getString(R.string.statement_read_failed)
        } finally {
            importing = false
        }
        if (file == sharedStatement) statementHandled(file) else pickedFile = null
    }

    fun loadAccounts() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                cachedCategories = withContext(Dispatchers.IO) { connection.cachedExpenseCategories() }
                val loaded = withContext(Dispatchers.IO) { connection.loadAccounts() }
                accounts = loaded
                cachedCategories = null
                val selected = connection.resolveAccount(loaded, statement)
                if (accountId != null && selected != accountId) draft.clearMatches()
                accountId = selected
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = freedomError(resources, failure)
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { if (hasToken) loadAccounts() }

    val selectedAccount = accounts?.accounts?.firstOrNull { it.id == accountId }
    val eligiblePurchases = remember(purchases, hidden) { purchases.filterNot { it.id in hidden } }
    val available = remember(statement, hidden, selectedAccount) {
        statement.filter { it.id !in hidden && (selectedAccount == null || it.currency == selectedAccount.currency) }
    }
    val suggested = remember(eligiblePurchases, available, accounts?.rates) {
        freedomSuggestions(eligiblePurchases, available, accounts?.rates.orEmpty())
    }
    val pairs = remember(suggested, draft.choices, eligiblePurchases, available) {
        val availableById = available.associateBy { it.id }
        val eligibleIds = eligiblePurchases.filter { it.attempt == null }.mapTo(mutableSetOf()) { it.id }
        val manual = draft.choices.mapNotNull { (id, debit) ->
            availableById[debit]?.takeIf { id in eligibleIds }?.let { id to it }
        }.toMap()
        val occupied = manual.values.mapTo(mutableSetOf()) { it.id }
        manual + suggested.filter { (id, row) -> id !in draft.choices && row.id !in occupied }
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
    val visibleSent = (
        reservedStatement.filter { it.id !in pendingRows && inPeriod(it.date) }.map {
            SentDebit(it.date, "${it.amount.formatted()} ${it.currency}",
                resources.getString(R.string.statement_reference, it.reference))
        } + sentNotifications.filter { inPeriod(it.date) }.map {
            SentDebit(it.date, "${it.original.value.formatted()} ${it.original.currency}", it.merchant)
        }
    ).sortedByDescending { it.date }
    val duplicateIndex = remember(accounts) { FreedomDuplicates(accounts?.expenses?.values.orEmpty()) }
    val expenseCategories = accounts?.expenseCategories ?: cachedCategories
    val categoryHistory = remember(accounts, expenseCategories) {
        FreedomCategoryHistory(accounts?.expenses?.values.orEmpty(), expenseCategories.orEmpty().mapValues { it.value.title })
    }
    fun categoryFor(purchase: FreedomPurchase): FreedomCategoryChoice =
        purchase.attempt?.category ?: purchase.reviewCategory?.takeIf { choice ->
            choice.id == null || expenseCategories?.let { choice.id in it } != false
        } ?: categoryHistory.suggest(purchase)
            ?: FreedomCategoryChoice(null, FreedomCategorySource.Manual)

    fun duplicates(purchase: FreedomPurchase, row: FreedomStatementDebit?): List<FreedomDuplicate> =
        selectedAccount?.let { duplicateIndex.find(it.id, purchase, row, accounts?.instruments.orEmpty()) }.orEmpty()

    val ready = visiblePurchases.mapNotNull { purchase ->
        pairs[purchase.id]?.takeIf { duplicates(purchase, it).isEmpty() }?.let { purchase to it }
    }
    val selectableRows = unpaired.filter { duplicates(it.withoutPush(), it).isEmpty() }
    val selectedRows = selectableRows.filter { it.id in draft.checkedRows }
    val toSend = ready + selectedRows.map { it.withoutPush() to it }

    fun hide(vararg ids: String) {
        inbox.hide(*ids)
        hidden = inbox.hiddenIds()
        draft.checkedRows = draft.checkedRows - ids.toSet()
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
                    if (found.find(account.id, purchase, candidate, current.instruments).any { it.expense.id !in acknowledged }) {
                        skipped++
                        continue
                    }
                    val attempt = if (previous != null) {
                        if (previous.account != account.id) throw FreedomSyncError(R.string.use_original_account)
                        previous
                    } else {
                        val currency = row?.currency ?: purchase.original.currency
                        if (currency != account.currency) throw FreedomSyncError(R.string.use_account_currency)
                        val debit = row?.amount ?: purchase.original.value
                        if (category.id != null && category.id !in current.expenseCategories) {
                            throw FreedomSyncError(R.string.category_changed)
                        }
                        if (purchase.merchant.isBlank()) inbox.capture(purchase)
                        FreedomAttempt(cursor, account.id, debit, row?.id, category).also {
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
    val from = startDay?.let(LocalDate::ofEpochDay)
    val until = endDay?.let(LocalDate::ofEpochDay)
    val period = when {
        from == null || until == null -> stringResource(R.string.all_dates)
        from == until -> from.label("d MMMM yyyy")
        else -> "${from.label("dd.MM.yyyy")} — ${until.label("dd.MM.yyyy")}"
    }

    Column(Modifier.fillMaxSize()) {
        Header()
        val tabScroll = key(tab) { rememberScrollState() }
        PageBody(Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 620.dp), tabScroll) {
            Heading(stringResource(R.string.review_debits))
            SettingsGroup {
                SettingsLink(
                    Icons.Outlined.AccountBalanceWallet,
                    stringResource(R.string.zenmoney),
                    selectedAccount?.let { "${it.name} · ${it.currency}" } ?: stringResource(when {
                        !hasToken -> R.string.zen_not_connected
                        busy -> R.string.loading_accounts
                        else -> R.string.check_connection
                    }),
                    enabled = !busy && !importing,
                    action = openSettings,
                )
            }
            if (!hasAccess && selectedAccount != null) {
                TextButton(openSettings, Modifier.heightIn(min = 48.dp), enabled = !busy && !importing) {
                    Text(stringResource(R.string.enable_notification_capture))
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val actionPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                if (tab == FreedomTab.Review) {
                    val openFile = { picker.launch(arrayOf("application/pdf")) }
                    val label = stringResource(if (importing) R.string.reading_statement else R.string.load_pdf)
                    if (visiblePurchases.isEmpty() && unpaired.isEmpty()) {
                        Button(openFile, Modifier.heightIn(min = 48.dp), enabled = !busy && !importing, contentPadding = actionPadding) {
                            SyncActionLabel(Icons.Outlined.UploadFile, label)
                        }
                    } else {
                        OutlinedButton(openFile, Modifier.heightIn(min = 48.dp), enabled = !busy && !importing, contentPadding = actionPadding) {
                            SyncActionLabel(Icons.Outlined.UploadFile, label)
                        }
                    }
                }
                OutlinedButton({ periodOpen = true }, Modifier.heightIn(min = 48.dp), contentPadding = actionPadding) {
                    SyncActionLabel(Icons.Outlined.CalendarMonth, period)
                }
            }

            PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp, containerColor = colors.background) {
                val titles = listOf(
                    stringResource(R.string.review_count, visiblePurchases.size + unpaired.size),
                    stringResource(R.string.sent_count, visibleSent.size),
                    stringResource(R.string.removed_count, hiddenCount),
                )
                FreedomTab.entries.forEach { target ->
                    Tab(selected = tab == target, onClick = { tab = target }, text = { Text(titles[target.ordinal]) },
                        unselectedContentColor = colors.onSurfaceVariant)
                }
            }

            info?.let { SyncNotice(it) }
            error?.let { SyncNotice(it, error = true) }

            AnimatedContent(
                targetState = tab,
                transitionSpec = { ContentTransform(fadeIn(tween(180)), ExitTransition.None, sizeTransform = null) },
                label = "Sync tab content",
            ) { visibleTab ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (visibleTab) {
                        FreedomTab.Review -> {
                            if (visiblePurchases.isEmpty() && unpaired.isEmpty()) {
                                val emptyTitle = if (visibleSent.isNotEmpty()) stringResource(R.string.review_complete) else stringResource(R.string.nothing_to_review)
                                SyncEmptyState(emptyTitle, stringResource(R.string.choose_statement_or_period))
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
                                        val canSendDirect = matchedRow == null && purchase.attempt == null &&
                                            purchase.merchant.isNotBlank() && purchase.original.currency == selectedAccount?.currency
                                        val matches = if (matchedRow != null || canSendDirect ||
                                            purchase.attempt?.let { it.statementId == null } == true
                                        ) duplicates(purchase, matchedRow) else emptyList()
                                        val category = categoryFor(purchase)
                                        val categoryName = category.id?.let { expenseCategories?.get(it)?.title ?: category.title }
                                        val debit = matchedRow?.let { "${it.amount.formatted()} ${it.currency}" }
                                        val original = "${purchase.original.value.formatted()} ${purchase.original.currency}"
                                        SyncPurchaseRow(
                                            purchase.merchant.ifBlank { stringResource(R.string.debit_without_notification) },
                                            debit ?: original,
                                            listOfNotNull(purchase.date.label(), when {
                                                matches.isNotEmpty() -> stringResource(R.string.check_duplicate)
                                                purchase.attempt != null -> stringResource(R.string.retry_send)
                                                matchedRow == null && !canSendDirect -> stringResource(R.string.choose_debit)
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
                                                    FreedomCategoryControl(category, expenseCategories.orEmpty(),
                                                        enabled = attempt == null && !busy) { selected ->
                                                        inbox.setReviewCategory(purchase.id, selected,
                                                            selected?.let { expenseCategories?.get(it)?.title })
                                                    }
                                                }
                                                if (attempt != null) {
                                                    Hint(stringResource(R.string.retry_debit, attempt.debit.formatted()))
                                                } else if (candidates.isEmpty() && !canSendDirect) {
                                                    Hint(if (statement.isEmpty()) stringResource(R.string.import_for_debit)
                                                        else stringResource(R.string.no_matching_rows))
                                                } else if (candidates.isNotEmpty()) {
                                                    SectionTitle(stringResource(R.string.statement_debit))
                                                    val free = candidates.filter { it.id !in occupied || it.id == paired?.id }
                                                    free.take(candidateLimit).forEach { row ->
                                                        DebitChoice(row, row.id == paired?.id, true, !busy) {
                                                            draft.choices = draft.choices + (purchase.id to row.id)
                                                        }
                                                    }
                                                    if (free.isEmpty()) Hint(stringResource(R.string.rows_already_selected))
                                                    if (candidateLimit < free.size) {
                                                        TextButton({ candidateLimit += 10 }, Modifier.heightIn(min = 48.dp)) {
                                                            Text(stringResource(R.string.more_rows))
                                                        }
                                                    }
                                                }
                                                if (matches.isNotEmpty()) {
                                                    DuplicateActions(matches, !busy && !importing,
                                                        keep = { hide(*listOfNotNull(purchase.id, matchedRow?.id).toTypedArray()) },
                                                        send = { send(listOf(purchase to matchedRow), matches.mapTo(mutableSetOf()) { it.expense.id }) })
                                                } else if (attempt != null) {
                                                    Button({ send(listOf(purchase to null)) }, Modifier.heightIn(min = 48.dp),
                                                        enabled = !busy && !importing && selectedAccount != null) {
                                                        Text(stringResource(R.string.retry_send))
                                                    }
                                                } else if (canSendDirect) {
                                                    Button({ send(listOf(purchase to null)) }, Modifier.heightIn(min = 48.dp),
                                                        enabled = !busy && !importing) {
                                                        Text(stringResource(R.string.save_without_statement))
                                                    }
                                                }
                                                if (attempt == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    if (paired != null) {
                                                        TextButton({ draft.choices = draft.choices + (purchase.id to null) },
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
                                                    draft.checkedRows = if (allSelected) emptySet() else selectableRows.mapTo(mutableSetOf()) { it.id }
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
                                                DebitChoice(row, row.id in draft.checkedRows, false, !busy, remove = { hide(row.id) }) {
                                                    draft.checkedRows = if (row.id in draft.checkedRows) draft.checkedRows - row.id else draft.checkedRows + row.id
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
                            if (visibleSent.isEmpty()) SyncEmptyState(stringResource(R.string.nothing_sent))
                            else SettingsGroup {
                                visibleSent.forEachIndexed { index, row ->
                                    if (index > 0) SettingsLine()
                                    Column(Modifier.padding(16.dp)) {
                                        SyncAmount(row.amount)
                                        Hint("${row.date.label("d MMMM yyyy")} · ${row.description}")
                                    }
                                }
                            }
                        }
                        FreedomTab.Removed -> {
                            if (hiddenCount == 0) SyncEmptyState(stringResource(R.string.nothing_removed))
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
        }
        if (tab == FreedomTab.Review && toSend.isNotEmpty()) {
            Column(
                Modifier.align(Alignment.CenterHorizontally).widthIn(max = 620.dp).fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val noCategory = toSend.count { (purchase, _) -> categoryFor(purchase).id == null }
                if (selectedAccount != null && noCategory > 0) {
                    Hint(stringResource(R.string.uncategorized_count, noCategory))
                }
                Button(
                    onClick = { if (selectedAccount == null) openSettings() else send(toSend) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    enabled = !busy && !importing,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    if (selectedAccount == null) {
                        Text(stringResource(if (hasToken) R.string.choose_recording_account else R.string.connect_zenmoney))
                    } else {
                        SyncActionLabel(Icons.AutoMirrored.Outlined.Send, stringResource(R.string.save_to_zenmoney_count, toSend.size))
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
            draft.checkedRows = emptySet()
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

@Composable
private fun SyncActionLabel(icon: ImageVector, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(label)
    }
}

@Composable
internal fun SyncEmptyState(title: String, description: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(Modifier.size(44.dp), shape = CircleShape, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.ReceiptLong, null, Modifier.size(22.dp))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (description != null) Hint(description)
        }
    }
}

@Composable
private fun SyncNotice(message: String, error: Boolean = false) {
    Surface(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = if (error) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (error) colors.onErrorContainer else colors.onSecondaryContainer,
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (error) Icons.Outlined.ErrorOutline else Icons.Outlined.Info, null, Modifier.size(20.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SyncAmount(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    Text(text, modifier, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.SemiBold, textAlign = align)
}

@Composable
private fun SyncPurchaseRow(title: String, amount: String, detail: String, expanded: Boolean, toggle: () -> Unit) {
    Surface(onClick = toggle, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 48.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                SyncAmount(amount, Modifier.weight(.62f), TextAlign.End)
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null,
                    Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            }
            Hint(detail)
        }
    }
}

internal class FreedomReviewDraft {
    var choices by mutableStateOf(emptyMap<String, String?>())
    var checkedRows by mutableStateOf(emptySet<String>())

    fun clearMatches() {
        choices = emptyMap()
        checkedRows = emptySet()
    }
}

private enum class FreedomTab { Review, Sent, Removed }

private data class SentDebit(val date: LocalDate, val amount: String, val description: String)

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
                SyncAmount("${row.amount.formatted()} ${row.currency}")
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

internal fun freedomError(resources: Resources, error: Exception): String = when (error) {
    is FreedomSyncError -> resources.getString(error.messageResource, *error.messageArgs)
    is java.io.IOException -> resources.getString(R.string.zen_connection_failed)
    else -> resources.getString(R.string.zen_response_failed)
}
