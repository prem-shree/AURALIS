/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis

import app.auralis.bluetooth.scan.Broadcast
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * What AirPods 4 (ANC) broadcast from their case, as bytes: left 90 %, right 80 %, case 60 %. The
 * layout is documented in docs/PROTOCOL.md; real ones were never recorded for this project.
 */
object SimulatedCase {
    private const val LEFT_IS_PRIMARY = 0x20
    private const val SENDER_IN_CASE = 0x40
    private const val BOTH_IN_CASE = 0x04

    /** @param isConnected whether the buds report a connection to anything */
    fun broadcast(isOpen: Boolean, rssi: Int = -45, modelId: Int = 0x201B, address: String = "5A:00:00:00:00:02", isConnected: Boolean = false): Broadcast {
        val status = LEFT_IS_PRIMARY or SENDER_IN_CASE or BOTH_IN_CASE
        val data = byteArrayOf(
            0x07, 25, 0x01, modelId.toByte(), (modelId shr 8).toByte(),
            status.toByte(), 0x89.toByte(), 0x06, if (isOpen) 0x31 else 0x39, 0, if (isConnected) 0x04 else 0x00,
        ) + ByteArray(16)
        return Broadcast(address, rssi, data, at = 0)
    }

    /** An address only the holder of [identityKey] would use (Core Specification, Vol 3, Part H, 2.2.2). */
    fun signedAddress(identityKey: ByteArray): String {
        val prefix = byteArrayOf(0x5A, 0x12, 0x34)
        val aes = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(identityKey.reversedArray(), "AES")) }
        val hash = aes.doFinal(ByteArray(13) + prefix).takeLast(3)
        return (prefix.toList() + hash).joinToString(":") { "%02X".format(it) }
    }
}

/** The lid is lifted or shut in front of the phone, with the app listening. */
fun TestApplication.moveLid(isOpen: Boolean, rssi: Int = -45, modelId: Int = 0x201B) {
    surroundings.broadcasts.tryEmit(SimulatedCase.broadcast(isOpen, rssi, modelId, isConnected = graph.engine.state.value.isConnected))
    advance()
}
