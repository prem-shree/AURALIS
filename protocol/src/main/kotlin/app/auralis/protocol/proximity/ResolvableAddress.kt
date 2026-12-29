/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.proximity

/**
 * Bluetooth resolvable private addresses (Core Specification, Vol 3, Part H, 2.2.2).
 *
 * AirPods advertise from an address that changes every few minutes. Whoever holds the identity key
 * can still tell that an address belongs to them, because its lower half is a hash of its upper half.
 */
object ResolvableAddress {

    /** [address] is in the usual `AA:BB:CC:DD:EE:FF` form. False for malformed input. */
    fun matches(address: String, identityKey: ByteArray): Boolean {
        val octets = address.split(':').map { it.toIntOrNull(16) ?: return false }
        if (octets.size != 6 || octets.any { it !in 0..0xFF }) return false
        // The two top bits of a resolvable address are 01.
        if (octets[0] and 0xC0 != 0x40) return false

        val block = ByteArray(16)
        for (i in 0..2) block[13 + i] = octets[i].toByte()
        // Keys arrive least significant byte first, AES expects the opposite order.
        val hash = encryptBlock(block, identityKey.reversedArray()) ?: return false
        return (0..2).all { hash[13 + it] == octets[3 + it].toByte() }
    }
}
