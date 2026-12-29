/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.message

import app.auralis.protocol.u16le
import app.auralis.protocol.u8

/**
 * Identity the accessory pushes once per connection ([app.auralis.protocol.Opcode.INFORMATION]).
 *
 * It cannot be requested; if it is missed, the next connection brings it again.
 */
data class DeviceInformation(
    val name: String,
    val modelNumber: String,
    val manufacturer: String,
    val serialNumber: String?,
    val firmware: String?,
    /** Firmware that becomes active after the next restart, when it differs from [firmware]. */
    val pendingFirmware: String?,
    val hardwareRevision: String?,
    val leftSerialNumber: String?,
    val rightSerialNumber: String?,
    /** Decimal build number such as `8454624`. Its first digit tracks the firmware generation. */
    val build: String?,
) {
    /** Names and serial numbers are personal data; keep them out of logs. */
    override fun toString(): String = "DeviceInformation(model=$modelNumber, firmware=$firmware, build=$build)"

    companion object {
        private const val FIELD_COUNT = 11
        private val modelNumberPattern = Regex("A\\d{4}")

        fun parse(payload: ByteArray): DeviceInformation? {
            val fields = readFields(payload, start = textStart(payload))
            // The model number is the only field with a recognisable shape, so it anchors the rest.
            val model = fields.indexOfFirst(modelNumberPattern::matches)
            if (model < 0) return null
            fun field(relative: Int): String? = fields.getOrNull(model + relative)?.takeIf(String::isNotBlank)

            val firmware = field(3)
            return DeviceInformation(
                name = field(-1).orEmpty(),
                modelNumber = fields[model],
                manufacturer = field(1).orEmpty(),
                serialNumber = field(2),
                firmware = firmware,
                pendingFirmware = field(4)?.takeIf { it != firmware },
                hardwareRevision = field(5),
                leftSerialNumber = field(7),
                rightSerialNumber = field(8),
                build = field(9),
            )
        }

        /**
         * Observed header: `02`, LE16 length of the remainder, `04 00`. Matching it exactly lets
         * names start with any UTF-8 character; otherwise skip ahead to the first printable byte.
         */
        private fun textStart(payload: ByteArray): Int {
            val hasKnownHeader = payload.size > 5 && payload.u8(0) == 0x02 && payload.u16le(1) == payload.size - 3
            if (hasKnownHeader) return 5
            val firstPrintable = payload.indexOfFirst { it in 0x20..0x7E }
            return if (firstPrintable < 0) payload.size else firstPrintable
        }

        private fun readFields(payload: ByteArray, start: Int): List<String> {
            val fields = mutableListOf<String>()
            var from = start
            while (from < payload.size && fields.size < FIELD_COUNT) {
                var end = from
                while (end < payload.size && payload[end] != 0.toByte()) end++
                fields += payload.decodeToString(from, end)
                from = end + 1
            }
            return fields
        }
    }
}
