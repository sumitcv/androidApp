package com.local.nammametropulse.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.JourneyProgress
import com.local.nammametropulse.domain.JourneyTimeline
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.MetroStation
import com.local.nammametropulse.domain.TripPlan
import com.local.nammametropulse.domain.VerificationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.ZonedDateTime

/** What to count down to. [initialDistanceMeters] is the walk distance known when the button was pressed. */
data class CountdownRequest(
    val stationCode: String,
    val line: MetroLine,
    val direction: Direction,
    val initialDistanceMeters: Double?,
    /** Set when the countdown was started from a saved route; offered first in the destination picker. */
    val plannedDestinationCode: String? = null,
    /** Saved calibration for this station and direction, applied from the first second. */
    val initialOffsetSeconds: Int = 0,
)

enum class CommutePhase {
    IDLE,

    /** Counting down to the train from the commuter's position. */
    PRE_BOARDING,

    /** "Caught the Train" was tapped; waiting for the destination. */
    SELECT_DESTINATION,

    /** On the train, with the live station timeline. */
    ON_BOARD,

    /** The train has reached the destination. */
    ARRIVED,
}

/** A short message for the commuter ("Saved. Counting down to the next train."). [id] makes repeats distinct. */
data class CommuteMessage(val id: Long, val text: String)

data class PreBoardingState(
    val plan: TripPlan,
    /** The train the countdown is aimed at; it stays fixed once its time has passed so feedback can be given. */
    val targetTime: ZonedDateTime?,
    /** Last stop of the target train when it does not run to the end of the line. */
    val targetEndsAt: String?,
    val secondsToTarget: Long?,
    val isTimerEnded: Boolean,
    val isInStationZone: Boolean,
    val hasLiveLocation: Boolean,
    /** Answer to "Did you reach the platform before the timer ended?", null until given. */
    val reachedBeforeTimer: Boolean?,
    val plannedDestinationCode: String?,
    /** The commuter locked the countdown on this train: no automatic switching. */
    val isLocked: Boolean,
    /** True when live GPS speed (not the selected travel mode) drives the reach-time estimate. */
    val isLiveSpeed: Boolean,
    /** Offset now applied to the train times: the saved calibration plus any nudges. */
    val offsetSeconds: Int,
    /** Offset saved for this station and direction (0 when none). */
    val savedOffsetSeconds: Int,
) {
    /** Where the target train goes: its own last stop, or the end of the line. */
    val trainDestination: String get() = targetEndsAt ?: plan.destination

    /** True when the applied offset is not the one stored, so saving (or clearing) means something. */
    val hasUnsavedOffset: Boolean get() = offsetSeconds != savedOffsetSeconds

    /** A later train exists and the current one has not yet arrived. */
    val canSwitchNext: Boolean get() = !isTimerEnded && plan.assessment.following != null

    val showFeedbackCard: Boolean get() = isTimerEnded || isInStationZone
}

/** The moment between "Caught the Train" and choosing a destination. */
data class BoardingState(
    val station: MetroStation,
    val line: MetroLine,
    val direction: Direction,
    val boardedAt: ZonedDateTime,
    val verification: VerificationResult,
    val plannedDestinationCode: String?,
)

data class JourneyState(
    val timeline: JourneyTimeline,
    val progress: JourneyProgress,
    /** True when GPS has been silent for a while (tunnel): the timeline runs on the timetable alone. */
    val isGpsLost: Boolean,
    val shiftSeconds: Long,
)

data class CommuteState(
    val phase: CommutePhase = CommutePhase.IDLE,
    val preBoarding: PreBoardingState? = null,
    val boarding: BoardingState? = null,
    val journey: JourneyState? = null,
    val message: CommuteMessage? = null,
    /** Set when the chosen destination cannot be reached on the train that was boarded. */
    val destinationError: String? = null,
) {
    val isActive: Boolean get() = phase != CommutePhase.IDLE
}

/** Bridge between the UI and [CommuteTrackingService]: it publishes the state and sends the commands. */
object CommuteController {

    private val mutableState = MutableStateFlow(CommuteState())
    val state: StateFlow<CommuteState> = mutableState.asStateFlow()

    internal fun publish(newState: CommuteState) {
        mutableState.value = newState
    }

    fun start(context: Context, request: CountdownRequest) {
        ContextCompat.startForegroundService(context, CommuteTrackingService.startIntent(context, request))
    }

    fun stop(context: Context) = sendIfActive(context, CommuteTrackingService.ACTION_STOP)

    /** The commuter answers "Did you reach the platform before the timer ended?". */
    fun answerFeedback(context: Context, reachedBeforeTimer: Boolean) =
        sendIfActive(context, CommuteTrackingService.ACTION_FEEDBACK) { putExtra(CommuteTrackingService.EXTRA_REACHED, reachedBeforeTimer) }

    /** Locks the countdown on the train now shown (or unlocks it). */
    fun setLocked(context: Context, locked: Boolean) =
        sendIfActive(context, CommuteTrackingService.ACTION_LOCK) { putExtra(CommuteTrackingService.EXTRA_LOCKED, locked) }

    /** Moves the countdown to the following train now, whatever the threshold says. */
    fun switchToNext(context: Context) = sendIfActive(context, CommuteTrackingService.ACTION_SWITCH_NEXT)

    /** Shifts the countdown target by [deltaSeconds] (for example -30, -10, +10, +30). */
    fun nudge(context: Context, deltaSeconds: Int) =
        sendIfActive(context, CommuteTrackingService.ACTION_NUDGE) { putExtra(CommuteTrackingService.EXTRA_DELTA, deltaSeconds) }

    /** Sets the applied offset back to 0 s (the saved calibration is not touched). */
    fun resetOffset(context: Context) = sendIfActive(context, CommuteTrackingService.ACTION_RESET_OFFSET)

    /** Stores the applied offset for this station and direction (0 clears the stored one). */
    fun saveOffset(context: Context) = sendIfActive(context, CommuteTrackingService.ACTION_SAVE_OFFSET)

    fun caughtTheTrain(context: Context) = sendIfActive(context, CommuteTrackingService.ACTION_CAUGHT)

    fun missedIt(context: Context) = sendIfActive(context, CommuteTrackingService.ACTION_MISSED)

    fun chooseDestination(context: Context, stationCode: String) =
        sendIfActive(context, CommuteTrackingService.ACTION_DESTINATION) { putExtra(CommuteTrackingService.EXTRA_DESTINATION, stationCode) }

    /** Leaves the destination picker without a journey (the attempt stays in the history). */
    fun skipDestination(context: Context) = sendIfActive(context, CommuteTrackingService.ACTION_SKIP_DESTINATION)

    /** Closes the arrival screen. */
    fun finish(context: Context) {
        publish(CommuteState())
        context.stopService(Intent(context, CommuteTrackingService::class.java))
    }

    private fun sendIfActive(context: Context, action: String, extras: Intent.() -> Unit = {}) {
        if (!state.value.isActive) return
        context.startService(Intent(context, CommuteTrackingService::class.java).setAction(action).apply(extras))
    }
}
