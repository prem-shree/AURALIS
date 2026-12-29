/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.message

import app.auralis.protocol.u8

/**
 * Keys the accessory hands to a paired host ([app.auralis.protocol.Opcode.KEYS]).
 *
 * @property identityKey resolves the accessory's rotating Bluetooth LE address.
 * @property encryptionKey decrypts exact battery levels from its advertisements.
 *
 * Anyone holding these can track the accessory, so they must stay out of logs and backups.
 */
class ProximityKeys(val identityKey: ByteArray?, val encryptionKey: ByteArray?) {

    override fun equals(other: Any?): Boolean = other is ProximityKeys &&
        identityKey.contentEquals(other.identityKey) && encryptionKey.contentEquals(other.encryptionKey)

    override fun hashCode(): Int = 31 * identityKey.contentHashCode() + encryptionKey.contentHashCode()

    override fun toString(): String =
        "ProximityKeys(identityKey=${if (identityKey != null) "present" else "absent"}, " +
            "encryptionKey=${if (encryptionKey != null) "present" else "absent"})"

    companion object {
        const val KEY_SIZE = 16
        private const val TYPE_IDENTITY = 0x01
        private const val TYPE_ENCRYPTION = 0x04

        /** `count (type 00 length 00 key)*`. Null when no usable key is present. */
        fun parse(payload: ByteArray): ProximityKeys? {
            if (payload.isEmpty()) return null
            var identity: ByteArray? = null
            var encryption: ByteArray? = null
            var offset = 1
            for (i in 0 until payload.u8(0)) {
                if (offset + 4 > payload.size) break
                val type = payload.u8(offset)
                val length = payload.u8(offset + 2)
                offset += 4
                if (offset + length > payload.size) break
                if (length == KEY_SIZE) {
                    val key = payload.copyOfRange(offset, offset + length)
                    when (type) {
                        TYPE_IDENTITY -> identity = key
                        TYPE_ENCRYPTION -> encryption = key
                    }
                }
                offset += length
            }
            return if (identity == null && encryption == null) null else ProximityKeys(identity, encryption)
        }
    }
}
