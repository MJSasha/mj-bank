package dev.mjbank

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

private val cardEasing = CubicBezierEasing(.42f, 0f, .58f, 1f)

internal data class DepositMotion(val container: Modifier, val badge: Modifier, val amount: Modifier) {
    companion object {
        val None = DepositMotion(Modifier, Modifier, Modifier)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun DepositScreens(
    route: String?,
    carouselDetailRoute: String?,
    portfolio: @Composable (@Composable (Deposit) -> DepositMotion) -> Unit,
    details: @Composable (String, DepositMotion) -> Unit,
) {
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = route,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val fromCarousel = targetState == carouselDetailRoute && initialState == null && targetState != null
                val toCarousel = initialState == carouselDetailRoute && targetState == null && initialState != null
                val duration = when {
                    fromCarousel -> 300
                    toCarousel -> 200
                    else -> 170
                }
                val delay = if (fromCarousel || toCarousel) duration / 5 else 0
                fadeIn(tween(duration - delay, delayMillis = delay, easing = LinearOutSlowInEasing)) togetherWith
                    fadeOut(tween(if (delay == 0) duration else duration / 2, easing = FastOutSlowInEasing))
            },
            label = "Deposit navigation",
        ) { screen ->
            val visibility = this
            val duration = if (route == null) 200 else 300

            @Composable
            fun bounds(key: String, part: String, overlayOrder: Float = 0f): Modifier = Modifier.sharedBounds(
                rememberSharedContentState(key to part),
                animatedVisibilityScope = visibility,
                boundsTransform = BoundsTransform { _, _ -> tween(duration, easing = cardEasing) },
                enter = fadeIn(tween(duration / 2, delayMillis = duration / 4)),
                exit = fadeOut(tween(duration / 2, delayMillis = duration / 5)),
                zIndexInOverlay = overlayOrder,
            )

            @Composable
            fun motion(key: String): DepositMotion = if (key == carouselDetailRoute) {
                DepositMotion(bounds(key, "card"), bounds(key, "badge", 1f), bounds(key, "amount", 1f))
            } else DepositMotion.None

            Box(Modifier.fillMaxSize().background(colors.background)) {
                if (screen == null) portfolio { motion("detail/${it.id}") }
                else details(screen, motion(screen))
            }
        }
    }
}
