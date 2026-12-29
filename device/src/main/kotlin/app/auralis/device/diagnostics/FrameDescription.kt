/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.diagnostics

import app.auralis.protocol.AacpPacket
import app.auralis.protocol.ControlId
import app.auralis.protocol.Opcode
import app.auralis.protocol.message.BatteryReport
import app.auralis.protocol.message.EarFrame
import app.auralis.protocol.toHex

/** Turns frames into log lines. Payloads of private opcodes are reduced to their size. */
object FrameDescription {
    private const val MAX_BYTES_SHOWN = 24

    fun of(frame: ByteArray): String = when (val packet = AacpPacket.parse(frame)) {
        null -> "Fragment of ${frame.size} bytes"
        is AacpPacket.Message -> of(packet)
        is AacpPacket.ConnectResponse ->
            if (packet.accepted) "Session accepted, protocol ${packet.versionMajor}.${packet.versionMinor}"
            else "Session refused with status ${packet.status}"

        is AacpPacket.Disconnect -> "Session closed by accessory, status ${packet.status}"
        is AacpPacket.Unrecognised -> "Packet type ${packet.type}, ${packet.size} bytes"
    }

    fun of(message: AacpPacket.Message): String {
        val label = Opcode.label(message.opcode)
        val payload = message.payload
        if (Opcode.isPrivate(message.opcode)) return "$label (${payload.size} bytes, content hidden)"
        val detail = when (message.opcode) {
            Opcode.BATTERY.code -> BatteryReport.parse(payload)?.joinToString { reading ->
                "${reading.slot.name.lowercase()} ${reading.percent?.let { "$it%" } ?: "n/a"} ${reading.charge.name.lowercase()}"
            }

            Opcode.EAR_DETECTION.code -> EarFrame.parse(payload)?.let {
                "primary ${it.primary.name.lowercase()}, secondary ${it.secondary.name.lowercase()}"
            }

            Opcode.CONTROL.code -> payload.takeIf { it.size >= 2 }?.let {
                "${ControlId.label(it[0].toInt() and 0xFF)} = ${it.copyOfRange(1, it.size).toHex()}"
            }

            else -> null
        }
        val shown = detail ?: payload.copyOf(minOf(payload.size, MAX_BYTES_SHOWN)).toHex()
        return if (shown.isEmpty()) label else "$label: $shown"
    }
}
