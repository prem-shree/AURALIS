/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

/**
 * Identifiers carried in the first payload byte of a [Opcode.CONTROL] message.
 *
 * Source: LibrePods' `docs/control_commands.md`, cross-checked with the apple-wireshark dissector.
 */
enum class ControlId(val code: Int, val label: String) {
    MICROPHONE_MODE(0x01, "Microphone"),
    OWNS_CONNECTION(0x06, "Owns connection"),
    EAR_DETECTION(0x0A, "Automatic ear detection"),
    LISTENING_MODE(0x0D, "Listening mode"),
    VOICE_TRIGGER(0x12, "Voice trigger"),
    SINGLE_CLICK_MODE(0x14, "Single press"),
    DOUBLE_CLICK_MODE(0x15, "Double press"),
    CLICK_HOLD_MODE(0x16, "Press and hold"),
    DOUBLE_CLICK_INTERVAL(0x17, "Press speed"),
    CLICK_HOLD_INTERVAL(0x18, "Press and hold duration"),
    LISTENING_MODE_CYCLE(0x1A, "Listening mode cycle"),
    ONE_BUD_ANC(0x1B, "Noise cancellation with one AirPod"),
    CHIME_VOLUME(0x1F, "Tone volume"),
    AUTO_CONNECT(0x20, "Connect automatically"),
    VOLUME_SWIPE_INTERVAL(0x23, "Volume swipe length"),
    CALL_CONTROLS(0x24, "Call controls"),
    VOLUME_SWIPE(0x25, "Volume swipe"),
    PERSONALIZED_VOLUME(0x26, "Personalized volume"),
    CONVERSATION_AWARENESS(0x28, "Conversation awareness"),
    HEARING_AID(0x2C, "Hearing aid"),
    ADAPTIVE_STRENGTH(0x2E, "Adaptive audio strength"),
    HEART_RATE(0x30, "Heart rate monitor"),
    IN_CASE_TONE(0x31, "In-case tone"),
    HEARING_ASSIST(0x33, "Hearing assist"),
    ALLOW_OFF(0x34, "Allow Off mode"),
    SLEEP_DETECTION(0x35, "Sleep detection"),
    HEARING_PROTECTION(0x37, "Hearing protection"),
    RAW_GESTURES(0x39, "Raw stem gestures"),
    CHARGE_LIMIT(0x3B, "Optimised charge limit"),
    IN_CASE_TONE_VOLUME(0x40, "In-case tone volume"),
    ;

    companion object {
        private val byCode = entries.associateBy(ControlId::code)

        fun of(code: Int): ControlId? = byCode[code]

        fun label(code: Int): String = byCode[code]?.label ?: "Control 0x%02X".format(code)
    }
}
