package dev.mjbank

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.time.Instant
import java.time.ZoneId

internal object ReminderDelivery {
    private const val CHANNEL = "deposit-maturities"
    private const val ALARM = "dev.mjbank.REMINDER"
    const val OPEN_DEPOSIT = "dev.mjbank.OPEN_DEPOSIT"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.maturities_channel), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE },
        )
    }

    fun enabled(context: Context): Boolean {
        val notifications = context.getSystemService(NotificationManager::class.java)
        return (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun schedule(context: Context, portfolio: Portfolio) {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val alarms = context.getSystemService(AlarmManager::class.java)
        portfolio.deposits.forEach { deposit ->
            val alarm = alarm(context, deposit.id)
            alarms.cancel(alarm)
            val events = pending(portfolio, deposit, now, zone)
            val next = events.firstOrNull { it.at > now }
            val trigger = when {
                enabled(context) && events.any { it.at <= now } -> now.plusSeconds(1)
                else -> next?.at
            }
            if (trigger != null) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.toEpochMilli(), alarm)
        }
    }

    private fun pending(portfolio: Portfolio, deposit: Deposit, now: Instant, zone: ZoneId): List<ReminderEvent> {
        val today = now.atZone(zone).toLocalDate()
        return reminderEvents(deposit, zone).filter { event ->
            val lastDay = if (event.days == DAY_AFTER_CLOSURE) event.at.atZone(zone).toLocalDate() else deposit.terms.due
            lastDay >= today && !portfolio.prefs.getBoolean("delivered:${event.key}", false)
        }
    }

    private fun alarm(context: Context, id: String) = PendingIntent.getBroadcast(context, 0,
        Intent(context, ReminderReceiver::class.java).setAction(ALARM).setData(Uri.parse("mjbank://reminder/$id")),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun cancelVisible(context: Context, deposit: Deposit) {
        context.getSystemService(NotificationManager::class.java).cancel(deposit.id, 0)
    }

    fun deliver(context: Context, action: String?, id: String?) {
        val portfolio = Portfolio(context)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        createChannel(context)
        if (enabled(context)) {
            // Revalidate against disk on every wake. A single notification covers missed offsets.
            portfolio.deposits.filter { action != ALARM || it.id == id }.forEach { deposit ->
                val due = pending(portfolio, deposit, now, zone).filter { it.at <= now }
                if (due.isNotEmpty()) {
                    val afterClosure = due.any { it.days == DAY_AFTER_CLOSURE }
                    val publicTitle = if (afterClosure) R.string.reminder_day_after_closure else R.string.upcoming_deposit_closure
                    val public = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(context.getString(publicTitle)).build()
                    val open = PendingIntent.getActivity(context, 0,
                        Intent(context, MainActivity::class.java).setAction(OPEN_DEPOSIT)
                            .setData(Uri.parse("mjbank://deposit/${deposit.id}"))
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    val title = when {
                        afterClosure -> context.getString(R.string.reminder_day_after_closure)
                        deposit.terms.due == today -> context.getString(R.string.deposit_matures_today)
                        deposit.terms.due == today.plusDays(1) -> context.getString(R.string.deposit_matures_tomorrow)
                        else -> context.getString(R.string.deposit_matures_soon)
                    }
                    val body = if (deposit.closed == null) R.string.maturity_notification_body else R.string.closed_notification_body
                    val description = context.getString(body, deposit.bank.name, deposit.name, (deposit.closed ?: deposit.terms.due).label())
                    val notification = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(title).setContentText(description)
                        .setStyle(Notification.BigTextStyle().bigText(description))
                        .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(!afterClosure)
                        .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(public).build()
                    context.getSystemService(NotificationManager::class.java).notify(deposit.id, 0, notification)
                    portfolio.prefs.edit().apply { due.forEach { putBoolean("delivered:${it.key}", true) } }.apply()
                }
            }
        }
        schedule(context, portfolio)
        if (action == Intent.ACTION_MY_PACKAGE_REPLACED || action == Intent.ACTION_BOOT_COMPLETED) {
            dev.mjbase.ui.updates.MjBackgroundUpdateJob.reschedule(context)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderDelivery.deliver(context, intent.action, intent.data?.lastPathSegment)
    }
}
