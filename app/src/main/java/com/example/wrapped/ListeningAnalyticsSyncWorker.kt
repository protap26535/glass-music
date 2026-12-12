package com.example.wrapped

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.MusicDatabase
import com.example.data.SupabaseConfig
import com.example.firebase.FirebaseManager
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker that reliably drains pending Room `listening_events`
 * to Supabase when network connectivity returns, using exponential backoff and
 * Firebase token-aware retry handling.
 */
class ListeningAnalyticsSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "WRAPPED_PIPELINE"

        @VisibleForTesting
        internal var testRepositoryFactory: ((Context) -> ListeningAnalyticsRepository)? = null

        @VisibleForTesting
        internal var testUidProvider: (() -> String?)? = null
    }

    override suspend fun doWork(): Result {
        val repoOverride = testRepositoryFactory
        if (repoOverride == null) {
            runCatching { SupabaseConfig.init(applicationContext) }
            runCatching { FirebaseManager.init(applicationContext) }
        }

        val uid = testUidProvider?.invoke() ?: FirebaseManager.getCurrentUserUid()
        if (uid.isNullOrBlank() || uid == ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID) {
            Log.d(TAG, "Worker skipped: no signed-in Firebase user")
            return Result.success()
        }

        val dao = MusicDatabase.getInstance(applicationContext).musicDao()
        val repo = repoOverride?.invoke(applicationContext) ?: ListeningAnalyticsRepository(
            context = applicationContext,
            musicDao = dao
        )
        if (repoOverride == null) {
            runCatching {
                GuestDataMigrationManager(
                    context = applicationContext,
                    musicDao = dao
                ).migrateGuestDataIfNeeded(uid)
            }
        }

        return when (val outcome = repo.syncPendingEventsDetailed(uid)) {
            is ListeningSyncOutcome.Synced -> {
                Log.i(TAG, "Worker sync OK: uploaded ${outcome.syncedCount} listening event(s)")
                Result.success()
            }
            ListeningSyncOutcome.NothingToSync -> {
                Log.d(TAG, "Worker sync finished: no pending events")
                Result.success()
            }
            ListeningSyncOutcome.AuthRequired -> {
                Log.d(TAG, "Worker sync deferred: user authentication required")
                Result.success()
            }
            ListeningSyncOutcome.NotConfigured -> {
                Log.w(TAG, "Worker sync aborted: Supabase is not configured")
                Result.failure()
            }
            is ListeningSyncOutcome.RetryableFailure -> {
                Log.w(
                    TAG,
                    "Worker sync retry scheduled (httpCode=${outcome.httpCode}): ${outcome.reason}"
                )
                Result.retry()
            }
        }
    }
}

object WrappedSyncScheduler {
    private const val TAG = "WRAPPED_PIPELINE"
    const val UNIQUE_SYNC_WORK_NAME = "glass_wrapped_analytics_sync"

    fun buildSyncWorkRequest(): OneTimeWorkRequest {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        return OneTimeWorkRequestBuilder<ListeningAnalyticsSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30L,
                TimeUnit.SECONDS
            )
            .addTag(UNIQUE_SYNC_WORK_NAME)
            .build()
    }

    fun enqueuePendingSync(context: Context, replaceExisting: Boolean = false) {
        try {
            val workManager = WorkManager.getInstance(context.applicationContext)
            val policy = if (replaceExisting) {
                ExistingWorkPolicy.APPEND_OR_REPLACE
            } else {
                ExistingWorkPolicy.KEEP
            }
            workManager.enqueueUniqueWork(
                UNIQUE_SYNC_WORK_NAME,
                policy,
                buildSyncWorkRequest()
            )
            Log.d(TAG, "Enqueued WorkManager listening sync (policy=$policy)")
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to enqueue WorkManager listening sync: ${t.message}")
        }
    }
}
