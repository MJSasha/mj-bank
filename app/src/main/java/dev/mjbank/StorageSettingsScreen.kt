package dev.mjbank

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.mjbase.ui.MjLoadingLayout
import dev.mjbase.ui.MjPreferenceCard
import dev.mjbase.ui.MjSkeleton
import dev.mjbase.ui.MjSkeletonBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageSettingsScreen(back: () -> Unit) {
    val context = LocalContext.current
    val inbox = remember(context) { FreedomInbox(context) }
    val scope = rememberCoroutineScope()
    var days by remember(inbox) { mutableIntStateOf(inbox.historyDays) }
    var usage by remember { mutableStateOf<FreedomHistoryUsage?>(null) }
    var working by remember { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmLimit by rememberSaveable { mutableStateOf<Int?>(null) }

    LaunchedEffect(inbox) { usage = withContext(Dispatchers.IO) { inbox.historyUsage() } }

    fun updateCache(action: () -> Unit) {
        working = true
        scope.launch {
            try {
                usage = withContext(Dispatchers.IO) {
                    action()
                    inbox.historyUsage()
                }
                days = inbox.historyDays
            } finally {
                working = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header(back, stringResource(R.string.settings))
        PageBody(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 620.dp)) {
            Heading(stringResource(R.string.storage_and_cache))
            StorageCard(stringResource(R.string.freedom_history_cache), Icons.Outlined.Storage) {
                val size = usage?.let { Formatter.formatShortFileSize(context, it.bytes) }
                MjLoadingLayout(
                    loading = size == null,
                    placeholder = {
                        MjSkeleton(stringResource(R.string.loading)) {
                            Box(Modifier.height(32.dp), contentAlignment = Alignment.CenterStart) {
                                MjSkeletonBlock(Modifier.width(80.dp).height(20.dp))
                            }
                        }
                    },
                ) {
                    Text(size.orEmpty(), style = MaterialTheme.typography.headlineSmall)
                }
                Hint(stringResource(R.string.freedom_history_sources))
                OutlinedButton({ confirmClear = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled = !working && usage?.canClear == true) {
                    Text(stringResource(R.string.freedom_history_clear))
                }
            }
            StorageCard(stringResource(R.string.freedom_history_retention), Icons.Outlined.History) {
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    freedomHistoryOptions.forEach { option ->
                        FilterChip(
                            selected = option == days,
                            onClick = {
                                if (option > 0 && (days == 0 || option < days) && usage?.canClear == true) {
                                    confirmLimit = option
                                } else if (option != days) {
                                    updateCache { inbox.changeHistoryDays(option) }
                                }
                            },
                            label = { Text(if (option == 0) stringResource(R.string.freedom_history_unlimited)
                                else stringResource(R.string.freedom_history_days, option)) },
                            enabled = !working && usage != null,
                        )
                    }
                }
                Hint(stringResource(R.string.freedom_history_description))
            }
        }
    }
    if (confirmClear || confirmLimit != null) {
        val limit = confirmLimit
        fun dismiss() {
            confirmClear = false
            confirmLimit = null
        }
        AlertDialog(
            onDismissRequest = ::dismiss,
            title = {
                Text(if (limit == null) stringResource(R.string.freedom_history_clear)
                    else stringResource(R.string.freedom_history_confirm_limit, limit))
            },
            text = { Text(stringResource(if (limit == null) R.string.freedom_history_clear_description else R.string.freedom_history_description)) },
            confirmButton = {
                TextButton({
                    dismiss()
                    updateCache { if (limit == null) inbox.clearHistory() else inbox.changeHistoryDays(limit) }
                }) { Text(stringResource(if (limit == null) R.string.freedom_history_clear else R.string.freedom_history_apply)) }
            },
            dismissButton = { TextButton(::dismiss) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun StorageCard(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    MjPreferenceCard(title, icon) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
