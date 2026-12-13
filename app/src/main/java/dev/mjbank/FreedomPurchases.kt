package dev.mjbank

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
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
)

internal data class FreedomAttempt(
    val after: Long,
    val account: String,
    val debit: BigDecimal,
    val statementId: String,
    val category: FreedomCategoryChoice? = null,
)

internal class FreedomInbox(private val context: Context) {
    val prefs = context.getSharedPreferences("freedom_inbox", Context.MODE_PRIVATE)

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
        val json = (raw as? String)?.let(::JSONObject) ?: return@mapNotNull null
        val attempt = json.optJSONObject("attempt")?.let {
            FreedomAttempt(it.getLong("after"), it.getString("account"), it.getString("debit").toBigDecimal(),
                it.getString("statement"), if (it.has("tag")) {
                    FreedomCategoryChoice(it.takeUnless { saved -> saved.isNull("tag") }?.getString("tag"),
                        FreedomCategorySource.Manual)
                } else null)
        }
        FreedomPurchase(
            id, json.getString("merchant"),
            FreedomAmount(json.getString("amount").toBigDecimal(), json.getString("currency"),
                json.optString("category").takeIf { it.isNotBlank() }),
            json.getLong("time"), LocalDate.parse(json.getString("date")), attempt,
        )
    }.sortedByDescending { it.time }

    fun capture(purchase: FreedomPurchase) {
        if (prefs.contains(purchase.id)) return
        val json = JSONObject()
            .put("merchant", purchase.merchant)
            .put("amount", purchase.original.value.toPlainString())
            .put("currency", purchase.original.currency)
            .put("category", purchase.original.category)
            .put("time", purchase.time)
            .put("date", purchase.date.toString())
        prefs.edit { putString(purchase.id, json.toString()) }
    }

    fun startAttempt(purchase: FreedomPurchase, attempt: FreedomAttempt): Boolean {
        if (prefs.contains("used:${attempt.statementId}")) return false
        val json = JSONObject(prefs.getString(purchase.id, null) ?: return false)
        val savedAttempt = JSONObject()
            .put("after", attempt.after)
            .put("account", attempt.account)
            .put("debit", attempt.debit.toPlainString())
            .put("statement", attempt.statementId)
        attempt.category?.let { savedAttempt.put("tag", it.id ?: JSONObject.NULL) }
        json.put("attempt", savedAttempt)
        return prefs.edit().putString(purchase.id, json.toString())
            .putBoolean("used:${attempt.statementId}", true).commit()
    }

    fun finish(id: String) {
        prefs.edit { putBoolean(id, true) }
    }

    fun hiddenIds(): Set<String> = prefs.getStringSet("setting:hidden", emptySet()).orEmpty().toSet()

    fun hide(vararg ids: String) {
        prefs.edit { putStringSet("setting:hidden", hiddenIds() + ids) }
    }

    fun restore(id: String) {
        prefs.edit { putStringSet("setting:hidden", hiddenIds() - id) }
    }

    fun addStatement(rows: List<FreedomStatementDebit>) {
        prefs.edit {
            for (row in rows) {
                putString("statement:${row.id}", JSONObject().put("reference", row.reference)
                    .put("date", row.date.toString()).put("amount", row.amount.toPlainString()).put("currency", row.currency)
                    .put("merchant", row.merchant).put("originalAmount", row.originalAmount?.toPlainString())
                    .put("originalCurrency", row.originalCurrency).toString())
            }
        }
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
