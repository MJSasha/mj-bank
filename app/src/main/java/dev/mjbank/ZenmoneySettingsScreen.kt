package dev.mjbank

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.mjbase.ui.MjPreferenceCard
import dev.mjbase.ui.MjPreferenceToggle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ZenmoneyDisabledScreen(openSettings: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Header()
        PageBody(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 620.dp)) {
            Heading(stringResource(R.string.review_debits))
            SyncEmptyState(stringResource(R.string.zenmoney_sync_disabled))
            Button(openSettings, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.connection_settings))
            }
        }
    }
}

@Composable
internal fun ZenmoneySettingsScreen(
    parent: String,
    enabled: Boolean,
    changeEnabled: (Boolean) -> Unit,
    onAccountChanged: () -> Unit,
    back: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Header(back, parent)
        PageBody(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 620.dp).imePadding()) {
            Heading(stringResource(R.string.zenmoney))
            MjPreferenceCard(stringResource(R.string.connection_settings), Icons.Outlined.Sync) {
                MjPreferenceToggle(stringResource(R.string.zenmoney_enable_sync), enabled, changeEnabled)
            }
            if (enabled) ZenmoneyConnectionSettings(onAccountChanged)
        }
    }
}

@Composable
private fun ZenmoneyConnectionSettings(onAccountChanged: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val connection = remember(context) { FreedomConnection(context) }
    val inbox = remember(context) { FreedomInbox(context) }
    val scope = rememberCoroutineScope()
    var hasAccess by remember { mutableStateOf(false) }
    var hasToken by remember { mutableStateOf(connection.hasToken) }
    var showToken by remember { mutableStateOf(!hasToken) }
    var tokenInput by remember { mutableStateOf("") }
    var accounts by remember { mutableStateOf<ZenAccounts?>(null) }
    var accountId by remember { mutableStateOf(connection.accountId) }
    var pickingAccount by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LifecycleResumeEffect(context) {
        hasAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        onPauseOrDispose { }
    }

    fun connect() {
        if (busy) return
        val pasted = tokenInput.trim()
        busy = true
        error = null
        scope.launch {
            try {
                val (loaded, statement) = withContext(Dispatchers.IO) {
                    connection.loadAccounts(pasted) to inbox.statementRows()
                }
                accounts = loaded
                hasToken = true
                tokenInput = ""
                showToken = false
                val selected = connection.resolveAccount(loaded, statement)
                if (selected != accountId) onAccountChanged()
                accountId = selected
                pickingAccount = selected == null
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

    error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error) }
    SettingsGroup {
        if (showToken || accounts == null) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showToken) {
                    OutlinedTextField(tokenInput, { tokenInput = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.zen_token)) }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), enabled = !busy, singleLine = true)
                }
                FilledTonalButton(::connect, Modifier.heightIn(min = 48.dp),
                    enabled = !busy && (if (showToken) tokenInput.isNotBlank() else hasToken)) {
                    Text(stringResource(when {
                        busy -> R.string.loading
                        showToken -> R.string.connect
                        else -> R.string.load_accounts
                    }))
                }
            }
        }
        accounts?.let { loaded ->
            if (loaded.accounts.isEmpty()) {
                Box(Modifier.padding(16.dp)) { Hint(stringResource(R.string.no_expense_account)) }
            } else {
                val selectedAccount = loaded.accounts.firstOrNull { it.id == accountId }
                SettingsLink(Icons.Outlined.AccountBalanceWallet, stringResource(R.string.debit_account),
                    selectedAccount?.let { "${it.name} · ${it.currency}" } ?: stringResource(R.string.choose_account),
                    expanded = pickingAccount) { if (!busy) pickingAccount = !pickingAccount }
                if (pickingAccount) loaded.accounts.forEach { account ->
                    SettingsLink(Icons.Outlined.AccountBalanceWallet, account.name, account.currency) {
                        if (!busy) {
                            if (accountId != account.id) onAccountChanged()
                            accountId = account.id
                            connection.accountId = account.id
                            pickingAccount = false
                        }
                    }
                }
            }
        }
        if (hasToken && !showToken) {
            if (accounts != null) {
                TextButton(::connect, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                    enabled = !busy) { Text(stringResource(R.string.refresh_data)) }
            }
            TextButton({ showToken = true }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                enabled = !busy) { Text(stringResource(R.string.replace_token)) }
        }
    }
    SettingsGroup {
        SettingsLink(Icons.Outlined.Notifications, stringResource(R.string.freedom_notifications),
            stringResource(if (hasAccess) R.string.access_granted else R.string.grant_in_settings)) {
            try {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                error = resources.getString(R.string.grant_notification_access)
            }
        }
    }
}
