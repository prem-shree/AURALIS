/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

/**
 * Message opcodes of the Apple Accessory Communication Protocol (AACP).
 *
 * Names follow the public reverse-engineering work of LibrePods (GPL-3.0-or-later) and the
 * apple-wireshark dissector. Only opcodes that Auralis sends, decodes or wants to name in its
 * diagnostics log are listed; anything else is reported by number.
 *
 * @property isPrivate the payload can identify a person or a device (names, serial numbers,
 *  Bluetooth addresses, keys, certificates). Such payloads are never written to the event log.
 */
enum class Opcode(val code: Int, val label: String, val isPrivate: Boolean = false) {
    CAPABILITIES(0x02, "Capabilities"),
    BATTERY(0x04, "Battery"),
    EAR_DETECTION(0x06, "Ear detection"),
    BUD_ROLE(0x08, "Bud role"),
    CONTROL(0x09, "Control"),
    DEVICE_LIST(0x0B, "Device list", isPrivate = true),
    MAC_ADDRESS(0x0C, "Address", isPrivate = true),
    AUDIO_SOURCE(0x0E, "Audio source", isPrivate = true),
    NOTIFICATION_FILTER(0x0F, "Notification filter"),
    SMART_ROUTING(0x10, "Smart routing", isPrivate = true),
    SMART_ROUTING_RELAY(0x11, "Smart routing relay", isPrivate = true),
    CONNECT_PRIORITY_LIST(0x14, "Connect priority list", isPrivate = true),
    SENSOR_BUS(0x17, "Sensor bus", isPrivate = true),
    STEM_PRESS(0x19, "Stem press"),
    RENAME(0x1A, "Rename", isPrivate = true),
    TIMESTAMP(0x1B, "Timestamp"),
    INFORMATION(0x1D, "Device information", isPrivate = true),
    CASE_INFO(0x23, "Case information", isPrivate = true),
    CERTIFICATES(0x27, "Certificates", isPrivate = true),
    REGION(0x29, "Region"),
    STREAM_STATE(0x2B, "Stream state", isPrivate = true),
    CHALLENGE(0x2C, "Challenge", isPrivate = true),
    CONNECTED_DEVICES(0x2E, "Connected devices", isPrivate = true),
    KEYS_REQUEST(0x30, "Key request"),
    KEYS(0x31, "Proximity keys", isPrivate = true),
    KEYS_2(0x32, "Proximity keys 2", isPrivate = true),
    CONVERSATION(0x4B, "Conversation awareness"),
    ADAPTIVE_VOLUME(0x4C, "Adaptive volume"),
    FEATURE_FLAGS(0x4D, "Source features"),
    HEARING_PROFILE(0x53, "Hearing profile", isPrivate = true),
    SLEEP(0x57, "Sleep detection"),
    MICROPHONE_STREAM(0x58, "Microphone stream", isPrivate = true),
    END_OF_CHARGE(0x59, "End of charge"),
    EQUALIZER(0x63, "Equalizer"),
    ;

    companion object {
        private val byCode = entries.associateBy(Opcode::code)

        fun of(code: Int): Opcode? = byCode[code]

        /** Unknown opcodes are treated as private: we cannot vouch for what they carry. */
        fun isPrivate(code: Int): Boolean = byCode[code]?.isPrivate ?: true

        fun label(code: Int): String = byCode[code]?.label ?: "Unknown 0x%02X".format(code)
    }
}
