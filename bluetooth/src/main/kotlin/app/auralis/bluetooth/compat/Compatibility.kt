/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.compat

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** The phone, as far as it matters for Bluetooth. Contains nothing that identifies a person. */
data class PhoneInfo(
    val sdk: Int,
    val release: String,
    val manufacturer: String,
    val model: String,
    val build: String,
    val securityPatch: String,
) {
    companion object {
        val current: PhoneInfo
            get() = PhoneInfo(
                sdk = Build.VERSION.SDK_INT,
                release = Build.VERSION.RELEASE.orEmpty(),
                manufacturer = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
                build = Build.DISPLAY.orEmpty(),
                securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            )
    }
}

/** Chance that the control channel opens on a phone. */
enum class Outlook {
    /** It did, on this very build. */
    PROVEN,

    /** Android 17 contains the fix; every brand reported so far works. */
    EXPECTED,

    /** Android 16: depends on whether the maker shipped the fix from March 2026. */
    UNCERTAIN,

    /** Older stacks give up during channel setup unless they are patched. */
    UNLIKELY,
}

/** Other apps known to use the control channel, which admits one app at a time. */
enum class Rival(val packageName: String, val displayName: String) {
    LIBREPODS("me.kavishdevar.librepods", "LibrePods"),
    CAPOD("eu.darken.capod", "CAPod"),
}

/** Judgement on the control channel. docs/COMPATIBILITY.md lists the reports it is based on. */
object Compatibility {
    private const val ANDROID_16 = 36
    private const val ANDROID_17 = 37

    /** @param workedOnBuild value of [PhoneInfo.build] when a session last opened, if ever */
    fun outlook(phone: PhoneInfo, workedOnBuild: String?): Outlook = when {
        workedOnBuild != null && workedOnBuild == phone.build -> Outlook.PROVEN
        phone.sdk >= ANDROID_17 -> Outlook.EXPECTED
        phone.sdk == ANDROID_16 -> Outlook.UNCERTAIN
        else -> Outlook.UNLIKELY
    }

    fun installedRivals(context: Context): List<Rival> = Rival.entries.filter { rival ->
        try {
            context.packageManager.getApplicationInfo(rival.packageName, 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
