package dev.mjbank

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope.ResizeMode
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale

internal val DepositPrototypeEaseInOut = CubicBezierEasing(.42f, 0f, .58f, 1f)
private val dissolveEasing = CubicBezierEasing(0f, 0f, .58f, 1f)
private const val DepositOpenMillis = 300
private const val DepositReturnMillis = 200
private const val DepositDissolveMillis = 170

internal data class DepositMotion(
    val container: Modifier,
    val bank: Modifier,
    val badge: Modifier,
    val amount: Modifier,
    private val surface: Modifier = Modifier,
    private val expansion: State<Float>? = null,
) {
    fun surfaceColor(card: Color, detail: Color, shape: Shape, expanded: Boolean = false) = surface.clip(shape).drawBehind {
        drawRect(expansion?.let { lerp(card, detail, it.value) } ?: if (expanded) detail else card)
    }

    fun detailLabel() = Modifier.graphicsLayer {
        alpha = expansion?.let { ((it.value - .7f) / .3f).coerceIn(0f, 1f) } ?: 1f
    }

    companion object {
        val None = DepositMotion(Modifier, Modifier, Modifier, Modifier)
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
    val navigation = updateTransition(route, label = "Deposit navigation")
    val expansion = navigation.animateFloat(
        transitionSpec = {
            val duration = when {
                initialState == null && targetState == carouselDetailRoute -> DepositOpenMillis
                targetState == null && initialState == carouselDetailRoute -> DepositReturnMillis
                else -> DepositDissolveMillis
            }
            tween(duration, easing = DepositPrototypeEaseInOut)
        },
        label = "Deposit card surface",
    ) { if (it == null) 0f else 1f }
    SharedTransitionLayout(Modifier.fillMaxSize().background(colors.background)) {
        navigation.AnimatedContent(
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val fromCarousel = targetState == carouselDetailRoute && initialState == null && targetState != null
                val toCarousel = initialState == carouselDetailRoute && targetState == null && initialState != null
                val duration = when {
                    fromCarousel -> DepositOpenMillis
                    toCarousel -> DepositReturnMillis
                    else -> DepositDissolveMillis
                }
                val fade = if (fromCarousel || toCarousel) {
                    // Shared layers render independently in the overlay. Only the surrounding content fades.
                    val exitDuration = duration * 2 / 5
                    fadeIn(tween(duration - exitDuration, delayMillis = exitDuration, easing = dissolveEasing)) togetherWith
                        fadeOut(tween(exitDuration, easing = dissolveEasing))
                } else {
                    fadeIn(tween(duration, easing = dissolveEasing)) togetherWith
                        fadeOut(tween(duration, easing = dissolveEasing))
                }
                // The scaffold already changes the viewport as the bottom bar enters or leaves.
                // Only animate the shared card bounds and the content opacity inside it.
                fade.using(null)
            },
        ) { screen ->
            val visibility = this
            val duration = if (route == null) DepositReturnMillis else DepositOpenMillis
            val exitDuration = duration * 2 / 5
            val transform = BoundsTransform { _, _ -> tween(duration, easing = DepositPrototypeEaseInOut) }

            @Composable
            fun bounds(key: String, part: String, resizeMode: ResizeMode, overlayOrder: Float, fadeThrough: Boolean = false): Modifier = Modifier.sharedBounds(
                rememberSharedContentState(key to part),
                animatedVisibilityScope = visibility,
                boundsTransform = transform,
                resizeMode = resizeMode,
                enter = if (fadeThrough) {
                    fadeIn(tween(duration - exitDuration, delayMillis = exitDuration, easing = dissolveEasing))
                } else fadeIn(tween(duration, easing = DepositPrototypeEaseInOut)),
                exit = fadeOut(tween(if (fadeThrough) exitDuration else duration, easing = DepositPrototypeEaseInOut)),
                zIndexInOverlay = overlayOrder,
            )

            @Composable
            // The carousel must register its layer positions before the tap that creates the detail screen.
            fun motion(key: String): DepositMotion = if (screen == null || key == carouselDetailRoute) {
                val textBounds = ResizeMode.scaleToBounds(ContentScale.FillHeight, Alignment.CenterStart)
                DepositMotion(
                    container = bounds(key, "card", ResizeMode.RemeasureToBounds, 1f, fadeThrough = true),
                    bank = bounds(key, "bank", textBounds, 2f),
                    badge = bounds(key, "badge", ResizeMode.scaleToBounds(), 3f),
                    amount = bounds(key, "amount", textBounds, 2f),
                    surface = Modifier.sharedElement(
                        rememberSharedContentState(key to "surface"), visibility, boundsTransform = transform,
                    ),
                    expansion = expansion.takeIf { key == carouselDetailRoute },
                )
            } else DepositMotion.None

            Box(Modifier.fillMaxSize()) {
                if (screen == null) portfolio { motion("detail/${it.id}") }
                else details(screen, motion(screen))
            }
        }
    }
}
