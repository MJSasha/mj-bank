package dev.mjbank

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.io.IOException
import java.math.BigDecimal
import java.security.KeyStore
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val tokenAlias = "freedom_zenmoney_token"
private const val categoryCacheKey = "expense_categories"
private val categoryCacheTtlMillis = Duration.ofDays(1).toMillis()
private val zenConnectionLock = Any()

internal class FreedomConnection(context: Context) {
    private val prefs = context.getSharedPreferences("freedom_zenmoney", Context.MODE_PRIVATE)

    var accountId: String?
        get() = prefs.getString("account", null)
        set(value) { prefs.edit { putString("account", value) } }

    val hasToken get() = prefs.contains("token")

    fun cachedExpenseCategories(): Map<String, ZenCategory>? {
        val raw = prefs.getString(categoryCacheKey, null) ?: return null
        return try {
            val cache = JSONObject(raw)
            val age = System.currentTimeMillis() - cache.getLong("savedAt")
            if (age !in 0 until categoryCacheTtlMillis) return null
            cache.getJSONArray("tags").objects().associate { it.getString("id") to it.zenCategory() }
        } catch (_: JSONException) {
            null
        }
    }

    fun loadAccounts(newToken: String = ""): ZenAccounts {
        val savedToken = prefs.getString("token", null)
        val token = newToken.ifEmpty { savedToken?.let(::decryptToken).orEmpty() }
        if (token.isEmpty() || token.any { it !in '!'..'~' } || token.length > 4096) {
            throw FreedomSyncError(R.string.zen_token_required)
        }
        return FreedomZenmoney(token).accounts().also {
            synchronized(zenConnectionLock) {
                if (newToken.isNotEmpty() || savedToken == prefs.getString("token", null)) {
                    val cache = JSONObject()
                        .put("savedAt", System.currentTimeMillis())
                        .put("tags", JSONArray(it.expenseCategories.map { (id, category) ->
                            JSONObject().put("id", id).put("title", category.title)
                                .put("parent", category.parentId).put("icon", category.icon)
                                .put("picture", category.picture).put("color", category.color)
                        }))
                    prefs.edit {
                        if (newToken.isNotEmpty()) putString("token", encryptToken(token))
                        putString(categoryCacheKey, cache.toString())
                    }
                }
            }
        }
    }

    fun resolveAccount(loaded: ZenAccounts, statement: List<FreedomStatementDebit>): String? {
        val saved = accountId
        val defaultCurrency = statement.map { it.currency }.distinct().singleOrNull() ?: "KZT"
        val selected = loaded.accounts.firstOrNull { it.id == saved }?.id
            ?: loaded.accounts.singleOrNull { it.currency == defaultCurrency }?.id
        if (selected != saved) accountId = selected
        return selected
    }

    fun readToken(): String? = prefs.getString("token", null)?.let(::decryptToken)

    private fun decryptToken(saved: String): String {
        val (iv, data) = saved.split(':', limit = 2)
        val key = keyStore().getKey(tokenAlias, null) as SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)).decodeToString()
    }

    private fun encryptToken(token: String): String {
        val key = keyStore().getKey(tokenAlias, null) as? SecretKey ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(tokenAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build())
                generateKey()
            }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(cipher.doFinal(token.encodeToByteArray()), Base64.NO_WRAP)
        return "$iv:$data"
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}

internal data class ZenAccount(val id: String, val name: String, val owner: Int, val instrument: Int, val currency: String)
internal data class ZenCategory(
    val title: String,
    val parentId: String? = null,
    val icon: String? = null,
    val picture: String? = null,
    val color: Int? = null,
)

internal data class ZenAccounts(
    val timestamp: Long,
    val instruments: Map<String, Int>,
    val accounts: List<ZenAccount>,
    val expenseCategories: Map<String, ZenCategory>,
    val rates: Map<String, Double>,
    val expenses: Map<String, ExistingFreedomExpense>,
    val merchants: Map<String, String>,
)
internal class FreedomSyncError(val messageResource: Int, vararg val messageArgs: Any) : IOException()

private val zenHttp = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
private val jsonType = "application/json; charset=utf-8".toMediaType()

internal class FreedomZenmoney(private val token: String) {
    fun accounts(): ZenAccounts {
        val result = diff(0)
        val currencies = result.rows("instrument")
        val instruments = currencies.associate { it.getString("shortTitle") to it.getInt("id") }
        val byId = instruments.entries.associate { (code, instrument) -> instrument to code }
        val rates = currencies.mapNotNull {
            val rate = it.optDouble("rate")
            if (rate.isFinite() && rate > 0) it.getString("shortTitle") to rate else null
        }.toMap()
        val accounts = result.rows("account").mapNotNull {
            if (it.optBoolean("archive") || it.optString("type") !in setOf("checking", "ccard", "cash", "emoney")) {
                return@mapNotNull null
            }
            val instrument = it.optInt("instrument", -1)
            val code = byId[instrument] ?: return@mapNotNull null
            ZenAccount(it.getString("id"), it.getString("title"), it.getInt("user"), instrument, code)
        }
        val expenseCategories = result.rows("tag").filter { it.optBoolean("showOutcome") }
            .associate { it.getString("id").lowercase() to it.zenCategory() }
        val merchants = result.rows("merchant").associate { it.getString("id").lowercase() to it.getString("title") }
        val expenses = result.expenseChanges(merchants).mapNotNull { (_, expense) -> expense }.associateBy { it.id }
        return ZenAccounts(result.getLong("serverTimestamp"), instruments, accounts.sortedBy { it.name }, expenseCategories,
            rates, expenses, merchants)
    }

    fun refreshExpenses(snapshot: ZenAccounts): ZenAccounts {
        val result = diff(snapshot.timestamp)
        val categories = snapshot.expenseCategories.toMutableMap()
        val merchants = snapshot.merchants.toMutableMap()
        for (tag in result.rows("tag")) {
            val id = tag.getString("id").lowercase()
            if (tag.optBoolean("showOutcome")) categories[id] = tag.zenCategory() else categories.remove(id)
        }
        for (merchant in result.rows("merchant")) {
            merchants[merchant.getString("id").lowercase()] = merchant.getString("title")
        }
        val expenses = snapshot.expenses.toMutableMap()
        for ((id, expense) in result.expenseChanges(merchants)) {
            if (expense == null) expenses.remove(id) else expenses[id] = expense
        }
        for (deletion in result.rows("deletion")) {
            val id = deletion.getString("id").lowercase()
            when (deletion.optString("object")) {
                "transaction" -> expenses.remove(id)
                "tag" -> categories.remove(id)
                "merchant" -> merchants.remove(id)
            }
        }
        return snapshot.copy(timestamp = result.getLong("serverTimestamp"), expenses = expenses,
            expenseCategories = categories, merchants = merchants)
    }

    fun send(purchase: FreedomPurchase, attempt: FreedomAttempt, account: ZenAccount, originalInstrument: Int?, tag: String?): Long {
        val after = if (purchase.attempt != null) {
            val recent = diff(attempt.after)
            if (recent.containsTransaction(purchase.id) ||
                recent.rows("deletion").any { it.optString("object") == "transaction" &&
                    it.optString("id").equals(purchase.id, ignoreCase = true) }
            ) return recent.getLong("serverTimestamp")
            recent.getLong("serverTimestamp")
        } else attempt.after
        val now = Instant.now().epochSecond
        val transaction = freedomTransaction(purchase, attempt.debit, account, originalInstrument, now, tag)
        val result = diff(after, transaction)
        if (!result.containsTransaction(purchase.id)) {
            throw FreedomSyncError(R.string.zen_save_unconfirmed)
        }
        return result.getLong("serverTimestamp")
    }

    private fun diff(after: Long, transaction: JSONObject? = null): JSONObject {
        val payload = JSONObject()
            .put("currentClientTimestamp", Instant.now().epochSecond)
            .put("serverTimestamp", after)
        if (transaction != null) payload.put("transaction", JSONArray().put(transaction))
        val request = Request.Builder().url("https://api.zenmoney.ru/v8/diff/")
            .header("Authorization", "Bearer $token")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        return zenHttp.newCall(request).execute().use { response ->
            when (response.code) {
                401, 403 -> throw FreedomSyncError(R.string.zen_token_rejected)
            }
            if (!response.isSuccessful) throw FreedomSyncError(R.string.zen_http_error, response.code)
            JSONObject(response.body?.string() ?: throw IOException())
        }
    }
}

private fun JSONObject.zenCategory() = ZenCategory(
    title = getString("title"),
    parentId = optionalTagString("parent")?.lowercase(),
    icon = optionalTagString("icon"),
    picture = optionalTagString("picture"),
    color = opt("color")?.toString()?.toLongOrNull()?.toInt(),
)

private fun JSONObject.optionalTagString(key: String) =
    (opt(key) as? String)?.takeIf(String::isNotBlank)

private fun JSONObject.rows(key: String) = optJSONArray(key)?.objects().orEmpty()

private fun JSONObject.expenseChanges(merchants: Map<String, String>) = rows("transaction").mapNotNull { row ->
    val id = row.optString("id").takeIf { it.isNotBlank() }?.lowercase() ?: return@mapNotNull null
    val account = row.optString("outcomeAccount").lowercase()
    val amount = row.opt("outcome")?.toString()?.toBigDecimalOrNull()
    val date = runCatching { LocalDate.parse(row.optString("date")) }.getOrNull()
    val expense = if (!row.optBoolean("deleted") && account.isNotEmpty() &&
        account.equals(row.optString("incomeAccount"), ignoreCase = true) && row.optDouble("income") == 0.0 &&
        amount != null && amount.signum() > 0 && date != null
    ) {
        val tags = row.optJSONArray("tag")
        val tagIds = (0 until (tags?.length() ?: 0)).mapNotNull {
            tags?.optString(it)?.takeIf(String::isNotBlank)?.lowercase()
        }.toSet()
        val merchant = merchants[row.optString("merchant").lowercase()].orEmpty()
        ExistingFreedomExpense(id, account, amount, date,
            sequenceOf("payee", "originalPayee").filterNot(row::isNull).map { row.optString(it) }
                .firstOrNull { it.isNotBlank() } ?: merchant,
            row.opt("opOutcome")?.toString()?.toBigDecimalOrNull(),
            row.optInt("opOutcomeInstrument", -1).takeIf { it > 0 },
            tagIds,
        )
    } else null
    id to expense
}

private fun JSONObject.containsTransaction(id: String) =
    rows("transaction").any { it.optString("id").equals(id, ignoreCase = true) }

internal fun freedomTransaction(
    purchase: FreedomPurchase,
    debit: BigDecimal,
    account: ZenAccount,
    originalInstrument: Int?,
    timestamp: Long,
    tag: String?,
): JSONObject {
    val foreign = purchase.original.currency != account.currency
    val originalUnavailable = foreign && originalInstrument == null
    val comment = listOfNotNull(
        purchase.original.category.takeIf { tag == null },
        if (originalUnavailable) "${purchase.original.value.toPlainString()} ${purchase.original.currency}" else null,
    ).joinToString(" · ")
    return JSONObject()
        .put("id", purchase.id)
        .put("changed", timestamp)
        .put("created", timestamp)
        .put("user", account.owner)
        .put("deleted", false)
        .put("hold", JSONObject.NULL)
        .put("viewed", false)
        .put("date", purchase.date.toString())
        .put("incomeAccount", account.id)
        .put("outcomeAccount", account.id)
        .put("incomeInstrument", account.instrument)
        .put("outcomeInstrument", account.instrument)
        .put("income", 0)
        .put("outcome", debit)
        .put("opOutcome", if (foreign && !originalUnavailable) purchase.original.value else JSONObject.NULL)
        .put("opOutcomeInstrument", originalInstrument.takeIf { foreign } ?: JSONObject.NULL)
        .put("payee", purchase.merchant.ifBlank { null } ?: JSONObject.NULL)
        .put("originalPayee", purchase.merchant.ifBlank { null } ?: JSONObject.NULL)
        .put("tag", tag?.let { JSONArray().put(it) } ?: JSONObject.NULL)
        .put("comment", comment.ifEmpty { null } ?: JSONObject.NULL)
        .apply {
            if (purchase.merchant.isNotBlank()) put("source", "push")
            for (field in listOf("merchant", "reminderMarker", "opIncome", "opIncomeInstrument", "mcc",
                "latitude", "longitude", "qrCode", "incomeBankID", "outcomeBankID")) put(field, JSONObject.NULL)
        }
}
