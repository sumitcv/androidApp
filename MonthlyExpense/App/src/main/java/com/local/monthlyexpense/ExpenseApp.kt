package com.local.monthlyexpense

import android.app.Application
import com.local.monthlyexpense.Data.BookStore
import com.local.monthlyexpense.Data.LockStore
import com.local.monthlyexpense.Reminders.Reminders
import com.local.monthlyexpense.UI.Look

class ExpenseApp : Application() {
    val store by lazy { BookStore(filesDir) }
    val lock by lazy { LockStore(this) }

    override fun onCreate() {
        super.onCreate()
        Look.load(this)
        Reminders.setUp(this)
    }
}
