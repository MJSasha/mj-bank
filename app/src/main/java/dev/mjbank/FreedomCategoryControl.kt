package dev.mjbank

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import java.net.URI

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FreedomCategoryControl(
    choice: FreedomCategoryChoice,
    categories: Map<String, ZenCategory>,
    enabled: Boolean,
    select: (String?) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val category = categories[choice.id]
    val uncategorized = stringResource(R.string.uncategorized)
    val label = category?.title ?: choice.title ?: uncategorized
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Hint(stringResource(R.string.zen_category))
        if (enabled && categories.isNotEmpty()) {
            OutlinedButton(
                onClick = { open = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                CategoryIcon(category, categories[category?.parentId])
                Text(label, Modifier.weight(1f).padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.onSurface)
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp))
            }
        } else {
            Text(label, Modifier.padding(vertical = 4.dp))
        }
        if (choice.source == FreedomCategorySource.History) Hint(stringResource(R.string.merchant_history))
    }

    if (open && enabled && categories.isNotEmpty()) {
        var query by rememberSaveable { mutableStateOf("") }
        val sorted = remember(categories) { categories.entries.sortedBy { it.value.title.lowercase() } }
        val search = query.trim()
        val matching = remember(categories, search) {
            sorted.filter { (_, item) ->
                item.title.contains(search, ignoreCase = true) ||
                    categories[item.parentId]?.title?.contains(search, ignoreCase = true) == true
            }
        }
        val listState = rememberLazyListState()
        LaunchedEffect(search) { listState.scrollToItem(0) }
        fun choose(id: String?) {
            open = false
            select(id)
        }
        ModalBottomSheet(onDismissRequest = { open = false }) {
            BoxWithConstraints {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.78f).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionTitle(stringResource(R.string.zen_category))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.search_categories)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        singleLine = true,
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f, fill = false).selectableGroup(),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        if (search.isEmpty() || uncategorized.contains(search, ignoreCase = true)) {
                            item {
                                CategoryOption(uncategorized, null, null, choice.id == null) { choose(null) }
                            }
                        } else if (matching.isEmpty()) {
                            item { Text(stringResource(R.string.no_matching_categories), Modifier.padding(12.dp)) }
                        }
                        items(matching, key = { it.key }) { (id, item) ->
                            CategoryOption(item.title, item, categories[item.parentId], id == choice.id) { choose(id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryOption(
    title: String,
    category: ZenCategory?,
    parent: ZenCategory?,
    selected: Boolean,
    choose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium)
            .background(if (selected) colors.secondaryContainer else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = choose)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryIcon(category, parent)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            parent?.let { Hint(it.title) }
        }
        if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = colors.onSecondaryContainer)
    }
}

@Composable
private fun CategoryIcon(category: ZenCategory?, parent: ZenCategory?) {
    val colors = MaterialTheme.colorScheme
    val accent = (category?.color ?: parent?.color)?.let { Color(it or 0xff000000.toInt()) } ?: colors.primary
    val iconId = category?.icon ?: parent?.icon
    val icon = when {
        iconId == "1001_bunch_ingredients" -> Icons.Outlined.LocalGroceryStore
        iconId?.startsWith("10") == true -> Icons.Outlined.Restaurant
        iconId?.startsWith("20") == true -> Icons.Outlined.Theaters
        iconId?.startsWith("25") == true -> Icons.Outlined.Sports
        iconId?.startsWith("30") == true -> Icons.Outlined.DirectionsCar
        iconId?.startsWith("35") == true -> Icons.Outlined.LocalGasStation
        iconId?.startsWith("40") == true -> Icons.Outlined.Flight
        iconId?.startsWith("45") == true -> Icons.Outlined.PhoneAndroid
        iconId?.startsWith("50") == true -> Icons.Outlined.ShoppingBag
        iconId?.startsWith("54") == true || iconId?.startsWith("55") == true -> Icons.Outlined.Home
        iconId?.startsWith("60") == true -> Icons.Outlined.FamilyRestroom
        iconId?.startsWith("65") == true -> Icons.Outlined.LocalHospital
        iconId?.startsWith("70") == true -> Icons.Outlined.CardGiftcard
        iconId?.startsWith("75") == true -> Icons.Outlined.Park
        iconId?.startsWith("79") == true -> Icons.Outlined.Pets
        iconId?.startsWith("85") == true -> Icons.Outlined.School
        iconId?.startsWith("90") == true || iconId?.startsWith("95") == true -> Icons.Outlined.AccountBalanceWallet
        else -> Icons.AutoMirrored.Outlined.Label
    }
    val picture = category?.picture ?: parent?.picture
    val url = remember(picture) {
        picture?.let { runCatching { URI(it) }.getOrNull() }?.takeIf {
            it.scheme.equals("https", ignoreCase = true) && it.host != null && it.userInfo == null
        }?.toASCIIString()
    }
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.2f)),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            val context = LocalContext.current
            val request = remember(context, url) {
                ImageRequest.Builder(context).data(url).decoderFactory(SvgDecoder.Factory()).build()
            }
            var loaded by remember(url) { mutableStateOf(false) }
            if (!loaded) Icon(icon, null, Modifier.size(19.dp), tint = colors.onSurface)
            AsyncImage(request, null, Modifier.size(24.dp), onSuccess = { loaded = true }, onError = { loaded = false })
        } else {
            Icon(icon, null, Modifier.size(19.dp), tint = colors.onSurface)
        }
    }
}
