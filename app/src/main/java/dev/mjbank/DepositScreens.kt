package dev.mjbank

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
import kotlin.math.cos
import kotlin.math.sin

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

@Composable
internal fun PortfolioScreen(portfolio: Portfolio, today: LocalDate, add: () -> Unit, open: (Deposit) -> Unit,
    openDate: (LocalDate) -> Unit, offers: () -> Unit, archive: () -> Unit) {
    val active = activeDeposits(portfolio.deposits)
    val closed = portfolio.deposits.count { it.closed != null }
    Column(Modifier.fillMaxSize()) {
        Header {
            if (active.isNotEmpty() || closed > 0) Button(add, shape = MaterialTheme.shapes.small) {
                Icon(Icons.Outlined.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Вклад")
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
                val next = active.firstOrNull { it.terms.due >= today } ?: active.first()
                val sameDay = active.filter { it.terms.due == next.terms.due }
                NextDeposit(next, sameDay.size, today) {
                    if (sameDay.size == 1) open(next) else openDate(next.terms.due)
                }
                SectionTitle("На вкладах")
                val totals = currencyTotals(active).toList().sortedBy { currencies.keys.indexOf(it.first) }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val vertical = maxWidth < 340.dp || LocalConfiguration.current.fontScale >= 1.3f ||
                        totals.any { it.second.formatted().length > 11 }
                    if (vertical) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        totals.forEach { (currency, amount) -> InfoRow(currency, amount.formatted()) }
                    } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        totals.chunked(3).forEach { group ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                group.forEachIndexed { index, (code, amount) ->
                                    if (index != 0) Box(Modifier.width(1.dp).height(45.dp).background(colors.outline.copy(alpha = .48f)))
                                    Column(Modifier.weight(1f)) {
                                        Hint(code)
                                        Text(amount.formatted(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                SectionTitle("Активные вклады", active.size.toString())
                Panel { active.forEachIndexed { index, deposit ->
                    if (index > 0) Rule()
                    DepositRow(deposit, today) { open(deposit) }
                } }
                TextButton(offers) { Icon(Icons.Outlined.Search, null); Spacer(Modifier.width(8.dp)); Text("Поиск вкладов") }
            }
            if (closed > 0) NativeCard(archive) { InfoRow("Архив", "$closed") }
        }
    }
}

@Composable
private fun NextDeposit(deposit: Deposit, count: Int, today: LocalDate, onClick: () -> Unit) {
    val ink = Color(0xFF122747)
    val due = deposit.terms.due
    val background = if (colors.background == Color(0xFF161622)) Color(0xFFA9C8FF) else Color(0xFFCCDEFF)
    Surface(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = background, contentColor = ink) {
        Column {
            Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)) {
                Canvas(Modifier.matchParentSize()) {
                    val center = Offset(size.width * .96f, size.height * .48f)
                    val radius = size.height * .78f
                    for (index in 0..22) {
                        val path = Path()
                        for (point in 0..180) {
                            val angle = point * (Math.PI * 2 / 180)
                            val wave = radius * (.83 + .20 * cos(angle * 11 + index * .099)) - index * radius * .014
                            val x = center.x + (cos(angle) * wave).toFloat()
                            val y = center.y + (sin(angle) * wave).toFloat()
                            if (point == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, Color(0xFF345E9C).copy(alpha = .24f), style = Stroke(.65.dp.toPx()))
                    }
                }
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(17.dp))
                        Text(if (due < today) "Требует решения" else "Ближайшее закрытие", fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(due.dayOfMonth.toString(), fontSize = 54.sp, lineHeight = 60.sp, fontWeight = FontWeight.Bold)
                        Text(due.label("d MMMM").substringAfter(' '), Modifier.padding(bottom = 7.dp),
                            style = MaterialTheme.typography.titleLarge)
                    }
                    Text(dueLabel(due, today), fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                }
            }
            HorizontalDivider(color = ink.copy(alpha = .2f))
            Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .12f)).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (count == 1) BankIcon(deposit.bank, 25)
                Text(if (count > 1) "Вкладов за эту дату" else deposit.bank.name, Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(if (count > 1) count.toString() else deposit.terms.money, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp))
            }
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
            DateRow("Фактическая дата", date, min = deposit.terms.opened, max = today) { dateEpoch = it.toEpochDay() }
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
    var currency by rememberSaveable { mutableStateOf(originalTerms?.currency ?: "RUB") }
    var rate by rememberSaveable { mutableStateOf(originalTerms?.rate?.toPlainString().orEmpty()) }
    val initialOpen = if (renew) maxOf(today, originalTerms!!.due) else originalTerms?.opened ?: today
    var openEpoch by rememberSaveable { mutableLongStateOf(initialOpen.toEpochDay()) }
    var dueEpoch by rememberSaveable { mutableLongStateOf((if (renew || original == null) initialOpen.plusMonths(3) else originalTerms!!.due).toEpochDay()) }
    var payout by rememberSaveable { mutableStateOf(originalTerms?.payout ?: payouts[0]) }
    var autoRenew by rememberSaveable { mutableStateOf(originalTerms?.autoRenew ?: false) }
    val default = original?.reminders ?: portfolio.defaults
    var reminderEnabled by rememberSaveable { mutableStateOf(default.enabled) }
    var reminderDays by rememberSaveable { mutableStateOf(default.days.toIntArray()) }
    var reminderTime by rememberSaveable { mutableStateOf(default.time.toString()) }
    val reminders = ReminderSettings(reminderEnabled, reminderDays.toList(), LocalTime.parse(reminderTime))
    var submitted by rememberSaveable { mutableStateOf(false) }
    val opened = LocalDate.ofEpochDay(openEpoch)
    val due = LocalDate.ofEpochDay(dueEpoch)
    val amountValue = parseDecimal(amount)?.takeIf { it.signum() > 0 && it.stripTrailingZeros().scale() <= 2 }
    val rateValue = parseDecimal(rate)
    androidx.activity.compose.BackHandler(subpage.isNotEmpty()) { subpage = "" }
    when (subpage) {
        "banks" -> {
            BankPicker(portfolio.banks, bankCountry, { subpage = "" }) {
                if (bank == null) currency = when (it.country) { "KZ" -> "KZT"; "RS" -> "RSD"; else -> "RUB" }
                bankId = it.id
                bankName = it.name
                bankCountry = it.country
                subpage = ""
            }
            return
        }
        "reminders" -> {
            val preview = Deposit(id, bank ?: Bank("", "", ""), name,
                Terms(amountValue ?: java.math.BigDecimal.ZERO, currency, rateValue ?: java.math.BigDecimal.ZERO, opened, due, payout, autoRenew),
                reminders, Instant.now())
            ReminderEditor(title, bank?.let { "${it.name} · $name" } ?: "", reminders, preview, { subpage = "" },
                onChange = { reminderEnabled = it.enabled; reminderDays = it.days.toIntArray(); reminderTime = it.time.toString() })
            return
        }
    }
    Column(Modifier.fillMaxSize()) {
        Header(back, "Вклады")
        PageBody {
            Heading(title)
            if (renew && bank != null) BankLine(bank)
            else NativeCard({ subpage = "banks" }) {
                Row(Modifier.fillMaxWidth().padding(12.dp).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (bank != null) BankIcon(bank) else Icon(Icons.Outlined.AccountBalance, null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Hint("Банк")
                        Text(bank?.name ?: "Выбрать банк", fontWeight = FontWeight.Bold)
                    }
                    Icon(Icons.Outlined.ChevronRight, null)
                }
            }
            if (submitted && bank == null) Text("Выберите банк", color = colors.error)
            SectionTitle("Условия вклада")
            EditField(name, "Название", if (submitted && name.isBlank()) "Введите название" else null) { name = it.take(100) }
            EditField(amount, "Сумма", if (submitted && amountValue == null) "Введите сумму больше нуля, до двух знаков после запятой" else null,
                KeyboardType.Decimal) { amount = it.take(32) }
            Panel { ChoiceRow("Валюта", currency, currencies.keys.toList()) { currency = it } }
            EditField(rate, "Ставка, % годовых", if (submitted && rateValue == null) "Введите ставку от 0%" else null,
                KeyboardType.Decimal) { rate = it.take(28) }
            Panel {
                DateRow("Открыт", opened) { openEpoch = it.toEpochDay() }
                Rule()
                DateRow("До", due) { dueEpoch = it.toEpochDay() }
                if (submitted && due <= opened) Text("Окончание должно быть позже открытия", Modifier.padding(12.dp), color = colors.error)
                Rule()
                ChoiceRow("Выплата процентов", payout, payouts) { payout = it }
                Rule()
                SettingsToggle("Автопродление", autoRenew, { autoRenew = it })
            }
            SectionTitle("Напоминания")
            Panel { InfoRow("По времени устройства", reminders.summary(), Icons.Outlined.Notifications) { subpage = "reminders" } }
            Button({
                submitted = true
                if (bank != null && name.isNotBlank() && amountValue != null && rateValue != null && due > opened) {
                    val terms = Terms(amountValue, currency, rateValue, opened, due, payout, autoRenew)
                    val since = original?.scheduleSince?.takeIf { !renew && original.terms.due == due && original.reminders == reminders }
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

@Composable
private fun EditField(value: String, label: String, error: String?, keyboard: KeyboardType = KeyboardType.Text, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
        isError = error != null, supportingText = error?.let { { Text(it) } }, keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        shape = MaterialTheme.shapes.small, colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface))
}

@Composable
internal fun DateRow(label: String, date: LocalDate, min: LocalDate? = null, max: LocalDate? = null, onChange: (LocalDate) -> Unit) {
    val context = LocalContext.current
    InfoRow(label, date.label("dd.MM.yyyy"), Icons.Outlined.CalendarMonth) {
        DatePickerDialog(context, { _, year, month, day -> onChange(LocalDate.of(year, month + 1, day)) },
            date.year, date.monthValue - 1, date.dayOfMonth).apply {
            val zone = ZoneId.systemDefault()
            if (min != null && (max == null || min <= max)) datePicker.minDate = min.atStartOfDay(zone).toInstant().toEpochMilli()
            if (max != null) datePicker.maxDate = max.atStartOfDay(zone).toInstant().toEpochMilli()
        }.show()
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
    val context = LocalContext.current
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
                    TimePickerDialog(context, { _, h, m -> onChange(settings.copy(time = LocalTime.of(h, m))) },
                        settings.time.hour, settings.time.minute, true).show()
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
            Panel {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ change(month.minusMonths(1)) }) { Icon(Icons.Outlined.ChevronLeft, "Предыдущий месяц") }
                        Text(month.atDay(1).label("LLLL yyyy").replaceFirstChar { it.titlecase(russian) }, Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        IconButton({ change(month.plusMonths(1)) }) { Icon(Icons.Outlined.ChevronRight, "Следующий месяц") }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach { Text(it, Modifier.weight(1f),
                            textAlign = TextAlign.Center, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                    }
                    val offset = month.atDay(1).dayOfWeek.value - 1
                    for (week in 0 until (offset + month.lengthOfMonth() + 6) / 7) {
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { day ->
                                val number = week * 7 + day - offset + 1
                                val date = number.takeIf { it in 1..month.lengthOfMonth() }?.let(month::atDay)
                                val items = days[date].orEmpty()
                                val click = if (items.size == 1) ({ open(items.first()) }) else ({ if (date != null) openDate(date) })
                                Box(Modifier.weight(1f).heightIn(min = 48.dp).then(
                                    if (items.isEmpty()) Modifier else Modifier.clickable(onClick = click)
                                ).then(if (date == null) Modifier else Modifier.semantics {
                                    contentDescription = date.label() + if (items.isNotEmpty()) ", вкладов к закрытию ${items.size}" else if (date == today) ", сегодня" else ""
                                }), contentAlignment = Alignment.Center) {
                                    if (date != null) DateMark(number.toString(), items.isNotEmpty(), date == today)
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                DateMark("", false, true); Hint("Сегодня")
                DateMark("", true, false); Hint("Закрытие вклада")
            }
            SectionTitle("Сроки в этом месяце", days.values.sumOf { it.size }.toString())
            if (days.isEmpty()) Hint("В этом месяце закрытий нет.")
            days.forEach { (date, items) ->
                SectionTitle(date.label())
                Panel { items.forEachIndexed { index, deposit -> if (index > 0) Rule(); DepositRow(deposit, today) { open(deposit) } } }
            }
        }
    }
}

@Composable
private fun DateMark(text: String, closing: Boolean, today: Boolean) {
    val cell = androidx.compose.foundation.shape.RoundedCornerShape(5.dp)
    Box(Modifier.size(if (text.isEmpty()) 17.dp else 32.dp)
        .background(if (closing) colors.primaryContainer else Color.Transparent, cell), contentAlignment = Alignment.Center) {
        Text(text, color = if (closing) colors.onPrimaryContainer else colors.onSurface,
            style = MaterialTheme.typography.bodyMedium, fontWeight = if (closing || today) FontWeight.Bold else FontWeight.Normal)
        if (today) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).width(10.dp).height(2.dp).background(colors.primary))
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
