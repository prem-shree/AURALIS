/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.scan

import app.auralis.device.model.AirPodsModel
import app.auralis.device.session.WearState
import app.auralis.protocol.message.BatteryReading
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.ProximityKeys
import app.auralis.protocol.message.Side
import app.auralis.protocol.proximity.CaseAdvert
import app.auralis.protocol.proximity.HostActivity
import app.auralis.protocol.proximity.LidState
import app.auralis.protocol.proximity.ProximityAdvert
import app.auralis.protocol.proximity.ResolvableAddress

/**
 * One received broadcast.
 *
 * @property address random, replaced every few minutes by the sender
 * @property data manufacturer data without the company id
 */
class Broadcast(val address: String, val rssi: Int, val data: ByteArray, val at: Long)

/** What is known about the chosen accessory and helps to recognise its broadcasts. */
data class Fingerprint(
    val keys: ProximityKeys? = null,
    val model: AirPodsModel? = null,
    val isConnectedHere: Boolean = false,
)

/**
 * Content of a broadcast that belongs to the chosen accessory.
 *
 * @property isVerified true when a key proved the origin, false when it is the most plausible guess
 */
data class Sighting(
    val batteries: List<BatteryReading>,
    val isExact: Boolean,
    val isVerified: Boolean,
    val modelId: Int?,
    val wear: WearState?,
    val lid: LidState,
    val rssi: Int,
)

/**
 * Finds the chosen accessory among everything that broadcasts nearby.
 *
 * Once a control channel has delivered the accessory's keys this is certain. Before that, or on
 * phones where the channel never opens, the model, the connection state and the signal strength
 * have to do. When two candidates cannot be told apart, nothing is reported: somebody else's battery
 * level would be worse than none.
 */
class BroadcastMatcher {
    private class Candidate(val address: String, var advert: ProximityAdvert, var rssi: Int, var at: Long)

    private val candidates = mutableMapOf<String, Candidate>()

    /** Addresses rotate, so the verdict on each one is worth remembering only for a while. */
    private val verdicts = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Boolean>) = size > 256
    }
    private var verdictKeys: ProximityKeys? = null

    fun match(broadcast: Broadcast, fingerprint: Fingerprint): Sighting? {
        val keys = fingerprint.keys
        val identity = keys?.identityKey
        return if (identity != null) matchByKey(broadcast, keys, identity) else matchByGuess(broadcast, fingerprint)
    }

    private fun matchByKey(broadcast: Broadcast, keys: ProximityKeys, identity: ByteArray): Sighting? {
        if (verdictKeys != keys) {
            verdicts.clear()
            verdictKeys = keys
        }
        val isOurs = verdicts.getOrPut(broadcast.address) { ResolvableAddress.matches(broadcast.address, identity) }
        if (!isOurs) return null
        val encryption = keys.encryptionKey

        ProximityAdvert.parse(broadcast.data)?.let { advert ->
            val exact = encryption?.let(advert::exactBatteries)
            return sighting(advert, broadcast.rssi, exact, isVerified = true)
        }
        val case = encryption?.let { CaseAdvert.parse(broadcast.data)?.batteries(it) } ?: return null
        return Sighting(case, isExact = true, isVerified = true, modelId = null, wear = null, lid = LidState.UNKNOWN, rssi = broadcast.rssi)
    }

    private fun matchByGuess(broadcast: Broadcast, fingerprint: Fingerprint): Sighting? {
        val advert = ProximityAdvert.parse(broadcast.data) ?: return null
        val model = AirPodsModel.ofBroadcastId(advert.modelId) ?: return null
        if (fingerprint.model != null && fingerprint.model != model) return null
        // Buds that play for this phone never claim to be unconnected.
        if (fingerprint.isConnectedHere && advert.activity == HostActivity.DISCONNECTED) return null
        if (broadcast.rssi < MINIMUM_RSSI) return null

        val candidate = candidates.getOrPut(broadcast.address) { Candidate(broadcast.address, advert, broadcast.rssi, broadcast.at) }
        candidate.advert = advert
        candidate.at = broadcast.at
        // Single readings jump by 10 dB and more.
        candidate.rssi += (broadcast.rssi - candidate.rssi) / 4
        candidates.values.removeAll { broadcast.at - it.at > CANDIDATE_LIFETIME_MILLIS }

        val best = candidates.values.maxBy { it.rssi }
        if (best !== candidate) return null
        val isAmbiguous = candidates.values.any { other ->
            other !== best && best.rssi - other.rssi < CLEAR_LEAD && !looksLikeSamePair(best.advert, other.advert)
        }
        return if (isAmbiguous) null else sighting(advert, broadcast.rssi, exact = null, isVerified = false)
    }

    /** Both buds may broadcast, each from its own address. They agree on every level. */
    private fun looksLikeSamePair(a: ProximityAdvert, b: ProximityAdvert): Boolean =
        a.modelId == b.modelId && a.roundedBatteries.associate { it.slot to it.percent } == b.roundedBatteries.associate { it.slot to it.percent }

    private fun sighting(advert: ProximityAdvert, rssi: Int, exact: List<BatteryReading>?, isVerified: Boolean): Sighting {
        val (primary, secondary) = advert.wear
        val isLeftPrimary = advert.primarySide == Side.LEFT
        return Sighting(
            batteries = exact ?: advert.roundedBatteries,
            isExact = exact != null,
            isVerified = isVerified,
            modelId = advert.modelId,
            wear = WearState(
                left = if (isLeftPrimary) primary else secondary,
                right = if (isLeftPrimary) secondary else primary,
                budsInEar = listOf(primary, secondary).count { it == Placement.IN_EAR },
            ),
            lid = advert.lid,
            rssi = rssi,
        )
    }

    fun reset() {
        candidates.clear()
        verdicts.clear()
    }

    companion object {
        /** Buds on the user's own head or desk are louder than this. */
        const val MINIMUM_RSSI = -72

        /** Lead in dB that settles which of two pairs is the user's. */
        const val CLEAR_LEAD = 10
        const val CANDIDATE_LIFETIME_MILLIS = 10_000L
    }
}
