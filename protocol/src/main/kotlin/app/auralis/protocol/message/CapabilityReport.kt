/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * Capability identifiers and value sizes derive from LibrePods (android/rewrite branch),
 * Copyright (C) 2025 LibrePods contributors, GPL-3.0-or-later. Modified for Auralis, December 2026.
 */
package app.auralis.protocol.message

import app.auralis.protocol.u8

/** Capabilities Auralis acts on. The accessory reports more; those are kept by number only. */
enum class Capability(internal val code: Int) {
    CASE_SOUND(0x12),
    HIDES_OFF_MODE(0x13),
    ADAPTIVE_AUDIO(0x18),
    SLEEP_DETECTION(0x21),
    HEARING_AID(0x22),
    CAMERA_REMOTE(0x23),
    STUDIO_MICROPHONE(0x25),
    HEART_RATE(0x26),
    CHARGE_LIMIT(0x29),
    HEARING_PROTECTION(0x30),
    EQUALIZER(0x37),
}

/**
 * What the accessory says it can do ([app.auralis.protocol.Opcode.CAPABILITIES]).
 *
 * The list is `count (id value{1|4})*` and the value width depends on the id, so an id we have no
 * width for ends the parse. [isComplete] tells whether that happened; an absent capability only
 * means "not supported" in a complete report.
 */
data class CapabilityReport(val values: Map<Int, Long>, val isComplete: Boolean) {

    /** True/false when known, null when the report does not settle it. */
    fun supports(capability: Capability): Boolean? {
        val value = values[capability.code]
        return when {
            value != null -> value != 0L
            isComplete -> false
            else -> null
        }
    }

    companion object {
        private val fourByteIds = setOf(0x03, 0x04, 0x06, 0x07, 0x30)
        private val oneByteIds = setOf(
            0x01, 0x02, 0x09, 0x0A, 0x0B, 0x0F, 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19,
            0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x28, 0x29, 0x31, 0x34, 0x35, 0x36, 0x37, 0x38,
            0x40, 0x50, 0x60, 0x90, 0xA0, 0xB0, 0xC0, 0xD0, 0xE0, 0xF0,
        )

        fun parse(payload: ByteArray): CapabilityReport? {
            if (payload.isEmpty()) return null
            val values = linkedMapOf<Int, Long>()
            var offset = 1
            repeat(payload.u8(0)) {
                if (offset >= payload.size) return CapabilityReport(values, isComplete = false)
                val id = payload.u8(offset++)
                val size = when (id) {
                    in oneByteIds -> 1
                    in fourByteIds -> 4
                    else -> return CapabilityReport(values, isComplete = false)
                }
                if (offset + size > payload.size) return CapabilityReport(values, isComplete = false)
                var value = 0L
                for (i in size - 1 downTo 0) value = (value shl 8) or payload.u8(offset + i).toLong()
                values[id] = value
                offset += size
            }
            return CapabilityReport(values, isComplete = true)
        }
    }
}
