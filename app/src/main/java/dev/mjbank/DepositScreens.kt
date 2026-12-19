package dev.mjbank

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.mjbase.ui.MjAction
import dev.mjbase.ui.MjSectionTitle
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

@Composable
internal fun PageBody(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().verticalScroll(scrollState).padding(horizontal = 16.dp)
        .padding(top = 5.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
internal fun dueLabel(due: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, due)
    return when {
        days < 0 -> stringResource(R.string.maturity_passed)
        days == 0L -> stringResource(R.string.matures_today)
        days == 1L -> stringResource(R.string.tomorrow)
        else -> pluralStringResource(R.plurals.days_until_maturity, days.toInt(), days)
    }
}

@Composable
private fun payoutLabel(value: String): String =
    payoutLabels[value]?.let { stringResource(it) } ?: value

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortfolioScreen(
    portfolio: Portfolio,
    today: LocalDate,
    add: () -> Unit,
    open: (Deposit) -> Unit,
    openMaturity: (Deposit) -> Unit,
    archive: () -> Unit,
    maturityCardMotion: @Composable (Deposit) -> DepositMotion,
) {
    val active = activeDeposits(portfolio.deposits)
    val closed = portfolio.deposits.count { it.closed != null }
    Column(Modifier.fillMaxSize()) {
        Header {
            if (active.isNotEmpty()) {
                FilledTonalIconButton(
                    onClick = add,
                    modifier = Modifier.size(48.dp),
                    shape = MaterialTheme.shapes.small,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    ),
                ) {
                    Icon(Icons.Outlined.Add, stringResource(R.string.add_deposit))
                }
            }
        }
        PageBody {
            Heading(stringResource(R.string.my_deposits))
            if (active.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 42.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.AccountBalanceWallet, null, Modifier.size(38.dp), tint = colors.primary)
                    Text(stringResource(R.string.first_deposit), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.first_deposit_hint), textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant)
                    MjAction(stringResource(R.string.add_deposit), add)
                }
            } else {
                Column {
                    MaturityCarousel(active, today, openMaturity, maturityCardMotion)
                    val balanceLabel = stringResource(R.string.deposit_balances)
                    if (active.size > 1) {
                        MjSectionTitle(balanceLabel)
                    } else {
                        Spacer(Modifier.height(10.dp))
                        SectionTitle(balanceLabel)
                    }
                }
                val totals = currencyTotals(active).toList().sortedBy { currencies.keys.indexOf(it.first) }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    totals.forEach { (currency, amount) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                amount.formatted(),
                                Modifier.alignByBaseline(),
                                style = if (totals.size == 1) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                currency,
                                Modifier.alignByBaseline(),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
                SectionTitle(stringResource(R.string.active_deposits), active.size.toString())
                Panel { active.forEachIndexed { index, deposit ->
                    if (index > 0) Rule()
                    DepositRow(deposit, today) { open(deposit) }
                } }
            }
            if (closed > 0) NativeCard(archive) { InfoRow(stringResource(R.string.archive), "$closed") }
        }
    }
}

@Composable
internal fun DepositRow(deposit: Deposit, today: LocalDate, onClick: () -> Unit) {
    val terms = deposit.terms
    Surface(onClick = onClick, color = colors.surface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 61.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BankIcon(deposit.bank)
            Column(Modifier.weight(1f)) {
                Text(deposit.bank.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Hint(deposit.name)
            }
            Column(Modifier.weight(.96f), horizontalAlignment = Alignment.End) {
                Text(terms.money, textAlign = TextAlign.End, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                val end = when {
                    deposit.closed != null -> stringResource(R.string.closed_on, deposit.closed.label("d MMM"))
                    terms.due <= today -> dueLabel(terms.due, today)
                    else -> stringResource(R.string.due_and_rate, terms.due.label("d MMM"), terms.rate.formatted())
                }
                Text(end, textAlign = TextAlign.End, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun DepositDetail(deposit: Deposit, today: LocalDate, back: () -> Unit, edit: () -> Unit, reminders: () -> Unit,
    close: () -> Unit, renew: () -> Unit, motion: DepositMotion = DepositMotion.None) {
    val terms = deposit.terms
    val days = ChronoUnit.DAYS.between(terms.opened, terms.due)
    val elapsed = ChronoUnit.DAYS.between(terms.opened, deposit.closed ?: today).coerceIn(0, days)
    Column {
        Header(back, stringResource(R.string.deposit)) {
            if (deposit.closed == null) IconButton(edit) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit)) }
        }
        PageBody {
            Box(motion.container.fillMaxWidth()) {
                Box(Modifier.matchParentSize().then(
                    motion.surfaceColor(depositCarouselColor(deposit.bank), colors.background,
                        MaterialTheme.shapes.medium, expanded = true),
                ))
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BankLine(deposit.bank, motion)
                    Heading(deposit.name)
                    Text(terms.money, motion.amount, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                }
            }
            Panel {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (deposit.closed == null) stringResource(R.string.due_on, terms.due.label("d MMMM yyyy")) else stringResource(R.string.closed_on, deposit.closed.label("d MMMM yyyy")),
                        fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(progress = { elapsed.toFloat() / days }, Modifier.fillMaxWidth(),
                        trackColor = colors.surfaceVariant, gapSize = 0.dp, drawStopIndicator = {})
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Hint(terms.opened.label())
                        if (deposit.closed == null) Hint(dueLabel(terms.due, today))
                    }
                }
            }
            SectionTitle(stringResource(R.string.terms))
            Panel {
                InfoRow(stringResource(R.string.annual_rate), "${terms.rate.formatted()} %"); Rule()
                InfoRow(stringResource(R.string.duration), pluralStringResource(R.plurals.term_days, days.toInt(), days)); Rule()
                InfoRow(stringResource(R.string.interest_payout), payoutLabel(terms.payout)); Rule()
                InfoRow(stringResource(R.string.auto_renew), if (terms.autoRenew) stringResource(R.string.enabled) else stringResource(R.string.disabled))
            }
            if (deposit.closed == null) {
                InterestForecast(terms)
            }
            if (deposit.closed == null || today <= deposit.closed.plusDays(1)) {
                val settings = if (deposit.closed == null) deposit.reminders else
                    deposit.reminders.copy(days = deposit.reminders.days.filter { it == DAY_AFTER_CLOSURE })
                SectionTitle(stringResource(R.string.reminders))
                Panel { InfoRow(stringResource(R.string.device_time), settings.summary(LocalContext.current), Icons.Outlined.Notifications, reminders) }
            }
            if (deposit.closed == null) {
                OutlinedButton(close, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small) {
                    Text(if (terms.due < today) stringResource(R.string.confirm_outcome) else stringResource(R.string.mark_closed))
                }
                TextButton(renew, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.record_renewal)) }
            }
            if (deposit.history.isNotEmpty()) {
                SectionTitle(stringResource(R.string.terms_history))
                Panel {
                    deposit.history.asReversed().forEachIndexed { index, past ->
                        if (index > 0) Rule()
                        InfoRow("${past.opened.label("dd.MM.yyyy")} — ${past.due.label("dd.MM.yyyy")}",
                            "${past.money} · ${past.rate.formatted()} %")
                        InfoRow(payoutLabel(past.payout), if (past.autoRenew) stringResource(R.string.with_auto_renew) else stringResource(R.string.without_auto_renew))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun BankLine(bank: Bank, motion: DepositMotion = DepositMotion.None) {
    val country = countries[bank.country]?.let { stringResource(it) } ?: bank.country
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BankIcon(bank, modifier = motion.badge)
        if (motion == DepositMotion.None) {
            Hint("${bank.name} · $country")
        } else {
            FlowRow(Modifier.semantics(mergeDescendants = true) {}) {
                Hint(bank.name, motion.bank)
                Hint(" · $country", motion.detailLabel())
            }
        }
    }
}

@Composable
internal fun CloseDialog(deposit: Deposit, today: LocalDate, dismiss: () -> Unit, close: (LocalDate) -> Unit) {
    var dateEpoch by rememberSaveable { mutableLongStateOf(minOf(today, deposit.terms.due).toEpochDay()) }
    val date = LocalDate.ofEpochDay(dateEpoch)
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.deposit_closure)) },
        text = { Column {
            Text(stringResource(R.string.closure_prompt))
            DateRow(stringResource(R.string.actual_date), date, min = deposit.terms.opened, max = today, pickerTitle = stringResource(R.string.closing_date)) { dateEpoch = it.toEpochDay() }
            if (date < deposit.terms.opened || date > today) Hint(stringResource(R.string.closing_date_range))
        } }, confirmButton = {
            TextButton({ close(date) }, enabled = date >= deposit.terms.opened && date <= today) { Text(stringResource(R.string.move_to_archive)) }
        }, dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun DepositEditor(original: Deposit?, renew: Boolean, portfolio: Portfolio, today: LocalDate, back: () -> Unit,
    saved: (Deposit) -> Unit) {
    val originalTerms = original?.terms
    val title = when { renew -> stringResource(R.string.deposit_renewal); original != null -> stringResource(R.string.editing); else -> stringResource(R.string.new_deposit) }
    val id = rememberSaveable { original?.id ?: UUID.randomUUID().toString() }
    var bankId by rememberSaveable { mutableStateOf(original?.bank?.id.orEmpty()) }
    var bankName by rememberSaveable { mutableStateOf(original?.bank?.name.orEmpty()) }
    var bankCountry by rememberSaveable { mutableStateOf(original?.bank?.country ?: "RU") }
    val bank = portfolio.banks.find { it.id == bankId } ?: bankId.takeIf(String::isNotEmpty)?.let { Bank(it, bankCountry, bankName) }
    var subpage by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(original?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(originalTerms?.amount?.toPlainString().orEmpty()) }
    var currency by rememberSaveable { mutableStateOf(originalTerms?.currency.orEmpty()) }
    var rate by rememberSaveable { mutableStateOf(originalTerms?.rate?.toPlainString().orEmpty()) }
    val initialOpen = if (renew) maxOf(today, originalTerms!!.due) else originalTerms?.opened
    val initialDue = if (renew) requireNotNull(initialOpen).plusMonths(3) else originalTerms?.due
    var openEpoch by rememberSaveable { mutableStateOf(initialOpen?.toEpochDay()) }
    var dueEpoch by rememberSaveable { mutableStateOf(initialDue?.toEpochDay()) }
    var payout by rememberSaveable { mutableStateOf(originalTerms?.payout ?: payouts[0]) }
    var autoRenew by rememberSaveable { mutableStateOf(originalTerms?.autoRenew ?: false) }
    val default = original?.reminders ?: portfolio.defaults
    var reminderEnabled by rememberSaveable { mutableStateOf(default.enabled) }
    var reminderDays by rememberSaveable { mutableStateOf(default.days.toIntArray()) }
    var reminderTime by rememberSaveable { mutableStateOf(default.time.toString()) }
    val reminders = ReminderSettings(reminderEnabled, reminderDays.toList(), LocalTime.parse(reminderTime))
    var submitted by rememberSaveable { mutableStateOf(false) }
    val opened = openEpoch?.let(LocalDate::ofEpochDay)
    val due = dueEpoch?.let(LocalDate::ofEpochDay)
    val amountValue = parseDecimal(amount)?.takeIf { it.signum() > 0 && it.stripTrailingZeros().scale() <= 2 }
    val rateValue = parseDecimal(rate)
    val terms = if (amountValue != null && rateValue != null && currency in currencies &&
        opened != null && due != null && due > opened) Terms(amountValue, currency, rateValue, opened, due, payout, autoRenew) else null
    androidx.activity.compose.BackHandler(subpage.isNotEmpty()) { subpage = "" }
    when (subpage) {
        "banks" -> {
            Box(Modifier.fillMaxSize().screenEntrance(subpage)) { BankPicker(portfolio.banks, bankCountry, { subpage = "" }) {
                if (currency.isEmpty()) currency = when (it.country) { "KZ" -> "KZT"; "RS" -> "RSD"; else -> "RUB" }
                bankId = it.id
                bankName = it.name
                bankCountry = it.country
                subpage = ""
            } }
            return
        }
        "reminders" -> {
            val preview = if (opened != null && due != null && due > opened) Deposit(
                id, bank ?: Bank("", "", ""), name,
                Terms(amountValue ?: java.math.BigDecimal.ZERO, currency, rateValue ?: java.math.BigDecimal.ZERO, opened, due, payout, autoRenew),
                reminders, Instant.now(),
            ) else null
            Box(Modifier.fillMaxSize().screenEntrance(subpage)) { ReminderEditor(title, bank?.let { "${it.name} · $name" } ?: "", reminders, preview, { subpage = "" },
                onChange = { reminderEnabled = it.enabled; reminderDays = it.days.toIntArray(); reminderTime = it.time.toString() }) }
            return
        }
    }
    Column(Modifier.fillMaxSize()) {
        Header(back, stringResource(R.string.deposits))
        PageBody(Modifier.weight(1f)) {
            Heading(title)
            if (renew && bank != null) BankLine(bank)
            else NativeCard({ subpage = "banks" }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (bank != null) BankIcon(bank) else Icon(Icons.Outlined.AccountBalance, null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Hint(stringResource(R.string.bank))
                        Text(bank?.name ?: stringResource(R.string.choose_bank), fontWeight = FontWeight.Bold)
                    }
                    Icon(Icons.Outlined.ChevronRight, null)
                }
            }
            if (submitted && bank == null) Text(stringResource(R.string.bank_required), color = colors.error)
            EditField(name, stringResource(R.string.name), if (submitted && name.isBlank()) stringResource(R.string.name_required) else null,
                Modifier.fillMaxWidth()) { name = it.take(100) }

            val largeFont = LocalConfiguration.current.fontScale >= 1.4f
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 292.dp || largeFont
                val numericFields: @Composable (Modifier, Modifier) -> Unit = { amountModifier, currencyModifier ->
                    DecimalField(amount, stringResource(R.string.amount), if (submitted && amountValue == null) stringResource(R.string.positive_amount) else null,
                        amountModifier, 2) { amount = it }
                    CurrencyField(currency, currencyModifier) { currency = it }
                }
                if (compact) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val field = Modifier.fillMaxWidth()
                    numericFields(field, field)
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    numericFields(Modifier.weight(226f), Modifier.weight(164f))
                }
            }
            DecimalField(rate, stringResource(R.string.annual_rate_field),
                if (submitted && rateValue == null) stringResource(R.string.rate_minimum) else null,
                Modifier.fillMaxWidth(), 8) { rate = it }
            SettingsGroup { DepositPeriodRow(opened, due, today) { first, last ->
                openEpoch = first.toEpochDay()
                dueEpoch = last.toEpochDay()
            } }
            if (submitted && (opened == null || due == null || due <= opened)) {
                Text(stringResource(R.string.deposit_dates_required), color = colors.error)
            }

            terms?.let { InterestForecast(it) }
            var optionsOpen by rememberSaveable { mutableStateOf(original != null) }
            SettingsGroup {
                SettingsLink(Icons.Outlined.Tune, stringResource(R.string.terms_and_reminders), payoutLabel(payout), expanded = optionsOpen) { optionsOpen = !optionsOpen }
                androidx.compose.animation.AnimatedVisibility(visible = optionsOpen) {
                    Column {
                        SettingsLine()
                        ChoiceRow(stringResource(R.string.interest_payout), payout, payouts, { payoutLabel(it) }) { payout = it }
                        SettingsLine()
                        SettingsToggle(stringResource(R.string.auto_renew), autoRenew, { autoRenew = it })
                        SettingsLine()
                        SettingsLink(Icons.Outlined.Notifications, stringResource(R.string.reminders), reminders.summary(LocalContext.current)) { subpage = "reminders" }
                    }
                }
            }
        }
        Surface(color = colors.background) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                MjAction(
                    text = stringResource(if (renew) R.string.save_renewal else R.string.save_deposit),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        submitted = true
                        if (bank != null && name.isNotBlank() && terms != null) {
                            val since = original?.scheduleSince?.takeIf { !renew && original.terms.due == terms.due && original.reminders == reminders }
                                ?: Instant.now()
                            val history = original?.let { if (renew) it.history + it.terms else it.history }.orEmpty()
                            saved(Deposit(id, bank, name.trim(), terms, reminders, since, history = history))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun CurrencyField(value: String, modifier: Modifier, onChange: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(value) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Surface(onClick = {
        focus.clearFocus()
        keyboard?.hide()
        selected = value
        open = true
    }, modifier = modifier.heightIn(min = 56.dp), shape = MaterialTheme.shapes.small, color = colors.surface) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.currency), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
            Text(value.ifEmpty { stringResource(R.string.choose) }, style = MaterialTheme.typography.bodyMedium)
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp))
        }
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.choose_currency)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                currencies.keys.forEach { code ->
                    val checked = selected == code
                    Surface(shape = MaterialTheme.shapes.small,
                        color = if (checked) colors.primaryContainer else colors.background) {
                        Row(Modifier.fillMaxWidth().selectable(checked, role = androidx.compose.ui.semantics.Role.RadioButton,
                            onClick = { selected = code }).padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(code, fontWeight = FontWeight.Bold)
                                Text(java.util.Currency.getInstance(code).getDisplayName(displayLocale),
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            RadioButton(selected = checked, onClick = null)
                        }
                    }
                }
            }
        },
        confirmButton = { Button({ onChange(selected); open = false }, enabled = selected in currencies) {
            Text(stringResource(R.string.done))
        } },
        dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun EditField(value: String, label: String, error: String?, modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text, change: (String) -> Unit) {
    TextField(value, change, modifier, singleLine = true, label = { Text(label) },
        isError = error != null, supportingText = error?.let { { Text(it) } }, keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        shape = MaterialTheme.shapes.small, colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.primaryContainer, unfocusedContainerColor = colors.surface,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent))
}

@Composable
private fun DecimalField(value: String, label: String, error: String?, modifier: Modifier, decimals: Int, change: (String) -> Unit) {
    EditField(value, label, error, modifier, KeyboardType.Decimal) { proposed ->
        decimalInput(proposed, decimals)?.let(change)
    }
}

@Composable
internal fun ChoiceRow(label: String, current: String, choices: List<String>,
    display: @Composable (String) -> String = { it }, onChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        InfoRow(label, current) { expanded = true }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { value -> DropdownMenuItem({ Text(display(value)) }, { expanded = false; onChange(value) }) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BankPicker(banks: List<Bank>, initialCountry: String, back: () -> Unit, pick: (Bank) -> Unit) {
    var country by rememberSaveable { mutableStateOf(initialCountry) }
    var query by rememberSaveable { mutableStateOf("") }
    var custom by rememberSaveable { mutableStateOf(false) }
    var ownName by rememberSaveable { mutableStateOf("") }
    Column {
        Header(back, stringResource(R.string.new_deposit))
        PageBody {
            Heading(stringResource(R.string.bank_picker))
            SearchField(query, stringResource(R.string.bank_name)) { query = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                countries.forEach { (code, label) -> Pill(stringResource(label), country == code) { country = code } }
            }
            val filtered = banks.filter { it.country == country && it.matches(query) }
            if (filtered.isEmpty()) Hint(stringResource(R.string.no_banks))
            TextButton({ ownName = query; custom = true }) { Text(stringResource(R.string.add_custom_bank)) }
            if (filtered.isNotEmpty()) Panel {
                filtered.forEachIndexed { index, bank ->
                    if (index > 0) Rule()
                    Surface(onClick = { pick(bank) }, color = colors.surface) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            BankIcon(bank)
                            Text(bank.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
    if (custom) AlertDialog(onDismissRequest = { custom = false }, title = { Text(stringResource(R.string.custom_bank_country, stringResource(countries.getValue(country)))) },
        text = { EditField(ownName, stringResource(R.string.bank_name), null) { ownName = it.take(100) } },
        confirmButton = { TextButton({ pick(Bank("custom:${UUID.randomUUID()}", country, ownName.trim())) }, enabled = ownName.isNotBlank()) { Text(stringResource(R.string.choose)) } },
        dismissButton = { TextButton({ custom = false }) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun ReminderEditor(parent: String, subtitle: String, settings: ReminderSettings, deposit: Deposit?, back: () -> Unit,
    allowed: Boolean = true, openPermission: (() -> Unit)? = null, onChange: (ReminderSettings) -> Unit) {
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    val now = Instant.now()
    val zone = ZoneId.systemDefault()
    val next = deposit?.copy(reminders = settings)?.let { reminderEvents(it, zone).firstOrNull { event -> event.at > now } }
    val options = if (deposit?.closed == null) reminderLabels else reminderLabels.filterKeys { it == DAY_AFTER_CLOSURE }
    val motionMillis = if (ValueAnimator.areAnimatorsEnabled()) 150 else 0
    val optionColor by animateColorAsState(
        if (settings.enabled) colors.onSurface else colors.onSurfaceVariant,
        tween(motionMillis),
        label = "Reminder option text",
    )
    val checkColor by animateColorAsState(
        if (settings.enabled) colors.primary else colors.onSurfaceVariant,
        tween(motionMillis),
        label = "Reminder check mark",
    )
    Column {
        Header(back, parent)
        PageBody {
            Heading(stringResource(R.string.reminders))
            if (subtitle.isNotBlank()) Hint(subtitle)
            SectionTitle(stringResource(R.string.closure_reminders))
            Panel { SettingsToggle(stringResource(R.string.notify), settings.enabled, { onChange(settings.copy(enabled = it)) }) }
            if (!allowed && openPermission != null) {
                AnimatedVisibility(
                    visible = settings.enabled,
                    enter = if (motionMillis == 0) EnterTransition.None
                        else fadeIn(tween(motionMillis)) + expandVertically(tween(motionMillis), expandFrom = Alignment.Top),
                    exit = if (motionMillis == 0) ExitTransition.None
                        else fadeOut(tween(motionMillis)) + shrinkVertically(tween(motionMillis), shrinkTowards = Alignment.Top),
                ) {
                    NativeCard(openPermission) {
                        InfoRow(stringResource(R.string.notification_permission_missing), stringResource(R.string.android_settings))
                    }
                }
            }
            SectionTitle(stringResource(R.string.reminder_timing))
            Panel {
                options.entries.forEachIndexed { index, (days, label) ->
                    if (index > 0) Rule()
                    val checked = days in settings.days
                    Row(Modifier.fillMaxWidth().heightIn(min = 53.dp).selectable(checked, enabled = settings.enabled, onClick = {
                        val newDays = if (checked) settings.days - days else settings.days + days
                        onChange(settings.copy(days = newDays))
                    }).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(label), Modifier.weight(1f), color = optionColor)
                        if (checked) Icon(Icons.Outlined.Check, null, tint = checkColor)
                    }
                }
            }
            SectionTitle(stringResource(R.string.time_on_device))
            Panel {
                InfoRow(stringResource(R.string.local_time), settings.time.toString(), Icons.Outlined.Schedule) {
                    showTimePicker = true
                }
            }
            val nextText = when {
                !settings.enabled -> stringResource(R.string.reminders_off)
                settings.days.none { it in options } -> stringResource(R.string.reminder_days_missing)
                next != null -> stringResource(R.string.reminder_at, next.at.atZone(zone).toLocalDate().label(), settings.time)
                deposit != null -> stringResource(R.string.no_future_reminders)
                else -> stringResource(R.string.reminder_schedule_per_deposit)
            }
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = colors.primaryContainer) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(stringResource(R.string.next_notification), color = colors.onPrimaryContainer, fontWeight = FontWeight.Bold)
                    Crossfade(nextText, animationSpec = tween(motionMillis), label = "Next reminder") { message ->
                        Text(message, color = colors.onPrimaryContainer)
                    }
                }
            }
        }
    }
    if (showTimePicker) ReminderTimePicker(settings.time, dismiss = { showTimePicker = false }) { time ->
        showTimePicker = false
        onChange(settings.copy(time = time))
    }
}

@Composable
internal fun DepositListScreen(title: String, deposits: List<Deposit>, today: LocalDate, back: () -> Unit, open: (Deposit) -> Unit) {
    Column {
        Header(back, stringResource(R.string.deposits))
        PageBody {
            Heading(title)
            if (deposits.isEmpty()) Hint(stringResource(R.string.no_deposits))
            else Panel { deposits.forEachIndexed { index, deposit -> if (index > 0) Rule(); DepositRow(deposit, today) { open(deposit) } } }
        }
    }
}
