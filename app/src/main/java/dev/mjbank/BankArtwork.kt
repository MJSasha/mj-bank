package dev.mjbank

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.mjbase.ui.MjDefaults
import kotlinx.coroutines.launch
import java.time.LocalDate

private data class BankArtwork(val mark: Bitmap?, val color: Color?)

private val bankColors = mapOf(
    "ru-tbank" to Color(0xFFFFDD2D),
    "ru-sber" to Color(0xFF20A952),
    "ru-alfa" to Color(0xFFEF3124),
    "ru-vtb" to Color(0xFF1556BB),
    "kz-kaspi" to Color(0xFFF14635),
    "rs-yettel" to Color(0xFF193E40),
)

@Composable
private fun rememberBankArtwork(bank: Bank): BankArtwork {
    val assets = LocalContext.current.assets
    return remember(assets, bank.id, bank.icon) {
        val mark = bank.icon.takeIf(String::isNotBlank)?.let { path ->
            runCatching { assets.open(path).use(BitmapFactory::decodeStream) }.getOrNull()
        }
        BankArtwork(mark, bankColors[bank.id] ?: mark?.accent())
    }
}

private fun Bitmap.accent(): Color? {
    val bins = IntArray(36)
    val samples = IntArray(36)
    val scores = FloatArray(36)
    val hsv = FloatArray(3)
    for (y in 0 until height step maxOf(1, height / 20)) {
        for (x in 0 until width step maxOf(1, width / 20)) {
            val pixel = getPixel(x, y)
            if (android.graphics.Color.alpha(pixel) < 192) continue
            android.graphics.Color.colorToHSV(pixel, hsv)
            if (hsv[1] < .28f || hsv[2] < .22f) continue
            val bin = (hsv[0] / 10).toInt().coerceIn(0, 35)
            bins[bin]++
            val score = hsv[1] * hsv[2]
            if (score > scores[bin]) {
                scores[bin] = score
                samples[bin] = pixel
            }
        }
    }
    val mostCommon = bins.indices.maxBy { bins[it] }
    return samples[mostCommon].takeIf { bins[mostCommon] > 0 }?.let { Color(it).copy(alpha = 1f) }
}

@Composable
internal fun BankIcon(bank: Bank, size: Int = 38, modifier: Modifier = Modifier) {
    val artwork = rememberBankArtwork(bank)
    BankBadge(bank, artwork, size, (artwork.color ?: colors.primary).copy(alpha = .13f).compositeOver(colors.surfaceContainerHigh), modifier)
}

@Composable
private fun BankBadge(bank: Bank, artwork: BankArtwork, size: Int, tile: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size.dp).background(tile, RoundedCornerShape((size / 3).dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork.mark != null) {
            val mark = remember(artwork.mark) { artwork.mark.asImageBitmap() }
            Image(mark, null, Modifier.fillMaxSize(.72f).clip(RoundedCornerShape((size / 6).dp)))
        } else {
            val letters = bank.name.trim().split(Regex("[\\s-]+")).filter { it.isNotEmpty() }
            val abbreviation = if (letters.size > 1) letters.take(2).joinToString("") { it.take(1) } else bank.name.take(2)
            Text(abbreviation.uppercase(), color = if (tile.luminance() > .179f) Color(0xFF101726) else Color.White,
                fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
internal fun MaturityCarousel(
    deposits: List<Deposit>,
    today: LocalDate,
    open: (Deposit) -> Unit,
    cardMotion: @Composable (Deposit) -> DepositMotion,
) {
    val ordered = remember(deposits, today) { deposits.sortedBy { it.terms.due < today }.take(3) }
    val pager = rememberPagerState { ordered.size }
    SectionTitle(stringResource(R.string.maturity_title))
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxWidth().testTag("maturity-carousel"),
        contentPadding = PaddingValues(end = if (ordered.size > 1 && LocalConfiguration.current.fontScale < 1.5f) 34.dp else 0.dp),
        pageSpacing = 8.dp,
        key = { ordered[it].id },
    ) { index ->
        val deposit = ordered[index]
        val motion = cardMotion(deposit)
        val artwork = rememberBankArtwork(deposit.bank)
        val container = lerp(artwork.color ?: colors.primary, colors.surface, .16f)
        val darkInk = container.luminance() > .179f
        val ink = if (darkInk) Color.Black else Color.White
        val logoTile = if (darkInk) Color.White.copy(alpha = .35f).compositeOver(container)
            else Color.White.copy(alpha = .92f).compositeOver(container)
        Surface(
            onClick = { open(deposit) }, modifier = Modifier.fillMaxWidth().then(motion.container),
            color = container, contentColor = ink, shape = MaterialTheme.shapes.medium,
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(deposit.bank.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(deposit.terms.due.label(if (deposit.terms.due.year == today.year) "d MMMM" else "d MMM yyyy"),
                            style = MaterialTheme.typography.headlineMedium)
                    }
                    BankBadge(deposit.bank, artwork, 52, logoTile, motion.badge)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(dueLabel(deposit.terms.due, today), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        Text(deposit.terms.money, motion.amount, textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    }
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp))
                }
            }
        }
    }
    if (ordered.size > 1) {
        val scope = rememberCoroutineScope()
        val currentPage = pager.currentPage.coerceAtMost(ordered.lastIndex)
        val pageLabel = stringResource(R.string.carousel_pages)
        val position = stringResource(R.string.carousel_position, currentPage + 1, ordered.size)
        Row(
            Modifier.fillMaxWidth().testTag("maturity-carousel-indicator").selectableGroup().semantics {
                contentDescription = pageLabel
                stateDescription = position
            },
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(ordered.size) { index ->
                val selected = index == currentPage
                val label = stringResource(R.string.carousel_position, index + 1, ordered.size)
                val inward = if (ordered.size == 2) 16.dp else 20.dp
                val dotOffset = when (index) {
                    0 -> inward
                    ordered.lastIndex -> -inward
                    else -> 0.dp
                }
                val color by animateColorAsState(
                    if (selected) colors.primary else colors.outline,
                    tween(150),
                    label = "Maturity page indicator",
                )
                Box(
                    Modifier.size(MjDefaults.minimumTarget).clip(CircleShape)
                        .selectable(selected, role = Role.Tab) {
                            scope.launch {
                                if (ValueAnimator.areAnimatorsEnabled()) pager.animateScrollToPage(index)
                                else pager.scrollToPage(index)
                            }
                        }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.offset(x = dotOffset).size(6.dp).background(color, CircleShape))
                }
            }
        }
    }
}
