package com.example.data.search

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.LuminaApplication
import com.example.core.preferences.PreferencesRepository
import kotlinx.coroutines.flow.first

class MediaIndexingWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? LuminaApplication ?: return Result.failure()
    val prefs = PreferencesRepository(applicationContext).preferencesFlow.first()
    val dictionary = IndonesianSearchDictionary.fromContext(applicationContext)
    val indexer =
      OnDeviceMediaIndexer(
        context = applicationContext,
        mediaDao = app.database.mediaDao(),
        dictionary = dictionary,
      )

    var loops = 0
    while (loops < 25 && !isStopped) {
      val processed =
        indexer.indexNextBatch(
          batchSize = 20,
          includeFaceGrouping = prefs.faceGroupingConsent,
        )
      if (processed == 0) break
      loops++
    }
    return Result.success()
  }

  companion object {
    private const val WORK_NAME = "lumina_on_device_media_indexing"

    fun enqueueBatteryFriendly(context: Context) {
      val constraints =
        Constraints.Builder()
          .setRequiresBatteryNotLow(true)
          .build()
      val request =
        OneTimeWorkRequestBuilder<MediaIndexingWorker>()
          .setConstraints(constraints)
          .build()
      WorkManager.getInstance(context)
        .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }
  }
}
