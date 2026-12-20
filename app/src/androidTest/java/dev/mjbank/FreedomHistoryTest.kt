package dev.mjbank

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreedomHistoryTest {
    @Test fun directSendKeepsRetryAndHistoryWithoutReservingAStatement() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "freedom_direct_send_test"
        val context = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefsName, mode)
        }
        val today = LocalDate.of(2026, 12, 20)
        val amount = BigDecimal("120.00")
        val purchase = FreedomPurchase("notification", "Test", FreedomAmount(amount, "KZT"), 0, today)
        val attempt = FreedomAttempt(123, "account", amount, statementId = null)
        base.deleteSharedPreferences(prefsName)
        try {
            val inbox = FreedomInbox(context)
            inbox.capture(purchase, today)
            assertTrue(inbox.startAttempt(purchase, attempt))
            val reopened = FreedomInbox(context)
            assertFalse(reopened.startAttempt(purchase, attempt))
            reopened.clearHistory()
            assertEquals(attempt, reopened.pending().single().attempt)
            assertTrue(reopened.sentNotifications().isEmpty())
            assertTrue(reopened.statementRows(used = true).isEmpty())

            reopened.finish(purchase.id)
            assertTrue(reopened.pending().isEmpty())
            assertEquals(listOf(purchase), reopened.sentNotifications())
            reopened.clearHistory()
            assertTrue(reopened.sentNotifications().isEmpty())
            reopened.capture(purchase, today)
            assertTrue(reopened.pending().isEmpty())
        } finally {
            base.deleteSharedPreferences(prefsName)
        }
    }

    @Test fun prunesExpiredRowsAndPurchasesWhileKeepingRetriesAndSentMarkers() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "freedom_history_test"
        val context = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefsName, mode)
        }
        val today = LocalDate.of(2026, 12, 13)
        val cutoff = today.minusDays(29)
        val old = cutoff.minusDays(1)
        val amount = BigDecimal("120.00")
        fun row(reference: String, date: LocalDate) = FreedomStatementDebit(reference, date, amount, "KZT")
        fun purchase(id: String, date: LocalDate) = FreedomPurchase(id, "Test", FreedomAmount(amount, "KZT"), 0, date)
        val expired = row("1", old)
        val retryRow = row("2", old)
        val sentRow = row("3", old)
        val recent = row("4", cutoff)
        val retry = purchase("retry", old)
        val sent = purchase("sent", old)

        base.deleteSharedPreferences(prefsName)
        try {
            val inbox = FreedomInbox(context)
            assertEquals(0, inbox.historyDays)
            inbox.addStatement(listOf(expired, retryRow, sentRow, recent), today)
            inbox.capture(purchase("expired", old), today)
            inbox.capture(retry, today)
            inbox.capture(sent, today)
            assertTrue(inbox.startAttempt(retry, FreedomAttempt(0, "account", amount, retryRow.id)))
            assertTrue(inbox.startAttempt(sent, FreedomAttempt(0, "account", amount, sentRow.id)))
            inbox.finish(sent.id)
            inbox.hide(expired.id, "expired", recent.id)

            inbox.changeHistoryDays(30, today)
            val reopened = FreedomInbox(context)
            assertEquals(30, reopened.historyDays)
            assertEquals(listOf(recent), reopened.statementRows())
            assertEquals(listOf(retryRow), reopened.statementRows(used = true))
            assertEquals(listOf(retry.id), reopened.pending().map { it.id })
            assertEquals(setOf(recent.id), reopened.hiddenIds())
            assertTrue(reopened.prefs.getBoolean(sent.id, false))
            assertTrue(reopened.prefs.getBoolean("used:${sentRow.id}", false))
            assertEquals(emptyList<FreedomStatementDebit>(), reopened.addStatement(listOf(expired), today))
            reopened.capture(purchase("another-notification", old), today)
            assertFalse(reopened.prefs.contains("another-notification"))
            assertTrue(reopened.historyUsage().canClear)
            val bytesBeforeClear = reopened.historyUsage().bytes
            reopened.clearHistory()
            assertEquals(listOf(retry.id), reopened.pending().map { it.id })
            assertEquals(listOf(retryRow), reopened.statementRows(used = true))
            assertFalse(reopened.historyUsage().canClear)
            assertTrue(reopened.historyUsage().bytes in 1 until bytesBeforeClear)

            reopened.finish(retry.id)
            reopened.pruneHistory(today.plusDays(1))
            assertTrue(reopened.pending().isEmpty())
            assertTrue(reopened.statementRows().isEmpty())
            assertTrue(reopened.statementRows(used = true).isEmpty())
            assertTrue(reopened.hiddenIds().isEmpty())
            reopened.changeHistoryDays(0, today.plusDays(1))
            reopened.addStatement(listOf(sentRow), today.plusDays(1))
            assertTrue(reopened.statementRows().isEmpty())
            assertEquals(listOf(sentRow), reopened.statementRows(used = true))
        } finally {
            base.deleteSharedPreferences(prefsName)
        }
    }
}
