/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.auralis.device.battery.BatteryLevel
import app.auralis.device.battery.BatterySource
import app.auralis.device.battery.BatteryStatus
import app.auralis.device.model.AirPodsModel
import app.auralis.protocol.message.ProximityKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The accessory the user chose, with what is known about it from earlier connections. */
data class ChosenAccessory(
    val address: String,
    val name: String,
    val modelNumber: String? = null,
    val firmware: String? = null,
    /** Learned from broadcasts, see [app.auralis.device.encounter.ModelLearner]. Less certain than [model]. */
    val broadcastModel: AirPodsModel? = null,
) {
    val model: AirPodsModel? get() = modelNumber?.let(AirPodsModel::ofModelNumber)

    /** Good enough to decide which cases to wait for, but nothing else. */
    val caseModel: AirPodsModel? get() = model ?: broadcastModel

    /** Address and name are personal data; keep them out of logs. */
    override fun toString(): String = "ChosenAccessory(model=$modelNumber, firmware=$firmware)"
}

/** Protects secrets at rest. */
interface Sealer {
    /** Null when the phone cannot protect it; then nothing is stored. */
    fun seal(plain: ByteArray): String?
    fun open(sealed: String): ByteArray?
}

class AccessoryStore(private val store: DataStore<Preferences>, private val sealer: Sealer) {
    private val data: Flow<Preferences> = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val chosen: Flow<ChosenAccessory?> = data.map { stored ->
        stored[ADDRESS]?.let { ChosenAccessory(it, stored[NAME].orEmpty(), stored[MODEL], stored[FIRMWARE], modelNamed(stored[BROADCAST_MODEL])) }
    }.distinctUntilChanged()

    val keys: Flow<ProximityKeys?> = data.map { it[IDENTITY_KEY] to it[ENCRYPTION_KEY] }
        .distinctUntilChanged()
        .map { (identity, encryption) ->
            val keys = ProximityKeys(identity?.let(sealer::open), encryption?.let(sealer::open))
            keys.takeIf { it.identityKey != null || it.encryptionKey != null }
        }

    val lastBattery: Flow<BatteryStatus> = data.map { stored ->
        BatteryStatus(
            left = stored[BATTERY_LEFT]?.let(::readLevel),
            right = stored[BATTERY_RIGHT]?.let(::readLevel),
            case = stored[BATTERY_CASE]?.let(::readLevel),
            single = stored[BATTERY_SINGLE]?.let(::readLevel),
        )
    }.distinctUntilChanged()

    /** Build of Android on which the control channel last opened. */
    val workedOnBuild: Flow<String?> = data.map { it[WORKED_ON_BUILD] }.distinctUntilChanged()

    /** When a bud last reported an open lid, so that a restarted process does not greet the same opening again. */
    val lidOpenAt: Flow<Long?> = data.map { it[LID_OPEN_AT] }.distinctUntilChanged()

    /** Choosing another accessory drops everything known about the previous one. */
    suspend fun choose(address: String, name: String) = edit {
        if (it[ADDRESS] != address) forgetAccessory(it)
        it[ADDRESS] = address
        it[NAME] = name
    }

    suspend fun forget() = edit(::forgetAccessory)

    suspend fun learn(name: String, modelNumber: String, firmware: String?) = edit {
        if (it[ADDRESS] == null) return@edit
        if (name.isNotBlank()) it[NAME] = name
        it[MODEL] = modelNumber
        if (firmware != null) it[FIRMWARE] = firmware
    }

    suspend fun learnFromBroadcast(model: AirPodsModel) = edit { if (it[ADDRESS] != null) it[BROADCAST_MODEL] = model.name }

    /** @param at null once the case was seen to be closed */
    suspend fun saveLidOpenAt(at: Long?) = edit { if (at == null) it.remove(LID_OPEN_AT) else if (it[ADDRESS] != null) it[LID_OPEN_AT] = at }

    suspend fun saveKeys(keys: ProximityKeys) = edit { stored ->
        if (stored[ADDRESS] == null) return@edit
        keys.identityKey?.let(sealer::seal)?.let { stored[IDENTITY_KEY] = it }
        keys.encryptionKey?.let(sealer::seal)?.let { stored[ENCRYPTION_KEY] = it }
    }

    suspend fun saveBattery(status: BatteryStatus) = edit { stored ->
        if (stored[ADDRESS] == null) return@edit
        fun put(key: Preferences.Key<String>, level: BatteryLevel?) {
            if (level != null) stored[key] = "${level.percent}/${level.measuredAt}/${level.source}"
        }
        put(BATTERY_LEFT, status.left)
        put(BATTERY_RIGHT, status.right)
        put(BATTERY_CASE, status.case)
        put(BATTERY_SINGLE, status.single)
    }

    suspend fun saveWorkedOnBuild(build: String) = edit { it[WORKED_ON_BUILD] = build }

    private suspend fun edit(change: (MutablePreferences) -> Unit) {
        store.edit { change(it) }
    }

    private fun forgetAccessory(stored: MutablePreferences) = ACCESSORY_KEYS.forEach { stored.remove(it) }

    private fun modelNamed(name: String?): AirPodsModel? = AirPodsModel.entries.find { it.name == name }

    private fun readLevel(entry: String): BatteryLevel? {
        val parts = entry.split('/')
        val percent = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0..100 } ?: return null
        val measuredAt = parts.getOrNull(1)?.toLongOrNull() ?: return null
        val source = BatterySource.entries.find { it.name == parts.getOrNull(2) } ?: return null
        return BatteryLevel(percent, isCharging = false, source, measuredAt, isCurrent = false)
    }

    private companion object {
        val ADDRESS = stringPreferencesKey("address")
        val NAME = stringPreferencesKey("name")
        val MODEL = stringPreferencesKey("model")
        val FIRMWARE = stringPreferencesKey("firmware")
        val BROADCAST_MODEL = stringPreferencesKey("broadcast_model")
        val LID_OPEN_AT = longPreferencesKey("lid_open_at")
        val IDENTITY_KEY = stringPreferencesKey("identity_key")
        val ENCRYPTION_KEY = stringPreferencesKey("encryption_key")
        val BATTERY_LEFT = stringPreferencesKey("battery_left")
        val BATTERY_RIGHT = stringPreferencesKey("battery_right")
        val BATTERY_CASE = stringPreferencesKey("battery_case")
        val BATTERY_SINGLE = stringPreferencesKey("battery_single")

        val ACCESSORY_KEYS = listOf(
            ADDRESS, NAME, MODEL, FIRMWARE, BROADCAST_MODEL, LID_OPEN_AT, IDENTITY_KEY, ENCRYPTION_KEY,
            BATTERY_LEFT, BATTERY_RIGHT, BATTERY_CASE, BATTERY_SINGLE,
        )

        /** A property of the phone, so it survives a change of accessory. */
        val WORKED_ON_BUILD = stringPreferencesKey("worked_on_build")
    }
}
