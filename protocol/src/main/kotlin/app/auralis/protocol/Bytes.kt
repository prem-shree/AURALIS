/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

/** Unsigned value of the byte at [index]. */
internal fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xFF

/** Unsigned little-endian 16-bit value starting at [index]. */
internal fun ByteArray.u16le(index: Int): Int = u8(index) or (u8(index + 1) shl 8)

/** Signed little-endian 16-bit value starting at [index]. */
internal fun ByteArray.s16le(index: Int): Int = u16le(index).toShort().toInt()

internal fun ByteArray.u64le(index: Int): ULong {
    var value = 0UL
    for (i in 7 downTo 0) value = (value shl 8) or u8(index + i).toULong()
    return value
}

internal fun byteArrayOfInts(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

/** `04 00 1F` style rendering used by logs and tests. */
fun ByteArray.toHex(separator: String = " "): String =
    joinToString(separator) { "%02X".format(it.toInt() and 0xFF) }

/** Inverse of [toHex]. Whitespace is ignored; throws on anything that is not a whole number of hex bytes. */
fun hexToBytes(text: String): ByteArray {
    val digits = text.filterNot(Char::isWhitespace)
    require(digits.length % 2 == 0) { "Odd number of hex digits" }
    return ByteArray(digits.length / 2) { digits.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
