package com.local.nammametropulse.data

import android.content.Context
import com.local.nammametropulse.data.db.AppDatabase
import com.local.nammametropulse.data.db.CommuteLogEntity
import com.local.nammametropulse.data.db.SavedRouteEntity
import com.local.nammametropulse.domain.CommuteAttempt
import com.local.nammametropulse.domain.CommuteRepository
import com.local.nammametropulse.domain.SavedRoute
import com.local.nammametropulse.domain.Verification
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** [CommuteRepository] backed by the Room database. */
class RoomCommuteRepository(context: Context) : CommuteRepository {

    private val database = AppDatabase.get(context)
    private val logDao = database.commuteLogDao()
    private val routeDao = database.savedRouteDao()

    override val attempts: Flow<List<CommuteAttempt>> = logDao.observeAll().map { list -> list.map { it.toDomain() } }

    override val savedRoutes: Flow<List<SavedRoute>> =
        routeDao.observeAll().map { list -> list.map { SavedRoute(it.id, it.originCode, it.destinationCode, it.createdAt) } }

    override suspend fun addAttempt(attempt: CommuteAttempt): Long = logDao.insert(attempt.toEntity())

    override suspend fun setAttemptDestination(attemptId: Long, destinationCode: String) =
        logDao.setDestination(attemptId, destinationCode)

    override suspend fun clearHistory() = logDao.clear()

    override suspend fun saveRoute(originCode: String, destinationCode: String) {
        routeDao.insert(SavedRouteEntity(originCode = originCode, destinationCode = destinationCode, createdAt = System.currentTimeMillis()))
    }

    override suspend fun deleteRoute(id: Long) = routeDao.delete(id)

    private fun CommuteLogEntity.toDomain() = CommuteAttempt(
        id = id,
        stationCode = stationCode,
        stationName = stationName,
        timestampMillis = timestamp,
        configuredThresholdSec = configuredThresholdSec,
        scheduledArrivalMillis = scheduledArrival,
        reachedBeforeTimer = reachedBeforeTimer,
        caughtTrain = caughtTrain,
        verification = Verification.entries.firstOrNull { it.name == verification } ?: Verification.MANUAL_UNVERIFIED,
        actualDeltaSec = actualDeltaSec,
        destinationCode = destinationCode,
    )

    private fun CommuteAttempt.toEntity() = CommuteLogEntity(
        id = id,
        stationCode = stationCode,
        stationName = stationName,
        timestamp = timestampMillis,
        configuredThresholdSec = configuredThresholdSec,
        scheduledArrival = scheduledArrivalMillis,
        reachedBeforeTimer = reachedBeforeTimer,
        caughtTrain = caughtTrain,
        gpsVerified = gpsVerified,
        verification = verification.name,
        actualDeltaSec = actualDeltaSec,
        destinationCode = destinationCode,
    )
}
