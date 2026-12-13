package dev.mjbank

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val colors @Composable get() = MaterialTheme.colorScheme

@Composable internal fun Wordmark() {
    Text(buildAnnotatedString {
        withStyle(SpanStyle(color = colors.primary)) { append("MJ") }
        append("Bank")
    }, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp)
}

@Composable internal fun Header(back: (() -> Unit)? = null, title: String = "", action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back == null) Wordmark() else {
            IconButton(back, Modifier.offset(x = (-8).dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад") }
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.weight(1f))
        action()
    }
}

@Composable internal fun Heading(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
}

@Composable internal fun SectionTitle(text: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (trailing != null) Hint(trailing)
    }
}

@Composable internal fun Hint(text: String) {
    Text(text, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface) {
        Column(content = content)
    }
}

@Composable internal fun Rule() = HorizontalDivider(color = colors.outline.copy(alpha = .42f))

@Composable internal fun NativeCard(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(onClick, modifier = Modifier.fillMaxWidth(), color = colors.surface, shape = MaterialTheme.shapes.medium, content = content)
}

@Composable internal fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected, onClick, { Text(text) }, Modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.small,
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primaryContainer,
            selectedLabelColor = colors.onPrimaryContainer),
        border = null)
}

@Composable internal fun SettingsToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, description: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium)
            if (description != null) Hint(description)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable internal fun InfoRow(label: String, value: String, icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    val body: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, null, tint = colors.primary)
            Text(label, Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Text(value, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            if (onClick != null) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(19.dp))
        }
    }
    if (onClick != null) Surface(onClick = onClick, color = colors.surface, content = body) else body()
}

@Composable internal fun BankIcon(bank: Bank, size: Int = 34) {
    val context = LocalContext.current
    val bitmap = remember(bank.icon) {
        bank.icon.takeIf(String::isNotEmpty)?.let {
            runCatching { context.assets.open(it).use(BitmapFactory::decodeStream)?.asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size / 4).dp))
        .background(if (bitmap == null) colors.primaryContainer else androidx.compose.ui.graphics.Color.White),
        contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize())
        else Text(bank.name.split(Regex("[\\s-]+")).filter(String::isNotBlank).let { words ->
            if (words.size > 1) words.take(2).joinToString("") { it.take(1) } else bank.name.take(2)
        }.uppercase(), color = colors.onPrimaryContainer, fontWeight = FontWeight.Bold)
    }
}

@Composable internal fun SearchField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
        leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = MaterialTheme.shapes.small,
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface))
}
