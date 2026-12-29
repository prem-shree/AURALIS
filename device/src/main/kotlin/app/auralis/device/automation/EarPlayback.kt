/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import app.auralis.device.Clock
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.device.session.WearState

/**
 * @property pauseOnRemoval pause when a bud leaves an ear
 * @property resumeOnReturn continue when it comes back, but only what we paused ourselves
 */
data class EarPlaybackRules(val pauseOnRemoval: Boolean = true, val resumeOnReturn: Boolean = true)

/** Pauses when a bud is taken out and resumes when it returns. */
class EarPlayback(
    private val media: MediaControl,
    private val clock: Clock,
    private val journal: Journal = Journal.None,
) {
    private var budsInEar: Int? = null

    /** Number of worn buds before the removal that made us pause, or null if we did not pause. */
    private var pausedFrom: Int? = null
    private var pausedAt = 0L

    fun onWear(wear: WearState, rules: EarPlaybackRules) {
        val before = budsInEar
        val now = wear.budsInEar
        budsInEar = now
        // The first report of a connection is a starting point, not a change.
        if (before == null || before == now) return

        // Players take a moment to stop. Once that has passed, playing means that somebody pressed
        // play, and from then on playback is no longer ours to resume.
        val isPlaying = media.isPlaying
        if (isPlaying && clock.now() - pausedAt > STOPPING_MILLIS) pausedFrom = null

        val target = pausedFrom
        when {
            now < before && target == null && rules.pauseOnRemoval && isPlaying -> {
                media.pause()
                pausedFrom = before
                pausedAt = clock.now()
                journal.record(JournalCategory.AUTOMATION, "Paused playback, a bud was taken out")
            }

            now > before && target != null && now >= target -> {
                pausedFrom = null
                if (rules.resumeOnReturn) {
                    media.play()
                    journal.record(JournalCategory.AUTOMATION, "Resumed playback, the bud is back")
                }
            }
        }
    }

    /** Forgets everything. Music must not start by itself after a reconnect. */
    fun reset() {
        budsInEar = null
        pausedFrom = null
    }

    companion object {
        const val STOPPING_MILLIS = 1_500L
    }
}
