/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

/**
 * Frames that are not settings. Byte sequences follow LibrePods (GPL-3.0-or-later); several were
 * confirmed independently by CAPod on H2 hardware.
 *
 * Do not add a "capabilities request" (opcode 0x01): sending it on an open session makes AirPods
 * drop the connection.
 */
object Commands {

    /** Opens the session. AirPods ignore everything else until they have seen this. */
    fun connect(): ByteArray = byteArrayOfInts(
        0x00, 0x00, 0x04, 0x00, 0x01, 0x00, 0x02, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    )

    /**
     * Announces what this host supports. Required for Adaptive Audio, and for Conversation
     * Awareness while media is playing.
     */
    fun sourceFeatures(): ByteArray =
        AacpPacket.encodeMessage(Opcode.FEATURE_FLAGS.code, byteArrayOfInts(0xD7, 0, 0, 0, 0, 0, 0, 0))

    /** Subscribes to every notification: battery, wear state, settings, conversation, stem presses. */
    fun subscribe(): ByteArray =
        AacpPacket.encodeMessage(Opcode.NOTIFICATION_FILTER.code, byteArrayOfInts(0xFF, 0xFF, 0xFF, 0xFF))

    /** "No region restriction". Firmware with an equalizer only exposes it after this. */
    fun unrestrictedRegion(): ByteArray =
        AacpPacket.encodeMessage(Opcode.REGION.code, byteArrayOfInts(0x00, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF))

    /** Asks for the identity and encryption key (types 1 and 4). */
    fun requestProximityKeys(): ByteArray =
        AacpPacket.encodeMessage(Opcode.KEYS_REQUEST.code, byteArrayOfInts(0x05, 0x00))

    const val MAX_NAME_BYTES = 64

    /** The length byte counts UTF-8 bytes, not characters. */
    fun rename(name: String): ByteArray {
        val bytes = name.encodeToByteArray()
        require(bytes.isNotEmpty()) { "Name must not be empty" }
        require(bytes.size <= MAX_NAME_BYTES) { "Name is longer than $MAX_NAME_BYTES bytes" }
        return AacpPacket.encodeMessage(Opcode.RENAME.code, byteArrayOfInts(0x01, bytes.size, 0x00) + bytes)
    }
}
