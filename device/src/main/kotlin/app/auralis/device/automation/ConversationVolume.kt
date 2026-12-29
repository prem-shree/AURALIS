/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.protocol.message.ConversationPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class ConversationReaction { LOWER_VOLUME, PAUSE, NOTHING }

/** @property volumePercent share of the current volume that remains while the wearer talks */
data class ConversationRules(
    val reaction: ConversationReaction = ConversationReaction.LOWER_VOLUME,
    val volumePercent: Int = 35,
)

/**
 * The phone's half of Conversation Awareness.
 *
 * The AirPods detect speech and switch to transparency on their own; turning the music down is up
 * to the device that plays it. Speech produces a start and an end but nothing in between, and the
 * end is occasionally lost, so a wind-down starts a short timer and silence a long one.
 *
 * Not thread-safe: call it from [scope]'s dispatcher only.
 */
class ConversationVolume(
    private val scope: CoroutineScope,
    private val volume: VolumeControl,
    private val media: MediaControl,
    private val journal: Journal = Journal.None,
) {
    /** @property expected the level we set last, so that a manual change can be recognised */
    private class Lowered(val original: Int, var expected: Int)

    private val _isTalking = MutableStateFlow(false)
    val isTalking: StateFlow<Boolean> = _isTalking.asStateFlow()

    private var pausedByUs = false
    private var lowered: Lowered? = null

    private var ramp: Job? = null
    private var fuse: Job? = null

    fun onPhase(phase: ConversationPhase, rules: ConversationRules) {
        when (phase) {
            ConversationPhase.STARTED, ConversationPhase.RESUMED -> {
                begin(rules)
                arm(FORGOTTEN_END_MILLIS)
            }

            // Belongs to a conversation we never saw the start of; nothing to undo.
            ConversationPhase.WINDING_DOWN -> if (isTalking.value) arm(LOST_END_MILLIS)
            ConversationPhase.ENDED -> end("Conversation ended")
        }
    }

    private fun begin(rules: ConversationRules) {
        if (isTalking.value) return
        _isTalking.value = true
        when (rules.reaction) {
            ConversationReaction.LOWER_VOLUME -> {
                // Still on the way back up from the previous conversation?
                val original = lowered?.original ?: volume.level
                val target = (original * rules.volumePercent.coerceIn(0, 100) / 100f).roundToInt().coerceAtLeast(1)
                if (target < original) {
                    journal.record(JournalCategory.AUTOMATION, "Conversation started, volume $original to $target")
                    ramp(Lowered(original, expected = volume.level).also { lowered = it }, target)
                }
            }

            ConversationReaction.PAUSE -> if (media.isPlaying) {
                media.pause()
                pausedByUs = true
                journal.record(JournalCategory.AUTOMATION, "Conversation started, playback paused")
            }

            ConversationReaction.NOTHING -> Unit
        }
    }

    private fun arm(millis: Long) {
        fuse?.cancel()
        fuse = scope.launch {
            delay(millis)
            end("No end of conversation was reported")
        }
    }

    private fun end(reason: String) {
        fuse?.cancel()
        if (!isTalking.value) return
        _isTalking.value = false
        journal.record(JournalCategory.AUTOMATION, reason)
        if (pausedByUs) {
            pausedByUs = false
            if (!media.isPlaying) media.play()
        }
        lowered?.let { ramp(it, it.original) { lowered = null } }
    }

    /** One step at a time: a jump in loudness is unpleasant, most of all upwards. */
    private fun ramp(lowered: Lowered, target: Int, onStop: () -> Unit = {}) {
        ramp?.cancel()
        ramp = scope.launch {
            // Once the level is not what we left it at, somebody else is adjusting it. That stands.
            while (lowered.expected != target && volume.level == lowered.expected) {
                lowered.expected += if (target > lowered.expected) 1 else -1
                volume.level = lowered.expected
                delay(STEP_MILLIS)
            }
            onStop()
        }
    }

    /** Call when the link is lost or the feature goes away. Puts the volume back immediately. */
    fun reset() {
        fuse?.cancel()
        ramp?.cancel()
        lowered?.let { if (volume.level == it.expected) volume.level = it.original }
        lowered = null
        _isTalking.value = false
        // Leaving playback paused is the safe side; the buds may be in their case by now.
        pausedByUs = false
    }

    companion object {
        /** After a wind-down the end normally follows within two seconds. */
        const val LOST_END_MILLIS = 4_000L

        /** Longer than any monologue is likely to go without a report. */
        const val FORGOTTEN_END_MILLIS = 120_000L

        const val STEP_MILLIS = 40L
    }
}
