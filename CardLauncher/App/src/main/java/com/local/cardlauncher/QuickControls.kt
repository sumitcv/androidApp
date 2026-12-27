package com.local.cardlauncher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.widget.Toast

/** The quick buttons. Torch, Rotate and Silent switch at once; Android only lets the rest open its own panel. */
class QuickControls(private val activity: Activity, private val onChange: () -> Unit) {
    private val cameras = activity.getSystemService(CameraManager::class.java)
    private val torchId: String? by lazy {
        try { cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } } catch (error: Exception) { null }
    }
    private var isTorchOn = false
    private var isHotspotOn = false

    private val torchWatcher = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, isOn: Boolean) { if (id == torchId && isOn != isTorchOn) { isTorchOn = isOn; onChange() } }
    }
    private val hotspotWatcher = object : BroadcastReceiver() {
        // 12 and 13 are "turning on" and "on". Android offers no official way to read this.
        override fun onReceive(context: Context, intent: Intent) { isHotspotOn = intent.getIntExtra("wifi_state", 0) in 12..13; onChange() }
    }

    fun start() {
        cameras.registerTorchCallback(torchWatcher, null)
        val filter = IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED")
        if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(hotspotWatcher, filter, Context.RECEIVER_EXPORTED) else activity.registerReceiver(hotspotWatcher, filter)
    }
    fun stop() {
        cameras.unregisterTorchCallback(torchWatcher)
        activity.unregisterReceiver(hotspotWatcher)
    }

    // A refused read ends in the catch below and counts as "off".
    @SuppressLint("MissingPermission")
    fun isOn(name: String): Boolean = try {
        when (name) {
            "Torch" -> isTorchOn
            "Hotspot" -> isHotspotOn
            "Wi-Fi" -> activity.getSystemService(WifiManager::class.java).isWifiEnabled
            "Bluetooth" -> activity.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
            "Rotate" -> Settings.System.getInt(activity.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
            "Airplane" -> Settings.Global.getInt(activity.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
            "Silent" -> activity.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL
            "Mobile data" -> activity.getSystemService(TelephonyManager::class.java).isDataEnabled
            "Dark mode" -> activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            else -> false
        }
    } catch (error: RuntimeException) { false }

    fun press(name: String) {
        when (name) {
            "Torch" -> try { torchId?.let { cameras.setTorchMode(it, !isTorchOn) } } catch (error: Exception) { say("The camera is using the torch") }
            "Hotspot" -> open(Intent("android.settings.TETHER_SETTINGS"), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            "Wi-Fi" -> slideOrOpen(Intent(Settings.Panel.ACTION_WIFI), Intent(Settings.ACTION_WIFI_SETTINGS))
            "Bluetooth" -> slideOrOpen(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "Rotate" -> if (Settings.System.canWrite(activity)) {
                Settings.System.putInt(activity.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (isOn(name)) 0 else 1)
                onChange()
            } else askToWrite()
            "Airplane" -> slideOrOpen(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
            "Silent" -> if (activity.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted) {
                activity.getSystemService(AudioManager::class.java).ringerMode = if (isOn(name)) AudioManager.RINGER_MODE_NORMAL else AudioManager.RINGER_MODE_SILENT
                onChange()
            } else askToSilence()
            "Mobile data" -> slideOrOpen(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
            "Dark mode" -> slideOrOpen(Intent("android.settings.DARK_THEME_SETTINGS"), Intent(Settings.ACTION_DISPLAY_SETTINGS))
            "Scan QR" -> open(activity.packageManager.getLaunchIntentForPackage("com.google.ar.lens"), Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        }
    }

    /**
     * Slides down the phone's own quick panel, where these switches take one tap and Home stays put.
     * Android has no public call for it, so the settings page stays as the way out.
     */
    @SuppressLint("WrongConstant", "PrivateApi")
    private fun slideOrOpen(vararg pages: Intent) {
        try {
            val bar = activity.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandSettingsPanel").invoke(bar)
        } catch (error: Exception) { open(*pages) }
    }

    fun askToWrite() = open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + activity.packageName)))
    fun askToSilence() = open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    /** Tries each screen in turn; phones do not all have the same ones. */
    fun open(vararg choices: Intent?) {
        for (intent in choices.filterNotNull()) try { return activity.startActivity(intent) } catch (error: ActivityNotFoundException) { continue } catch (error: SecurityException) { continue }
        say("This phone has no screen for that")
    }
    fun say(text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
}
