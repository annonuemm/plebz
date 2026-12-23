package com.edde746.plezy.launcher.saver

/** Plebz: the platform's screensaver ([com.edde746.plezy.app.AppPlatform.saver]). */
interface PlebzSaver {
    /** Starts it over the app at once. */
    fun showNow()

    /** Opens the device's own screensaver choice, where the app is on offer too; null on a device without that page. */
    val openDeviceSettings: (() -> Unit)?
}
