package dev.mjbank

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.abs

@Composable
internal fun ReminderTimePicker(time: LocalTime, dismiss: () -> Unit, confirm: (LocalTime) -> Unit) {
    val hourState = rememberLazyListState(time.hour)
    val minuteState = rememberLazyListState(time.minute)
    val hour by remember(hourState, time) { derivedStateOf { hourState.centeredNumber(time.hour) } }
    val minute by remember(minuteState, time) { derivedStateOf { minuteState.centeredNumber(time.minute) } }
    val rows = if (LocalConfiguration.current.screenHeightDp < 500) 3 else 5

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 360.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.large, color = colors.surface,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.reminder_time), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeWheel(stringResource(R.string.hours), stringResource(R.string.hours_short), 24, hour, hourState, rows, Modifier.weight(1f))
                    Text(":", color = colors.primary, style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(top = 22.dp))
                    TimeWheel(stringResource(R.string.minutes), stringResource(R.string.minutes_short), 60, minute, minuteState, rows, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(dismiss) { Text(stringResource(R.string.cancel)) }
                    Button(
                        onClick = { confirm(LocalTime.of(hour, minute)) },
                        enabled = !hourState.isScrollInProgress && !minuteState.isScrollInProgress,
                        shape = MaterialTheme.shapes.small,
                    ) { Text(stringResource(R.string.done)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimeWheel(label: String, unit: String, count: Int, selected: Int, state: LazyListState, rows: Int, modifier: Modifier) {
    val rowHeight = 52.dp
    val scope = rememberCoroutineScope()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Box(Modifier.fillMaxWidth().height(rowHeight * rows), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(rowHeight).background(colors.primaryContainer, MaterialTheme.shapes.small))
            LazyColumn(
                Modifier.fillMaxSize().selectableGroup(),
                state = state,
                flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
                contentPadding = PaddingValues(vertical = rowHeight * (rows / 2)),
            ) {
                items(count) { value ->
                    val number = value.toString().padStart(2, '0')
                    val active = value == selected
                    Box(
                        Modifier.fillMaxWidth().height(rowHeight)
                            .selectable(active, role = Role.RadioButton, onClick = {
                                scope.launch { state.animateScrollToItem(value) }
                            })
                            .semantics { contentDescription = "$number $unit" },
                        contentAlignment = Alignment.Center,
                    ) {
                        val style = if (active) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge
                        Text(number, color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            style = style.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

private fun LazyListState.centeredNumber(default: Int): Int {
    val layout = layoutInfo
    val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
    return layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: default
}
