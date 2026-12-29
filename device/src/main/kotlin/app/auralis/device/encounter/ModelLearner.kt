/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.encounter

import app.auralis.device.Clock
import app.auralis.device.model.AirPodsModel

/**
 * Works out which model to expect when a case opens, for phones whose control channel never tells.
 *
 * One broadcast could be a stranger's. A model counts once it has been next to the phone for a
 * minute, without another one in between, while the user's own accessory was connected. Should that
 * still have been wrong, the next such minute corrects it.
 */
class ModelLearner(private val clock: Clock) {
    private var candidate: AirPodsModel? = null
    private var since = 0L
    private var count = 0

    /** @return [model] once it has been seen for long enough */
    fun onSighting(model: AirPodsModel): AirPodsModel? {
        val now = clock.now()
        if (model != candidate) {
            candidate = model
            since = now
            count = 0
        }
        count += 1
        return model.takeIf { count >= SIGHTINGS && now - since >= PERIOD_MILLIS }
    }

    fun reset() {
        candidate = null
    }

    companion object {
        const val SIGHTINGS = 12
        const val PERIOD_MILLIS = 60_000L
    }
}
