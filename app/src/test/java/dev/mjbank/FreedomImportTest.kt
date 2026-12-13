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
}
