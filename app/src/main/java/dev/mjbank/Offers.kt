package dev.mjbank

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class Offer(
    val bank: Bank, val title: String, val currency: String?, val months: Int?, val url: String,
    val conditions: String, val route: String, val rate: BigDecimal?, val rateKind: String?, val verified: Instant?,
    val expiry: LocalDate?, val minimum: BigDecimal?, val maximum: BigDecimal?, val payout: String?,
    val online: Boolean, val requiresClient: Boolean, val requiresSalary: Boolean, val appUrl: String?,
) {
    val id get() = bank.id
    fun freshRate(now: Instant): BigDecimal? = rate?.takeIf {
        verified != null && now >= verified && now < verified.plusSeconds(86_400) &&
            (expiry == null || now.atZone(ZoneId.of("Europe/Belgrade")).toLocalDate() <= expiry)
    }
    fun rateLabel(now: Instant) = freshRate(now)?.let { "${it.formatted()} % · ${rateKind.orEmpty()}" } ?: "Уточнить в банке"
    fun income(now: Instant, currency: String, amount: BigDecimal?, months: Int?, alreadyClient: Boolean,
        salary: Boolean): BigDecimal? {
        val interest = freshRate(now) ?: return null
        // Only calculate for fully specified, comparable simple-interest offers.
        if (amount == null || currency.isEmpty() || currency != this.currency || months == null || months != this.months ||
            minimum == null || maximum == null || amount !in minimum..maximum || (requiresClient && !alreadyClient) ||
            (requiresSalary && !salary) || payout != "В конце срока" || rateKind != "NKS = EKS") return null
        return (amount * interest * months.toBigDecimal()).divide(BigDecimal(1200), 2, RoundingMode.HALF_UP)
    }
}

internal fun loadOffers(context: Context, banks: List<Bank>): List<Offer> {
    val lookup = banks.associateBy { it.id }
    return JSONArray(context.assets.open("offers.json").bufferedReader().use { it.readText() }).objects().map { j ->
        fun str(key: String) = j.optString(key).takeIf(String::isNotEmpty)
        Offer(lookup.getValue(j.getString("bank")), j.getString("title"), str("currency"),
            j.optInt("months").takeIf { it > 0 }, j.getString("url"), j.getString("conditions"), j.getString("route"),
            str("rate")?.toBigDecimal(), str("rateKind"), str("verifiedAt")?.let(Instant::parse),
            str("validUntil")?.let(LocalDate::parse), str("minimum")?.toBigDecimal(), str("maximum")?.toBigDecimal(),
            str("payout"), j.optBoolean("online"), j.optBoolean("client"), j.optBoolean("salary"), str("appUrl"))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OfferSearch(offers: List<Offer>, selected: List<String>, select: (String) -> Unit, open: (Offer) -> Unit, compare: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var termText by rememberSaveable { mutableStateOf("") }
    var client by rememberSaveable { mutableStateOf(false) }
    var online by rememberSaveable { mutableStateOf(false) }
    var acceptsSalary by rememberSaveable { mutableStateOf(false) }
    var filters by rememberSaveable { mutableStateOf(false) }
    val amount = parseDecimal(amountText)?.takeIf { it.signum() > 0 }
    val months = termText.toIntOrNull()?.takeIf { it > 0 }
    val now by rememberOfferClock()
    val available = offers.filter { offer ->
        (country.isEmpty() || offer.bank.country == country) &&
            (currency.isEmpty() || offer.currency == null || offer.currency == currency) &&
            (amount == null || (offer.minimum == null || amount >= offer.minimum) && (offer.maximum == null || amount <= offer.maximum)) &&
            (months == null || offer.months == null || offer.months == months) &&
            (!online || offer.online) &&
            matchesQuery(query, offer.title, offer.bank.name, offer.bank.aliases, countries[offer.bank.country].orEmpty(),
                offer.bank.country, offer.currency.orEmpty())
    }
    val ranked = available.associateWith { it.income(now, currency, amount, months, client, acceptsSalary) }
    val comparable = available.filter { ranked[it] != null }.sortedByDescending { ranked[it] }
    val other = available - comparable.toSet()
    Column {
        Header()
        PageBody {
            Heading("Поиск вкладов")
            SearchField(query, "Банк, вклад или валюта") { query = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Pill("Все страны", country.isEmpty()) { country = "" }
                countries.forEach { (code, name) -> Pill(name, country == code) { country = code } }
            }
            TextButton({ filters = !filters }) {
                Icon(Icons.Outlined.Tune, null)
                Spacer(Modifier.width(6.dp))
                Text(if (filters) "Скрыть фильтры" else "Условия поиска")
            }
            if (filters) Panel {
                val currencyDisplay = currency.ifEmpty { "Любая" }
                ChoiceRow("Валюта", currencyDisplay, listOf("Любая") + currencies.keys) { currency = it.takeUnless { it == "Любая" }.orEmpty() }
                OutlinedTextField(amountText, { amountText = it.take(22) }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    label = { Text("Сумма") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, isError = amountText.isNotBlank() && amount == null)
                OutlinedTextField(termText, { termText = it.take(3) }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    label = { Text("Срок в месяцах") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, isError = termText.isNotBlank() && months == null)
                SettingsToggle("Я уже клиент", client, { client = it }, "Учитывать при расчёте условия для действующих клиентов")
                Rule()
                SettingsToggle("Открывается онлайн", online, { online = it })
                Rule()
                SettingsToggle("Готов перевести зарплату", acceptsSalary, { acceptsSalary = it })
            }
            Hint("Ставки с истёкшим сроком проверки уточняйте в банке.")
            OutlinedButton(compare, enabled = selected.size == 2, shape = MaterialTheme.shapes.small) {
                Text("Сравнить предложения · ${selected.size}/2")
            }
            if (selected.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                selected.forEach { id ->
                    offers.firstOrNull { it.id == id }?.let { offer ->
                        InputChip(true, { select(id) }, { Text(offer.bank.name) },
                            trailingIcon = { Icon(Icons.Outlined.Close, "Убрать из сравнения", Modifier.size(18.dp)) })
                    }
                }
            }
            if (available.isEmpty()) {
                SectionTitle("Предложений не найдено")
                Hint("Попробуйте другое название или страну.")
                TextButton({ query = ""; country = ""; currency = ""; amountText = ""; termText = ""; online = false }) { Text("Сбросить поиск") }
            }
            if (comparable.isNotEmpty()) {
                SectionTitle("Лучшие среди проверенных для ваших условий", comparable.size.toString())
                Hint("Расчёт за $months мес. от ${amount?.formatted()} $currency, до индивидуальных налогов. Проценты в конце срока.")
                OfferRows(comparable, ranked, now, selected, select, open)
            }
            if (other.isNotEmpty()) {
                SectionTitle(if (comparable.isEmpty()) "Предложения" else "Уточнить условия в банке", other.size.toString())
                OfferRows(other, ranked, now, selected, select, open)
            }
        }
    }
}

@Composable
private fun OfferRows(list: List<Offer>, ranked: Map<Offer, BigDecimal?>, now: Instant, selected: List<String>,
    select: (String) -> Unit, open: (Offer) -> Unit) {
    Panel {
        list.forEachIndexed { index, offer ->
            if (index > 0) Rule()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { open(offer) }, modifier = Modifier.weight(1f), color = colors.surface) {
                    Row(Modifier.padding(start = 12.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BankIcon(offer.bank, 31)
                        Column(Modifier.weight(1f)) {
                            Text("${offer.bank.name} · ${offer.bank.country}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            Text(offer.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            val terms = listOfNotNull(offer.months?.let { "$it мес." }, offer.currency,
                                if (offer.requiresSalary) "Перевод зарплаты" else null)
                            Text(terms.joinToString(" · ").ifEmpty { "Условия в банке" }, color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        val income = ranked[offer]
                        val rate = offer.freshRate(now)
                        if (income != null) Text("+${income.formatted()} ${offer.currency}", style = MaterialTheme.typography.bodySmall)
                        else if (rate != null) Text("${rate.formatted()} %", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    }
                }
                val picked = offer.id in selected
                IconButton({ select(offer.id) }, enabled = picked || selected.size < 2) {
                    Icon(if (picked) Icons.Outlined.Check else Icons.Outlined.Add,
                        if (picked) "Убрать из сравнения · ${offer.bank.name}" else "Сравнить · ${offer.bank.name}",
                        tint = if (picked || selected.size < 2) colors.primary else colors.onSurfaceVariant.copy(alpha = .5f))
                }
            }
        }
    }
}

@Composable
internal fun Comparison(offers: List<Offer>, back: () -> Unit, open: (Offer) -> Unit) {
    val now by rememberOfferClock()
    Column {
        Header(back, "Поиск вкладов")
        PageBody {
            Heading("Сравнение")
            Hint("Условия подтверждает банк перед оформлением.")
            Panel {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    offers.forEach { offer -> Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        BankIcon(offer.bank)
                        Text(offer.bank.name, fontWeight = FontWeight.Bold)
                        Text(offer.title, style = MaterialTheme.typography.bodyMedium)
                    } }
                }
                listOf<Pair<String, (Offer) -> String>>(
                    "Ставка в год" to { it.rateLabel(now) },
                    "Валюта" to { it.currency ?: "Уточнить в банке" },
                    "Срок" to { it.months?.let { m -> "$m мес." } ?: "Уточнить в банке" },
                    "Выплата процентов" to { it.payout ?: "Уточнить в банке" },
                    "Условия" to { it.conditions },
                ).forEach { (label, read) ->
                    Rule()
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Hint(label)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            offers.forEach { Text(read(it), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
                Rule()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    offers.forEach { offer -> TextButton({ open(offer) }, Modifier.weight(1f)) { Text("О вкладе") } }
                }
            }
        }
    }
}

@Composable
internal fun OfferDetail(offer: Offer, fromCompare: Boolean, back: () -> Unit) {
    val context = LocalContext.current
    var failed by rememberSaveable { mutableStateOf(false) }
    val now by rememberOfferClock()
    Column {
        Header(back, if (fromCompare) "Сравнение" else "Поиск вкладов")
        PageBody {
            BankLine(offer.bank)
            Heading(offer.title)
            Panel {
                InfoRow("Годовая ставка", offer.rateLabel(now)); Rule()
                InfoRow("Срок", offer.months?.let { "$it мес." } ?: "Уточнить в банке"); Rule()
                InfoRow("Валюта", offer.currency ?: "Уточнить в банке")
            }
            SectionTitle("Условия")
            Text(offer.conditions)
            SectionTitle("Как открыть")
            Text(offer.route)
            Hint("Доступность для резидентов и нерезидентов, расходы и действующие условия уточните в банке.")
            Button({
                val appOpened = if (offer.appUrl != null && Build.VERSION.SDK_INT >= 30) runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(offer.appUrl))
                        .addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER or Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT))
                }.isSuccess else false
                failed = !appOpened && runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(offer.url))) }.isFailure
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) { Text("Перейти в банк") }
            if (failed) Text("Не удалось открыть страницу. ${offer.url}", color = colors.error)
        }
    }
}

@Composable
private fun rememberOfferClock() = produceState(Instant.now()) {
    while (true) {
        kotlinx.coroutines.delay(30_000)
        value = Instant.now()
    }
}
