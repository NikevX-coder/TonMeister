package com.tonmeister.ui.nav

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.tonmeister.ui.R

enum class TopDestination(val route: String, @param:StringRes val label: Int, val icon: ImageVector) {
    HOME("home", R.string.nav_home, Icons.Outlined.Home),
    LIBRARY("library", R.string.nav_library, Icons.Outlined.LibraryMusic),
    SEARCH("search", R.string.nav_search, Icons.Outlined.Search),
    AUDIO_LAB("audiolab", R.string.nav_audio_lab, Icons.Outlined.GraphicEq),
    SETTINGS("settings", R.string.nav_settings, Icons.Outlined.Settings),
}
