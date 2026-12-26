package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.backup.GoogleDriveBackupScheduler
import com.example.data.local.DialerPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ADailerApplication : Application(), ImageLoaderFactory {

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    appScope.launch {
      runCatching {
        val prefs = DialerPreferencesRepository(this@ADailerApplication).preferencesFlow.first()
        if (prefs.gdriveAutoBackupEnabled) {
          GoogleDriveBackupScheduler(this@ADailerApplication)
            .ensureWeeklyBackupScheduled(wifiOnly = prefs.gdriveWifiOnly)
        }
      }
    }
  }

  override fun newImageLoader(): ImageLoader {
    return ImageLoader.Builder(this)
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(0.18)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir.resolve("contact_image_cache"))
          .maxSizeBytes(32L * 1024L * 1024L)
          .build()
      }
      .crossfade(true)
      .respectCacheHeaders(false)
      .build()
  }
}
