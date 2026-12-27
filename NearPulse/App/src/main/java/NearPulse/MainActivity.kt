package com.nearpulse.app

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {

    private val viewModel: NearPulseViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onPermissionResult()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val prefs by viewModel.prefs.collectAsStateWithLifecycle()
            val palette = prefs.theme.palette()
            LaunchedEffect(prefs.theme) {
                val bar = palette.background.toArgb()
                val style = if (palette.isDark) SystemBarStyle.dark(bar) else SystemBarStyle.light(bar, bar)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            NearPulseTheme(prefs.theme) {
                NearPulseApp(viewModel = viewModel, onRequestPermission = ::requestLocationPermission)
            }
        }
        if (savedInstanceState == null && !LocationTracker(this).hasPermission()) requestLocationPermission()
    }

    override fun onStart() {
        super.onStart()
        viewModel.onPermissionResult()
        viewModel.setForeground(true)
    }

    override fun onStop() {
        viewModel.setForeground(false)
        super.onStop()
    }

    private fun requestLocationPermission() {
        permissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }
}
