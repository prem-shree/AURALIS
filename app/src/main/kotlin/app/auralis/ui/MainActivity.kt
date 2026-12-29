/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.auralis.R
import app.auralis.data.AppSettings
import app.auralis.data.ThemeChoice
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.graph
import app.auralis.popup.CasePopupActivity
import app.auralis.protocol.setting.Setting
import app.auralis.ui.common.LocalClock
import app.auralis.ui.diagnostics.ReportAction
import app.auralis.ui.setup.SetupScreen
import java.io.IOException

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels { viewModelFactory { initializer { MainViewModel(application) } } }

    private var wasBluetoothDenied by mutableStateOf(false)

    private val bluetoothPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        wasBluetoothDenied = granted.values.any { !it }
        model.refresh()
    }

    private val phonePermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.isNotEmpty() && granted.values.all { it }) model.change { it.copy(answersCallsByGesture = true) }
        else show(R.string.gestures_denied)
        model.refresh()
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) openNotificationSettings()
        model.refresh()
    }

    private val companionConfirmation = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        model.onCompanionResult(result.resultCode)
    }

    private val bluetoothSwitch = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.refresh() }

    private val reportFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> uri?.let(::saveReport) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val ui by model.ui.collectAsStateWithLifecycle()
            val isDark = when (ui.settings.theme) {
                ThemeChoice.SYSTEM -> isSystemInDarkTheme()
                ThemeChoice.LIGHT -> false
                ThemeChoice.DARK -> true
            }
            LaunchedEffect(isDark) { followTheme(isDark) }
            LifecycleStartEffect(Unit) {
                model.setWatching(true)
                graph.screens.isAppVisible = true
                onStopOrDispose {
                    graph.screens.isAppVisible = false
                    model.setWatching(false)
                }
            }
            LifecycleResumeEffect(Unit) {
                model.refresh()
                onPauseOrDispose {}
            }
            AuralisTheme(isDark, ui.settings.usesWallpaperColors, ui.settings.hasHaptics) {
                CompositionLocalProvider(LocalClock provides graph.clock) { Content(ui) }
            }
        }
    }

    @Composable
    private fun Content(ui: UiState) {
        val start by model.start.collectAsStateWithLifecycle()
        val paired by model.paired.collectAsStateWithLifecycle()
        // Finishing the setup must not wait for storage, and must not flash back either.
        var hasFinished by rememberSaveable { mutableStateOf(false) }
        Box(Modifier.fillMaxSize().background(AuralisTheme.colors.background)) {
            when {
                start == Start.MAIN || hasFinished -> MainContent(
                    ui = ui,
                    live = LiveData(
                        practice = { model.practice.collectAsStateWithLifecycle().value },
                        statistics = { model.statistics.collectAsStateWithLifecycle().value },
                        log = { model.log.collectAsStateWithLifecycle().value },
                    ),
                    paired = paired,
                    actionsFor = ::ActivityActions,
                    onChoose = model::choose,
                    onReport = ::handOver,
                    onClearLog = model::clearLog,
                )

                start == Start.SETUP -> SetupScreen(
                    ui = ui,
                    paired = paired,
                    wasPermissionDenied = wasBluetoothDenied,
                    onAsk = ::ask,
                    onChoose = model::choose,
                    onFinish = {
                        hasFinished = true
                        model.change { it.copy(hasFinishedSetup = true) }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                )
            }
        }
    }

    private fun followTheme(isDark: Boolean) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (isDark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
        enableEdgeToEdge(style, style)
    }

    /** Hands requests from the screens to the engine, and to Android where only Android can help. */
    private inner class ActivityActions(private val navigator: Navigator) : Actions {
        override fun <T : Any> request(setting: Setting<T>, value: T) = model.request(setting, value)
        override fun change(transform: (AppSettings) -> AppSettings) = model.change(transform)
        override fun connect() = model.connect()
        override fun disconnect() = model.disconnect()
        override fun retryLink() = model.retryLink()
        override fun pauseLink() = model.pauseLink()
        override fun rename(name: String) = model.rename(name)
        override fun forget() = model.forget()
        override fun startPractice() = model.startPractice()
        override fun stopPractice() = model.stopPractice()
        override fun ask(request: SystemRequest) = this@MainActivity.ask(request)
        override fun showPopup() = startActivity(CasePopupActivity.onRequest(this@MainActivity))
        override fun open(destination: Route) = navigator.open(destination)
    }

    private fun ask(request: SystemRequest) {
        when (request) {
            SystemRequest.BLUETOOTH_PERMISSION -> {
                // Android stops asking after two refusals; from then on only the settings help.
                if (wasBluetoothDenied && graph.bluetooth.scanPermissions.none(::shouldShowRequestPermissionRationale)) openAppSettings()
                else bluetoothPermission.launch(graph.bluetooth.scanPermissions.toTypedArray())
            }

            SystemRequest.PHONE_PERMISSION -> phonePermission.launch(graph.calls.permissions.toTypedArray())
            SystemRequest.NOTIFICATION_PERMISSION ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else openNotificationSettings()

            SystemRequest.TURN_ON_BLUETOOTH -> turnOnBluetooth()
            SystemRequest.BLUETOOTH_SETTINGS -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            SystemRequest.APP_SETTINGS -> openAppSettings()
            SystemRequest.COMPANION -> model.registerAsCompanion(
                onConfirm = { companionConfirmation.launch(IntentSenderRequest.Builder(it).build()) },
                onFailure = { show(R.string.companion_failed) },
            )
        }
    }

    @SuppressLint("MissingPermission") // without the permission the settings open instead
    private fun turnOnBluetooth() {
        if (graph.bluetooth.canConnect) bluetoothSwitch.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        else open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    private fun openAppSettings() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    private fun openNotificationSettings() = open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    private fun open(intent: Intent) = try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }

    // Reports leave the app only through these, always started by the user.

    private fun handOver(action: ReportAction) {
        when (action) {
            ReportAction.COPY -> {
                getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), model.report()))
                // Newer versions of Android confirm it themselves.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) show(R.string.log_copied)
            }

            ReportAction.SHARE -> open(
                Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, model.report()), null),
            )

            ReportAction.SAVE -> reportFile.launch("auralis-report.txt")
        }
    }

    private fun saveReport(target: Uri) {
        val isSaved = try {
            contentResolver.openOutputStream(target)?.bufferedWriter()?.use { it.write(model.report()) } != null
        } catch (_: IOException) {
            false
        }
        show(if (isSaved) R.string.log_saved else R.string.log_save_failed)
    }

    private fun show(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
