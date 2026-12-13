package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.LuminaDatabase
import com.example.vault.VaultManager

class LuminaApplication : Application(), ImageLoaderFactory {

  val database: LuminaDatabase by lazy { LuminaDatabase.getInstance(this) }
  val vaultManager: VaultManager by lazy { VaultManager(this) }

  override fun newImageLoader(): ImageLoader {
    return ImageLoader.Builder(this)
      .components { add(VideoFrameDecoder.Factory()) }
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(0.20)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir.resolve("coil_media_cache"))
          .maxSizePercent(0.03)
          .build()
      }
      .crossfade(120)
      .build()
  }
}
