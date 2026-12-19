package dev.mjbank

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

class ReminderDeliveryTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    private fun grantNotifications() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        if (Build.VERSION.SDK_INT >= 33) {
            automation.executeShellCommand("pm grant dev.mjbank android.permission.POST_NOTIFICATIONS").use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
            }
        }
    }

    @Test fun localNotificationOpensDepositAndDoesNotRepeat() {
        grantNotifications()
        val context = app.activity.applicationContext
        val notifications = context.getSystemService(NotificationManager::class.java)
        val id = UUID.randomUUID().toString()
        val eventTime = Instant.now().minusSeconds(120).atZone(ZoneId.systemDefault())
        val due = eventTime.toLocalDate().plusDays(1)
        val deposit = Deposit(id, Bank("test-bank", "RU", "Банк для проверки"), "Вклад для проверки",
            Terms(BigDecimal("495.00"), "RUB", BigDecimal.ZERO, due.minusDays(30), due, payouts.first(), false),
            ReminderSettings(days = listOf(1), time = eventTime.toLocalTime().withSecond(0).withNano(0)),
            eventTime.toInstant().minusSeconds(86_400))
        val portfolio = Portfolio(context)
        val original = portfolio.prefs.getString("deposits", "[]")
        try {
            app.runOnIdle { portfolio.save(deposit) }
            app.activityRule.scenario.recreate()
            app.runOnIdle { ReminderDelivery.deliver(context, null, null) }
            val notification = notifications.activeNotifications.single { it.tag == id }.notification
            assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
            assertEquals(context.getString(R.string.upcoming_deposit_closure), notification.publicVersion.extras.getString(Notification.EXTRA_TITLE))
            assertNull(notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT))
            notification.contentIntent.send()
            app.waitUntil(5_000) { app.onAllNodesWithText(deposit.name).fetchSemanticsNodes().isNotEmpty() }
            app.onNodeWithText(deposit.name).assertIsDisplayed()
            notifications.cancel(id, 0)
            app.runOnIdle { ReminderDelivery.deliver(context, null, null) }
            assertFalse(notifications.activeNotifications.any { it.tag == id })
        } finally {
            app.runOnIdle {
                portfolio.save(deposit.copy(closed = eventTime.toLocalDate()))
                portfolio.prefs.edit().putString("deposits", original).remove("delivered:$id:$due:1").apply()
            }
        }
    }

    @Test fun nextDayNotificationIsDeliveredForAnArchivedDeposit() {
        grantNotifications()
        val context = app.activity.applicationContext
        val notifications = context.getSystemService(NotificationManager::class.java)
        val id = UUID.randomUUID().toString()
        val now = Instant.now().atZone(ZoneId.systemDefault())
        val closed = now.toLocalDate().minusDays(1)
        val deposit = Deposit(id, Bank("test-bank", "RU", "Банк для проверки"), "Закрытый вклад",
            Terms(BigDecimal("495.00"), "RUB", BigDecimal.ZERO, closed.minusDays(30), closed.plusDays(7), payouts.first(), false),
            ReminderSettings(days = listOf(DAY_AFTER_CLOSURE), time = LocalTime.MIDNIGHT),
            now.minusDays(2).toInstant(), closed = closed)
        val portfolio = Portfolio(context)
        val original = portfolio.prefs.getString("deposits", "[]")
        try {
            app.runOnIdle {
                portfolio.save(deposit)
                ReminderDelivery.deliver(context, null, null)
            }
            val notification = notifications.activeNotifications.single { it.tag == id }.notification
            assertEquals(context.getString(R.string.reminder_day_after_closure), notification.extras.getString(Notification.EXTRA_TITLE))
            notifications.cancel(id, 0)
            app.runOnIdle { ReminderDelivery.deliver(context, null, null) }
            assertFalse(notifications.activeNotifications.any { it.tag == id })
        } finally {
            app.runOnIdle {
                portfolio.save(deposit.copy(reminders = deposit.reminders.copy(enabled = false)))
                portfolio.prefs.edit().putString("deposits", original).remove("delivered:$id:$closed:$DAY_AFTER_CLOSURE").apply()
            }
        }
    }
}
