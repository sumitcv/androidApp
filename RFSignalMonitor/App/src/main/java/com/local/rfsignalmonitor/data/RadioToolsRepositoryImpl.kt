package com.local.rfsignalmonitor.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.local.rfsignalmonitor.domain.RadioMenuResult
import com.local.rfsignalmonitor.domain.RadioToolsRepository

/**
 * Opens system screens. Apps cannot toggle airplane mode or set the preferred network type
 * themselves (both need system privileges), so these tools hand the user to the right screen.
 */
class RadioToolsRepositoryImpl(private val context: Context) : RadioToolsRepository {

    private companion object {
        /** Known locations of Android's "Phone information" / testing menu, tried in order. */
        val RADIO_INFO_COMPONENTS = listOf(
            ComponentName("com.android.phone", "com.android.phone.settings.RadioInfo"),
            ComponentName("com.android.settings", "com.android.settings.RadioInfo"),
            ComponentName("com.android.settings", "com.android.settings.Settings\$TestingSettingsActivity"),
            ComponentName("com.android.settings", "com.android.settings.TestingSettings"),
        )
        const val TESTING_CODE = "*#*#4636#*#*"
    }

    override fun openHiddenRadioMenu(): RadioMenuResult {
        for (component in RADIO_INFO_COMPONENTS) {
            if (tryStart(Intent().setComponent(component))) return RadioMenuResult.Opened(component.className.substringAfterLast('.'))
        }
        // Most OEMs (OnePlus included) still honour the testing code typed into the dialer.
        val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(TESTING_CODE)))
        return if (tryStart(dial)) RadioMenuResult.DialerCodeOpened else RadioMenuResult.NotAvailable
    }

    override fun openNetworkResetScreen(): Boolean =
        tryStart(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) ||
            tryStart(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) ||
            tryStart(Intent(Settings.ACTION_WIRELESS_SETTINGS))

    override fun openAppSettings() {
        tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    }

    private fun tryStart(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false // activity exists but is not exported on this ROM
    }
}
