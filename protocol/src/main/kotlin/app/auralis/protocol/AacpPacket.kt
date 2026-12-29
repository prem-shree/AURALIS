/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

/**
 * One AACP frame. AirPods deliver exactly one frame per L2CAP SDU, so a socket read maps 1:1 to
 * [parse].
 *
 * Layout: `type(LE16) service(LE16) body`. Only [Message] frames carry an opcode.
 */
sealed interface AacpPacket {

    /** The accessory's answer to [Commands.connect]. */
    data class ConnectResponse(
        val service: Int,
        val status: Int,
        val versionMajor: Int,
        val versionMinor: Int,
        val features: ULong,
    ) : AacpPacket {
        val accepted: Boolean get() = status == 0
    }

    data class Disconnect(val service: Int, val status: Int) : AacpPacket

    class Message(val opcode: Int, val payload: ByteArray) : AacpPacket {
        override fun equals(other: Any?): Boolean =
            other is Message && opcode == other.opcode && payload.contentEquals(other.payload)

        override fun hashCode(): Int = 31 * opcode + payload.contentHashCode()

        override fun toString(): String = "Message(${Opcode.label(opcode)}, ${payload.size} bytes)"
    }

    /** A frame we can delimit but not interpret. Kept so diagnostics can count it. */
    data class Unrecognised(val type: Int, val size: Int) : AacpPacket

    companion object {
        internal const val TYPE_CONNECT = 0x0000
        private const val TYPE_CONNECT_RESPONSE = 0x0001
        private const val TYPE_DISCONNECT = 0x0002
        internal const val TYPE_MESSAGE = 0x0004

        /** The service every AirPods feature Auralis uses is multiplexed on. */
        internal const val SERVICE = 0x0004

        internal const val MESSAGE_HEADER_SIZE = 6

        /** Never throws. Returns null when [frame] is too short to be an AACP frame at all. */
        fun parse(frame: ByteArray): AacpPacket? {
            if (frame.size < 4) return null
            val type = frame.u16le(0)
            val service = frame.u16le(2)
            return when {
                type == TYPE_MESSAGE && frame.size >= MESSAGE_HEADER_SIZE ->
                    Message(frame.u16le(4), frame.copyOfRange(MESSAGE_HEADER_SIZE, frame.size))

                type == TYPE_CONNECT_RESPONSE && frame.size >= 18 -> ConnectResponse(
                    service = service,
                    status = frame.u16le(4),
                    versionMajor = frame.u16le(6),
                    versionMinor = frame.u16le(8),
                    features = frame.u64le(10),
                )

                type == TYPE_DISCONNECT && frame.size >= 6 -> Disconnect(service, frame.u16le(4))
                else -> Unrecognised(type, frame.size)
            }
        }

        fun encodeMessage(opcode: Int, payload: ByteArray): ByteArray = byteArrayOfInts(
            TYPE_MESSAGE, 0x00, SERVICE, 0x00, opcode and 0xFF, opcode ushr 8,
        ) + payload
    }
}
