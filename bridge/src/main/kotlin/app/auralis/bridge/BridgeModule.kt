/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * Derives from LibrePods (KotlinModule.kt), Copyright (C) 2025 LibrePods contributors,
 * GPL-3.0-or-later. Reduced to the control channel for Auralis, December 2026.
 */
package app.auralis.bridge

import android.annotation.SuppressLint
import android.os.Build
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam

/** Loads the native hook into the Bluetooth process and touches nothing else. */
class BridgeModule : XposedModule() {

    @SuppressLint("UnsafeDynamicallyLoadedCode") // the path points into this module's own APK
    override fun onPackageLoaded(param: PackageLoadedParam) {
        if (param.packageName !in bluetoothPackages || !param.isFirstPackage) return
        if (ABI !in Build.SUPPORTED_64_BIT_ABIS) {
            log(Log.WARN, TAG, "Only $ABI is supported")
            return
        }
        try {
            System.load("${moduleApplicationInfo.sourceDir}!/lib/$ABI/libauralis_bridge.so")
            log(Log.INFO, TAG, "Loaded into ${param.packageName}")
        } catch (e: UnsatisfiedLinkError) {
            log(Log.ERROR, TAG, "Not loaded: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "AuralisBridge"
        const val ABI = "arm64-v8a"
        val bluetoothPackages = setOf("com.android.bluetooth", "com.google.android.bluetooth")
    }
}
