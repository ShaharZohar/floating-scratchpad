package com.shahar.floatingscratchpad.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.shahar.floatingscratchpad.data.DataStoreScratchpadRepository

/**
 * Runs at local midnight when Ephemeral Mode is enabled to wipe temporary scratch notes
 * and reschedule itself for the following midnight.
 */
class MidnightClearWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        return try {
            val repository = DataStoreScratchpadRepository.getInstance(applicationContext)
            if (repository.isEphemeralModeEnabled()) {
                repository.clearAllDocuments(System.currentTimeMillis())
                WorkManagerMidnightClearScheduler(applicationContext).scheduleNextMidnightClear()
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val WORK_TAG = "midnight_clear_worker"
        const val UNIQUE_WORK_NAME = "floating_scratchpad_midnight_clear"
    }
}
