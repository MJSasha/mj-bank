package dev.mjbank

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class PortfolioTest {
    private val due = LocalDate.parse("2028-03-28")
    private fun deposit(id: String, currency: String, amount: String, date: LocalDate = due) = Deposit(
        id, Bank("rs-test", "RS", "Banka"), id,
        Terms(BigDecimal(amount), currency, BigDecimal.ZERO, due.minusMonths(2), date, payouts.first(), false),
        ReminderSettings(), Instant.parse("2028-03-01T00:00:00Z"),
    )

    @Test fun currencyTotalsExcludeArchiveAndPreserveDecimalPrecision() {
        val deposits = listOf(
            deposit("rsd", "RSD", "240000"), deposit("eur", "EUR", "50.09"),
            deposit("kzt", "KZT", "1200000", due.plusDays(2)),
            deposit("rub", "RUB", "450000.10", due.minusDays(1)),
            deposit("rub-two", "RUB", "0.20"),
            deposit("archived", "RUB", "99.99").copy(closed = due),
        )
        val active = activeDeposits(deposits)
        assertEquals(listOf("rub", "eur", "rsd", "rub-two", "kzt"), active.map { it.id })
        assertEquals(mapOf("RUB" to "450000.30", "RSD" to "240000", "EUR" to "50.09", "KZT" to "1200000"),
            currencyTotals(active).mapValues { it.value.toPlainString() })
        assertEquals(BigDecimal("1200000.05"), parseDecimal("1\u202f200\u00a0000,05"))
        assertNull(parseDecimal("-0,10"))
    }

    @Test fun forecastUsesContractDaysAndOptionalMonthlyCapitalization() {
        val opened = LocalDate.of(2027, 1, 1)
        val terms = Terms(BigDecimal("1000"), "RUB", BigDecimal("36.5"), opened,
            opened.plusMonths(3), payouts.first(), false)
        assertEquals(BigDecimal("90.00"), terms.estimatedInterest())
        assertEquals(BigDecimal("92.72"), terms.copy(payout = "С капитализацией").estimatedInterest())
        assertEquals(BigDecimal("0.00"), terms.copy(rate = BigDecimal.ZERO).estimatedInterest())
    }

    @Test fun decimalFieldsAcceptBothSeparatorsAndRejectInvalidAmounts() {
        assertEquals("1200,15", decimalInput("1\u202f200,15", decimals = 2))
        assertEquals("1200.15", decimalInput("1200.15", decimals = 2))
        assertNull(decimalInput("1200,155", decimals = 2))
        assertNull(decimalInput("1e3", decimals = 2))
        assertNull(decimalInput("1.2,3", decimals = 2))
    }

    @Test fun remindersFollowLocalDateAndDoNotScheduleBeforeCreation() {
        val zone = ZoneId.of("Europe/Belgrade")
        val original = deposit("rsd", "RSD", "240000")
        val events = reminderEvents(original, zone)
        assertEquals(listOf(3, 1), events.map { it.days })
        assertEquals(listOf(Instant.parse("2028-03-25T08:00:00Z"), Instant.parse("2028-03-27T07:00:00Z")),
            events.map { it.at })
        val shifted = reminderEvents(original, ZoneId.of("Asia/Almaty"))
        assertEquals(events.map { it.key }, shifted.map { it.key })
        assertNotEquals(events.first().at, shifted.first().at)
        val changed = original.copy(scheduleSince = Instant.parse("2028-03-26T00:00:00Z"),
            reminders = ReminderSettings(time = LocalTime.of(10, 0)))
        assertEquals(listOf(1), reminderEvents(changed, zone).map { it.days })
        assertTrue(reminderEvents(changed.copy(closed = due.minusDays(1)), zone).isEmpty())
    }

    @Test fun nextDayReminderFollowsActualClosureWhenRecorded() {
        val zone = ZoneId.of("Europe/Belgrade")
        val original = deposit("rsd", "RSD", "240000").copy(
            reminders = ReminderSettings(days = listOf(0, DAY_AFTER_CLOSURE)),
        )
        val planned = reminderEvents(original, zone).last()
        assertEquals(due.plusDays(1).atTime(9, 0).atZone(zone).toInstant(), planned.at)
        assertEquals(planned, reminderEvents(original.copy(closed = due), zone).single())

        val closed = due.minusDays(3)
        val actual = reminderEvents(original.copy(closed = closed), zone).single()
        assertEquals(closed.plusDays(1).atTime(9, 0).atZone(zone).toInstant(), actual.at)
        assertNotEquals(planned.key, actual.key)
    }
}
