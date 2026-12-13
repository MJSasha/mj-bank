package dev.mjbank

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun DateRow(
    label: String,
    date: LocalDate?,
    min: LocalDate? = null,
    max: LocalDate? = null,
    pickerTitle: String = label,
    calendarStart: LocalDate = date ?: LocalDate.now(),
    onChange: (LocalDate) -> Unit,
) {
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val canSelect = min == null || max == null || min <= max
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    InfoRow(label, date?.label("dd.MM.yyyy") ?: "Выбрать дату", Icons.Outlined.CalendarMonth,
        onClick = if (canSelect) ({
            focus.clearFocus(force = true)
            keyboard?.hide()
            pickerOpen = true
        }) else null)
    if (pickerOpen && canSelect) {
        val first = min ?: LocalDate.of(minOf(1900, calendarStart.year, max?.year ?: 1900), 1, 1)
        val last = max ?: LocalDate.of(maxOf(2100, calendarStart.year, min?.year ?: 2100), 12, 31)
        DepositDatePicker(pickerTitle, calendarStart.coerceIn(first, last), first, last,
            dismiss = { pickerOpen = false },
            confirm = {
                pickerOpen = false
                onChange(it)
            },
        )
    }
}

private enum class Period { Month, Year }

@Composable
private fun DepositDatePicker(
    title: String,
    initial: LocalDate,
    first: LocalDate,
    last: LocalDate,
    dismiss: () -> Unit,
    confirm: (LocalDate) -> Unit,
) {
    val today = LocalDate.now()
    val firstMonth = YearMonth.from(first)
    val lastMonth = YearMonth.from(last)
    var selectedEpoch by rememberSaveable { mutableLongStateOf(initial.toEpochDay()) }
    var visiblePeriod by rememberSaveable { mutableStateOf(YearMonth.from(initial).toString()) }
    var selectPeriod by rememberSaveable { mutableStateOf<Period?>(null) }
    val selected = LocalDate.ofEpochDay(selectedEpoch)
    val month = YearMonth.parse(visiblePeriod)

    fun showMonth(value: YearMonth) {
        visiblePeriod = value.coerceIn(firstMonth, lastMonth).toString()
        selectPeriod = null
    }

    Dialog(
        onDismissRequest = { if (selectPeriod == null) dismiss() else selectPeriod = null },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier.padding(horizontal = 8.dp, vertical = 12.dp).widthIn(max = 440.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.large, color = colors.surface,
        ) {
            Column(Modifier.padding(vertical = 10.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(selected.label("d MMMM yyyy"), Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            if (today in first..last) TextButton({
                                selectedEpoch = today.toEpochDay()
                                showMonth(YearMonth.from(today))
                            }) { Text("Сегодня") }
                        }
                    }
                    HorizontalDivider(color = colors.outline.copy(alpha = .34f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ showMonth(month.minusMonths(1)) }, enabled = month > firstMonth) {
                            Icon(Icons.Outlined.ChevronLeft, "Предыдущий месяц")
                        }
                        TextButton(
                            onClick = { selectPeriod = if (selectPeriod == Period.Month) null else Period.Month },
                            modifier = Modifier.weight(1f).semantics { contentDescription = "Выбрать месяц" },
                        ) { Text(month.atDay(1).label("LLLL").replaceFirstChar { it.titlecase(russian) }) }
                        TextButton(
                            onClick = { selectPeriod = if (selectPeriod == Period.Year) null else Period.Year },
                            modifier = Modifier.semantics { contentDescription = "Выбрать год" },
                        ) { Text(month.year.toString()) }
                        IconButton({ showMonth(month.plusMonths(1)) }, enabled = month < lastMonth) {
                            Icon(Icons.Outlined.ChevronRight, "Следующий месяц")
                        }
                    }
                    when (selectPeriod) {
                        null -> MonthGrid(month) { day ->
                            val enabled = day in first..last
                            Box(
                                Modifier.fillMaxSize().selectable(day == selected, enabled = enabled, role = Role.Button,
                                    onClick = { selectedEpoch = day.toEpochDay() },
                                ).semantics {
                                    contentDescription = day.label("d MMMM yyyy") + if (day == today) ", сегодня" else ""
                                },
                                contentAlignment = Alignment.Center,
                            ) { DateMark(day.dayOfMonth.toString(), day == selected, day == today, enabled) }
                        }
                        Period.Month -> PeriodList(
                            (1..12).toList(), month.monthValue, firstVisible = (month.monthValue - 2).coerceAtLeast(0),
                            label = { YearMonth.of(month.year, it).atDay(1).label("LLLL").replaceFirstChar { c -> c.titlecase(russian) } },
                            enabled = { YearMonth.of(month.year, it) in firstMonth..lastMonth },
                            choose = { showMonth(YearMonth.of(month.year, it)) },
                        )
                        Period.Year -> PeriodList(
                            (first.year..last.year).toList(), month.year, firstVisible = (month.year - first.year - 2).coerceAtLeast(0),
                            label = Int::toString, choose = { showMonth(YearMonth.of(it, month.monthValue)) },
                        )
                    }
                }
                HorizontalDivider(color = colors.outline.copy(alpha = .34f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(dismiss) { Text("Отмена") }
                    TextButton({ confirm(selected) }) { Text("Выбрать") }
                }
            }
        }
    }
}

@Composable
private fun PeriodList(values: List<Int>, active: Int, firstVisible: Int, label: (Int) -> String,
    enabled: (Int) -> Boolean = { true }, choose: (Int) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().height(224.dp), state = rememberLazyListState(firstVisible)) {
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
    Row(Modifier.fillMaxWidth()) {
        listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach { day ->
            Text(day, Modifier.weight(1f), textAlign = TextAlign.Center,
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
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

@Composable
internal fun DateMark(text: String, highlighted: Boolean, today: Boolean, enabled: Boolean = true) {
    val markerSize = when {
        text.isEmpty() -> 17.dp
        LocalDensity.current.fontScale >= 1.5f -> 40.dp
        else -> 32.dp
    }
    Box(
        Modifier.size(markerSize)
            .background(if (highlighted) colors.primaryContainer else Color.Transparent, RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = when {
            !enabled -> colors.onSurfaceVariant.copy(alpha = .45f)
            highlighted -> colors.onPrimaryContainer
            else -> colors.onSurface
        }, style = MaterialTheme.typography.bodyMedium, fontWeight = if (highlighted || today) FontWeight.Bold else FontWeight.Normal)
        if (today) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
            .width(10.dp).height(2.dp).background(colors.primary))
    }
}
