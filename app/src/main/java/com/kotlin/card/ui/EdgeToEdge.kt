package com.kotlin.card.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

// Scrims behind 3-button navigation, so its icons stay legible over app content.
// Gesture navigation ignores them. The values are androidx.activity's own defaults.
private val LIGHT_NAV_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_NAV_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * Edge-to-edge with system-bar icons that follow the app's own theme. The
 * default follows the system setting, which leaves dark icons on a dark screen
 * when only the app is set to Dark.
 */
internal fun ComponentActivity.enableEdgeToEdgeFor(darkTheme: Boolean) {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
        navigationBarStyle = SystemBarStyle.auto(LIGHT_NAV_SCRIM, DARK_NAV_SCRIM) { darkTheme }
    )
}
