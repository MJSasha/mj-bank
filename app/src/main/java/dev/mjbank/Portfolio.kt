package dev.mjbank

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.text.NumberFormat
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private val russian = Locale.forLanguageTag("ru")
internal val displayLocale: Locale
    get() = Locale.getDefault().takeIf { it.language == "en" } ?: russian
internal val countries = linkedMapOf("RU" to R.string.country_ru, "KZ" to R.string.country_kz, "RS" to R.string.country_rs)
internal val currencies = linkedMapOf("RUB" to "₽", "KZT" to "₸", "RSD" to "RSD", "EUR" to "€", "USD" to "$")
internal const val DAY_AFTER_CLOSURE = -1
internal val reminderLabels = linkedMapOf(
    7 to R.string.reminder_week_before,
    3 to R.string.reminder_three_days_before,
    1 to R.string.reminder_day_before,
    0 to R.string.reminder_maturity_day,
    DAY_AFTER_CLOSURE to R.string.reminder_day_after_closure,
)
// Payout values are persisted with their original labels.
internal val payoutLabels = linkedMapOf(
    "В конце срока" to R.string.payout_at_maturity,
    "Ежемесячно" to R.string.payout_monthly,
    "С капитализацией" to R.string.payout_compounded,
    "По договору" to R.string.payout_as_agreed,
)
internal val payouts = payoutLabels.keys.toList()

internal fun LocalDate.label(pattern: String = "d MMMM"): String {
    val locale = displayLocale
    val localizedPattern = if (locale.language == "en") when (pattern) {
        "d MMM" -> "MMM d"
        "d MMMM" -> "MMMM d"
        "d MMM yyyy" -> "MMM d, yyyy"
        "d MMMM yyyy" -> "MMMM d, yyyy"
        "dd.MM.yyyy" -> "MM/dd/yyyy"
        else -> pattern
    } else pattern
    return format(DateTimeFormatter.ofPattern(localizedPattern, locale))
}
internal fun BigDecimal.formatted() = NumberFormat.getNumberInstance(displayLocale).apply {
    maximumFractionDigits = 8
}.format(this).replace('\u00a0', '\u202f')
internal fun decimalInput(text: String, decimals: Int): String? {
    val clean = text.filterNot { it.isWhitespace() || Character.isSpaceChar(it) }
    return clean.takeIf { it.matches(Regex("[0-9]{0,19}([.,][0-9]{0,$decimals})?")) }
}

internal fun parseDecimal(text: String) = decimalInput(text, 8)?.replace(',', '.')?.toBigDecimalOrNull()
internal fun matchesQuery(query: String, vararg text: String): Boolean {
    fun normalize(value: String) = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('đ', 'd')
    val haystack = normalize(text.joinToString(" "))
    return normalize(query).trim().split(Regex("\\s+")).all { it in haystack }
}

internal data class Bank(val id: String, val country: String, val name: String, val aliases: String = "", val icon: String = "") {
    fun matches(query: String): Boolean {
        val region = Locale.forLanguageTag("und-$country")
        return matchesQuery(query, name, aliases, region.getDisplayCountry(russian), region.getDisplayCountry(Locale.ENGLISH), country)
    }
}

internal fun loadBanks(context: Context): List<Bank> =
    JSONArray(context.assets.open("banks.json").bufferedReader().use { it.readText() }).objects().map {
        Bank(it.getString("id"), it.getString("country"), it.getString("name"), it.getString("aliases"), it.optString("icon"))
    }

internal data class Terms(
    val amount: BigDecimal,
    val currency: String,
    val rate: BigDecimal,
    val opened: LocalDate,
    val due: LocalDate,
    val payout: String,
    val autoRenew: Boolean,
) {
    val money get() = "${amount.formatted()} ${currencies.getValue(currency)}"
    fun json() = JSONObject().put("amount", amount.toPlainString()).put("currency", currency)
        .put("rate", rate.toPlainString()).put("opened", opened).put("due", due).put("payout", payout).put("autoRenew", autoRenew)
    companion object {
        fun read(j: JSONObject) = Terms(j.getString("amount").toBigDecimal(), j.getString("currency"),
            j.getString("rate").toBigDecimal(), LocalDate.parse(j.getString("opened")),
            LocalDate.parse(j.getString("due")), j.getString("payout"), j.getBoolean("autoRenew"))
    }
}

internal data class ReminderSettings(
    val enabled: Boolean = true,
    val days: List<Int> = listOf(3, 1),
    val time: LocalTime = LocalTime.of(9, 0),
) {
    fun summary(context: Context): String = when {
        !enabled -> context.getString(R.string.reminders_off)
        days.isEmpty() -> context.getString(R.string.reminder_days_missing)
        else -> days.sortedDescending().joinToString(" · ") { context.getString(reminderLabels.getValue(it)) }
    }
    fun json() = JSONObject().put("enabled", enabled).put("days", JSONArray(days)).put("time", time)
    companion object {
        fun read(j: JSONObject): ReminderSettings {
            val days = j.getJSONArray("days")
            return ReminderSettings(j.getBoolean("enabled"), List(days.length()) { days.getInt(it) }, LocalTime.parse(j.getString("time")))
        }
    }
}

internal data class Deposit(
    val id: String,
    val bank: Bank,
    val name: String,
    val terms: Terms,
    val reminders: ReminderSettings,
    val scheduleSince: Instant,
    val closed: LocalDate? = null,
    val history: List<Terms> = emptyList(),
) {
    fun json() = JSONObject().put("id", id).put("bankId", bank.id).put("bankName", bank.name)
        .put("country", bank.country).put("name", name).put("terms", terms.json()).put("reminders", reminders.json())
        .put("scheduleSince", scheduleSince).put("closed", closed?.toString().orEmpty()).put("history", JSONArray(history.map { it.json() }))
    companion object {
        fun read(j: JSONObject, banks: Map<String, Bank>): Deposit {
            val bankId = j.getString("bankId")
            val bank = banks[bankId] ?: Bank(bankId, j.getString("country"), j.getString("bankName"))
            return Deposit(
                j.getString("id"), bank, j.getString("name"), Terms.read(j.getJSONObject("terms")),
                ReminderSettings.read(j.getJSONObject("reminders")), Instant.parse(j.getString("scheduleSince")),
                j.optString("closed").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                j.getJSONArray("history").objects().map(Terms::read),
            )
        }
    }
}

internal fun JSONArray.objects() = List(length()) { getJSONObject(it) }
internal fun activeDeposits(deposits: List<Deposit>) = deposits.filter { it.closed == null }
    .sortedWith(compareBy({ it.terms.due }, { it.name }, { it.id }))
internal fun currencyTotals(active: List<Deposit>) = active.groupBy { it.terms.currency }
    .mapValues { (_, deposits) -> deposits.fold(BigDecimal.ZERO) { sum, deposit -> sum + deposit.terms.amount } }

internal class Portfolio(private val context: Context) {
    internal val prefs = context.getSharedPreferences("portfolio", Context.MODE_PRIVATE)
    val banks = loadBanks(context)
    private val bankMap = banks.associateBy { it.id }
    var deposits by mutableStateOf(readDeposits())
        private set
    var defaults by mutableStateOf(prefs.getString("reminders", null)?.let { ReminderSettings.read(JSONObject(it)) } ?: ReminderSettings())
        private set
    var theme by mutableStateOf(prefs.getString("theme", "system") ?: "system")
        private set

    private fun readDeposits() = JSONArray(prefs.getString("deposits", "[]")).objects().map { Deposit.read(it, bankMap) }

    fun create(draft: Deposit): Deposit {
        val ids = deposits.mapTo(mutableSetOf()) { it.id }
        val id = generateSequence { UUID.randomUUID().toString() }.first { it !in ids }
        val deposit = draft.copy(id = id)
        persist(deposits + deposit)
        ReminderDelivery.schedule(context, this)
        return deposit
    }

    fun save(deposit: Deposit) {
        val old = deposits.find { it.id == deposit.id }
        val updated = deposits.filterNot { it.id == deposit.id } + deposit
        persist(updated)
        if (old?.terms?.due != deposit.terms.due || deposit.closed != null || old.reminders != deposit.reminders) {
            ReminderDelivery.cancelVisible(context, deposit)
        }
        ReminderDelivery.schedule(context, this)
    }

    private fun persist(updated: List<Deposit>) {
        prefs.edit().putString("deposits", JSONArray(updated.map { it.json() }).toString()).apply()
        deposits = updated
    }

    fun changeDefaults(value: ReminderSettings) {
        prefs.edit().putString("reminders", value.json().toString()).apply()
        defaults = value
    }

    fun changeTheme(value: String) {
        prefs.edit().putString("theme", value).apply()
        theme = value
    }
}

internal data class ReminderEvent(val days: Int, val at: Instant, val key: String)
internal fun reminderEvents(deposit: Deposit, zone: ZoneId): List<ReminderEvent> {
    if (!deposit.reminders.enabled) return emptyList()
    return deposit.reminders.days.filter { deposit.closed == null || it == DAY_AFTER_CLOSURE }.map { days ->
        val closure = deposit.closed ?: deposit.terms.due
        val at = closure.minusDays(days.toLong()).atTime(deposit.reminders.time).atZone(zone).toInstant()
        ReminderEvent(days, at, "${deposit.id}:$closure:$days")
    }.filter { it.at >= deposit.scheduleSince }.sortedBy { it.at }
}
