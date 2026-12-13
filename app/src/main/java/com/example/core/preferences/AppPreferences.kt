package com.example.core.preferences

import com.example.core.model.ThemeMode

data class AppPreferences(
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val dynamicColor: Boolean = true,
  val hasSeenOnboarding: Boolean = false,
  val gridColumns: Int = 3,
  val faceGroupingConsent: Boolean = false,
)
