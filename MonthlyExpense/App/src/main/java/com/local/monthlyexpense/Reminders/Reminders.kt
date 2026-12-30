package com.local.monthlyexpense.Reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.local.monthlyexpense.Domain.Alert
import com.local.monthlyexpense.Domain.Book
import com.local.monthlyexpense.Domain.count
import com.local.monthlyexpense.Domain.dueText
import com.local.monthlyexpense.Domain.money
import com.local.monthlyexpense.MainActivity
import com.local.monthlyexpense.R
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** One check every morning. It shows a single notification for bills due today or late, until they are ticked as paid. */
object Reminders {
    const val ACTION_CHECK = "com.local.monthlyexpense.CHECK"
    const val ACTION_PAID = "com.local.monthlyexpense.PAID"
    const val EXTRA_MONTH = "month"
    const val EXTRA_ENTRY = "entry"
    private const val CHANNEL = "Bills"
    private const val NOTICE_ID = 1
    private const val MAX_LINES = 6
    private val CHECK_TIME = LocalTime.of(9, 0)

    fun setUp(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Bill reminders", NotificationManager.IMPORTANCE_HIGH)
        channel.description = "Bills that are due today or late"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        scheduleNext(context)
    }

    fun nextCheck(now: LocalDateTime): LocalDateTime =
        now.toLocalDate().atTime(CHECK_TIME).let { if (it.isAfter(now)) it else it.plusDays(1) }

    fun scheduleNext(context: Context) {
        val at = nextCheck(LocalDateTime.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java).setAction(ACTION_CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    fun isAllowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        val isGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return isGranted && manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun show(context: Context, book: Book, today: LocalDate) {
        val alerts = book.alerts(today)
        if (alerts.isEmpty()) return clear(context)
        if (isAllowed(context)) context.getSystemService(NotificationManager::class.java).notify(NOTICE_ID, build(context, alerts, today))
    }

    fun clear(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(NOTICE_ID)

    fun build(context: Context, alerts: List<Alert>, today: LocalDate): Notification {
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun describe(alert: Alert) = "${alert.entry.name}: ${money(alert.entry.amt)}, ${dueText(alert.entry, alert.month, today).lowercase()}"
        val title = if (alerts.size == 1) "${alerts[0].entry.name} is not paid yet" else "${count(alerts.size, "payment")} not done yet"
        val hidden = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notice).setContentTitle("A payment is due").build()
        val builder = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notice).setColor(context.getColor(R.color.ink))
            .setContentTitle(title).setContentIntent(open).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(hidden)
        if (alerts.size > 1) {
            builder.setContentText(alerts.joinToString(", ") { it.entry.name })
            builder.style = Notification.InboxStyle().also { style ->
                alerts.take(MAX_LINES).forEach { style.addLine(describe(it)) }
                if (alerts.size > MAX_LINES) style.setSummaryText("And ${alerts.size - MAX_LINES} more")
            }
            return builder.build()
        }
        val alert = alerts[0]
        builder.setContentText("${money(alert.entry.amt)} · ${dueText(alert.entry, alert.month, today)}")
        val paid = Intent(context, ReminderReceiver::class.java).setAction(ACTION_PAID)
            .putExtra(EXTRA_MONTH, alert.month.toString()).putExtra(EXTRA_ENTRY, alert.entry.id)
        val action = Notification.Action.Builder(null, "Mark as paid",
            PendingIntent.getBroadcast(context, 1, paid, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) action.setAuthenticationRequired(true)
        return builder.addAction(action.build()).build()
    }
}
