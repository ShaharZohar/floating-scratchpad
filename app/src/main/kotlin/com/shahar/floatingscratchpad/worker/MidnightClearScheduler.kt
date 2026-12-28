package com.shahar.floatingscratchpad.worker

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.shahar.floatingscratchpad.domain.MidnightResetPolicy
import java.util.concurrent.TimeUnit

/**
 * Schedules or cancels the midnight ephemeral wipe job.
 */
interface MidnightClearScheduler {
    fun scheduleNextMidnightClear()

    fun cancelScheduledClear()
}

/**
 * WorkManager-backed scheduler that triggers [MidnightClearWorker] at the next local midnight.
 */
class WorkManagerMidnightClearScheduler(
    private val context: Context,
) : MidnightClearScheduler {
    override fun scheduleNextMidnightClear() {
        val delayMillis = MidnightResetPolicy.millisUntilNextMidnight(System.currentTimeMillis())
        val workRequest =
            OneTimeWorkRequestBuilder<MidnightClearWorker>()
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .addTag(MidnightClearWorker.WORK_TAG)
                .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            MidnightClearWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            workRequest,
        )
    }

    override fun cancelScheduledClear() {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(MidnightClearWorker.UNIQUE_WORK_NAME)
    }
}
