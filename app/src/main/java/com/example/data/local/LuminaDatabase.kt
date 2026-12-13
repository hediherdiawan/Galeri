package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities =
    [
      MediaItemEntity::class,
      CustomAlbumEntity::class,
      AlbumMediaCrossRef::class,
      SearchHistoryEntity::class,
    ],
  version = 1,
  exportSchema = false,
)
abstract class LuminaDatabase : RoomDatabase() {
  abstract fun mediaDao(): MediaDao

  companion object {
    @Volatile private var INSTANCE: LuminaDatabase? = null

    fun getInstance(context: Context): LuminaDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                LuminaDatabase::class.java,
                "lumina_media.db",
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
