package com.example

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import com.example.cache.CacheManager
import com.example.data.SupabaseConfig
import okhttp3.OkHttpClient

class MusicApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        SupabaseConfig.init(this)
        com.example.firebase.FirebaseManager.init(this)
        CacheManager.init(this)
    }

    override fun newImageLoader(): ImageLoader {
        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val urlStr = request.url.toString()
                val anonKey = SupabaseConfig.getSupabaseAnonKey()
                
                if (urlStr.contains("supabase.co") && anonKey.isNotBlank()) {
                    var reqBuilder = request.newBuilder()
                        .header("apikey", anonKey)
                        .header("Authorization", "Bearer $anonKey")

                    // If request targets a private bucket under public path, route to authenticated endpoint
                    if (urlStr.contains("/storage/v1/object/public/")) {
                        val authUrl = urlStr.replace("/storage/v1/object/public/", "/storage/v1/object/authenticated/")
                        reqBuilder = reqBuilder.url(authUrl)
                    }
                    val modifiedRequest = reqBuilder.build()
                    val response = chain.proceed(modifiedRequest)
                    // If authenticated route was tried and wasn't 200, but original might work, try original
                    if (!response.isSuccessful && urlStr.contains("/storage/v1/object/public/")) {
                        response.close()
                        chain.proceed(request)
                    } else {
                        response
                    }
                } else {
                    chain.proceed(request)
                }
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .diskCache {
                DiskCache.Builder()
                    .directory(CacheManager.getArtworkCacheDir(this))
                    .maxSizeBytes(CacheManager.ARTWORK_CACHE_MAX_BYTES) // 20 MB Hard Limit
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
