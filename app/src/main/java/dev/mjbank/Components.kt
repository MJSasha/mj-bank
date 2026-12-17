package dev.mjbank

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.mjbase.ui.MjCard
import dev.mjbase.ui.MjField
import dev.mjbase.ui.MjIconAction
import dev.mjbase.ui.MjSectionTitle
import dev.mjbase.ui.MjChip
import dev.mjbase.ui.MjToggle
import dev.mjbase.ui.MjWordmark
import dev.mjbase.ui.mjScreenEntrance

internal val colors @Composable get() = MaterialTheme.colorScheme

@Composable internal fun Header(back: (() -> Unit)? = null, title: String = "", action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back == null) MjWordmark("Bank") else {
            MjIconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), back, Modifier.offset(x = (-8).dp))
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
    MjSectionTitle(text, Modifier.padding(top = 9.dp), action = trailing?.let { { Hint(it) } })
}

@Composable internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface) {
        Column(content = content)
    }
}

@Composable internal fun Rule() = HorizontalDivider(color = colors.outline.copy(alpha = .42f))

@Composable internal fun NativeCard(onClick: () -> Unit, content: @Composable () -> Unit) {
    MjCard(onClick, Modifier.fillMaxWidth()) { content() }
}

@Composable internal fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    MjChip(text, selected, onClick)
}

@Composable internal fun SettingsToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, description: String? = null) {
    MjToggle(label, checked, onCheckedChange, description = description)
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

@Composable internal fun SearchField(value: String, label: String, onChange: (String) -> Unit) {
    MjField(value, onChange, label, Modifier.fillMaxWidth(), leadingIcon = Icons.Outlined.Search)
}

@Composable
internal fun Modifier.screenEntrance(key: Any?, distance: androidx.compose.ui.unit.Dp = 8.dp): Modifier =
    mjScreenEntrance(key, distance)
