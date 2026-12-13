package com.example.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.ThemeMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.luminaDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "lumina_preferences"
)

class PreferencesRepository(private val context: Context) {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
    val GRID_COLUMNS = intPreferencesKey("grid_columns")
    val FACE_GROUPING_CONSENT = booleanPreferencesKey("face_grouping_consent")
  }

  val preferencesFlow: Flow<AppPreferences> =
    context.luminaDataStore.data
      .catch { exception ->
        if (exception is IOException) {
          emit(emptyPreferences())
        } else {
          throw exception
        }
      }
      .map { prefs ->
        val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val themeMode =
          runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.SYSTEM)
        AppPreferences(
          themeMode = themeMode,
          dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
          hasSeenOnboarding = prefs[Keys.HAS_SEEN_ONBOARDING] ?: false,
          gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 3).coerceIn(2, 5),
          faceGroupingConsent = prefs[Keys.FACE_GROUPING_CONSENT] ?: false,
        )
      }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.luminaDataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setDynamicColor(enabled: Boolean) {
    context.luminaDataStore.edit { prefs -> prefs[Keys.DYNAMIC_COLOR] = enabled }
  }

  suspend fun setHasSeenOnboarding(seen: Boolean) {
    context.luminaDataStore.edit { prefs -> prefs[Keys.HAS_SEEN_ONBOARDING] = seen }
  }

  suspend fun setGridColumns(columns: Int) {
    context.luminaDataStore.edit { prefs -> prefs[Keys.GRID_COLUMNS] = columns.coerceIn(2, 5) }
  }

  suspend fun setFaceGroupingConsent(enabled: Boolean) {
    context.luminaDataStore.edit { prefs -> prefs[Keys.FACE_GROUPING_CONSENT] = enabled }
  }
}
