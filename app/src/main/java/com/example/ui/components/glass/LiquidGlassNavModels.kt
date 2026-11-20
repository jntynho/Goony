package com.example.ui.components.glass

import androidx.annotation.StringRes
import com.example.R
import com.example.ui.ScreenState
import com.example.ui.theme.icons.AppIconRole

/**
 * Model representing a single item in the Liquid Glass Navigation Bar.
 */
data class LiquidGlassNavItem(
    val id: String,
    val title: String,
    @param:StringRes val titleRes: Int = 0,
    val iconRole: AppIconRole,
    val targetScreen: ScreenState
) {
    companion object {
        /**
         * The 5 core navigation items in the Bottom Bar:
         * 1. Home
         * 2. Actors
         * 3. Studios
         * 4. Live
         * 5. Settings
         */
        val defaultNavItems = listOf(
            LiquidGlassNavItem(
                id = "home",
                title = "Home",
                titleRes = R.string.nav_home,
                iconRole = AppIconRole.HOME,
                targetScreen = ScreenState.Home
            ),
            LiquidGlassNavItem(
                id = "actor",
                title = "Actors",
                titleRes = R.string.nav_actors,
                iconRole = AppIconRole.ACTOR,
                targetScreen = ScreenState.Actors
            ),
            LiquidGlassNavItem(
                id = "studio",
                title = "Studios",
                titleRes = R.string.nav_studios,
                iconRole = AppIconRole.STUDIO,
                targetScreen = ScreenState.Studios
            ),
            LiquidGlassNavItem(
                id = "live",
                title = "Live",
                titleRes = R.string.nav_live,
                iconRole = AppIconRole.LIVE,
                targetScreen = ScreenState.Chaturbate
            ),
            LiquidGlassNavItem(
                id = "settings",
                title = "Settings",
                titleRes = R.string.nav_settings,
                iconRole = AppIconRole.SETTINGS,
                targetScreen = ScreenState.Settings
            )
        )
    }
}
