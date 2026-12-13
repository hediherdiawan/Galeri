package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.LuminaApp
import com.example.ui.state.MainViewModel
import com.example.ui.theme.LuminaTheme

class MainActivity : FragmentActivity() {

  private val viewModel: MainViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    val splashScreen = installSplashScreen()
    super.onCreate(savedInstanceState)

    splashScreen.setKeepOnScreenCondition { !viewModel.uiState.value.isPreferencesLoaded }

    enableEdgeToEdge()
    setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      LuminaTheme(
        themeMode = uiState.preferences.themeMode,
        dynamicColor = uiState.preferences.dynamicColor,
      ) {
        LuminaApp(viewModel = viewModel)
      }
    }
  }

  override fun onStart() {
    super.onStart()
    viewModel.onActivityStarted()
  }

  override fun onStop() {
    super.onStop()
    viewModel.onActivityStopped(isChangingConfigurations)
  }
}
