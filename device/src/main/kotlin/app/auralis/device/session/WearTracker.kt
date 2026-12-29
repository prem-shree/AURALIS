/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.session

import app.auralis.protocol.message.EarFrame
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.Side

/**
 * Where the buds are. [left] and [right] are null until the accessory has told which side is which;
 * [budsInEar] is reliable before that.
 */
data class WearState(val left: Placement?, val right: Placement?, val budsInEar: Int) {
    val isWorn: Boolean get() = budsInEar > 0

    operator fun get(side: Side): Placement? = if (side == Side.LEFT) left else right
}

/**
 * Translates role-based ear frames into sides.
 *
 * Roles swap whenever the microphone moves to the other bud. The announcement of the swap and the
 * ear frame that already uses the new order arrive separately and in either order, so a frame is
 * always read with the role that was valid *when it arrived*.
 */
class WearTracker {
    private var frame: EarFrame? = null
    private var primaryOfFrame: Side? = null
    private var announcedPrimary: Side? = null

    val state: WearState?
        get() {
            val current = frame ?: return null
            val primary = primaryOfFrame
            val inEar = listOf(current.primary, current.secondary).count { it == Placement.IN_EAR }
            // Identical placements need no side information.
            if (current.primary == current.secondary) return WearState(current.primary, current.primary, inEar)
            return when (primary) {
                Side.LEFT -> WearState(left = current.primary, right = current.secondary, budsInEar = inEar)
                Side.RIGHT -> WearState(left = current.secondary, right = current.primary, budsInEar = inEar)
                null -> WearState(left = null, right = null, budsInEar = inEar)
            }
        }

    fun onRole(primary: Side) {
        announcedPrimary = primary
        // The very first role may follow the very first frame.
        if (primaryOfFrame == null) primaryOfFrame = primary
    }

    fun onFrame(next: EarFrame) {
        val previous = frame
        val announced = announcedPrimary
        val swappedSilently = previous != null && next.isMirrorOf(previous) && announced == primaryOfFrame
        // Both buds trading places physically in one step does not happen; the roles did.
        if (swappedSilently) announcedPrimary = announced?.other
        frame = next
        primaryOfFrame = announcedPrimary
    }

    fun reset() {
        frame = null
        primaryOfFrame = null
        announcedPrimary = null
    }
}
