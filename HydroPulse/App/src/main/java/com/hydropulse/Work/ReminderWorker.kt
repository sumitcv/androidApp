package com.hydropulse.Work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hydropulse.Data.HealthLogic
import com.hydropulse.Data.HydroDatabase
import com.hydropulse.Data.ProfileEntity
import com.hydropulse.Data.WaterLogEntity
import com.hydropulse.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object Reminders {
    const val CHANNEL_ID = "water_reminder"
    const val NOTIFICATION_ID = 3030
    const val WORK_NAME = "water_reminder_30m"
    const val ACTION_ADD = "com.hydropulse.ADD_WATER"
    const val ACTION_SNOOZE = "com.hydropulse.SNOOZE"
    const val EXTRA_ML = "ml"
    const val SNOOZE_MS = 30 * 60 * 1000L
    private const val PREFS = "reminder_prefs"
    private const val KEY_SNOOZE_UNTIL = "snoozeUntil"
    private val QUIET_START: LocalTime = LocalTime.of(22, 0)
    private val QUIET_END: LocalTime = LocalTime.of(7, 0)

    fun apply(context: Context, enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!enabled) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }
        createChannel(context)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(30, TimeUnit.MINUTES)
            .setInitialDelay(30, TimeUnit.MINUTES)
            .build()
        work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun snooze(context: Context) {
        prefs(context).edit().putLong(KEY_SNOOZE_UNTIL, System.currentTimeMillis() + SNOOZE_MS).apply()
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    fun isQuiet(now: LocalTime = LocalTime.now()): Boolean = now >= QUIET_START || now < QUIET_END

    fun isSnoozed(context: Context): Boolean = System.currentTimeMillis() < prefs(context).getLong(KEY_SNOOZE_UNTIL, 0)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Water reminders", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Every 30 minutes until your daily water goal is met" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun actionIntent(context: Context, action: String, ml: Int, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, ReminderActionReceiver::class.java).setAction(action).putExtra(EXTRA_ML, ml),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun show(context: Context, totalMl: Int, goalMl: Int) {
        val granted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        createChannel(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Time to drink water")
            .setContentText("${HealthLogic.litres(totalMl)} of ${HealthLogic.litres(goalMl)} today")
            .setProgress(goalMl, totalMl.coerceAtMost(goalMl), false)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "+180 ml", actionIntent(context, ACTION_ADD, 180, 1))
            .addAction(0, "+250 ml", actionIntent(context, ACTION_ADD, 250, 2))
            .addAction(0, "Snooze 30m", actionIntent(context, ACTION_SNOOZE, 0, 3))
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}

/** Runs every 30 minutes; stays silent at night, while snoozed, or once the goal is met. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val dao = HydroDatabase.get(applicationContext).dao()
        val profile = dao.profileNow() ?: ProfileEntity()
        if (!profile.reminderOn || Reminders.isQuiet() || Reminders.isSnoozed(applicationContext)) return Result.success()
        val goal = HealthLogic.waterGoalMl(profile.weightKg)
        val total = dao.waterTotalNow(LocalDate.now().toString())
        if (total < goal) Reminders.show(applicationContext, total, goal)
        return Result.success()
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Reminders.ACTION_SNOOZE -> Reminders.snooze(context)
            Reminders.ACTION_ADD -> {
                val ml = intent.getIntExtra(Reminders.EXTRA_ML, 0)
                if (ml <= 0) return
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val dao = HydroDatabase.get(context).dao()
                        val today = LocalDate.now().toString()
                        dao.addWater(WaterLogEntity(date = today, ts = System.currentTimeMillis(), ml = ml, source = "reminder"))
                        NotificationManagerCompat.from(context).cancel(Reminders.NOTIFICATION_ID)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
