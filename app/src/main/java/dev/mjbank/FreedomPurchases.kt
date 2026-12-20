package dev.mjbank

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.SharedPreferences
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.edit
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.json.JSONObject

private const val freedomBankerPackage = "kz.bankffin.app"
private val freedomInboxLock = Any()
private const val historyDaysKey = "setting:history_days"
internal val freedomHistoryOptions = listOf(30, 90, 365, 0)

internal data class FreedomAmount(val value: BigDecimal, val currency: String, val category: String? = null)

private val freedomDebit = Regex(
    """^[-−]\s*(\d[\d., \u00a0\u202f]*)\s*([A-Z]{3}|₸)(?=$|[.\s])""",
)
private val groupedAmount = Regex("""\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?""")

internal fun freedomAmount(body: String): FreedomAmount? {
    val text = body.trimStart()
    val match = freedomDebit.find(text) ?: return null
    val (number, currency) = match.destructured
    val compact = number.filterNot { it.isWhitespace() || Character.isSpaceChar(it) }
    val normalized = if (groupedAmount.matches(compact)) compact.replace(",", "") else compact
    val value = parseDecimal(normalized)?.takeIf { it.signum() > 0 && it.scale() <= 2 } ?: return null
    val category = text.substring(match.range.last + 1).trim().removePrefix(".").trim()
        .lineSequence().first().takeIf { it.isNotBlank() }
    return FreedomAmount(value, if (currency == "₸") "KZT" else currency, category)
}

internal data class FreedomPurchase(
    val id: String,
    val merchant: String,
    val original: FreedomAmount,
    val time: Long,
    val date: LocalDate,
    val attempt: FreedomAttempt? = null,
    val reviewCategory: FreedomCategoryChoice? = null,
)

internal data class FreedomAttempt(
    val after: Long,
    val account: String,
    val debit: BigDecimal,
    val statementId: String?,
    val category: FreedomCategoryChoice? = null,
)

internal data class FreedomHistoryUsage(val bytes: Long, val canClear: Boolean)

private data class CachedDebit(val key: String, val raw: String, val json: JSONObject) {
    val id get() = key.substringAfter(':')
    val attempt get() = json.optJSONObject("attempt")

    fun protectedBy(inFlight: Set<String>) = attempt != null || (key.startsWith("statement:") && id in inFlight)
}

internal class FreedomInbox(private val context: Context) {
    val prefs = context.getSharedPreferences("freedom_inbox", Context.MODE_PRIVATE)

    val historyDays get() = prefs.getInt(historyDaysKey, 0)

    fun changeHistoryDays(days: Int, today: LocalDate = LocalDate.now()) = synchronized(freedomInboxLock) {
        require(days in freedomHistoryOptions)
        prefs.edit {
            putInt(historyDaysKey, days)
            historyCutoff(days, today)?.let { removeCachedDebits(this, it) }
        }
    }

    fun pruneHistory(today: LocalDate) = synchronized(freedomInboxLock) {
        historyCutoff(historyDays, today)?.let { cutoff -> prefs.edit { removeCachedDebits(this, cutoff) } }
    }

    fun clearHistory() = synchronized(freedomInboxLock) {
        prefs.edit { removeCachedDebits(this, null) }
    }

    fun historyUsage(): FreedomHistoryUsage {
        val records = cachedDebits()
        val inFlight = records.inFlightStatements()
        return FreedomHistoryUsage(
            bytes = records.sumOf { it.raw.toByteArray().size.toLong() },
            canClear = records.any { !it.protectedBy(inFlight) },
        )
    }

    private fun cachedDebits(): List<CachedDebit> = prefs.all.mapNotNull { (key, value) ->
        if (value is String && (':' !in key || key.startsWith("statement:") || key.startsWith("sent:"))) {
            CachedDebit(key, value, JSONObject(value))
        } else null
    }

    private fun List<CachedDebit>.inFlightStatements(): Set<String> = mapNotNullTo(mutableSetOf()) {
        it.attempt?.optString("statement")?.takeIf(String::isNotEmpty)
    }

    private fun removeCachedDebits(editor: SharedPreferences.Editor, cutoff: LocalDate?) {
        val records = cachedDebits()
        val inFlight = records.inFlightStatements()
        val removed = mutableSetOf<String>()
        for (record in records) {
            if (!record.protectedBy(inFlight) && (cutoff == null || LocalDate.parse(record.json.getString("date")) < cutoff)) {
                editor.remove(record.key)
                removed += record.id
            }
        }
        // Keep the IDs of processed purchases and used statement rows to prevent sending them again.
        if (removed.isNotEmpty()) editor.putStringSet("setting:hidden", hiddenIds() - removed)
    }

    private fun historyCutoff(days: Int, today: LocalDate): LocalDate? =
        if (days > 0) today.minusDays(days.toLong() - 1) else null

    var enabled: Boolean
        get() = prefs.getBoolean("setting:enabled", false)
        set(value) {
            prefs.edit { putBoolean("setting:enabled", value) }
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, "dev.mjbank.FreedomStatementShare"),
                if (value) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }

    fun pending(): List<FreedomPurchase> = prefs.all.mapNotNull { (id, raw) ->
        if (':' in id) return@mapNotNull null
        (raw as? String)?.let { readPurchase(id, JSONObject(it)) }
    }.sortedByDescending { it.time }

    fun sentNotifications(): List<FreedomPurchase> = prefs.all.mapNotNull { (key, raw) ->
        if (!key.startsWith("sent:")) return@mapNotNull null
        readPurchase(key.removePrefix("sent:"), JSONObject(raw as String))
    }

    private fun readPurchase(id: String, json: JSONObject): FreedomPurchase {
        val attempt = json.optJSONObject("attempt")?.let {
            FreedomAttempt(it.getLong("after"), it.getString("account"), it.getString("debit").toBigDecimal(),
                it.optString("statement").takeIf(String::isNotEmpty), it.manualCategory("tag", "tagTitle"))
        }
        return FreedomPurchase(
            id, json.getString("merchant"),
            FreedomAmount(json.getString("amount").toBigDecimal(), json.getString("currency"),
                json.optString("category").takeIf { it.isNotBlank() }),
            json.getLong("time"), LocalDate.parse(json.getString("date")), attempt,
            json.manualCategory("reviewTag", "reviewTagTitle"),
        )
    }

    fun setReviewCategory(id: String, categoryId: String?, title: String?) = synchronized(freedomInboxLock) {
        val saved = try {
            prefs.getString(id, null)
        } catch (_: ClassCastException) {
            return@synchronized
        } ?: return@synchronized
        val purchase = JSONObject(saved)
        if (purchase.has("attempt")) return@synchronized
        purchase.put("reviewTag", categoryId ?: JSONObject.NULL)
        purchase.put("reviewTagTitle", title)
        prefs.edit { putString(id, purchase.toString()) }
    }

    fun capture(purchase: FreedomPurchase, today: LocalDate = LocalDate.now()) = synchronized(freedomInboxLock) {
        if (prefs.contains(purchase.id)) return@synchronized
        val cutoff = historyCutoff(historyDays, today)
        if (cutoff != null && purchase.date < cutoff) return@synchronized
        val json = JSONObject()
            .put("merchant", purchase.merchant)
            .put("amount", purchase.original.value.toPlainString())
            .put("currency", purchase.original.currency)
            .put("category", purchase.original.category)
            .put("time", purchase.time)
            .put("date", purchase.date.toString())
        prefs.edit { putString(purchase.id, json.toString()) }
    }

    fun startAttempt(purchase: FreedomPurchase, attempt: FreedomAttempt): Boolean = synchronized(freedomInboxLock) {
        val statementId = attempt.statementId
        if (statementId != null && (prefs.contains("used:$statementId") || !prefs.contains("statement:$statementId"))) {
            return@synchronized false
        }
        val json = JSONObject(prefs.all[purchase.id] as? String ?: return@synchronized false)
        if (json.has("attempt")) return@synchronized false
        val savedAttempt = JSONObject()
            .put("after", attempt.after)
            .put("account", attempt.account)
            .put("debit", attempt.debit.toPlainString())
            .put("statement", statementId)
        attempt.category?.let { savedAttempt.put("tag", it.id ?: JSONObject.NULL).put("tagTitle", it.title) }
        json.put("attempt", savedAttempt)
        val editor = prefs.edit().putString(purchase.id, json.toString())
        if (statementId != null) editor.putBoolean("used:$statementId", true)
        editor.commit()
    }

    fun finish(id: String) = synchronized(freedomInboxLock) {
        val purchase = (prefs.all[id] as? String)?.let(::JSONObject)
        prefs.edit {
            if (purchase?.optJSONObject("attempt")?.has("statement") == false) {
                purchase.remove("attempt")
                putString("sent:$id", purchase.toString())
            }
            putBoolean(id, true)
        }
    }

    fun hiddenIds(): Set<String> = prefs.getStringSet("setting:hidden", emptySet()).orEmpty().toSet()

    fun hide(vararg ids: String) = synchronized(freedomInboxLock) {
        prefs.edit { putStringSet("setting:hidden", hiddenIds() + ids) }
    }

    fun restore(id: String) = synchronized(freedomInboxLock) {
        prefs.edit { putStringSet("setting:hidden", hiddenIds() - id) }
    }

    fun addStatement(rows: List<FreedomStatementDebit>, today: LocalDate = LocalDate.now()): List<FreedomStatementDebit> = synchronized(freedomInboxLock) {
        val cutoff = historyCutoff(historyDays, today)
        val retained = if (cutoff == null) rows else rows.filter { it.date >= cutoff }
        prefs.edit {
            for (row in retained) {
                putString("statement:${row.id}", JSONObject().put("reference", row.reference)
                    .put("date", row.date.toString()).put("amount", row.amount.toPlainString()).put("currency", row.currency)
                    .put("merchant", row.merchant).put("originalAmount", row.originalAmount?.toPlainString())
                    .put("originalCurrency", row.originalCurrency).toString())
            }
        }
        retained
    }

    fun statementRows(used: Boolean = false): List<FreedomStatementDebit> = prefs.all.mapNotNull { (key, raw) ->
        val id = key.removePrefix("statement:")
        if (key == id || prefs.getBoolean("used:$id", false) != used) return@mapNotNull null
        val json = JSONObject(raw as String)
        FreedomStatementDebit(json.getString("reference"), LocalDate.parse(json.getString("date")),
            json.getString("amount").toBigDecimal(), json.getString("currency"),
            json.optString("merchant").takeIf { it.isNotEmpty() }, json.optString("originalAmount").toBigDecimalOrNull(),
            json.optString("originalCurrency").takeIf { it.isNotEmpty() })
    }.sortedWith(compareByDescending<FreedomStatementDebit> { it.date }.thenBy { it.reference })
}

private fun JSONObject.manualCategory(key: String, titleKey: String): FreedomCategoryChoice? {
    if (!has(key)) return null
    return FreedomCategoryChoice(if (isNull(key)) null else getString(key), FreedomCategorySource.Manual,
        optString(titleKey).takeIf { it.isNotBlank() })
}

class FreedomNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != freedomBankerPackage) return
        val inbox = FreedomInbox(this)
        if (!inbox.enabled) return
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notification.extras
        val merchant = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        if (merchant.isBlank()) return
        val amount = sequenceOf(Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT)
            .mapNotNull { extras.getCharSequence(it)?.toString()?.let(::freedomAmount) }
            .firstOrNull() ?: return
        val time = notification.`when`.takeIf { it > 0 } ?: sbn.postTime
        val id = UUID.nameUUIDFromBytes(
            "${sbn.key}|$time|$merchant|${amount.value.stripTrailingZeros()}|${amount.currency}".toByteArray(),
        ).toString()
        val date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
        inbox.capture(FreedomPurchase(id, merchant, amount, time, date))
    }
}
