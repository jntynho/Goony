package com.example.ui.components.glass

import androidx.annotation.DrawableRes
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
    val iconRole: AppIconRole? = null,
    @param:DrawableRes val brandIconRes: Int? = null,
    val targetScreen: ScreenState
) {
    companion object {
        /**
         * The 5 core navigation items in the Bottom Bar:
         * 1. Home
         * 2. Actors
         * 3. Studios
         * 4. Onlyhaven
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
                id = "onlyhaven",
                title = "Onlyhaven",
                titleRes = R.string.nav_onlyhaven,
                brandIconRes = R.drawable.ic_onlyhaven,
                targetScreen = ScreenState.Onlyhaven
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
