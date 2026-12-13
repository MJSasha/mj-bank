package dev.mjbank

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class Destination(val id: String, val title: String, val icon: ImageVector)
internal val destinations = listOf(
    Destination("home", "Вклады", Icons.Outlined.AccountBalanceWallet),
    Destination("calendar", "Календарь", Icons.Outlined.CalendarMonth),
    Destination("offers", "Поиск вкладов", Icons.Outlined.Search),
    Destination("settings", "Настройки", Icons.Outlined.Tune),
)

internal data class DestinationSwipe(val destination: String, val direction: Int)

internal fun Modifier.swipeBetweenDestinations(
    page: String,
    activeDestination: String,
    direction: LayoutDirection,
    systemGestures: WindowInsets,
    onSwipe: (DestinationSwipe) -> Unit,
): Modifier = pointerInput(page, activeDestination, direction, systemGestures) {
    val index = destinations.indexOfFirst { it.id == activeDestination }
    val forward = if (direction == LayoutDirection.Ltr) -1 else 1
    val minDistance = maxOf(56.dp.toPx(), viewConfiguration.touchSlop)
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.type != PointerType.Touch || down.position.x < systemGestures.getLeft(this@pointerInput, direction) ||
            down.position.x >= size.width - systemGestures.getRight(this@pointerInput, direction)
        ) return@awaitEachGesture

        var step = 0
        while (true) {
            // At the Main pass, scrollable children have already seen the move.
            val change = awaitPointerEvent().changes.singleOrNull() ?: break
            if (change.id != down.id || change.isConsumed) break
            val displacement = change.position - down.position
            if (!change.pressed) {
                if (step != 0 && displacement.x * step * forward >= minDistance) {
                    onSwipe(DestinationSwipe(destinations[index + step].id, step * forward))
                }
                break
            }
            if (step == 0) {
                if (displacement.getDistance() < viewConfiguration.touchSlop) continue
                if (abs(displacement.y) >= abs(displacement.x)) break
                step = if (displacement.x * forward > 0) 1 else -1
                if (index + step !in destinations.indices) break
            }
            change.consume()
        }
    }
}

@Composable
internal fun PhoneNavigation(active: String, swipeTarget: String?, enabled: Boolean, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val target = destinations.indexOfFirst { it.id == (swipeTarget ?: active) }.coerceAtLeast(0).toFloat()
    val leading = animateFloatAsState(target, tween(230, easing = LinearOutSlowInEasing), label = "Navigation leading edge")
    val trailing = animateFloatAsState(target, tween(295, delayMillis = 24, easing = LinearOutSlowInEasing), label = "Navigation trailing edge")

    BoxWithConstraints(
        Modifier.fillMaxWidth().height(52.dp).background(colors.surface)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
            .testTag("bottom-navigation"),
        contentAlignment = Alignment.CenterStart,
    ) {
        val slotWidth = maxWidth / destinations.size
        val pillWidth = minOf(60.dp, slotWidth)
        Box(
            Modifier.offset {
                val center = (leading.value + trailing.value) / 2f
                IntOffset((slotWidth.toPx() * (center + .5f) - pillWidth.toPx() / 2f).roundToInt(), 0)
            }.size(pillWidth, 32.dp).drawWithCache {
                val shape = Path()
                val radius = minOf(size.width, size.height) / 2f
                val stretchLimit = minOf(36.dp.toPx(), size.width * .6f)
                val slot = slotWidth.toPx()
                onDrawBehind {
                    val separation = (leading.value - trailing.value) * slot
                    val stretch = abs(separation).coerceAtMost(stretchLimit)
                    if (stretch < .5f) {
                        drawRoundRect(colors.primaryContainer, cornerRadius = CornerRadius(radius))
                    } else {
                        val deformation = stretch / stretchLimit
                        val tailRadius = radius * (1f - .36f * deformation)
                        val waistRadius = radius * (1f - .58f * deformation)
                        val tail = -stretch / 2f
                        val nose = size.width + stretch / 2f
                        val tailCenter = tail + tailRadius
                        val noseCenter = nose - radius
                        val waist = tailCenter + (noseCenter - tailCenter) * .45f
                        val y = center.y
                        shape.reset()
                        shape.arcTo(Rect(tail, y - tailRadius, tailCenter + tailRadius, y + tailRadius), 90f, 180f, true)
                        shape.cubicTo(waist, y - tailRadius, waist, y - waistRadius, noseCenter, y - radius)
                        shape.arcTo(Rect(noseCenter - radius, y - radius, nose, y + radius), -90f, 180f, false)
                        shape.cubicTo(waist, y + waistRadius, waist, y + tailRadius, tailCenter, y + tailRadius)
                        shape.close()
                        val towardsRight = (separation > 0f) == (layoutDirection == LayoutDirection.Ltr)
                        scale(if (towardsRight) 1f else -1f, 1f) {
                            drawPath(shape, colors.primaryContainer)
                        }
                    }
                }
            }.testTag("bottom-navigation-indicator"),
        )
        Row(Modifier.fillMaxSize().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            destinations.forEach { destination ->
                val selected = destination.id == active
                val tint by animateColorAsState(
                    if (selected) colors.primary else colors.onSurfaceVariant,
                    tween(150), label = "Navigation icon",
                )
                NavigationBarItem(
                    selected = selected, enabled = enabled, onClick = { onSelect(destination.id) },
                    colors = NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent),
                    icon = { Icon(destination.icon, destination.title, Modifier.size(24.dp), tint = tint) },
                )
            }
        }
    }
}
