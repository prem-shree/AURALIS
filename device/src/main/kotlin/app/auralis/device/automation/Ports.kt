/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import kotlinx.coroutines.flow.StateFlow

/** Playback of whichever app is active on the phone. */
interface MediaControl {
    val isPlaying: Boolean
    fun play()
    fun pause()
    fun next()
    fun previous()
}

/** Media volume in the steps the phone offers. */
interface VolumeControl {
    val maximum: Int
    var level: Int

    /** One step up (+1) or down (-1), shown on screen like a press on the volume key. */
    fun step(direction: Int)
}

enum class CallState {
    NONE,

    /** One call is ringing and no other call exists, so accepting or rejecting is unambiguous. */
    RINGING,

    /** In a call, whether or not another one is ringing. */
    ACTIVE,
}

interface CallControl {
    val state: StateFlow<CallState>

    /** False when the system did not let us. */
    fun accept(): Boolean
    fun reject(): Boolean
}

interface AssistantLauncher {
    fun launch()
}
