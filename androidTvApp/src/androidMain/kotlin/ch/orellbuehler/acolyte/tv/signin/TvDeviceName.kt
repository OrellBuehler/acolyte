package ch.orellbuehler.acolyte.tv.signin

import android.content.Context
import android.os.Build
import android.provider.Settings

internal fun tvDeviceName(context: Context): String {
    val named = runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()
    return listOf(named, Build.MODEL).firstOrNull { !it.isNullOrBlank() }?.trim() ?: "Android TV"
}
