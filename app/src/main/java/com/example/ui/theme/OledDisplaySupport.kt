package com.example.ui.theme

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display

enum class OledThemeMode(val storageValue: String, val labelFr: String) {
    AUTO("auto", "Auto"),
    ON("on", "OLED"),
    OFF("off", "Charbon");

    companion object {
        fun fromStorage(raw: String?): OledThemeMode {
            return entries.firstOrNull { it.storageValue.equals(raw?.trim(), ignoreCase = true) }
                ?: AUTO
        }
    }
}

/**
 * Detects displays capable of OLED true-black rendering using Android HDR and Wide Color Gamut
 * display capabilities (supported across modern AMOLED/OLED Android phones).
 */
object OledDisplaySupport {

    fun isOledSupported(context: Context): Boolean {
        return runCatching {
            val display = resolveDefaultDisplay(context) ?: return@runCatching false

            val supportsHdr = display.isHdr ||
                (display.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true)

            val supportsWideColorGamut = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                display.isWideColorGamut || context.resources.configuration.isScreenWideColorGamut
            } else {
                false
            }

            supportsHdr || supportsWideColorGamut
        }.getOrDefault(false)
    }

    fun resolveOledEnabled(mode: OledThemeMode, deviceSupportsOled: Boolean): Boolean {
        return when (mode) {
            OledThemeMode.AUTO -> deviceSupportsOled
            OledThemeMode.ON -> true
            OledThemeMode.OFF -> false
        }
    }

    private fun resolveDefaultDisplay(context: Context): Display? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val activityDisplay = runCatching { context.display }.getOrNull()
            if (activityDisplay != null) return activityDisplay
        }
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        return displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
    }
}
