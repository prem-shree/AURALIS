/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.model

import app.auralis.protocol.message.Capability
import app.auralis.protocol.message.CapabilityReport
import app.auralis.protocol.setting.Setting

/**
 * Decides which controls exist for the connected accessory.
 *
 * Three sources, strongest first: what the accessory reported in this session, its capability list,
 * and Apple's documentation for the model. For [AirPodsModel.AIRPODS_4_ANC] the documented set is
 * maintained by hand; see docs/COMPATIBILITY.md for the references.
 */
object FeatureResolver {

    private val commonToEveryModel = setOf(Feature.BATTERY, Feature.RENAME, Feature.FIRMWARE_INFO)

    private val airPods4Anc = commonToEveryModel + setOf(
        Feature.LISTENING_MODES,
        Feature.ADAPTIVE_AUDIO,
        // Off is always available on this model. Only AirPods Pro 2 and 3 hide it behind a setting.
        Feature.OFF_MODE,
        Feature.ONE_BUD_NOISE_CANCELLATION,
        Feature.CONVERSATION_AWARENESS,
        Feature.PERSONALIZED_VOLUME,
        Feature.EAR_DETECTION,
        Feature.PRESS_AND_HOLD,
        Feature.MODE_CYCLE,
        Feature.CUSTOM_PRESSES,
        Feature.PRESS_SPEED,
        Feature.HOLD_DURATION,
        Feature.CALL_CONTROLS,
        Feature.HEAD_GESTURES,
        Feature.MICROPHONE_SELECTION,
        Feature.TONE_VOLUME,
        // Present in hardware or offered by Apple, but out of reach for an ordinary Android app.
        Feature.CASE_SOUNDS,
        Feature.MULTI_DEVICE_SWITCHING,
        Feature.STUDIO_MICROPHONE,
        Feature.SPATIAL_AUDIO,
        Feature.FIND_MY,
        Feature.FIRMWARE_UPDATE,
    )

    /** Features that arrived with a firmware update, so the model alone does not settle them. */
    private val firmwareDependent = setOf(Feature.SLEEP_DETECTION, Feature.EQUALIZER)

    private val feasibility: Map<Feature, Feasibility> = Feature.entries.associateWith { feature ->
        when (feature) {
            // The accessory stores the switch, but on Apple devices the *host* changes the volume.
            Feature.PERSONALIZED_VOLUME,
            Feature.SLEEP_DETECTION,
            Feature.EQUALIZER -> Feasibility.EXPERIMENTAL

            // Only answered when the phone identifies itself as an Apple device, which takes a
            // modified Bluetooth stack.
            Feature.CASE_SOUNDS,
            Feature.TRANSPARENCY_TUNING,
            Feature.LOUD_SOUND_REDUCTION,
            Feature.HEARING_AID,
            Feature.MULTI_DEVICE_SWITCHING -> Feasibility.NEEDS_XPOSED

            Feature.STUDIO_MICROPHONE,
            Feature.HEART_RATE -> Feasibility.NEEDS_RESEARCH

            // Head tracking has to be fed to Android's spatializer by a system component.
            Feature.SPATIAL_AUDIO -> Feasibility.NEEDS_ROOT

            Feature.FIND_MY,
            Feature.FIRMWARE_UPDATE -> Feasibility.NOT_AVAILABLE

            else -> Feasibility.IMPLEMENTED
        }
    }

    /** What the accessory revealing a setting proves about the feature behind it. */
    private val evidence: Map<Setting<*>, Feature> = mapOf(
        Setting.Mode to Feature.LISTENING_MODES,
        Setting.AdaptiveStrength to Feature.ADAPTIVE_AUDIO,
        Setting.NoiseCancellationWithOneBud to Feature.ONE_BUD_NOISE_CANCELLATION,
        Setting.ConversationAwareness to Feature.CONVERSATION_AWARENESS,
        Setting.PersonalizedVolume to Feature.PERSONALIZED_VOLUME,
        Setting.EarDetection to Feature.EAR_DETECTION,
        Setting.PressAndHold to Feature.PRESS_AND_HOLD,
        Setting.PressSpeedSetting to Feature.PRESS_SPEED,
        Setting.HoldDurationSetting to Feature.HOLD_DURATION,
        Setting.Calls to Feature.CALL_CONTROLS,
        Setting.Microphone to Feature.MICROPHONE_SELECTION,
        Setting.ToneVolume to Feature.TONE_VOLUME,
        Setting.SleepDetection to Feature.SLEEP_DETECTION,
        Setting.ChargeLimit to Feature.CHARGE_LIMIT,
        Setting.Eq to Feature.EQUALIZER,
    )

    private val capabilityFor: Map<Feature, Capability> = mapOf(
        Feature.ADAPTIVE_AUDIO to Capability.ADAPTIVE_AUDIO,
        Feature.SLEEP_DETECTION to Capability.SLEEP_DETECTION,
        Feature.EQUALIZER to Capability.EQUALIZER,
        Feature.CHARGE_LIMIT to Capability.CHARGE_LIMIT,
        Feature.HEARING_AID to Capability.HEARING_AID,
        Feature.HEART_RATE to Capability.HEART_RATE,
        Feature.LOUD_SOUND_REDUCTION to Capability.HEARING_PROTECTION,
    )

    /** [reported] holds every setting the accessory has pushed so far. */
    fun resolve(
        model: AirPodsModel?,
        capabilities: CapabilityReport? = null,
        reported: Set<Setting<*>> = emptySet(),
    ): FeatureSet {
        val proven = reported.mapNotNullTo(mutableSetOf(), evidence::get)
        // Seeing a mode report means the whole family of mode controls exists.
        if (Feature.LISTENING_MODES in proven) proven += setOf(Feature.OFF_MODE, Feature.MODE_CYCLE)
        val documented = if (model == AirPodsModel.AIRPODS_4_ANC) airPods4Anc else commonToEveryModel

        return FeatureSet(
            Feature.entries.associateWith { feature ->
                val claimed = capabilityFor[feature]?.let { capabilities?.supports(it) }
                val support = when {
                    feature in proven || claimed == true -> Support.CONFIRMED
                    feature in documented -> Support.DOCUMENTED
                    feature in firmwareDependent && claimed == null -> Support.NEEDS_FIRMWARE
                    else -> Support.ABSENT
                }
                FeatureStatus(feature, support, feasibility.getValue(feature))
            },
        )
    }
}
