/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * The recognition thresholds and the alternation rule derive from LibrePods (android/rewrite
 * branch), Copyright (C) 2025 LibrePods contributors, GPL-3.0-or-later. Reimplemented with
 * adjustable sensitivity for Auralis, December 2026.
 */
package app.auralis.device.automation

import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.protocol.sensor.MotionSample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class HeadGesture { NOD, SHAKE }

/**
 * @property peakRate angular velocity a swing has to reach, in rad/s
 * @property swings consecutive swings in alternating directions that make up a gesture
 */
enum class GestureSensitivity(val peakRate: Float, val swings: Int) {
    LOW(1.3f, 4),
    NORMAL(0.85f, 4),
    HIGH(0.6f, 3),
}

/**
 * Recognises nodding and head shaking from angular velocity.
 *
 * A gesture is a series of swings in alternating directions around one axis, each fast enough, each
 * neither twitch nor slow turn, and clearly stronger than the motion around the other axis.
 */
class HeadGestureDetector(private val sensitivity: GestureSensitivity) {
    private class Swing(val gesture: HeadGesture, val rate: Float, val at: Long)

    private val series = ArrayDeque<Swing>()

    /** Strongest rate around each axis since the last completed swing, with its sign. */
    private var nodPeak = 0f
    private var shakePeak = 0f

    /** Completed swings of the gesture in progress, for a live display. */
    val progress: Int get() = series.size

    fun onSample(sample: MotionSample): HeadGesture? {
        val now = sample.timestampMillis
        // A negative gap means that the buds restarted their clock.
        if (series.isNotEmpty() && now - series.last().at !in 0..SERIES_TIMEOUT_MILLIS) reset()

        if (abs(sample.nodRate) > abs(nodPeak)) nodPeak = sample.nodRate
        if (abs(sample.shakeRate) > abs(shakePeak)) shakePeak = sample.shakeRate
        val nodEnded = hasEnded(nodPeak, sample.nodRate)
        val shakeEnded = hasEnded(shakePeak, sample.shakeRate)
        if (!nodEnded && !shakeEnded) return null

        val swing = when {
            nodEnded && abs(nodPeak) > abs(shakePeak) * DOMINANCE -> Swing(HeadGesture.NOD, nodPeak, now)
            shakeEnded && abs(shakePeak) > abs(nodPeak) * DOMINANCE -> Swing(HeadGesture.SHAKE, shakePeak, now)
            else -> null // a diagonal motion says nothing about either gesture
        }
        nodPeak = 0f
        shakePeak = 0f
        if (swing == null) return null

        record(swing)
        if (series.size < sensitivity.swings) return null
        reset()
        return swing.gesture
    }

    /** A swing is over once the head has clearly slowed down or turned around. */
    private fun hasEnded(peak: Float, rate: Float): Boolean =
        abs(peak) >= sensitivity.peakRate && (rate * peak <= 0f || abs(rate) < abs(peak) * SLOWED_DOWN)

    private fun record(swing: Swing) {
        val last = series.lastOrNull()
        if (last != null) {
            val gap = swing.at - last.at
            when {
                last.gesture != swing.gesture || gap > MAX_SWING_MILLIS -> series.clear()

                // The tail of the same swing.
                last.rate > 0 == swing.rate > 0 -> {
                    if (abs(swing.rate) > abs(last.rate)) series[series.lastIndex] = swing
                    return
                }

                gap < MIN_SWING_MILLIS -> return
            }
        }
        series += swing
    }

    fun reset() {
        series.clear()
        nodPeak = 0f
        shakePeak = 0f
    }

    private companion object {
        const val DOMINANCE = 1.35f
        const val SLOWED_DOWN = 0.4f
        const val MIN_SWING_MILLIS = 80L
        const val MAX_SWING_MILLIS = 600L
        const val SERIES_TIMEOUT_MILLIS = 800L
    }
}

/**
 * Lets a nod accept and a shake reject an incoming call.
 *
 * Motion is only streamed while a single call is ringing, because the stream costs battery in the
 * buds and a gesture during a conversation has no meaning here.
 *
 * Not thread-safe: call it from [scope]'s dispatcher only.
 */
class CallGestures(
    private val scope: CoroutineScope,
    private val calls: CallControl,
    private val setStreaming: (Boolean) -> Boolean,
    private val journal: Journal = Journal.None,
) {
    private var detector: HeadGestureDetector? = null
    private var limit: Job? = null

    val isListening: Boolean get() = detector != null

    /** Call whenever any input changes; it starts and stops listening as needed. */
    fun update(isEnabled: Boolean, isWorn: Boolean, call: CallState, sensitivity: GestureSensitivity) {
        val shouldListen = isEnabled && isWorn && call == CallState.RINGING
        when {
            shouldListen && detector == null && !isExhausted -> {
                if (!setStreaming(true)) return
                detector = HeadGestureDetector(sensitivity)
                journal.record(JournalCategory.AUTOMATION, "Incoming call, waiting for a head gesture")
                limit = scope.launch {
                    delay(MAX_LISTENING_MILLIS)
                    isExhausted = true
                    stop("No gesture within ${MAX_LISTENING_MILLIS / 1_000} s")
                }
            }

            !shouldListen && detector != null -> stop("Head gestures no longer needed")
        }
        if (call != CallState.RINGING) isExhausted = false
    }

    /** This call was already answered, or listened to for long enough. */
    private var isExhausted = false

    fun onMotion(sample: MotionSample) {
        val gesture = detector?.onSample(sample) ?: return
        isExhausted = true
        stop("Recognised ${gesture.name.lowercase()}")
        val succeeded = when (gesture) {
            HeadGesture.NOD -> calls.accept()
            HeadGesture.SHAKE -> calls.reject()
        }
        if (!succeeded) journal.record(JournalCategory.ERROR, "Android did not let us ${if (gesture == HeadGesture.NOD) "accept" else "reject"} the call")
    }

    fun stop(reason: String) {
        if (detector == null) return
        detector = null
        limit?.cancel()
        setStreaming(false)
        journal.record(JournalCategory.AUTOMATION, reason)
    }

    companion object {
        const val MAX_LISTENING_MILLIS = 30_000L
    }
}
