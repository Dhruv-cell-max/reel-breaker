package com.reelguard.app.analysis

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.reelguard.app.ReelGuardApp
import com.reelguard.app.permissions.Permissions
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface AnalysisScheduler {
    /** Analyse as soon as there is a connection. */
    fun requestNow()

    fun setDaily(enabled: Boolean)
}

private const val WORK_NOW = "analysis-now"
private const val WORK_DAILY = "analysis-daily"
private const val MAX_ATTEMPTS = 5

/** Work waits for a connection, so anything requested while offline runs when back online. */
class WorkAnalysisScheduler(private val context: Context) : AnalysisScheduler {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    override fun requestNow() {
        val request = OneTimeWorkRequestBuilder<AnalysisWorker>()
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.REPLACE, request)
    }

    override fun setDaily(enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<AnalysisWorker>(1, TimeUnit.DAYS).setConstraints(online).build()
            work.enqueueUniquePeriodicWork(WORK_DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            work.cancelUniqueWork(WORK_DAILY)
            work.cancelUniqueWork(WORK_NOW)
        }
    }
}

class AnalysisWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as ReelGuardApp).container
        container.awaitReady()
        val outcome = withContext(Dispatchers.Main) { container.analysisRunner.run() }
        container.flush()
        return when (outcome) {
            AnalysisOutcome.RETRY_LATER -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
            AnalysisOutcome.FAILED -> Result.failure()
            AnalysisOutcome.UPDATED, AnalysisOutcome.SKIPPED -> Result.success()
        }
    }
}

/** A few times a day, tell the user if protection was switched off since they set it up. */
class ProtectionCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as ReelGuardApp).container
        container.awaitReady()
        if (container.settings.current.setupComplete && !Permissions.accessibilityEnabled(applicationContext)) {
            container.notifier.protectionOff()
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ProtectionCheckWorker>(12, TimeUnit.HOURS)
                .setInitialDelay(12, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("protection-check", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
