package com.example.core.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

object LuminaRoutes {
  const val PHOTOS = "photos"
  const val ALBUMS = "albums"
  const val SEARCH = "search"
  const val VAULT = "vault"
  const val SETTINGS = "settings"
  const val ONBOARDING = "onboarding"
}

enum class BottomNavTab(
  val route: String,
  @StringRes val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  PHOTOS(
    route = LuminaRoutes.PHOTOS,
    labelRes = R.string.nav_photos,
    selectedIcon = Icons.Filled.PhotoLibrary,
    unselectedIcon = Icons.Outlined.PhotoLibrary,
    testTag = "nav_tab_photos",
  ),
  ALBUMS(
    route = LuminaRoutes.ALBUMS,
    labelRes = R.string.nav_albums,
    selectedIcon = Icons.Filled.Folder,
    unselectedIcon = Icons.Outlined.Folder,
    testTag = "nav_tab_albums",
  ),
  SEARCH(
    route = LuminaRoutes.SEARCH,
    labelRes = R.string.nav_search,
    selectedIcon = Icons.Filled.Search,
    unselectedIcon = Icons.Outlined.Search,
    testTag = "nav_tab_search",
  ),
  VAULT(
    route = LuminaRoutes.VAULT,
    labelRes = R.string.nav_vault,
    selectedIcon = Icons.Filled.Lock,
    unselectedIcon = Icons.Outlined.Lock,
    testTag = "nav_tab_vault",
  ),
}
