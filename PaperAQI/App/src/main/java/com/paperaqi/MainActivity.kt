package com.paperaqi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.paperaqi.Data.History.ExposureLogWorker
import com.paperaqi.UI.History.HistoryScreen
import com.paperaqi.UI.HomeScreen
import com.paperaqi.UI.Theme.PaperColors
import com.paperaqi.UI.Theme.PaperTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val paper = PaperColors.PAPER.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(paper, paper),
            navigationBarStyle = SystemBarStyle.light(paper, paper)
        )
        ExposureLogWorker.schedule(applicationContext)
        setContent {
            PaperTheme {
                // Keeps each screen's saved state (scroll, permission-asked flag) while the other is shown.
                val screenStateHolder = rememberSaveableStateHolder()
                var isHistoryOpen by rememberSaveable { mutableStateOf(false) }
                if (isHistoryOpen) {
                    screenStateHolder.SaveableStateProvider(HISTORY_SCREEN_KEY) {
                        HistoryScreen(onBack = { isHistoryOpen = false })
                    }
                } else {
                    screenStateHolder.SaveableStateProvider(HOME_SCREEN_KEY) {
                        HomeScreen(onOpenHistory = { isHistoryOpen = true })
                    }
                }
            }
        }
    }

    private companion object {
        const val HOME_SCREEN_KEY = "home"
        const val HISTORY_SCREEN_KEY = "history"
    }
}
