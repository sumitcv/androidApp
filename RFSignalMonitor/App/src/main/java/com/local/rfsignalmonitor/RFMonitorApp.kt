package com.local.rfsignalmonitor

import android.app.Application
import com.local.rfsignalmonitor.data.PingRepositoryImpl
import com.local.rfsignalmonitor.data.RadioToolsRepositoryImpl
import com.local.rfsignalmonitor.data.TelephonyRepositoryImpl
import com.local.rfsignalmonitor.domain.PingRepository
import com.local.rfsignalmonitor.domain.RadioToolsRepository
import com.local.rfsignalmonitor.domain.TelephonyRepository

/** Manual dependency container (small app: no DI framework needed). */
class AppContainer(application: Application) {
    val telephonyRepository: TelephonyRepository = TelephonyRepositoryImpl(application)
    val pingRepository: PingRepository = PingRepositoryImpl()
    val radioToolsRepository: RadioToolsRepository = RadioToolsRepositoryImpl(application)
}

class RFMonitorApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
