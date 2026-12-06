package com.paperaqi.UI.History

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.paperaqi.Data.History.ExposureDatabase
import com.paperaqi.Data.History.ExposureLogger
import com.paperaqi.Domain.ExposureRecord
import com.paperaqi.Domain.ExposureStats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = ExposureDatabase.get(application).exposureDAO()

    /** Last 30 days of readings, newest first; null until the first database emission. */
    val records: StateFlow<List<ExposureRecord>?> = dao
        .observeSince(ExposureStats.retentionCutoff(System.currentTimeMillis()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    init {
        viewModelScope.launch { ExposureLogger(application).prune() }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
