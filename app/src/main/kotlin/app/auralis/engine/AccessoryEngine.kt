/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.engine

import app.auralis.bluetooth.scan.Broadcast
import app.auralis.bluetooth.scan.BroadcastMatcher
import app.auralis.bluetooth.scan.Fingerprint
import app.auralis.bluetooth.scan.ScanException
import app.auralis.bluetooth.scan.ScanPace
import app.auralis.bluetooth.scan.Sighting
import app.auralis.data.AccessoryStore
import app.auralis.data.AppSettings
import app.auralis.data.ChosenAccessory
import app.auralis.data.SettingsStore
import app.auralis.device.Clock
import app.auralis.device.automation.AssistantLauncher
import app.auralis.device.automation.CallControl
import app.auralis.device.automation.CallGestures
import app.auralis.device.automation.CallState
import app.auralis.device.automation.ConversationVolume
import app.auralis.device.automation.EarPlayback
import app.auralis.device.automation.HeadGestureDetector
import app.auralis.device.automation.MediaControl
import app.auralis.device.automation.ModeCycle
import app.auralis.device.automation.PressAction
import app.auralis.device.automation.VolumeControl
import app.auralis.device.battery.BatteryBook
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.device.encounter.CaseWatcher
import app.auralis.device.encounter.Encounter
import app.auralis.device.encounter.ModelLearner
import app.auralis.device.link.AccessoryLink
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.device.model.AirPodsModel
import app.auralis.device.model.FeatureResolver
import app.auralis.device.session.SessionEvent
import app.auralis.device.session.SessionStatistics
import app.auralis.device.session.WearState
import app.auralis.device.session.target
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.ProximityKeys
import app.auralis.protocol.message.StemPress
import app.auralis.protocol.proximity.LidState
import app.auralis.protocol.sensor.MotionSample
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the engine uses on the phone itself. */
class PhoneControls(
    val media: MediaControl,
    val volume: VolumeControl,
    val calls: CallControl,
    val assistant: AssistantLauncher,
)

/**
 * Runs for as long as the process lives. It keeps the link to the chosen accessory, merges
 * everything known about it into [state], and carries out the automations.
 *
 * @param scope must run on a single thread at a time; that is what protects the mutable state here
 * @param build identifies the Android build, to remember where the control channel works
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccessoryEngine(
    private val scope: CoroutineScope,
    private val surroundings: Surroundings,
    private val accessories: AccessoryStore,
    private val preferences: SettingsStore,
    private val phone: PhoneControls,
    private val clock: Clock,
    private val journal: Journal,
    private val build: String,
) {
    private val chosen: StateFlow<ChosenAccessory?> = accessories.chosen.eagerly(null)
    private val keys: StateFlow<ProximityKeys?> = accessories.keys.eagerly(null)
    private val workedOnBuild: StateFlow<String?> = accessories.workedOnBuild.eagerly(null)
    val settings: StateFlow<AppSettings> = preferences.settings.eagerly(AppSettings())

    private val book = BatteryBook(clock)
    private val matcher = BroadcastMatcher()
    private val link = AccessoryLink(
        transports = { surroundings.transport(checkNotNull(chosen.value).address) },
        presence = surroundings.presence(accessories.chosen.map { it?.address }.distinctUntilChanged()),
        clock = clock,
        journal = journal,
        hasWorkedBefore = { workedOnBuild.value == build },
    )

    private val earPlayback = EarPlayback(phone.media, clock, journal)
    private val conversation = ConversationVolume(scope, phone.volume, phone.media, journal)
    private val callGestures = CallGestures(scope, phone.calls, { wants -> leaseMotion(MotionUser.CALLS, wants) }, journal)

    /** What broadcasts say. Only used where the control channel is silent. */
    private data class Air(val wear: WearState? = null, val lid: LidState = LidState.UNKNOWN, val isNearby: Boolean = false)

    private val air = MutableStateFlow(Air())
    private val caseWatcher = CaseWatcher(clock, journal)
    private val modelLearner = ModelLearner(clock)

    private val _encounters = MutableSharedFlow<Encounter>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * Occasions for the connection popup. While the case stays open the same one is repeated until
     * [settle] is called for it.
     */
    val encounters: SharedFlow<Encounter> = _encounters.asSharedFlow()

    /** Present while the lid is open, as far as anybody can tell. */
    val opening: StateFlow<Encounter?> = caseWatcher.opening
    private var lastSightingAt = 0L

    private val attempt = MutableStateFlow(ConnectAttempt.NONE)
    private val watchers = MutableStateFlow(0)

    private val _practice = MutableStateFlow<Practice?>(null)

    /** Null while nobody is practising. */
    val practice: StateFlow<Practice?> = _practice.asStateFlow()
    private var practiceDetector: HeadGestureDetector? = null

    /** Counted per frame, up to 25 times a second, and therefore kept out of [state]. */
    val statistics: StateFlow<SessionStatistics?> = link.session.map { it?.statistics }.eagerly(null)

    private val session = link.session.map { it?.copy(statistics = SessionStatistics()) }.distinctUntilChanged().eagerly(null)

    val state: StateFlow<AccessoryState> = combine(
        combine(chosen, link.link, session, ::Triple),
        combine(book.status, air, ::Pair),
        combine(conversation.isTalking, phone.calls.state, attempt, ::Triple),
        workedOnBuild,
    ) { (chosen, link, session), (battery, air), (isTalking, call, attempt), workedOnBuild ->
        val isReady = link == LinkState.Ready
        AccessoryState(
            chosen = chosen,
            link = link,
            session = session,
            battery = battery,
            wear = if (isReady) session?.wear else air.wear,
            lid = air.lid,
            isNearby = air.isNearby,
            features = FeatureResolver.resolve(session?.model ?: chosen?.model, session?.capabilities, session?.settings?.reported.orEmpty()),
            isTalking = isTalking,
            call = call,
            connecting = if (link is LinkState.Idle) attempt else ConnectAttempt.NONE,
            canOpenChannel = workedOnBuild == build,
        )
    }.eagerly(AccessoryState())

    private fun <T> Flow<T>.eagerly(initial: T): StateFlow<T> = stateIn(scope, SharingStarted.Eagerly, initial)

    private var hasStarted = false

    /** Safe to call repeatedly. */
    fun start() {
        if (hasStarted) return
        hasStarted = true
        scope.launch {
            restore()
            link.run()
        }
        scope.launch { followLink() }
        scope.launch { followInformation() }
        scope.launch { followBattery() }
        scope.launch { followWear() }
        scope.launch { followCalls() }
        scope.launch { followPressClaims() }
        scope.launch { link.events.collect(::onEvent) }
        scope.launch { scanWhenUseful() }
        scope.launch { forgetOldBroadcasts() }
        scope.launch { followArrivals() }
        scope.launch { waitForCase() }
        scope.launch { settings.map { it.gestureSensitivity }.distinctUntilChanged().collect { restartPracticeDetector() } }
    }

    private val restored = CompletableDeferred<Unit>()

    /**
     * Waits until everything stored has arrived in this object. Without the keys it would take the
     * user's own case for a stranger's, and without the settings a connection would act on defaults.
     */
    private suspend fun restore() {
        withTimeoutOrNull(STORAGE_MILLIS) {
            val storedKeys = accessories.keys.first()
            keys.first { it == storedKeys }
            val storedSettings = preferences.settings.first()
            settings.first { it == storedSettings }
            val storedAccessory = accessories.chosen.first()
            state.first { it.chosen == storedAccessory }
        }
        book.restore(accessories.lastBattery.first())
        accessories.lidOpenAt.first()?.let(caseWatcher::resume)
        restored.complete(Unit)
    }

    // Following the link

    private suspend fun followLink() {
        link.link.map { it == LinkState.Ready }.distinctUntilChanged().collect { isReady ->
            if (isReady) onReady() else onLost()
        }
    }

    private suspend fun onReady() {
        attempt.value = ConnectAttempt.NONE
        settings.value.modeCycle?.let { link.remember(Setting.ModeCycle, it) }
        if (_practice.value != null) leaseMotion(MotionUser.PRACTICE, true)
        if (workedOnBuild.value != build) accessories.saveWorkedOnBuild(build)
    }

    private fun onLost() {
        motionUsers.clear()
        book.onLinkLost()
        conversation.reset()
        callGestures.stop("The control channel closed")
    }

    private suspend fun followInformation() {
        link.session.map { it?.information }.distinctUntilChanged().collect { information ->
            if (information != null) accessories.learn(information.name, information.modelNumber, information.firmware)
        }
    }

    private suspend fun followBattery() {
        scope.launch { link.session.map { it?.battery.orEmpty() }.distinctUntilChanged().collect(book::onAccessory) }
        // Levels move slowly; there is no point in writing every frame to storage.
        book.status.collectLatest { status ->
            delay(5_000)
            if (!status.isEmpty) accessories.saveBattery(status)
        }
    }

    private enum class WearSource { ACCESSORY, BROADCAST }

    private suspend fun followWear() {
        var source: WearSource? = null
        state.map { current ->
            val from = if (current.isReady) WearSource.ACCESSORY else WearSource.BROADCAST
            current.wear?.takeIf { current.isConnected }?.let { from to it }
        }.distinctUntilChanged().collect { report ->
            // Two sources may disagree for a moment, which must not look like a movement.
            if (report == null || report.first != source) earPlayback.reset()
            source = report?.first
            if (report != null) earPlayback.onWear(report.second, settings.value.earPlayback)
        }
    }

    private suspend fun followCalls() {
        combine(state, settings) { current, settings ->
            Triple(settings.answersCallsByGesture && current.isReady, current.wear?.isWorn == true, current.call) to settings.gestureSensitivity
        }.distinctUntilChanged().collect { (situation, sensitivity) ->
            callGestures.update(situation.first, situation.second, situation.third, sensitivity)
        }
    }

    /** During calls the AirPods handle presses themselves, so that answering and muting keep working. */
    private suspend fun followPressClaims() {
        combine(state.map { it.isReady to it.call }.distinctUntilChanged(), settings) { (isReady, call), settings ->
            if (!isReady || !settings.hasCustomisedPresses) null
            else if (call == CallState.NONE) settings.presses.claimed
            else emptySet<PressKind>()
        }.distinctUntilChanged().collect { claim ->
            if (claim != null) link.request(Setting.RawGestures, claim)
        }
    }

    // Events

    private fun onEvent(event: SessionEvent) {
        when (event) {
            is SessionEvent.Pressed -> onPress(event.press)
            is SessionEvent.Conversation -> conversation.onPhase(event.phase, settings.value.conversation)
            is SessionEvent.Motion -> onMotion(event.sample)
            is SessionEvent.KeysReceived -> scope.launch { if (event.keys != keys.value) accessories.saveKeys(event.keys) }
            SessionEvent.FellAsleep -> if (phone.media.isPlaying) {
                journal.record(JournalCategory.AUTOMATION, "The wearer fell asleep, playback paused")
                phone.media.pause()
            }
        }
    }

    private fun onPress(press: StemPress) {
        val action = settings.value.presses.resolve(press, link.session.value?.settings?.get(Setting.PressAndHold)?.value)
        journal.record(JournalCategory.AUTOMATION, "${press.side.name.lowercase()} stem, ${press.kind.name.lowercase()} press: ${action.name.lowercase()}")
        when (action) {
            PressAction.PLAY_PAUSE -> if (phone.media.isPlaying) phone.media.pause() else phone.media.play()
            PressAction.NEXT_TRACK -> phone.media.next()
            PressAction.PREVIOUS_TRACK -> phone.media.previous()
            PressAction.VOLUME_UP -> phone.volume.step(+1)
            PressAction.VOLUME_DOWN -> phone.volume.step(-1)
            PressAction.NEXT_MODE -> nextMode()
            PressAction.ASSISTANT -> phone.assistant.launch()
            PressAction.NOTHING, PressAction.STANDARD -> Unit
        }
    }

    // Motion

    private enum class MotionUser { CALLS, PRACTICE }

    private val motionUsers = mutableSetOf<MotionUser>()

    /** The sensor runs while anybody needs it. False when there is no accessory to ask. */
    private fun leaseMotion(user: MotionUser, wants: Boolean): Boolean {
        if (link.link.value != LinkState.Ready) return false
        val wasRunning = motionUsers.isNotEmpty()
        if (wants) motionUsers += user else motionUsers -= user
        val shouldRun = motionUsers.isNotEmpty()
        return if (wasRunning == shouldRun) true else link.setMotionStreaming(shouldRun)
    }

    private fun onMotion(sample: MotionSample) {
        callGestures.onMotion(sample)
        if (_practice.value == null) return
        val gesture = practiceDetector?.onSample(sample)
        _practice.update { current ->
            current?.copy(
                samples = (current.samples + sample).takeLast(PRACTICE_SAMPLES),
                recognised = gesture ?: current.recognised,
                count = if (gesture != null) current.count + 1 else current.count,
            )
        }
    }

    fun startPractice() = act {
        if (_practice.value != null) return@act
        _practice.value = Practice()
        restartPracticeDetector()
        leaseMotion(MotionUser.PRACTICE, true)
    }

    fun stopPractice() = act {
        _practice.value = null
        practiceDetector = null
        leaseMotion(MotionUser.PRACTICE, false)
    }

    private fun restartPracticeDetector() {
        if (_practice.value != null) practiceDetector = HeadGestureDetector(settings.value.gestureSensitivity)
    }

    // Broadcasts

    /**
     * Scanning costs battery, so it only runs while somebody looks at the app, or while the
     * accessory is connected but its control channel is not, when broadcasts are all there is.
     */
    private suspend fun scanWhenUseful() {
        restored.await()
        val isWatched = watchers.map { it > 0 }.distinctUntilChanged().transformLatest { watched ->
            // Android blocks apps that restart scans too often. Rotating the phone should not count.
            if (!watched) delay(5_000)
            emit(watched)
        }
        combine(isWatched, link.link.map(::allowsScanning).distinctUntilChanged()) { watched, allowed ->
            when {
                allowed == ScanNeed.IMPOSSIBLE -> null
                watched -> ScanPace.WATCHED
                allowed == ScanNeed.ONLY_SOURCE -> ScanPace.BACKGROUND
                else -> null
            }
        }.distinctUntilChanged().collectLatest { pace ->
            while (pace != null) {
                try {
                    surroundings.broadcasts(pace).collect(::onBroadcast)
                } catch (e: ScanException) {
                    journal.record(JournalCategory.SCAN, e.message.orEmpty())
                }
                delay(SCAN_RETRY_MILLIS)
            }
        }
    }

    private enum class ScanNeed { IMPOSSIBLE, NICE_TO_HAVE, ONLY_SOURCE }

    private fun allowsScanning(link: LinkState): ScanNeed = when (link) {
        is LinkState.Idle -> if (link.presence == Presence.AWAY) ScanNeed.NICE_TO_HAVE else ScanNeed.IMPOSSIBLE
        LinkState.Ready, is LinkState.Connecting -> ScanNeed.NICE_TO_HAVE
        else -> ScanNeed.ONLY_SOURCE
    }

    private suspend fun onBroadcast(broadcast: Broadcast) {
        val fingerprint = Fingerprint(
            keys = keys.value,
            model = state.value.model,
            isConnectedHere = state.value.isConnected,
        )
        val sighting = matcher.match(broadcast, fingerprint) ?: return
        journal.record(
            JournalCategory.SCAN,
            "Status broadcast, ${if (sighting.isVerified) "verified by key" else "matched by model and distance"}, " +
                if (sighting.isExact) "exact levels" else "rounded levels",
        )
        lastSightingAt = clock.now()
        book.onBroadcast(sighting.batteries, sighting.isExact)
        followLid(sighting)
        // The watcher settles contradictions between the two buds, so that the picture does not flicker.
        val lid = when {
            caseWatcher.opening.value != null -> LidState.OPEN
            sighting.lid == LidState.CLOSED -> LidState.CLOSED
            else -> air.value.lid
        }
        air.update { Air(sighting.wear ?: it.wear, lid, isNearby = true) }
    }

    private suspend fun followLid(sighting: Sighting) {
        val model = sighting.modelId?.let(AirPodsModel::ofBroadcastId)
        val expected = state.value.chosen?.caseModel
        // Levels may come from any plausible model, but a popup for somebody else's case would be a nuisance.
        if (sighting.isVerified || expected == null || model == expected) {
            caseWatcher.onLid(sighting.lid, sighting.isVerified, sighting.rssi)?.let { _encounters.emit(it) }
            rememberLid()
        }
        if (model != null) learnModel(model, sighting)
    }

    private var savedLidOpenAt: Long? = null

    private suspend fun rememberLid() {
        val openAt = caseWatcher.lastOpenAt
        val saved = savedLidOpenAt
        if (openAt == saved || openAt != null && saved != null && openAt - saved < LID_SAVE_MILLIS) return
        savedLidOpenAt = openAt
        accessories.saveLidOpenAt(openAt)
    }

    private suspend fun learnModel(model: AirPodsModel, sighting: Sighting) {
        val current = state.value
        val isCredible = current.isConnected && sighting.rssi >= CaseWatcher.NEXT_TO_PHONE_RSSI
        // Where the control channel works, it has told already.
        if (!isCredible || current.model != null) return
        val learned = modelLearner.onSighting(model)
        if (learned != null && learned != current.chosen?.broadcastModel) accessories.learnFromBroadcast(learned)
    }

    /** From the scan Android runs on its own. The process may have been started just for this. */
    suspend fun onBackgroundBroadcasts(broadcasts: List<Broadcast>) = withContext(scope.coroutineContext.minusKey(Job)) {
        restored.await()
        broadcasts.forEach { onBroadcast(it) }
    }

    /** Address of the device whose connection started the app, or was reported to it last. */
    private var waker: String? = null

    /** Android reports a device that has just connected, before its audio is ready. */
    fun onDeviceConnected(address: String) = act { waker = address }

    private suspend fun followArrivals() {
        restored.await()
        state.map { it.isConnected }.distinctUntilChanged().collect { isConnected ->
            val wasWoken = waker != null && waker.equals(chosen.value?.address, ignoreCase = true)
            waker = null
            caseWatcher.onConnection(isConnected, wasWoken)?.let { _encounters.emit(it) }
        }
    }

    /** Shown, or deliberately not. The encounter will not come again. */
    fun settle(encounter: Encounter) = act { caseWatcher.settle(encounter) }

    /** Android listens for the case while the accessory is away. Once it is connected there is nothing left to announce. */
    private suspend fun waitForCase() {
        restored.await()
        combine(settings, state) { settings, current ->
            val isAway = (current.link as? LinkState.Idle)?.presence == Presence.AWAY
            val isWanted = settings.showsPopup && settings.hasFinishedSetup && current.chosen != null
            if (isWanted && isAway) CaseWait(current.chosen.caseModel?.broadcastId) else null
        }.distinctUntilChanged().collectLatest { wait ->
            // The state passes through intermediate steps, and Android blocks apps that restart scans too often.
            delay(CASE_WAIT_SETTLE_MILLIS)
            surroundings.waitForCase(wait)
        }
    }

    private suspend fun forgetOldBroadcasts() {
        while (true) {
            delay(10_000)
            book.expireBroadcasts()
            caseWatcher.expire()
            rememberLid()
            if (air.value.isNearby && clock.now() - lastSightingAt > NEARBY_MILLIS) air.value = Air()
        }
    }

    /** Tells whether somebody looks at the app right now. */
    fun watch() = watchers.update { it + 1 }

    fun unwatch() = watchers.update { it - 1 }

    // What the user asks for

    fun <T : Any> request(setting: Setting<T>, value: T) = act {
        if (!link.request(setting, value)) return@act
        if (setting == Setting.ModeCycle) {
            @Suppress("UNCHECKED_CAST") // the setting determines the type
            val cycle = value as Set<ListeningMode>
            preferences.update { it.copy(modeCycle = cycle) }
        }
    }

    /** Next mode of the user's cycle, counted from the last one asked for. */
    fun nextMode() = act {
        val current = link.session.value?.settings?.get(Setting.Mode).target
        link.request(Setting.Mode, ModeCycle.next(current, settings.value.effectiveModeCycle))
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = act { preferences.update(transform) }

    fun choose(address: String, name: String) = act {
        if (chosen.value?.address != address) forgetWhatWeKnow()
        accessories.choose(address, name)
    }

    fun forget() = act {
        forgetWhatWeKnow()
        accessories.forget()
    }

    private fun forgetWhatWeKnow() {
        book.clear()
        matcher.reset()
        caseWatcher.reset()
        modelLearner.reset()
        air.value = Air()
    }

    fun rename(name: String) = act {
        val address = chosen.value?.address ?: return@act
        val model = state.value.session?.information?.modelNumber ?: return@act
        if (!link.rename(name)) return@act
        accessories.learn(name, model, firmware = null)
        surroundings.renameInSystem(address, name)
    }

    private var connecting: Job? = null

    /** Asks Android to connect the accessory to this phone. */
    fun connect() = act {
        val address = chosen.value?.address ?: return@act
        link.resume()
        if (state.value.isConnected) return@act
        connecting?.cancel()
        connecting = scope.launch {
            attempt.value = ConnectAttempt.ASKING
            val accepted = surroundings.connect(address)
            val arrived = accepted && withTimeoutOrNull(CONNECT_MILLIS) { state.first { it.isConnected } } != null
            attempt.value = when {
                arrived -> ConnectAttempt.NONE
                accepted -> ConnectAttempt.NOT_REACHED
                else -> ConnectAttempt.NOT_ALLOWED
            }
        }
    }

    /** Disconnects the accessory from this phone entirely. */
    fun disconnect() = act {
        chosen.value?.address?.let { surroundings.disconnect(it) }
    }

    /** Closes only the control channel, for example to let another app use it. */
    fun pauseLink() = link.pause()

    fun retryLink() = link.resume()

    private fun act(block: suspend () -> Unit) {
        scope.launch { block() }
    }

    private companion object {
        const val PRACTICE_SAMPLES = 100
        const val SCAN_RETRY_MILLIS = 30_000L
        const val NEARBY_MILLIS = 30_000L

        const val LID_SAVE_MILLIS = 8_000L

        /** What is on disk may change while we compare. Then being a moment too early is better than waiting forever. */
        const val STORAGE_MILLIS = 3_000L
        const val CASE_WAIT_SETTLE_MILLIS = 1_500L

        /** Paging an unreachable accessory takes Android up to ten seconds. */
        const val CONNECT_MILLIS = 14_000L
    }
}
