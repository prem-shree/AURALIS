/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeMedia(override var isPlaying: Boolean) : MediaControl {
    val commands = mutableListOf<String>()
    var reactsToPause = true

    override fun play() {
        commands += "play"
        isPlaying = true
    }

    override fun pause() {
        commands += "pause"
        if (reactsToPause) isPlaying = false
    }

    override fun next() {
        commands += "next"
    }

    override fun previous() {
        commands += "previous"
    }
}

internal class FakeVolume(override val maximum: Int = 25, start: Int = 20) : VolumeControl {
    val history = mutableListOf<Int>()
    override var level: Int = start
        set(value) {
            field = value
            history += value
        }

    override fun step(direction: Int) {
        level += direction
    }

    /** The user presses a volume key. */
    fun adjustManually(value: Int) {
        level = value
        history.removeLast()
    }
}

internal class FakeCalls : CallControl {
    override val state = MutableStateFlow(CallState.NONE)
    val answers = mutableListOf<String>()
    var isPermitted = true

    override fun accept(): Boolean = isPermitted.also { answers += "accept" }
    override fun reject(): Boolean = isPermitted.also { answers += "reject" }
}
