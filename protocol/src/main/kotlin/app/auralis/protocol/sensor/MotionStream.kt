/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * The report layout and axis mapping derive from LibrePods (android/rewrite branch),
 * Copyright (C) 2025 LibrePods contributors, GPL-3.0-or-later. The service directory format was
 * documented by CAPod, GPL-3.0. Reimplemented for Auralis, December 2026.
 */
package app.auralis.protocol.sensor

import app.auralis.protocol.AacpPacket
import app.auralis.protocol.Opcode
import app.auralis.protocol.byteArrayOfInts
import app.auralis.protocol.s16le
import app.auralis.protocol.u16le
import app.auralis.protocol.u64le
import app.auralis.protocol.u8
import kotlin.math.sqrt

/**
 * One head-motion sample.
 *
 * @property timestampMillis clock of the buds, which is unrelated to the phone's
 * @property nodRate angular velocity of a nod, in rad/s
 * @property shakeRate angular velocity of a head shake, in rad/s
 * @property pitch,yaw orientation in radians relative to an arbitrary reference chosen by the buds
 */
data class MotionSample(
    val timestampMillis: Long,
    val nodRate: Float,
    val shakeRate: Float,
    val pitch: Float,
    val yaw: Float,
)

/**
 * Head motion, carried inside [Opcode.SENSOR_BUS] messages.
 *
 * The bus is a small protobuf envelope shared by all sensors. When a session opens the accessory
 * publishes a directory naming each service; the id of the motion service differs between models
 * and firmware, so it has to be learned from there rather than hard-coded.
 */
object MotionStream {
    private const val ENVELOPE_SIZE = 6
    private val DESCRIPTOR = byteArrayOfInts(0x00, 0x00, 0x10, 0x00)
    private val SERVICE_KEY = "AccessoryService".encodeToByteArray()
    private const val MOTION_SERVICE_PREFIX = "devmotion"

    private const val FIELD_SEQUENCE = 1
    private const val FIELD_REPORT = 7
    private const val FIELD_SETTING = 8

    /** Service header in front of every motion report. */
    private const val REPORT_OFFSET = 9
    private const val LEGACY_VERSION = 3
    private const val LEGACY_SIZE = 49
    private const val COMPACT_SIZE = 47
    private const val DROPPED_FLAG = 0x0080

    private const val RATE_SCALE = 1f / 512f

    /** 25 Hz. Fast enough to follow a nod, and the rate Apple's own stack requests. */
    const val INTERVAL_MICROS = 40_000

    /** Id used by every H2 model captured so far; the fallback when no directory was seen. */
    const val DEFAULT_SERVICE_ID = 16

    /** Id of the motion service, if this message is a directory that names one. */
    fun findService(payload: ByteArray): Int? {
        val envelope = open(payload) ?: return null
        for (entry in envelope) {
            if (!entry.isBytes) continue
            val record = Protobuf.read(payload, entry.start, entry.end) ?: continue
            val id = record.firstOrNull { it.number == 1 && it.isVarint }?.varint ?: continue
            val named = record.any {
                it.number == 2 && it.isBytes &&
                    accessoryServiceName(payload, it.start, it.end)?.startsWith(MOTION_SERVICE_PREFIX) == true
            }
            if (named) return id.toInt()
        }
        return null
    }

    /** Null when the message is not a usable sample of [serviceId]. */
    fun parse(payload: ByteArray, serviceId: Int): MotionSample? {
        val envelope = open(payload) ?: return null
        val entry = envelope.firstOrNull { it.number == FIELD_REPORT && it.isBytes } ?: return null
        val record = Protobuf.read(payload, entry.start, entry.end) ?: return null
        if (record.firstOrNull { it.number == 1 && it.isVarint }?.varint != serviceId.toLong()) return null
        val body = record.firstOrNull { it.number == 3 && it.isBytes } ?: return null

        val base = body.start + REPORT_OFFSET
        val size = body.end - base
        if (size <= 0) return null
        val version = payload.u8(base)
        val validSize = if (version == LEGACY_VERSION) size == LEGACY_SIZE else version > LEGACY_VERSION && size == COMPACT_SIZE
        if (!validSize || payload.u16le(base + 1) and DROPPED_FLAG != 0) return null

        val qx = payload.s16le(base + 11) / 32767f
        val qy = payload.s16le(base + 13) / 32767f
        val qz = payload.s16le(base + 15) / 32767f
        val rateX = payload.s16le(base + 17) * RATE_SCALE
        val rateY = payload.s16le(base + 19) * RATE_SCALE
        val rateZ = payload.s16le(base + 21) * RATE_SCALE
        val isWarmUp = qx == 0f && qy == 0f && qz == 0f && rateX == 0f && rateY == 0f && rateZ == 0f
        if (isWarmUp) return null

        val qw = sqrt((1f - qx * qx - qy * qy - qz * qz).coerceAtLeast(0f))
        return MotionSample(
            timestampMillis = payload.u64le(base + 3).toLong() / 1_000,
            nodRate = rateZ,
            // The buds sit tilted in the ear; the vertical head axis lies between their x and y axes.
            shakeRate = rateX * 0.78f + rateY * 0.62f,
            pitch = kotlin.math.atan2(2f * (qw * qz + qx * qy), 1f - 2f * (qy * qy + qz * qz)),
            yaw = kotlin.math.atan2(2f * (qw * qx + qy * qz), 1f - 2f * (qx * qx + qy * qy)),
        )
    }

    fun start(serviceId: Int, sequence: Int): ByteArray = control(serviceId, sequence, INTERVAL_MICROS)

    fun stop(serviceId: Int, sequence: Int): ByteArray = control(serviceId, sequence, 0)

    private fun control(serviceId: Int, sequence: Int, intervalMicros: Int): ByteArray {
        val interval = ByteArray(4) { (intervalMicros ushr (8 * it)).toByte() }
        val setting = Protobuf.varintField(1, serviceId) + Protobuf.varintField(2, 2) +
            Protobuf.bytesField(3, byteArrayOf(0x01) + interval)
        val body = Protobuf.varintField(FIELD_SEQUENCE, sequence) + Protobuf.bytesField(FIELD_SETTING, setting)
        val length = byteArrayOfInts(body.size and 0xFF, body.size ushr 8)
        return AacpPacket.encodeMessage(Opcode.SENSOR_BUS.code, DESCRIPTOR + length + body)
    }

    private fun open(payload: ByteArray): List<Protobuf.Field>? {
        if (payload.size < ENVELOPE_SIZE) return null
        if (DESCRIPTOR.indices.any { payload[it] != DESCRIPTOR[it] }) return null
        return Protobuf.read(payload, ENVELOPE_SIZE, ENVELOPE_SIZE + payload.u16le(4))
    }

    /**
     * Directory metadata is a flat run of `length 00 00 09 ascii` strings, each key directly
     * followed by its value.
     */
    private fun accessoryServiceName(data: ByteArray, start: Int, end: Int): String? {
        for (at in start..end - SERVICE_KEY.size) {
            if (SERVICE_KEY.indices.any { data[at + it] != SERVICE_KEY[it] }) continue
            val value = at + SERVICE_KEY.size
            if (value + 4 > end || data.u8(value + 3) != 0x09) return null
            val length = data.u8(value)
            if (value + 4 + length > end) return null
            return data.decodeToString(value + 4, value + 4 + length)
        }
        return null
    }
}
