/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.getSystemService
import app.auralis.device.automation.CallControl
import app.auralis.device.automation.CallState
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Knows whether a call is ringing or active, and can answer one.
 *
 * Android's audio mode tells most of it without any permission and includes calls made through
 * apps. It misses ringing while the phone is muted; the telephony state fills that gap once the
 * user has granted access for head gestures.
 */
class PhoneCalls(private val context: Context, private val audio: AudioManager, private val journal: Journal) : CallControl {
    private val telephony: TelephonyManager? = context.getSystemService()
    private val telecom: TelecomManager? = context.getSystemService()

    private val _state = MutableStateFlow(CallState.NONE)
    override val state: StateFlow<CallState> = _state.asStateFlow()

    @Volatile
    private var audioMode = AudioManager.MODE_NORMAL

    @Volatile
    private var phoneState = TelephonyManager.CALL_STATE_IDLE
    private var isFollowingPhone = false

    val permissions = listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS)
    val isPermitted: Boolean get() = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Call once, and again after the permission was granted. */
    fun follow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!isFollowingAudio) followAudio()
            if (!isFollowingPhone && isPermitted) followPhone()
        } else if (!isFollowingPhone) {
            followPhoneBeforeAndroid12()
        }
    }

    private var isFollowingAudio = false

    @RequiresApi(Build.VERSION_CODES.S)
    private fun followAudio() {
        isFollowingAudio = true
        audioMode = audio.mode
        audio.addOnModeChangedListener(context.mainExecutor) { mode ->
            audioMode = mode
            evaluate()
        }
        evaluate()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun followPhone() {
        val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                phoneState = state
                evaluate()
            }
        }
        try {
            telephony?.registerTelephonyCallback(context.mainExecutor, callback)
            isFollowingPhone = telephony != null
        } catch (e: SecurityException) {
            journal.record(JournalCategory.ERROR, "The call state is not accessible: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun followPhoneBeforeAndroid12() {
        isFollowingPhone = true
        telephony?.listen(
            object : android.telephony.PhoneStateListener(context.mainExecutor) {
                @Deprecated("Replaced by TelephonyCallback in Android 12")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    phoneState = state
                    audioMode = audio.mode
                    evaluate()
                }
            },
            android.telephony.PhoneStateListener.LISTEN_CALL_STATE,
        )
    }

    private fun evaluate() {
        val isTalking = audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_IN_COMMUNICATION
        val isRinging = audioMode == AudioManager.MODE_RINGTONE || phoneState == TelephonyManager.CALL_STATE_RINGING
        _state.value = when {
            // A second call that knocks during a conversation must not be answered by a nod.
            isTalking || phoneState == TelephonyManager.CALL_STATE_OFFHOOK -> CallState.ACTIVE
            isRinging -> CallState.RINGING
            else -> CallState.NONE
        }
    }

    @SuppressLint("MissingPermission") // answered by the SecurityException branch
    override fun accept(): Boolean = answer("accept") {
        @Suppress("DEPRECATION") // the only way for an app that is not the dialler
        it.acceptRingingCall()
        true
    }

    @SuppressLint("MissingPermission")
    override fun reject(): Boolean = answer("reject") {
        @Suppress("DEPRECATION")
        it.endCall()
    }

    private fun answer(verb: String, action: (TelecomManager) -> Boolean): Boolean {
        if (!isPermitted) return false
        return try {
            telecom?.let(action) == true
        } catch (e: SecurityException) {
            journal.record(JournalCategory.ERROR, "Not allowed to $verb calls: ${e.message}")
            false
        }
    }
}
