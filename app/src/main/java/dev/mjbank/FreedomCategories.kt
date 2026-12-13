package dev.mjbank

internal enum class FreedomCategorySource { History, Bank, Manual }

internal data class FreedomCategoryChoice(val id: String?, val source: FreedomCategorySource, val title: String? = null)

internal class FreedomCategoryHistory(expenses: Collection<ExistingFreedomExpense>, private val titles: Map<String, String>) {
    private val byMerchant = expenses.groupBy { normalizeMerchant(it.merchant) }
    private val byTitle = titles.entries.groupBy { it.value.trim().lowercase() }

    fun suggest(purchase: FreedomPurchase): FreedomCategoryChoice? {
        val merchant = normalizeMerchant(purchase.merchant)
        if (merchant.isEmpty()) return null
        val interval = purchase.date.minusDays(180)..purchase.date
        val historical = byMerchant[merchant].orEmpty().asSequence()
            .filter { it.id != purchase.id && it.date in interval }
            .flatMap { it.tags.asSequence() }
            .filter { it in titles }
            .toSet()
        if (historical.isNotEmpty()) {
            return historical.singleOrNull()?.let { FreedomCategoryChoice(it, FreedomCategorySource.History) }
        }
        val label = purchase.original.category?.trim()?.lowercase() ?: return null
        return byTitle[label]?.singleOrNull()?.let { FreedomCategoryChoice(it.key, FreedomCategorySource.Bank) }
    }
}
