/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.transport

/**
 * Access to the few Bluetooth methods Android hides from apps. See `unlock.cpp` for what it does
 * and which classes it is limited to.
 */
internal object HiddenApi {

    /** False when the runtime did not cooperate; the methods may be reachable even so. */
    val isUnlocked: Boolean by lazy {
        try {
            System.loadLibrary("auralis_unlock")
            unlock()
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    private external fun unlock(): Boolean
}
