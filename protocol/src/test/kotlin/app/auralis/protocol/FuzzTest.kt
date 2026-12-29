/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

import app.auralis.protocol.message.AudioSourceKind
import app.auralis.protocol.message.BatteryReport
import app.auralis.protocol.message.BudRole
import app.auralis.protocol.message.CapabilityReport
import app.auralis.protocol.message.ConnectedHosts
import app.auralis.protocol.message.ConversationPhase
import app.auralis.protocol.message.DeviceInformation
import app.auralis.protocol.message.EarFrame
import app.auralis.protocol.message.ProximityKeys
import app.auralis.protocol.message.StemPress
import app.auralis.protocol.proximity.CaseAdvert
import app.auralis.protocol.proximity.ProximityAdvert
import app.auralis.protocol.sensor.MotionStream
import app.auralis.protocol.setting.Setting
import org.junit.Test
import kotlin.random.Random

/**
 * Bluetooth advertisements can be sent by anyone, and firmware updates change formats without
 * notice. Whatever arrives, decoding must end in a value or null, never in an exception.
 */
class FuzzTest {

    private val key = ByteArray(16) { it.toByte() }

    private fun decodeEverything(data: ByteArray) {
        val packet = AacpPacket.parse(data)
        if (packet is AacpPacket.Message) Setting.decode(packet)
        for (opcode in Opcode.entries) Setting.decode(AacpPacket.Message(opcode.code, data))
        BatteryReport.parse(data)
        EarFrame.parse(data)
        BudRole.parse(data)
        DeviceInformation.parse(data)
        CapabilityReport.parse(data)
        ProximityKeys.parse(data)
        ConversationPhase.parse(data)
        StemPress.parse(data)
        AudioSourceKind.parse(data)
        ConnectedHosts.parseCount(data)
        MotionStream.findService(data)
        MotionStream.parse(data, serviceId = 16)
        ProximityAdvert.parse(data)?.exactBatteries(key)
        CaseAdvert.parse(data)?.batteries(key)
    }

    @Test
    fun `random bytes never throw`() {
        val random = Random(20261229)
        repeat(60_000) { decodeEverything(random.nextBytes(random.nextInt(0, 90))) }
    }

    @Test
    fun `damaged captures never throw`() {
        val random = Random(4)
        val seeds = listOf(
            Captures.Advert.AIRPODS_4_ANC_WORN, Captures.Pro3.BATTERY_IN_CASE, Captures.Pro3.INFORMATION, Captures.Pro3.KEYS,
            Captures.Pro2.MOTION_DIRECTORY, Captures.Pro2.MOTION_SAMPLE,
        ).map(::hexToBytes)
        repeat(3_000) {
            for (seed in seeds) {
                val damaged = seed.copyOf(random.nextInt(1, seed.size + 1))
                repeat(random.nextInt(1, 6)) { damaged[random.nextInt(damaged.size)] = random.nextInt().toByte() }
                decodeEverything(damaged)
                if (damaged.size > 6) decodeEverything(damaged.copyOfRange(6, damaged.size))
            }
        }
    }
}
