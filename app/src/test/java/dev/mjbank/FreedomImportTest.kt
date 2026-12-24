package dev.mjbank

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FreedomImportTest {
    @Test
    fun parsesDebitAndCategoryAcrossCurrencies() {
        assertEquals(FreedomAmount(BigDecimal("1550.00"), "RSD", "Связь"), freedomAmount("-1,550.00 RSD. Связь"))
        assertEquals(FreedomAmount(BigDecimal("12.50"), "EUR", "Магазины"), freedomAmount("−12,50 EUR. Магазины"))
        assertEquals(FreedomAmount(BigDecimal("1500.00"), "KZT"), freedomAmount("-1 500,00 ₸"))
        assertNull(freedomAmount("Код 123456. Оплата -12.50 EUR"))
        assertNull(freedomAmount("+12.50 USD. Возврат"))
    }

    @Test
    fun readsOnlyStatementDebitsForExpenseReviewAndKeepsSettlementCurrency() {
        val rows = parseFreedomStatement(
            """
            Валюта KZT
            Движение денег
            13.12.2026 110 -6 929.89 Конвертация
            13.12.2026 111 6 929.89 Выплата вклада с депозитного договора
            13.12.2026 112 -1 000.00 Прием вклада
            13.12.2026 113 -2 100.40 Дата и время транзакции: 13.12.2026 22:34:00,
              сумма транзакции: 390 RSD, операция: Покупка, место выполнение транзакции:
              Test Store>BEOGRAD RS, номер РРН:100112
            Валюта USD
            Движение денег
            13.12.2026 110 -10.00 Конвертация
            """.trimIndent(),
        )
        assertEquals(listOf("110", "113", "110"), rows.map { it.reference })
        assertEquals(listOf("KZT", "KZT", "USD"), rows.map { it.currency })
        assertEquals(BigDecimal("6929.89"), rows.first().amount)
        assertEquals("RSD", rows[1].originalCurrency)
        assertEquals(BigDecimal("390"), rows[1].originalAmount)
        assertEquals("Test Store", rows[1].merchant)
        assertNotEquals(rows.first().id, rows.last().id)
    }

    @Test
    fun ranksWithBankCalendarDayAndApproximateFxButKeepsExactStatementAmount() {
        val localDay = LocalDate.parse("2026-12-12")
        val bankDay = localDay.plusDays(1)
        val purchase = FreedomPurchase("purchase", "Test Store", FreedomAmount(BigDecimal("799.99"), "RSD"),
            Instant.parse("2026-12-12T22:30:00Z").toEpochMilli(), localDay)
        val further = FreedomStatementDebit("111", localDay, BigDecimal("9000.00"), "KZT")
        val closer = FreedomStatementDebit("112", bankDay, BigDecimal("4110.18"), "KZT")
        val rows = freedomCandidates(purchase, listOf(further, closer), mapOf("RSD" to 5.0, "KZT" to 1.0))
        assertEquals(closer, rows.first())
        assertEquals(bankDay, rows.first().withoutPush().date)
        assertEquals(BigDecimal("4110.18"), rows.first().withoutPush().original.value)
        assertNull(rows.first().withoutPush().original.category)
        assertEquals(localDay, purchase.date)
    }

    @Test
    fun onlySuggestsOneToOnePairsThatAreClearlyAhead() {
        val day = LocalDate.parse("2026-12-13")
        val purchase = FreedomPurchase("push1", "Test Store", FreedomAmount(BigDecimal("800"), "RSD"),
            Instant.parse("2026-12-13T10:00:00Z").toEpochMilli(), day)
        val exact = FreedomStatementDebit("111", day, BigDecimal("4100"), "KZT")
        val close = FreedomStatementDebit("112", day, BigDecimal("4099"), "KZT")
        val different = FreedomStatementDebit("113", day, BigDecimal("6100"), "KZT")
        val rates = mapOf("RSD" to 5.0, "KZT" to 1.0)
        assertEquals(mapOf("push1" to exact), freedomSuggestions(listOf(purchase), listOf(exact, different), rates))
        assertEquals(emptyMap<String, FreedomStatementDebit>(), freedomSuggestions(listOf(purchase), listOf(exact, close), rates))
        assertEquals(emptyMap<String, FreedomStatementDebit>(),
            freedomSuggestions(listOf(purchase, purchase.copy(id = "push2")), listOf(exact, different), rates))
    }

    @Test
    fun pairsCloseForeignPurchasesByTheirSharedImpliedExchangeRate() {
        val bankDay = LocalDate.parse("2026-12-13")
        val first = FreedomPurchase("push1", "First Store", FreedomAmount(BigDecimal("3499"), "RSD"),
            Instant.parse("2026-12-12T21:00:00Z").toEpochMilli(), bankDay.minusDays(1))
        val second = first.copy(id = "push2", merchant = "Second Store", original = FreedomAmount(BigDecimal("3598"), "RSD"))
        val smaller = FreedomStatementDebit("111", bankDay, BigDecimal("15637.26"), "KZT")
        val larger = FreedomStatementDebit("112", bankDay, BigDecimal("16082.82"), "KZT")
        val rates = mapOf("RSD" to 4.35, "KZT" to 1.0)

        assertEquals(mapOf(first.id to smaller, second.id to larger),
            freedomSuggestions(listOf(first, second), listOf(larger, smaller), rates))
        assertEquals(emptyMap<String, FreedomStatementDebit>(),
            freedomSuggestions(listOf(first, second.copy(original = first.original)), listOf(larger, smaller), rates))
        val competing = first.copy(id = "push3", original = FreedomAmount(BigDecimal("32"), "USD"))
        assertEquals(emptyMap<String, FreedomStatementDebit>(),
            freedomSuggestions(listOf(first, second, competing), listOf(larger, smaller), rates + ("USD" to 490.0)))
    }

    @Test
    fun pairsNearlyEqualKztDebitsInTheOrderOfTheOriginalAmounts() {
        val day = LocalDate.parse("2026-12-13")
        val first = FreedomPurchase("push1", "First Store", FreedomAmount(BigDecimal("300"), "RSD"),
            Instant.parse("2026-12-13T10:00:00Z").toEpochMilli(), day)
        val second = first.copy(id = "push2", original = FreedomAmount(BigDecimal("310"), "RSD"))
        val smaller = FreedomStatementDebit("111", day, BigDecimal("1000"), "KZT")
        val larger = FreedomStatementDebit("112", day, BigDecimal("1001"), "KZT")
        val rates = mapOf("RSD" to 3.3, "KZT" to 1.0)

        assertEquals(mapOf(first.id to smaller, second.id to larger),
            freedomSuggestions(listOf(second, first), listOf(larger, smaller), rates))
        assertEquals(emptyMap<String, FreedomStatementDebit>(),
            freedomSuggestions(listOf(first, second), listOf(smaller, larger.copy(amount = smaller.amount)), rates))
        assertEquals(emptyMap<String, FreedomStatementDebit>(),
            freedomSuggestions(listOf(first, second.copy(original = first.original)), listOf(smaller, larger), rates))
    }

    @Test
    fun pairsKztConversionsAcrossLocalAndBankMidnight() {
        val day = LocalDate.parse("2026-12-13")
        val first = FreedomPurchase("push1", "First Store", FreedomAmount(BigDecimal("400"), "RSD"),
            Instant.parse("2026-12-12T19:00:00Z").toEpochMilli(), day.minusDays(1))
        val second = FreedomPurchase("push2", "Second Store", FreedomAmount(BigDecimal("424"), "RSD"),
            Instant.parse("2026-12-13T19:00:00Z").toEpochMilli(), day)
        val smaller = FreedomStatementDebit("111", day, BigDecimal("1700"), "KZT")
        val larger = FreedomStatementDebit("112", day, BigDecimal("1722"), "KZT")
        val unrelated = FreedomStatementDebit("113", day, BigDecimal("200"), "KZT")
        val rates = mapOf("RSD" to 4.2, "KZT" to 1.0)
        val expected = mapOf(first.id to smaller, second.id to larger)

        // At 19:00 UTC the bank has rolled over to the following day, but the phone has not.
        assertEquals(expected, freedomSuggestions(listOf(second, first), listOf(larger, unrelated, smaller), rates))
        val beforeMidnight = second.copy(time = second.time - 1)
        assertEquals(expected, freedomSuggestions(listOf(first, beforeMidnight), listOf(smaller, larger), rates))
        assertEquals(expected, freedomSuggestions(listOf(first.copy(time = first.time - 1), beforeMidnight),
            listOf(larger, smaller), rates))
    }

    @Test
    fun leavesAmbiguousOrUnrelatedConversionsUnpaired() {
        val day = LocalDate.parse("2026-12-13")
        val first = FreedomPurchase("push1", "First Store", FreedomAmount(BigDecimal("400"), "RSD"),
            Instant.parse("2026-12-12T20:00:00Z").toEpochMilli(), day.minusDays(1))
        val second = FreedomPurchase("push2", "Second Store", FreedomAmount(BigDecimal("424"), "RSD"),
            Instant.parse("2026-12-13T20:00:00Z").toEpochMilli(), day)
        val smaller = FreedomStatementDebit("111", day, BigDecimal("1700"), "KZT")
        val larger = FreedomStatementDebit("112", day, BigDecimal("1722"), "KZT")
        val rates = mapOf("RSD" to 4.2, "KZT" to 1.0)
        val none = emptyMap<String, FreedomStatementDebit>()

        val purchases = listOf(first, second)
        val rows = listOf(smaller, larger)
        assertEquals(none, freedomSuggestions(purchases, listOf(smaller, larger.copy(date = day.plusDays(1))), rates))
        assertEquals(none, freedomSuggestions(purchases + second.copy(id = "push3"), rows, rates))
        assertEquals(none, freedomSuggestions(purchases, listOf(smaller, larger.copy(merchant = "Other")), rates))
        assertEquals(none, freedomSuggestions(purchases, rows, emptyMap()))

        // With 412 both assignments are within the 5% spread. With 430 neither is.
        for (amount in listOf("412", "430")) {
            val other = second.copy(original = FreedomAmount(BigDecimal(amount), "RSD"))
            assertEquals(none, freedomSuggestions(listOf(first, other), rows, rates))
        }
        val yesterday = Instant.parse("2026-12-12T12:00:00Z").toEpochMilli()
        assertEquals(none, freedomSuggestions(listOf(first.copy(time = yesterday),
            second.copy(time = yesterday, date = first.date)), rows, rates))
    }

    @Test
    fun distinguishesExistingExpenseFromAmountOnlyAndOtherAccounts() {
        val localDay = LocalDate.parse("2026-12-12")
        val bankDay = localDay.plusDays(1)
        val purchase = FreedomPurchase("push1", "Test Store", FreedomAmount(BigDecimal("799.99"), "RSD"),
            Instant.parse("2026-12-12T22:30:00Z").toEpochMilli(), localDay)
        val row = FreedomStatementDebit("111", bankDay, BigDecimal("4100.00"), "KZT")
        val exact = ExistingFreedomExpense("booked", "CARD", BigDecimal("4100"), localDay, "test-store", null, null)
        val weak = exact.copy(id = "possible", date = bankDay, merchant = "Different Store")
        val foreign = weak.copy(id = "original", originalAmount = BigDecimal("799.990"), originalInstrument = 23)
        val history = FreedomDuplicates(listOf(weak, exact, foreign,
            exact.copy(id = "push1"), exact.copy(id = "other", account = "Other")))
        assertEquals(listOf(FreedomDuplicate(exact, true), FreedomDuplicate(foreign, true), FreedomDuplicate(weak, false)),
            history.find("card", purchase, row, mapOf("RSD" to 23)))
        assertEquals(listOf(FreedomDuplicate(weak, false), FreedomDuplicate(foreign, false)),
            history.find("card", row.withoutPush(), row, emptyMap()))
    }

    @Test
    fun checksForDuplicatesUsingNotificationAmountWhenThereIsNoStatement() {
        val day = LocalDate.parse("2026-12-20")
        val purchase = FreedomPurchase("push1", "Test Store", FreedomAmount(BigDecimal("120.00"), "KZT"),
            Instant.parse("2026-12-20T10:00:00Z").toEpochMilli(), day)
        val expense = ExistingFreedomExpense("booked", "card", BigDecimal("120"), day, "test-store", null, null)
        val history = FreedomDuplicates(listOf(expense, expense.copy(id = "push1"),
            expense.copy(id = "other", account = "other"), expense.copy(id = "different", amount = BigDecimal("121"))))

        assertEquals(listOf(FreedomDuplicate(expense, true)), history.find("card", purchase, null, emptyMap()))
    }

    @Test
    fun suggestsCategoryForTheSameMerchantFromRecentConsistentHistory() {
        val day = LocalDate.parse("2026-01-15")
        val purchase = FreedomPurchase("new", "Городская пекарня", FreedomAmount(BigDecimal("15.25"), "RSD", "Shopping"),
            0, day)
        val earlier = ExistingFreedomExpense("past", "card", BigDecimal("65.00"), day.minusDays(1),
            "ГОРОДСКАЯ-ПЕКАРНЯ", null, null, setOf("meal"))
        val titles = mapOf("meal" to "Eating out", "shop" to "Shopping")
        val history = FreedomCategoryHistory(listOf(earlier, earlier.copy(merchant = "Другая пекарня", tags = setOf("shop"))), titles)
        assertEquals(FreedomCategoryChoice("meal", FreedomCategorySource.History), history.suggest(purchase))

        val mixed = FreedomCategoryHistory(listOf(earlier, earlier.copy(id = "past2", tags = setOf("shop"))), titles)
        assertNull(mixed.suggest(purchase))

        val irrelevant = FreedomCategoryHistory(listOf(
            earlier.copy(date = day.minusDays(181)),
            earlier.copy(date = day.plusDays(1)),
            earlier.copy(id = purchase.id),
            earlier.copy(tags = setOf("deleted-category")),
        ), titles)
        assertEquals(FreedomCategoryChoice("shop", FreedomCategorySource.Bank), irrelevant.suggest(purchase))
        assertNull(history.suggest(purchase.copy(merchant = "")))
        assertNull(history.suggest(purchase.copy(merchant = "Новый магазин", original = purchase.original.copy(category = "Розничная торговля"))))
    }
}
