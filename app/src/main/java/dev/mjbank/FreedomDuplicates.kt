package dev.mjbank

import java.math.BigDecimal
import java.time.LocalDate

internal data class ExistingFreedomExpense(
    val id: String,
    val account: String,
    val amount: BigDecimal,
    val date: LocalDate,
    val merchant: String,
    val originalAmount: BigDecimal?,
    val originalInstrument: Int?,
    val tags: Set<String> = emptySet(),
)

internal data class FreedomDuplicate(val expense: ExistingFreedomExpense, val corroborated: Boolean)

internal class FreedomDuplicates(expenses: Collection<ExistingFreedomExpense>) {
    private val byDebit = expenses.groupBy { it.account.lowercase() to it.amount.stripTrailingZeros() }

    fun find(
        account: String,
        purchase: FreedomPurchase,
        row: FreedomStatementDebit?,
        instruments: Map<String, Int>,
    ): List<FreedomDuplicate> {
        val purchaseDate = purchase.date
        val bankDate = purchase.bankDay()
        val merchant = normalizeMerchant(purchase.merchant.ifBlank { row?.merchant.orEmpty() })
        val originalAmount = if (purchase.merchant.isNotBlank()) purchase.original.value else row?.originalAmount
        val originalCurrency = if (purchase.merchant.isNotBlank()) purchase.original.currency else row?.originalCurrency
        val originalInstrument = originalCurrency?.let(instruments::get)
        val debit = row?.amount ?: purchase.original.value
        val currency = row?.currency ?: purchase.original.currency
        return byDebit[account.lowercase() to debit.stripTrailingZeros()].orEmpty().mapNotNull { expense ->
            if (expense.id.equals(purchase.id, ignoreCase = true)) return@mapNotNull null
            val sameMerchant = merchant.isNotEmpty() && merchant == normalizeMerchant(expense.merchant)
            val sameOriginal = originalCurrency != currency && originalInstrument != null &&
                originalInstrument == expense.originalInstrument && originalAmount != null &&
                expense.originalAmount?.compareTo(originalAmount) == 0
            val corroborated = sameMerchant || sameOriginal
            val sameDay = expense.date == row?.date || expense.date == purchaseDate || expense.date == bankDate
            val adjacent = kotlin.math.abs(expense.date.toEpochDay() - purchaseDate.toEpochDay()) <= 1
            if (sameDay || corroborated && adjacent) FreedomDuplicate(expense, corroborated) else null
        }.sortedByDescending { it.corroborated }
    }
}
