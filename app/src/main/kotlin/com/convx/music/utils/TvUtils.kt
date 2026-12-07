/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.datastore.preferences.core.edit
import com.convx.music.constants.ReduceDynamicBlurKey
import com.convx.music.constants.TvDefaultsAppliedKey

/** Process-wide TV flag, set once in MainActivity. Lets animation specs and nav transitions (not composable) read it. */
object TvMode {
    @Volatile
    var enabled: Boolean = false
}

/**
 * True on Fire TV / Android TV devices (including Fire TV Stick). Checks the UI mode
 * first and falls back to the leanback / Amazon Fire TV system features.
 */
fun Context.isTelevision(): Boolean {
    val uiMode = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    if (uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val pm = packageManager
    return pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        pm.hasSystemFeature("amazon.hardware.fire_tv")
}

/**
 * One-time defaults for TV devices: low-memory sticks (e.g. Fire TV Stick Lite, 1 GB RAM)
 * run much smoother with the animated artwork/blur effects turned off. Applied only once,
 * so the user can switch the effect back on in settings afterwards.
 */
suspend fun Context.applyTelevisionDefaultsOnce() {
    if (!isTelevision()) return
    dataStore.edit { prefs ->
        if (prefs[TvDefaultsAppliedKey] == true) return@edit
        prefs[ReduceDynamicBlurKey] = true
        prefs[TvDefaultsAppliedKey] = true
    }
}
