/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import app.auralis.device.session.WearState
import org.junit.Assert.assertEquals
import org.junit.Test

class EarPlaybackTest {
    private var now = 0L
    private val media = FakeMedia(isPlaying = true)
    private val playback = EarPlayback(media, { now })
    private val rules = EarPlaybackRules()

    private fun wear(buds: Int, rules: EarPlaybackRules = this.rules) {
        now += 5_000
        playback.onWear(WearState(null, null, buds), rules)
    }

    @Test
    fun `taking a bud out pauses, putting it back resumes`() {
        wear(2)
        wear(1)
        wear(2)
        assertEquals(listOf("pause", "play"), media.commands)
    }

    @Test
    fun `the first report is not a change`() {
        wear(0)
        assertEquals(emptyList<String>(), media.commands)
    }

    @Test
    fun `one returning bud is not enough after both were taken out`() {
        wear(2)
        wear(0)
        wear(1)
        assertEquals(listOf("pause"), media.commands)
        wear(2)
        assertEquals(listOf("pause", "play"), media.commands)
    }

    @Test
    fun `it works with a single bud`() {
        wear(1)
        wear(0)
        wear(1)
        assertEquals(listOf("pause", "play"), media.commands)
    }

    @Test
    fun `playback the user paused is not started`() {
        media.isPlaying = false
        wear(2)
        wear(1)
        wear(2)
        assertEquals(emptyList<String>(), media.commands)
    }

    @Test
    fun `playback the user resumed is theirs`() {
        wear(2)
        wear(1)
        media.isPlaying = true
        wear(0)
        assertEquals(listOf("pause", "pause"), media.commands)
        wear(1)
        assertEquals("resumes at one bud, because that is how they were listening", listOf("pause", "pause", "play"), media.commands)
    }

    @Test
    fun `both buds in quick succession count as one removal`() {
        media.reactsToPause = false
        wear(2)
        wear(1)
        now += 300
        playback.onWear(WearState(null, null, 0), rules)
        assertEquals(listOf("pause"), media.commands)
        media.isPlaying = false
        wear(1)
        assertEquals("both were in before", listOf("pause"), media.commands)
        wear(2)
        assertEquals(listOf("pause", "play"), media.commands)
    }

    @Test
    fun `rules are respected`() {
        wear(2, EarPlaybackRules(pauseOnRemoval = false))
        wear(1, EarPlaybackRules(pauseOnRemoval = false))
        assertEquals(emptyList<String>(), media.commands)
        wear(2)
        wear(1, EarPlaybackRules(resumeOnReturn = false))
        wear(2, EarPlaybackRules(resumeOnReturn = false))
        assertEquals(listOf("pause"), media.commands)
    }

    @Test
    fun `nothing starts by itself after a reconnect`() {
        wear(2)
        wear(1)
        playback.reset()
        wear(2)
        assertEquals(listOf("pause"), media.commands)
    }
}
