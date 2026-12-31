package com.lumera.app.di

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ImageLoaderModule {
    
    @Provides
    @Singleton
    fun provideImageLoader(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient
    ): ImageLoader {
        // The shared client's connections and threads, without its HTTP cache: pictures have
        // Coil's own disk cache and would otherwise be kept twice
        val pictures = okHttpClient.newBuilder().cache(null)
            // (Neon Tokyo OS: a screen of cards asks one host for twenty pictures: OkHttp's five at a time
            // made the ones in view wait behind the ones ahead)
            .apply { if (com.lumera.app.os.NeonOs.active) dispatcher(okhttp3.Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = 16 }) }
            .build()
        return ImageLoader.Builder(context)
            // Use shared OkHttpClient with connection pooling
            .okHttpClient(pictures)
            // Cinemeta artwork falls back to an image cache when images.metahub.space is blocked
            .components { add(MetahubFallbackInterceptor(pictures)) }
            // Large memory cache for TV (25% of available memory for smooth scrolling)
            .memoryCache {
                MemoryCache.Builder(context)
                    // A fixed size: 25 % of the large heap was up to ~128 MB of pictures, held for good
                    // because Neon Home keeps the app in front; ~140 posters is plenty
                    .maxSizeBytes(80 * 1024 * 1024)
                    .strongReferencesEnabled(true)
                    .build()
            }
            // Disk cache for offline/fast reload
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024) // 100MB
                    .build()
            }
            // Enable hardware bitmaps for GPU-accelerated rendering on TV
            .allowHardware(true)
            // Respect cache headers less aggressively for media content
            .respectCacheHeaders(false)
            // Crossfade disabled globally - we control it per-request based on scroll state
            .crossfade(false)
            // Dispatch immediately to reduce latency for first images
            .build()
    }
}
