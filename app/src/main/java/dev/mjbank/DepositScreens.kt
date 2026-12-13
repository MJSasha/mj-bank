package dev.mjbank

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

@Composable
internal fun PageBody(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        .padding(top = 5.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

internal fun dueLabel(due: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, due)
    return when {
        days < 0 -> "Срок прошёл"
        days == 0L -> "Заканчивается сегодня"
        days == 1L -> "Завтра"
        else -> "Через $days ${dayWord(days)}"
    }
}

private fun dayWord(days: Long) = when {
    days % 100 in 11L..14L -> "дней"
    days % 10 == 1L -> "день"
    days % 10 in 2L..4L -> "дня"
    else -> "дней"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortfolioScreen(portfolio: Portfolio, today: LocalDate, add: () -> Unit, open: (Deposit) -> Unit,
    archive: () -> Unit) {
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
                    Icon(Icons.Outlined.Add, "Добавить вклад")
                }
            }
        }
        PageBody {
            Heading("Мои вклады")
            if (active.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 42.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.AccountBalanceWallet, null, Modifier.size(38.dp), tint = colors.primary)
                    Text("Добавьте первый вклад", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Укажите банк и дату окончания, чтобы получить напоминание.", textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant)
                    Button(add, shape = MaterialTheme.shapes.small) { Text("Добавить вклад") }
                }
            } else {
                MaturityCarousel(active, today, open)
                SectionTitle("На вкладах")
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
                SectionTitle("Активные вклады", active.size.toString())
                Panel { active.forEachIndexed { index, deposit ->
                    if (index > 0) Rule()
                    DepositRow(deposit, today) { open(deposit) }
                } }
            }
            if (closed > 0) NativeCard(archive) { InfoRow("Архив", "$closed") }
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
                    deposit.closed != null -> "Закрыт ${deposit.closed.label("d MMM")}"
                    terms.due <= today -> dueLabel(terms.due, today)
                    else -> "до ${terms.due.label("d MMM")} · ${terms.rate.formatted()} %"
                }
                Text(end, textAlign = TextAlign.End, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun DepositDetail(deposit: Deposit, today: LocalDate, back: () -> Unit, edit: () -> Unit, reminders: () -> Unit,
    close: () -> Unit, renew: () -> Unit) {
    val terms = deposit.terms
    val days = ChronoUnit.DAYS.between(terms.opened, terms.due)
    val elapsed = ChronoUnit.DAYS.between(terms.opened, deposit.closed ?: today).coerceIn(0, days)
    Column {
        Header(back, "Вклад") {
            if (deposit.closed == null) IconButton(edit) { Icon(Icons.Outlined.Edit, "Редактировать") }
        }
        PageBody {
            BankLine(deposit.bank)
            Heading(deposit.name)
            Text(terms.money, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Panel {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (deposit.closed == null) "До ${terms.due.label("d MMMM yyyy")}" else "Закрыт ${deposit.closed.label("d MMMM yyyy")}",
                        fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(progress = { elapsed.toFloat() / days }, Modifier.fillMaxWidth(),
                        trackColor = colors.surfaceVariant, gapSize = 0.dp, drawStopIndicator = {})
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Hint(terms.opened.label())
                        if (deposit.closed == null) Hint(dueLabel(terms.due, today))
                    }
                }
            }
            SectionTitle("Условия")
            Panel {
                InfoRow("Годовая ставка", "${terms.rate.formatted()} %"); Rule()
                InfoRow("Срок", "$days ${dayWord(days)}"); Rule()
                InfoRow("Выплата процентов", terms.payout); Rule()
                InfoRow("Автопродление", if (terms.autoRenew) "Включено" else "Выключено")
            }
            if (deposit.closed == null) {
                InterestForecast(terms)
                SectionTitle("Напоминания")
                Panel { InfoRow("По времени устройства", deposit.reminders.summary(), Icons.Outlined.Notifications, reminders) }
                OutlinedButton(close, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small) {
                    Text(if (terms.due < today) "Уточнить результат" else "Отметить закрытие")
                }
                TextButton(renew, Modifier.align(Alignment.CenterHorizontally)) { Text("Записать продление") }
            }
            if (deposit.history.isNotEmpty()) {
                SectionTitle("История условий")
                Panel {
                    deposit.history.asReversed().forEachIndexed { index, past ->
                        if (index > 0) Rule()
                        InfoRow("${past.opened.label("dd.MM.yyyy")} — ${past.due.label("dd.MM.yyyy")}",
                            "${past.money} · ${past.rate.formatted()} %")
                        InfoRow(past.payout, if (past.autoRenew) "С автопродлением" else "Без автопродления")
                    }
                }
            }
        }
    }
}

@Composable internal fun BankLine(bank: Bank) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BankIcon(bank)
        Hint("${bank.name} · ${countries[bank.country] ?: bank.country}")
    }
}

@Composable
internal fun CloseDialog(deposit: Deposit, today: LocalDate, dismiss: () -> Unit, close: (LocalDate) -> Unit) {
    var dateEpoch by rememberSaveable { mutableLongStateOf(minOf(today, deposit.terms.due).toEpochDay()) }
    val date = LocalDate.ofEpochDay(dateEpoch)
    AlertDialog(onDismissRequest = dismiss, title = { Text("Закрытие вклада") },
        text = { Column {
            Text("Подтвердите фактическую дату закрытия. Вклад переместится в архив.")
            DateRow("Фактическая дата", date, min = deposit.terms.opened, max = today, pickerTitle = "Дата закрытия") { dateEpoch = it.toEpochDay() }
            if (date < deposit.terms.opened || date > today) Hint("Выберите дату с открытия вклада по сегодня.")
        } }, confirmButton = {
            TextButton({ close(date) }, enabled = date >= deposit.terms.opened && date <= today) { Text("Перенести в архив") }
        }, dismissButton = { TextButton(dismiss) { Text("Отмена") } })
}

@Composable
internal fun DepositEditor(original: Deposit?, renew: Boolean, portfolio: Portfolio, today: LocalDate, back: () -> Unit,
    saved: (Deposit) -> Unit) {
    val originalTerms = original?.terms
    val title = when { renew -> "Продление вклада"; original != null -> "Редактирование"; else -> "Новый вклад" }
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
        Header(back, "Вклады")
        PageBody(Modifier.weight(1f)) {
            Heading(title)
            if (renew && bank != null) BankLine(bank)
            else NativeCard({ subpage = "banks" }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (bank != null) BankIcon(bank) else Icon(Icons.Outlined.AccountBalance, null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Hint("Банк")
                        Text(bank?.name ?: "Выбрать банк", fontWeight = FontWeight.Bold)
                    }
                    Icon(Icons.Outlined.ChevronRight, null)
                }
            }
            if (submitted && bank == null) Text("Выберите банк", color = colors.error)
            EditField(name, "Название", if (submitted && name.isBlank()) "Введите название" else null,
                Modifier.widthIn(max = 340.dp).fillMaxWidth(.88f)) { name = it.take(100) }

            val largeFont = LocalConfiguration.current.fontScale >= 1.4f
            BoxWithConstraints(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
                val compact = maxWidth < 292.dp || largeFont
                val numericFields: @Composable (Modifier, Modifier) -> Unit = { amountModifier, rateModifier ->
                    DecimalField(amount, "Сумма", if (submitted && amountValue == null) "Введите сумму больше нуля" else null,
                        amountModifier, 2) { amount = it }
                    DecimalField(rate, "Ставка, % годовых", if (submitted && rateValue == null) "Введите ставку от 0%" else null,
                        rateModifier, 8) { rate = it }
                }
                if (compact) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val width = if (largeFont) 320.dp else 250.dp
                    val field = Modifier.widthIn(max = width).fillMaxWidth(.91f)
                    numericFields(field, field)
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    numericFields(Modifier.widthIn(max = 214.dp).weight(1.15f, fill = false),
                        Modifier.widthIn(max = 190.dp).weight(1f, fill = false))
                }
            }
            val currencyWidth = if (largeFont) 440.dp else 252.dp
            Box(Modifier.widthIn(max = currencyWidth).fillMaxWidth(if (largeFont) 1f else .82f)) {
                Panel { ChoiceRow("Валюта", currency.ifEmpty { "Выбрать" }, currencies.keys.toList()) { currency = it } }
            }
            SettingsGroup { DepositPeriodRow(opened, due, today) { first, last ->
                openEpoch = first.toEpochDay()
                dueEpoch = last.toEpochDay()
            } }
            if (submitted && (opened == null || due == null || due <= opened)) {
                Text("Выберите даты открытия и окончания", color = colors.error)
            }

            terms?.let { InterestForecast(it) }
            var optionsOpen by rememberSaveable { mutableStateOf(original != null) }
            SettingsGroup {
                SettingsLink(Icons.Outlined.Tune, "Условия и напоминания", payout, expanded = optionsOpen) { optionsOpen = !optionsOpen }
                androidx.compose.animation.AnimatedVisibility(visible = optionsOpen) {
                    Column {
                        SettingsLine()
                        ChoiceRow("Выплата процентов", payout, payouts) { payout = it }
                        SettingsLine()
                        SettingsToggle("Автопродление", autoRenew, { autoRenew = it })
                        SettingsLine()
                        SettingsLink(Icons.Outlined.Notifications, "Напоминания", reminders.summary()) { subpage = "reminders" }
                    }
                }
            }
        }
        Surface(color = colors.background) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Button({
                    submitted = true
                    if (bank != null && name.isNotBlank() && terms != null) {
                        val since = original?.scheduleSince?.takeIf { !renew && original.terms.due == terms.due && original.reminders == reminders }
                            ?: Instant.now()
                        val history = original?.let { if (renew) it.history + it.terms else it.history }.orEmpty()
                        saved(Deposit(id, bank, name.trim(), terms, reminders, since, history = history))
                    }
                }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
                    Text(if (renew) "Сохранить продление" else "Сохранить вклад")
                }
            }
        }
    }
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
internal fun ChoiceRow(label: String, current: String, choices: List<String>, onChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        InfoRow(label, current) { expanded = true }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { value -> DropdownMenuItem({ Text(value) }, { expanded = false; onChange(value) }) }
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
        Header(back, "Новый вклад")
        PageBody {
            Heading("Выбор банка")
            SearchField(query, "Название банка") { query = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                countries.forEach { (code, label) -> Pill(label, country == code) { country = code } }
            }
            val filtered = banks.filter { it.country == country && it.matches(query) }
            if (filtered.isEmpty()) Hint("Банки не найдены")
            TextButton({ ownName = query; custom = true }) { Text("Ввести свой банк") }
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
    if (custom) AlertDialog(onDismissRequest = { custom = false }, title = { Text("Свой банк · ${countries.getValue(country)}") },
        text = { EditField(ownName, "Название банка", null) { ownName = it.take(100) } },
        confirmButton = { TextButton({ pick(Bank("custom:${UUID.randomUUID()}", country, ownName.trim())) }, enabled = ownName.isNotBlank()) { Text("Выбрать") } },
        dismissButton = { TextButton({ custom = false }) { Text("Отмена") } })
}

@Composable
internal fun ReminderEditor(parent: String, subtitle: String, settings: ReminderSettings, deposit: Deposit?, back: () -> Unit,
    allowed: Boolean = true, openPermission: (() -> Unit)? = null, onChange: (ReminderSettings) -> Unit) {
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    val now = Instant.now()
    val zone = ZoneId.systemDefault()
    val next = deposit?.copy(reminders = settings)?.let { reminderEvents(it, zone).firstOrNull { event -> event.at > now } }
    Column {
        Header(back, parent)
        PageBody {
            Heading("Напоминания")
            if (subtitle.isNotBlank()) Hint(subtitle)
            SectionTitle("О закрытии")
            Panel { SettingsToggle("Уведомлять", settings.enabled, { onChange(settings.copy(enabled = it)) }) }
            if (settings.enabled && !allowed && openPermission != null) {
                NativeCard(openPermission) { InfoRow("Уведомления отключены", "Настройки Android") }
            }
            SectionTitle("Когда напомнить")
            Panel {
                reminderLabels.entries.forEachIndexed { index, (days, label) ->
                    if (index > 0) Rule()
                    val checked = days in settings.days
                    Row(Modifier.fillMaxWidth().heightIn(min = 53.dp).selectable(checked, enabled = settings.enabled, onClick = {
                        val newDays = if (checked) settings.days - days else settings.days + days
                        onChange(settings.copy(days = newDays))
                    }).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f))
                        if (checked) Icon(Icons.Outlined.Check, null, tint = colors.primary)
                    }
                }
            }
            SectionTitle("Время на устройстве")
            Panel {
                InfoRow("По местному времени", settings.time.toString(), Icons.Outlined.Schedule) {
                    showTimePicker = true
                }
            }
            val nextText = when {
                !settings.enabled -> "Уведомления выключены"
                settings.days.isEmpty() -> "Сроки напоминаний не выбраны"
                next != null -> "${next.at.atZone(zone).toLocalDate().label()} около ${settings.time}"
                deposit != null -> "Будущих напоминаний нет"
                else -> "Расписание рассчитывается для каждого вклада"
            }
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = colors.primaryContainer) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Ближайшее уведомление", color = colors.onPrimaryContainer, fontWeight = FontWeight.Bold)
                    Text(nextText, color = colors.onPrimaryContainer)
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
internal fun CalendarScreen(month: YearMonth, today: LocalDate, deposits: List<Deposit>, change: (YearMonth) -> Unit,
    open: (Deposit) -> Unit, openDate: (LocalDate) -> Unit) {
    val active = activeDeposits(deposits)
    val days = active.filter { YearMonth.from(it.terms.due) == month }.groupBy { it.terms.due }
    Column {
        Header()
        PageBody {
            Heading("Календарь")
            SettingsGroup {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                    MonthBrowser(month, change = change) {
                        MonthGrid(month) { date ->
                            val items = days[date].orEmpty()
                            val description = buildString {
                                append(date.label("d MMMM yyyy"))
                                if (date == today) append(", сегодня")
                                if (items.isNotEmpty()) append(", вкладов к закрытию: ${items.size}")
                            }
                            val select = if (items.isEmpty()) Modifier else Modifier.clickable {
                                if (items.size == 1) open(items.first()) else openDate(date)
                            }
                            Box(Modifier.fillMaxSize().then(select).semantics { contentDescription = description },
                                contentAlignment = Alignment.Center) {
                                DateMark(date.dayOfMonth.toString(), today = date == today, event = items.isNotEmpty())
                            }
                        }
                    }
                }
            }
            SectionTitle("Сроки в этом месяце", days.values.sumOf { it.size }.toString())
            if (days.isEmpty()) {
                Hint("В этом месяце закрытий нет.")
                val next = active.firstOrNull { it.terms.due >= today }?.terms?.due
                if (next != null && YearMonth.from(next) != month) {
                    TextButton({ change(YearMonth.from(next)) }) { Text("К ближайшему сроку") }
                }
            }
            days.forEach { (date, items) ->
                SectionTitle(date.label())
                Panel { items.forEachIndexed { index, deposit -> if (index > 0) Rule(); DepositRow(deposit, today) { open(deposit) } } }
            }
        }
    }
}

@Composable
internal fun DepositListScreen(title: String, deposits: List<Deposit>, today: LocalDate, back: () -> Unit, open: (Deposit) -> Unit) {
    Column {
        Header(back, "Вклады")
        PageBody {
            Heading(title)
            if (deposits.isEmpty()) Hint("Здесь пока нет вкладов")
            else Panel { deposits.forEachIndexed { index, deposit -> if (index > 0) Rule(); DepositRow(deposit, today) { open(deposit) } } }
        }
    }
}
