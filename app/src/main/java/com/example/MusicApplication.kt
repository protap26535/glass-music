package com.example

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import com.example.cache.CacheManager
import com.example.data.SupabaseConfig
import okhttp3.OkHttpClient
import java.util.concurrent.atomic.AtomicInteger

class MusicApplication : Application(), ImageLoaderFactory {
    companion object {
        private val startedActivities = AtomicInteger(0)
        @Volatile
        private var initialized = false
        @Volatile
        private var inBackground: Boolean = false

        fun isInBackgroundNow(): Boolean = if (!initialized) false else inBackground
    }

    override fun onCreate() {
        super.onCreate()
        initialized = true
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                val count = startedActivities.incrementAndGet()
                inBackground = count <= 0
            }
            override fun onActivityResumed(activity: Activity) {
                if (startedActivities.get() <= 0) startedActivities.set(1)
                inBackground = false
            }
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                val count = startedActivities.decrementAndGet().coerceAtLeast(0)
                startedActivities.set(count)
                inBackground = count <= 0
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        SupabaseConfig.init(this)
        com.example.data.UploadRoundRobinRouter.init(this)
        com.example.firebase.FirebaseManager.init(this)
        CacheManager.init(this)
        com.example.util.AppNotificationChannels.initChannels(this)
        schedulePendingWrappedSyncIfNeeded()
    }

    private fun schedulePendingWrappedSyncIfNeeded() {
        val uid = com.example.firebase.FirebaseManager.getCurrentUserUid() ?: return
        val appContext = applicationContext
        Thread {
            try {
                kotlinx.coroutines.runBlocking {
                    val dao = com.example.data.MusicDatabase.getInstance(appContext).musicDao()
                    if (dao.getUnsyncedListeningEventsForUser(uid, limit = 1).isNotEmpty()) {
                        com.example.wrapped.WrappedSyncScheduler.enqueuePendingSync(appContext, replaceExisting = false)
                    }
                }
            } catch (t: Throwable) {
                Log.w("MusicApplication", "Deferred sync check skipped: ${t.message}")
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    override fun newImageLoader(): ImageLoader {
        val okHttpClient = com.example.data.SupabaseApiClient.sharedHttpClient.newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                val urlStr = request.url.toString()
                val headers = com.example.data.SupabaseStorageRouter.getHeadersForUrl(urlStr)
                if (headers.isNotEmpty()) {
                    val reqBuilder = request.newBuilder()
                    for ((k, v) in headers) {
                        reqBuilder.header(k, v)
                    }
                    chain.proceed(reqBuilder.build())
                } else {
                    chain.proceed(request)
                }
            }
            .build()

        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val isLowRam = activityManager?.isLowRamDevice == true
        val memCachePercent = if (isLowRam) 0.12 else 0.20

        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(memCachePercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(CacheManager.getCoilArtworkCacheDir(this))
                    .maxSizeBytes(CacheManager.COIL_DISK_CACHE_MAX_BYTES)
                    .build()
            }
            .respectCacheHeaders(false)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }
}
