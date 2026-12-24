package dev.mjbank

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.FilterInputStream
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ln

internal data class FreedomStatementDebit(
    val reference: String,
    val date: LocalDate,
    val amount: BigDecimal,
    val currency: String,
    val merchant: String? = null,
    val originalAmount: BigDecimal? = null,
    val originalCurrency: String? = null,
) {
    val id: String = UUID.nameUUIDFromBytes(
        "$reference|$date|${amount.stripTrailingZeros()}|$currency".encodeToByteArray(),
    ).toString()

    fun withoutPush() = FreedomPurchase(
        UUID.nameUUIDFromBytes("statement:$id".encodeToByteArray()).toString(), "",
        FreedomAmount(amount, currency), date.atStartOfDay().toInstant(freedomBankZone).toEpochMilli(), date,
    )
}

private val freedomBankZone = ZoneOffset.ofHours(5)
internal fun FreedomPurchase.bankDay() = Instant.ofEpochMilli(time).atOffset(freedomBankZone).toLocalDate()
private val statementCurrency = Regex("""(?m)^\s*Валюта\h+([A-Z]{3})(?:\h|$)""")
private val statementRow = Regex("""(?m)^\h*(\d{2}\.\d{2}\.\d{4})\h+(\d+)\h+([+−-]?\d+(?:[ ,\u00a0\u202f]\d{3})*[.,]\d{2})\h+""")
private val statementDate = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
private val cardPurchase = Regex("""операция:\s*(?:Покупка|Оплата)(?=\b|[ ,.]|$)""", RegexOption.IGNORE_CASE)
private val cardAmount = Regex("""сумма транзакции:\s*([\d., \u00a0\u202f]+)\s*([A-Z]{3})""", RegexOption.IGNORE_CASE)
private val cardMerchant = Regex("""место выполнени[ея] транзакции:\s*(.+?)(?:>|,\s*номер|$)""", RegexOption.IGNORE_CASE)

internal fun readFreedomStatement(context: Context, uri: Uri): List<FreedomStatementDebit> {
    PDFBoxResourceLoader.init(context.applicationContext)
    val source = context.contentResolver.openInputStream(uri) ?: throw IOException()
    val text = LimitedStatementStream(source).use { input ->
        val scratch = MemoryUsageSetting.setupTempFileOnly(128L * 1024 * 1024).setTempDir(context.cacheDir)
        PDDocument.load(input, scratch).use { pdf ->
            if (pdf.numberOfPages !in 1..100) throw FreedomSyncError(R.string.statement_page_limit)
            PDFTextStripper().apply { sortByPosition = true }.getText(pdf)
        }
    }
    return parseFreedomStatement(text).ifEmpty {
        throw FreedomSyncError(R.string.statement_no_supported_rows)
    }
}

private class LimitedStatementStream(source: java.io.InputStream) : FilterInputStream(source) {
    private var remaining = 20 * 1024 * 1024

    override fun read(): Int {
        if (remaining <= 0) throw FreedomSyncError(R.string.statement_size_limit)
        return super.read().also { if (it != -1) remaining-- }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining <= 0) throw FreedomSyncError(R.string.statement_size_limit)
        return super.read(buffer, offset, minOf(length, remaining)).also { if (it > 0) remaining -= it }
    }
}

internal fun parseFreedomStatement(text: String): List<FreedomStatementDebit> {
    val headers = statementCurrency.findAll(text).toList()
    if (headers.isEmpty() || !text.contains("Движение денег", ignoreCase = true)) return emptyList()
    val rows = mutableListOf<FreedomStatementDebit>()
    for ((index, header) in headers.withIndex()) {
        val currency = header.groupValues[1]
        val section = text.substring(header.range.last + 1, headers.getOrNull(index + 1)?.range?.first ?: text.length)
        val lines = statementRow.findAll(section).toList()
        for ((position, line) in lines.withIndex()) {
            val (dateText, reference, debit) = line.destructured
            if (!debit.startsWith('-') && !debit.startsWith('−')) continue
            val amount = statementAmount(debit.drop(1)) ?: continue
            val description = section.substring(line.range.last + 1,
                lines.getOrNull(position + 1)?.range?.first ?: section.length)
                .replace(Regex("""\s+"""), " ").trim()
            val conversion = description == "Конвертация" || description.startsWith("Конвертация ")
            if (!conversion && !cardPurchase.containsMatchIn(description)) continue
            val date = runCatching { LocalDate.parse(dateText, statementDate) }.getOrNull() ?: continue
            val original = if (conversion) null else cardAmount.find(description)
            val merchant = if (conversion) null else cardMerchant.find(description)?.groupValues?.get(1)?.trim()
            rows += FreedomStatementDebit(
                reference, date, amount, currency, merchant,
                original?.groupValues?.get(1)?.let(::statementAmount), original?.groupValues?.get(2)?.uppercase(),
            )
        }
    }
    return rows.distinctBy { it.id }
}

private fun statementAmount(input: String): BigDecimal? {
    val compact = input.filterNot { it.isWhitespace() || Character.isSpaceChar(it) }
    val normalized = if ('.' in compact) compact.replace(",", "") else compact.replace(',', '.')
    return normalized.toBigDecimalOrNull()?.takeIf { it.signum() > 0 && it.scale() <= 2 }
}

internal fun freedomCandidates(
    purchase: FreedomPurchase,
    rows: List<FreedomStatementDebit>,
    rates: Map<String, Double>,
): List<FreedomStatementDebit> = rankedFreedomCandidates(purchase, rows, rates).map { it.row }

private data class RankedFreedomDebit(val row: FreedomStatementDebit, val score: Double, val close: Boolean)

private fun rankedFreedomCandidates(
    purchase: FreedomPurchase,
    rows: List<FreedomStatementDebit>,
    rates: Map<String, Double>,
): List<RankedFreedomDebit> {
    val original = purchase.original
    val bankDay = purchase.bankDay()
    return rows.mapNotNull { row ->
        val days = ChronoUnit.DAYS.between(bankDay, row.date)
        if (days !in -1L..5L) return@mapNotNull null
        if (row.originalAmount != null &&
            (row.originalCurrency != original.currency || row.originalAmount.compareTo(original.value) != 0)
        ) return@mapNotNull null
        if (row.currency == original.currency && row.amount.compareTo(original.value) != 0) return@mapNotNull null
        val sourceRate = rates[original.currency]
        val debitRate = rates[row.currency]
        val estimate = if (sourceRate != null && debitRate != null) original.value.toDouble() * sourceRate / debitRate else null
        val difference = estimate?.takeIf { it.isFinite() && it > 0 }?.let { row.amount.toDouble() / it }
        val merchantMatches = row.merchant?.let { normalizeMerchant(it) == normalizeMerchant(purchase.merchant) } == true
        val score = (difference?.let { abs(ln(it)) } ?: 0.0) + abs(days) * 0.025 -
            (if (row.originalAmount != null) 0.4 else 0.0) - (if (merchantMatches) 0.3 else 0.0)
        val close = row.originalAmount != null || row.currency == original.currency ||
            (difference != null && abs(difference - 1) <= 0.12 && abs(days) <= 1)
        RankedFreedomDebit(row, score, close)
    }.sortedBy { it.score }
}

internal fun freedomSuggestions(
    purchases: List<FreedomPurchase>,
    rows: List<FreedomStatementDebit>,
    rates: Map<String, Double>,
): Map<String, FreedomStatementDebit> {
    val pending = purchases.filter { it.attempt == null }
    val ranked = pending.associate { it.id to rankedFreedomCandidates(it, rows, rates) }
    val firstChoices = ranked.values.mapNotNull { it.firstOrNull()?.row?.id }.groupingBy { it }.eachCount()
    val suggestions = ranked.mapNotNull { (id, candidates) ->
        val first = candidates.firstOrNull() ?: return@mapNotNull null
        val gap = candidates.getOrNull(1)?.let { it.score - first.score } ?: Double.POSITIVE_INFINITY
        if (first.close && gap >= 0.06 && firstChoices[first.row.id] == 1) id to first.row else null
    }.toMap()

    val occupied = suggestions.values.mapTo(mutableSetOf()) { it.id }
    val unresolved = pending.filterNot { it.id in suggestions }
    val remaining = unresolved.associate { purchase ->
        purchase.id to ranked.getValue(purchase.id).filter { it.close && it.row.id !in occupied }.map { it.row }
    }
    val claims = remaining.values.flatten().groupingBy { it.id }.eachCount()
    val sharedCandidates = unresolved.groupBy { remaining.getValue(it.id).toSet() }
    val jointSuggestions = buildMap {
        for ((candidates, group) in sharedCandidates) {
            if (candidates.size != 2 || group.size != 2) continue
            val (first, second) = group
            val (a, b) = candidates.toList()
            val currency = first.original.currency
            if (currency != second.original.currency || a.currency != b.currency || a.date != b.date) continue
            val anonymousConversions = candidates.all { row ->
                claims[row.id] == 2 && row.currency != currency &&
                    row.originalAmount == null && row.merchant == null
            }
            if (!anonymousConversions) continue

            // A statement day can be the phone's date for one push and the bank's for the other.
            val day = a.date
            val sameDay = group.all { it.date == day || it.bankDay() == day }
            val nextDayPosting = a.currency == "KZT" && group.any { it.date == day } &&
                group.any { it.date == day.minusDays(1) }
            if (!sameDay && !nextDayPosting) continue

            // Both debits should imply nearly the same exchange rate for this currency pair.
            val direct = freedomRateSpread(first, a, second, b)
            val swapped = freedomRateSpread(first, b, second, a)
            val best = minOf(direct, swapped)
            val plausibleKzt = a.currency == "KZT" && best <= ln(1.05)
            val onlyOnePlausible = plausibleKzt && maxOf(direct, swapped) > ln(1.05)
            val (firstRow, secondRow) = when {
                (best <= 0.01 || onlyOnePlausible) && abs(direct - swapped) >= 0.02 ->
                    if (direct < swapped) a to b else b to a
                sameDay && plausibleKzt &&
                    abs(ln(a.amount.toDouble() / b.amount.toDouble())) <= ln(1.01) -> {
                    // Nearly equal KZT debits give similar scores. Use the order of the amounts
                    // when both purchases and both debits have a distinct smaller amount.
                    val originalOrder = first.original.value.compareTo(second.original.value)
                    val debitOrder = a.amount.compareTo(b.amount)
                    if (originalOrder == 0 || debitOrder == 0) continue
                    if (originalOrder == debitOrder) a to b else b to a
                }
                else -> continue
            }
            put(first.id, firstRow)
            put(second.id, secondRow)
        }
    }
    return suggestions + jointSuggestions
}

private fun freedomRateSpread(
    first: FreedomPurchase,
    firstRow: FreedomStatementDebit,
    second: FreedomPurchase,
    secondRow: FreedomStatementDebit,
): Double {
    val firstRate = firstRow.amount.toDouble() / first.original.value.toDouble()
    val secondRate = secondRow.amount.toDouble() / second.original.value.toDouble()
    return abs(ln(firstRate / secondRate))
}

internal fun normalizeMerchant(value: String) = value.lowercase().filter(Char::isLetterOrDigit)
