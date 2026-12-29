/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.proximity

import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

private const val BLOCK_SIZE = 16

/**
 * Single-block AES as mandated by the wire format. ECB would be the wrong choice for our own data,
 * but here a one-block message *is* the protocol.
 */
private fun singleBlockAes(mode: Int, block: ByteArray, key: ByteArray): ByteArray? {
    if (key.size != BLOCK_SIZE || block.size != BLOCK_SIZE) return null
    val cipher = Cipher.getInstance("AES/ECB/NoPadding")
    cipher.init(mode, SecretKeySpec(key, "AES"))
    return cipher.doFinal(block)
}

internal fun decryptBlock(block: ByteArray, key: ByteArray): ByteArray? = singleBlockAes(Cipher.DECRYPT_MODE, block, key)

internal fun encryptBlock(block: ByteArray, key: ByteArray): ByteArray? = singleBlockAes(Cipher.ENCRYPT_MODE, block, key)
