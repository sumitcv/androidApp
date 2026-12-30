package com.local.monthlyexpense.Reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.local.monthlyexpense.ExpenseApp
import java.time.LocalDate
import java.time.YearMonth
import kotlin.concurrent.thread

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as ExpenseApp
        val pending = goAsync()
        thread {
            try {
                val today = LocalDate.now()
                when (intent.action) {
                    Reminders.ACTION_PAID -> {
                        val month = YearMonth.parse(intent.getStringExtra(Reminders.EXTRA_MONTH))
                        val entryId = intent.getStringExtra(Reminders.EXTRA_ENTRY).orEmpty()
                        app.store.update { it.setPaid(month, entryId, true) }.get()
                        Reminders.show(app, app.store.book.value, today)
                    }
                    Reminders.ACTION_CHECK -> {
                        // Fill a new month here too, so its bills are remembered even before the app is opened.
                        app.store.update { it.startMonth(YearMonth.from(today)) }.get()
                        Reminders.show(app, app.store.book.value, today)
                    }
                }
                Reminders.scheduleNext(app)
            } finally {
                pending.finish()
            }
        }
    }
}
