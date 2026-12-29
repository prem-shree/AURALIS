/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.sensor

/**
 * The few protobuf features the sensor bus needs: walking the fields of a message in place and
 * writing varints and byte strings. Avoids a code generator and a runtime for two small messages.
 */
internal object Protobuf {
    private const val VARINT = 0
    private const val FIXED64 = 1
    private const val BYTES = 2
    private const val FIXED32 = 5

    /** Far above anything a real frame contains; stops hostile input from allocating without bound. */
    private const val MAX_FIELDS = 128

    /** A field whose value occupies `start until end` of the source array. */
    class Field(val number: Int, private val wireType: Int, val start: Int, val end: Int, val varint: Long) {
        val isVarint: Boolean get() = wireType == VARINT
        val isBytes: Boolean get() = wireType == BYTES
    }

    /** Null when the range is not a well-formed message. */
    fun read(data: ByteArray, start: Int, end: Int): List<Field>? {
        if (start < 0 || end > data.size || start > end) return null
        val fields = mutableListOf<Field>()
        val cursor = Cursor(data, start, end)
        while (cursor.position < end) {
            if (fields.size == MAX_FIELDS) return null
            val key = cursor.varint() ?: return null
            val number = (key ushr 3).toInt()
            if (number <= 0) return null
            val wireType = (key and 0x7).toInt()
            when (wireType) {
                VARINT -> {
                    val from = cursor.position
                    val value = cursor.varint() ?: return null
                    fields += Field(number, wireType, from, cursor.position, value)
                }

                FIXED64, FIXED32, BYTES -> {
                    val length = when (wireType) {
                        FIXED64 -> 8L
                        FIXED32 -> 4L
                        else -> cursor.varint() ?: return null
                    }
                    if (length < 0 || length > end - cursor.position) return null
                    val from = cursor.position
                    cursor.position += length.toInt()
                    fields += Field(number, wireType, from, cursor.position, 0L)
                }

                else -> return null
            }
        }
        return fields
    }

    fun varintField(number: Int, value: Int): ByteArray = varint((number shl 3) or VARINT) + varint(value)

    fun bytesField(number: Int, value: ByteArray): ByteArray = varint((number shl 3) or BYTES) + varint(value.size) + value

    private fun varint(value: Int): ByteArray {
        require(value >= 0) { "Negative varint" }
        var remaining = value
        val out = ArrayList<Byte>(5)
        do {
            val chunk = remaining and 0x7F
            remaining = remaining ushr 7
            out += (if (remaining != 0) chunk or 0x80 else chunk).toByte()
        } while (remaining != 0)
        return out.toByteArray()
    }

    private class Cursor(private val data: ByteArray, var position: Int, private val end: Int) {
        fun varint(): Long? {
            var value = 0L
            var shift = 0
            while (position < end && shift < 64) {
                val byte = data[position++].toInt()
                value = value or ((byte and 0x7F).toLong() shl shift)
                if (byte and 0x80 == 0) return value
                shift += 7
            }
            return null
        }
    }
}
