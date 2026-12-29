/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.session

/**
 * What we know about one setting. The distinction matters: writing a frame to a socket says nothing
 * about whether the accessory adopted it, and the interface has to be able to show the difference.
 */
sealed interface SettingState<out T : Any> {

    /** Best current knowledge, or null when there is none. */
    val value: T?

    /** The accessory itself reported [value] during this connection. */
    data class Confirmed<T : Any>(override val value: T) : SettingState<T>

    /** [requested] is on its way. [value] stays what was known before. */
    data class Pending<T : Any>(val requested: T, override val value: T?) : SettingState<T>

    /** [requested] will be sent as soon as a bud is worn; the accessory ignores it until then. */
    data class Waiting<T : Any>(val requested: T, override val value: T?) : SettingState<T>

    /** Sent, but the accessory did not answer. It may or may not have adopted [value]. */
    data class Unconfirmed<T : Any>(override val value: T) : SettingState<T>

    /** The accessory kept [value] although [requested] was sent twice. */
    data class Refused<T : Any>(val requested: T, override val value: T) : SettingState<T>

    /** Known from an earlier connection and not yet reported in this one. */
    data class Remembered<T : Any>(override val value: T) : SettingState<T>
}

/** The value the user last asked for, falling back to what is known. Drives selection highlights. */
val <T : Any> SettingState<T>?.target: T?
    get() = when (this) {
        null -> null
        is SettingState.Pending -> requested
        is SettingState.Waiting -> requested
        else -> value
    }
