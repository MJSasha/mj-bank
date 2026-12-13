package dev.mjbank

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun DepositPeriodRow(start: LocalDate?, end: LocalDate?, today: LocalDate, title: String = stringResource(R.string.deposit_period),
    startLabel: String = stringResource(R.string.opening), endLabel: String = stringResource(R.string.maturity), allowSameDay: Boolean = false,
    onChange: (LocalDate, LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    SettingsLink(Icons.Outlined.CalendarMonth, title,
        if (start != null && end != null) "${start.label("dd.MM.yyyy")} — ${end.label("dd.MM.yyyy")}" else stringResource(R.string.choose_dates)) {
        focus.clearFocus()
        keyboard?.hide()
        open = true
    }
    if (open) CalendarDialog(
        title = title, today = today, initialMonth = YearMonth.from(start ?: today),
        start = start, end = end, range = true, bounds = calendarBounds(start ?: today, end ?: today),
        startLabel = startLabel, endLabel = endLabel, allowSameDay = allowSameDay,
        dismiss = { open = false },
    ) { first, last ->
        open = false
        onChange(first, requireNotNull(last))
    }
}

@Composable
internal fun DateRow(label: String, date: LocalDate, min: LocalDate, max: LocalDate,
    pickerTitle: String, onChange: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    InfoRow(label, date.label("dd.MM.yyyy"), Icons.Outlined.CalendarMonth,
        onClick = if (min <= max) ({ open = true }) else null)
    if (open && min <= max) CalendarDialog(
        title = pickerTitle, today = LocalDate.now(), initialMonth = YearMonth.from(date.coerceIn(min, max)),
        start = date.takeIf { it in min..max }, end = null, range = false, bounds = min..max,
        dismiss = { open = false },
    ) { first, _ ->
        open = false
        onChange(first)
    }
}

private fun calendarBounds(first: LocalDate, last: LocalDate) =
    minOf(first, LocalDate.of(1900, 1, 1))..maxOf(last, LocalDate.of(2100, 12, 31))

private enum class Period { Month, Year }

@Composable
private fun CalendarDialog(title: String, today: LocalDate, initialMonth: YearMonth,
    start: LocalDate?, end: LocalDate?, range: Boolean, bounds: ClosedRange<LocalDate>,
    startLabel: String = stringResource(R.string.opening), endLabel: String = stringResource(R.string.maturity), allowSameDay: Boolean = false,
    dismiss: () -> Unit, confirm: (LocalDate, LocalDate?) -> Unit) {
    var firstEpoch by rememberSaveable { mutableStateOf(start?.toEpochDay()) }
    var lastEpoch by rememberSaveable { mutableStateOf(end?.toEpochDay()) }
    var period by rememberSaveable { mutableStateOf(initialMonth.toString()) }
    val first = firstEpoch?.let(LocalDate::ofEpochDay)
    val last = lastEpoch?.let(LocalDate::ofEpochDay)
    val month = YearMonth.parse(period)

    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 8.dp, vertical = 12.dp).widthIn(max = 440.dp).fillMaxWidth()
                .screenEntrance(title),
            shape = MaterialTheme.shapes.large, color = colors.surface,
        ) {
            Column(Modifier.padding(8.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Heading(title)
                        if (range) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RangeEndpoint(startLabel, first, first == null || last != null, Modifier.weight(1f))
                            RangeEndpoint(endLabel, last, first != null && last == null, Modifier.weight(1f))
                        }
                    }
                    MonthBrowser(month, bounds, { period = it.toString() }) {
                        MonthGrid(month) { date ->
                            val isFirst = date == first
                            val isLast = date == last
                            val isInside = first != null && last != null && date in first..last
                            val enabled = date in bounds
                            val dateLabel = buildString {
                                append(date.label("d MMMM yyyy"))
                                if (date == today) append(stringResource(R.string.today_suffix))
                                if (range && isFirst) append(", ${startLabel.lowercase(displayLocale)}")
                                if (isLast) append(", ${endLabel.lowercase(displayLocale)}")
                            }
                            Box(
                                Modifier.fillMaxSize().selectable(isInside || isFirst, enabled = enabled, role = Role.Button,
                                    onClick = {
                                        if (!range || first == null || last != null) {
                                            firstEpoch = date.toEpochDay()
                                            lastEpoch = null
                                        } else if (date != first || allowSameDay) {
                                            firstEpoch = minOf(first, date).toEpochDay()
                                            lastEpoch = maxOf(first, date).toEpochDay()
                                        }
                                    }).semantics { contentDescription = dateLabel },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isInside) {
                                    val shape = androidx.compose.foundation.shape.RoundedCornerShape(
                                        topStart = if (isFirst || date.dayOfMonth == 1 || date.dayOfWeek.value == 1) 16.dp else 0.dp,
                                        bottomStart = if (isFirst || date.dayOfMonth == 1 || date.dayOfWeek.value == 1) 16.dp else 0.dp,
                                        topEnd = if (isLast || date.dayOfMonth == month.lengthOfMonth() || date.dayOfWeek.value == 7) 16.dp else 0.dp,
                                        bottomEnd = if (isLast || date.dayOfMonth == month.lengthOfMonth() || date.dayOfWeek.value == 7) 16.dp else 0.dp,
                                    )
                                    Box(Modifier.fillMaxWidth().height(32.dp).background(colors.primaryContainer, shape))
                                }
                                DateMark(date.dayOfMonth.toString(), today = today == date,
                                    enabled = enabled, selected = isFirst || isLast)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                    TextButton(dismiss) { Text(stringResource(R.string.cancel)) }
                    Button({ first?.let { confirm(it, last) } },
                        enabled = first != null && (!range || last != null), shape = MaterialTheme.shapes.small) { Text(stringResource(R.string.done)) }
                }
            }
        }
    }
}

@Composable
private fun RangeEndpoint(label: String, date: LocalDate?, pending: Boolean, modifier: Modifier) {
    Column(
        modifier.background(if (pending) colors.primaryContainer else colors.surfaceContainerHigh, MaterialTheme.shapes.small)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text(date?.label("dd.MM.yyyy") ?: stringResource(R.string.choose), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun MonthBrowser(month: YearMonth, bounds: ClosedRange<LocalDate> = calendarBounds(month.atDay(1), month.atEndOfMonth()),
    change: (YearMonth) -> Unit, content: @Composable () -> Unit) {
    var pick by rememberSaveable { mutableStateOf<Period?>(null) }
    val monthYearLabel = stringResource(R.string.choose_month_year)
    val low = YearMonth.from(bounds.start)
    val high = YearMonth.from(bounds.endInclusive)
    fun show(value: YearMonth) {
        change(value.coerceIn(low, high))
        pick = null
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            TextButton(
                onClick = { pick = if (pick == null) Period.Month else null },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = monthYearLabel },
                contentPadding = PaddingValues(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface),
            ) {
                Text(
                    buildAnnotatedString {
                        append(month.atDay(1).label("LLLL").replaceFirstChar { it.titlecase(displayLocale) })
                        append(" ")
                        withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append(month.year.toString()) }
                    },
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(6.dp))
                Icon(if (pick == null) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null, Modifier.size(20.dp))
            }
        }
        IconButton({ show(month.minusMonths(1)) }, enabled = month > low) {
            Icon(Icons.Outlined.ChevronLeft, stringResource(R.string.previous_month))
        }
        IconButton({ show(month.plusMonths(1)) }, enabled = month < high) {
            Icon(Icons.Outlined.ChevronRight, stringResource(R.string.next_month))
        }
    }
    if (pick != null) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = pick == Period.Month, onClick = { pick = Period.Month }, label = { Text(stringResource(R.string.month)) })
            FilterChip(selected = pick == Period.Year, onClick = { pick = Period.Year }, label = { Text(stringResource(R.string.year)) })
        }
    }
    when (pick) {
        null -> Box(Modifier.screenEntrance(month, distance = 3.dp).padding(top = 8.dp)) { content() }
        Period.Month -> PeriodList(
            (1..12).toList(), month.monthValue, firstVisible = (month.monthValue - 2).coerceAtLeast(0),
            label = { YearMonth.of(month.year, it).atDay(1).label("LLLL").replaceFirstChar { c -> c.titlecase(displayLocale) } },
            enabled = { YearMonth.of(month.year, it) in low..high },
            choose = { show(YearMonth.of(month.year, it)) },
        )
        Period.Year -> PeriodList(
            (low.year..high.year).toList(), month.year, firstVisible = (month.year - low.year - 2).coerceAtLeast(0),
            label = Int::toString, choose = { show(YearMonth.of(it, month.monthValue)) },
        )
    }
}

@Composable
private fun PeriodList(values: List<Int>, active: Int, firstVisible: Int, label: (Int) -> String,
    enabled: (Int) -> Boolean = { true }, choose: (Int) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().height(224.dp).screenEntrance(values.size), state = rememberLazyListState(firstVisible)) {
        items(values, key = { it }) { value ->
            val available = enabled(value)
            Text(
                label(value),
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .background(if (value == active) colors.primaryContainer else Color.Transparent)
                    .selectable(value == active, enabled = available, role = Role.Button, onClick = { choose(value) })
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                color = when {
                    !available -> colors.onSurfaceVariant.copy(alpha = .45f)
                    value == active -> colors.onPrimaryContainer
                    else -> colors.onSurface
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
internal fun MonthGrid(month: YearMonth, dayContent: @Composable (LocalDate) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { day ->
                Text(day.getDisplayName(TextStyle.SHORT, displayLocale).replaceFirstChar { it.titlecase(displayLocale) }, Modifier.weight(1f), textAlign = TextAlign.Center,
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            }
        }
        val offset = month.atDay(1).dayOfWeek.value - 1
        val days = month.lengthOfMonth()
        repeat((offset + days + 6) / 7) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { weekday ->
                    val number = 1 + week * 7 + weekday - offset
                    Box(Modifier.weight(1f).height(48.dp)) {
                        if (number in 1..days) dayContent(month.atDay(number))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DateMark(text: String, today: Boolean, enabled: Boolean = true,
    selected: Boolean = false, event: Boolean = false) {
    val background = if (selected) colors.primary else Color.Transparent
    val ink = when {
        selected -> colors.onPrimary
        !enabled -> colors.onSurfaceVariant.copy(alpha = .45f)
        else -> colors.onSurface
    }
    val ring = if (today && !selected) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier
    Box(Modifier.size(34.dp).background(background, CircleShape).then(ring), contentAlignment = Alignment.Center) {
        Text(text, color = ink, style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (today || selected || event) FontWeight.Bold else FontWeight.Normal)
        if (event) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp).size(4.dp).background(colors.primary, CircleShape))
    }
}
