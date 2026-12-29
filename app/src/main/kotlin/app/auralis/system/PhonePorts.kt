/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.system

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import app.auralis.device.automation.AssistantLauncher
import app.auralis.device.automation.MediaControl
import app.auralis.device.automation.VolumeControl
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory

/** Talks to the active player through media keys, which every player understands. */
class PhoneMedia(private val audio: AudioManager) : MediaControl {
    override val isPlaying: Boolean get() = audio.isMusicActive

    override fun play() = press(KeyEvent.KEYCODE_MEDIA_PLAY)
    override fun pause() = press(KeyEvent.KEYCODE_MEDIA_PAUSE)
    override fun next() = press(KeyEvent.KEYCODE_MEDIA_NEXT)
    override fun previous() = press(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    private fun press(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}

class PhoneVolume(private val audio: AudioManager, private val journal: Journal) : VolumeControl {
    override val maximum: Int get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    override var level: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(value) = change { audio.setStreamVolume(AudioManager.STREAM_MUSIC, value.coerceIn(0, maximum), 0) }

    override fun step(direction: Int) = change { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI) }

    private fun change(action: () -> Unit) = try {
        action()
    } catch (e: SecurityException) {
        // Do Not Disturb protects the volume on some phones.
        journal.record(JournalCategory.ERROR, "Android refused the volume change: ${e.message}")
    }
}

class PhoneAssistant(private val context: Context, private val journal: Journal) : AssistantLauncher {
    override fun launch() {
        val intents = listOf(Intent(Intent.ACTION_VOICE_COMMAND), Intent(Intent.ACTION_ASSIST))
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                continue
            }
        }
        journal.record(JournalCategory.ERROR, "No assistant is installed")
    }
}
