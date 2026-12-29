/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.session

/** Why the control channel could not be opened or was lost. */
enum class LinkFailure {
    /** The phone's Bluetooth stack gave up while setting up the channel. Typical before Android 17. */
    STACK_REJECTED,

    /** Nothing happened within the time limit. */
    TIMED_OUT,

    /** The channel opened but the accessory never spoke. */
    NO_ANSWER,

    /** The accessory refused the session. */
    REFUSED,

    /** A working connection broke. */
    DROPPED,

    /** Android's hidden Bluetooth API is not reachable on this build. */
    API_BLOCKED,

    PERMISSION_MISSING,
    BLUETOOTH_OFF,
}

class TransportException(val failure: LinkFailure, message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * A bidirectional channel that keeps frame boundaries. Implemented by an L2CAP socket on Android
 * and by a scripted accessory in tests.
 */
interface AacpTransport {
    /** @throws TransportException when the channel cannot be opened */
    suspend fun open()

    /** @throws TransportException when the channel is gone */
    suspend fun send(frame: ByteArray)

    /** Next frame, or null once the accessory has closed the channel. */
    suspend fun receive(): ByteArray?

    /** Safe to call at any time and more than once. Makes a pending [receive] return. */
    fun close()
}
