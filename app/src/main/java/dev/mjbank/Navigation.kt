package dev.mjbank

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector

internal data class Destination(val id: String, val title: Int, val icon: ImageVector)
internal val destinations = listOf(
    Destination("home", R.string.deposits, Icons.Outlined.AccountBalanceWallet),
    Destination("zenmoney", R.string.zenmoney, Icons.Outlined.Sync),
    Destination("settings", R.string.settings, Icons.Outlined.Tune),
)
