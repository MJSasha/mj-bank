package dev.mjbank

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import dev.mjbase.ui.MjStartupArtwork
import dev.mjbase.ui.MjStartupBanner

@Composable
internal fun BankStartupBanner(windowReady: Boolean, onFinished: () -> Unit, onDarkBackdropChanged: (Boolean) -> Unit) {
    MjStartupBanner(
        artwork = MjStartupArtwork(
            rearLayer = R.drawable.startup_rear,
            frontLayer = R.drawable.startup_front,
            wordmarkLayer = R.drawable.startup_brand,
            background = colorResource(R.color.mj_icon_background),
            rearAccent = BankBlue,
            frontAccent = Color(0xFF72D6FF),
        ),
        waiting = false,
        windowReady = windowReady,
        loadingDescription = stringResource(R.string.launching),
        onDarkBackdropChanged = onDarkBackdropChanged,
        onFinished = onFinished,
    )
}
