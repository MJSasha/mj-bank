package dev.mjbank

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FreedomZenmoneyPayloadTest {
    @Test
    fun statementExpenseUsesMcpDefaultsAndKeepsItsStableId() {
        val day = LocalDate.parse("2026-01-01")
        val row = FreedomStatementDebit("123", day, BigDecimal("4567.89"), "KZT")
        val purchase = row.withoutPush()
        val account = ZenAccount("account", "Freedom KZT", 1, 45, "KZT")

        val payload = freedomTransaction(purchase, row.amount, account, 45, 1767225600, null)

        assertEquals(row.withoutPush().id, payload.getString("id"))
        assertEquals("2026-01-01", payload.getString("date"))
        assertEquals(4567.89, payload.getDouble("outcome"), 0.0)
        assertFalse(payload.getBoolean("viewed"))
        assertFalse(payload.has("source"))
        assertTrue(payload.has("mcc") && payload.isNull("mcc"))

        val cardPurchase = purchase.copy(merchant = "Store", original = FreedomAmount(BigDecimal("1200"), "RSD"))
        val fromPush = freedomTransaction(cardPurchase, row.amount, account, 52, 1767225600, null)
        assertEquals("push", fromPush.getString("source"))
        assertEquals(1200.0, fromPush.getDouble("opOutcome"), 0.0)
        assertEquals(52, fromPush.getInt("opOutcomeInstrument"))
    }
}
