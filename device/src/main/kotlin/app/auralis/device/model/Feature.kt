/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.model

/** Everything the project was asked to look at, including what turned out to be impossible. */
enum class Feature {
    BATTERY,
    LISTENING_MODES,
    ADAPTIVE_AUDIO,
    OFF_MODE,
    ONE_BUD_NOISE_CANCELLATION,
    CONVERSATION_AWARENESS,
    PERSONALIZED_VOLUME,
    EAR_DETECTION,
    PRESS_AND_HOLD,
    MODE_CYCLE,
    CUSTOM_PRESSES,
    PRESS_SPEED,
    HOLD_DURATION,
    CALL_CONTROLS,
    HEAD_GESTURES,
    MICROPHONE_SELECTION,
    TONE_VOLUME,
    EQUALIZER,
    SLEEP_DETECTION,
    RENAME,
    FIRMWARE_INFO,

    CHARGE_LIMIT,
    VOLUME_SWIPE,
    LOUD_SOUND_REDUCTION,
    HEARING_AID,
    HEART_RATE,

    CASE_SOUNDS,
    TRANSPARENCY_TUNING,
    MULTI_DEVICE_SWITCHING,
    STUDIO_MICROPHONE,
    SPATIAL_AUDIO,
    FIND_MY,
    FIRMWARE_UPDATE,
}

/** How far a feature can be taken on Android, in the terms the project brief asked for. */
enum class Feasibility {
    IMPLEMENTED,
    EXPERIMENTAL,
    NEEDS_ROOT,
    NEEDS_XPOSED,
    NEEDS_RESEARCH,
    NOT_AVAILABLE,
}

/** Whether the *connected* accessory offers a feature, and how we know. */
enum class Support {
    /** The accessory reported it during this connection. */
    CONFIRMED,

    /** Documented by Apple for this model; the accessory has not contradicted it. */
    DOCUMENTED,

    /** Works only with newer firmware than the accessory runs, as far as we can tell. */
    NEEDS_FIRMWARE,

    /** This model does not have it. */
    ABSENT;

    val isUsable: Boolean get() = this == CONFIRMED || this == DOCUMENTED
}

data class FeatureStatus(val feature: Feature, val support: Support, val feasibility: Feasibility) {
    /** Only these get a control in the interface. */
    val isOffered: Boolean
        get() = support.isUsable && (feasibility == Feasibility.IMPLEMENTED || feasibility == Feasibility.EXPERIMENTAL)
}

data class FeatureSet(val byFeature: Map<Feature, FeatureStatus>) {
    operator fun contains(feature: Feature): Boolean = byFeature[feature]?.isOffered == true

    operator fun get(feature: Feature): FeatureStatus = byFeature.getValue(feature)

    val all: List<FeatureStatus> get() = Feature.entries.map(byFeature::getValue)
}
