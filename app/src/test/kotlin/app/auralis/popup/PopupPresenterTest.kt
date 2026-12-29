/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.content.getSystemService
import app.auralis.TestApplication
import app.auralis.data.AppSettings
import app.auralis.device.encounter.EncounterCause.CONNECTED
import app.auralis.device.encounter.EncounterCause.LID_OPENED
import app.auralis.device.link.Presence
import app.auralis.moveLid
import app.auralis.popup.Presentation.DROPPED
import app.auralis.popup.Presentation.NOTIFICATION
import app.auralis.popup.Presentation.NOT_NOW
import app.auralis.popup.Presentation.POPUP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PopupPresenterTest {
    // The decision

    private val ready = Situation(AppSettings(hasFinishedSetup = true), isCompanion = true)

    @Test
    fun `a companion app may open the popup, others have to notify`() {
        for (cause in listOf(LID_OPENED, CONNECTED)) {
            assertEquals(POPUP, present(cause, ready))
            assertEquals(NOTIFICATION, present(cause, ready.copy(isCompanion = false)))
            assertEquals(NOT_NOW, present(cause, ready.copy(isCompanion = false, canNotify = false)))
        }
        assertEquals("over its own screen every app may", POPUP, present(LID_OPENED, ready.copy(isCompanion = false, isAppVisible = true)))
    }

    @Test
    fun `nobody is disturbed who cannot see it or did not ask for it`() {
        assertEquals(NOT_NOW, present(LID_OPENED, ready.copy(isLocked = true)))
        assertEquals(NOT_NOW, present(LID_OPENED, ready.copy(isScreenOn = false)))
        assertEquals(NOT_NOW, present(LID_OPENED, ready.copy(settings = AppSettings())))
        val off = ready.settings.copy(showsPopup = false)
        assertEquals(NOT_NOW, present(LID_OPENED, ready.copy(settings = off)))
        assertEquals("the first switch rules the second", NOT_NOW, present(CONNECTED, ready.copy(settings = off)))
        val lidOnly = ready.settings.copy(showsPopupOnConnection = false)
        assertEquals(POPUP, present(LID_OPENED, ready.copy(settings = lidOnly)))
        assertEquals(NOT_NOW, present(CONNECTED, ready.copy(settings = lidOnly)))
        assertEquals("the app shows that anyway", NOT_NOW, present(CONNECTED, ready.copy(isAppVisible = true)))
    }

    @Test
    fun `there is never a second popup, and none during a call`() {
        assertEquals(DROPPED, present(LID_OPENED, ready.copy(isPopupVisible = true)))
        assertEquals(DROPPED, present(LID_OPENED, ready.copy(isInCall = true)))
    }

    // The whole way from the broadcast to the screen

    private val app = TestApplication.current
    private val notifications = shadowOf(app.getSystemService<NotificationManager>())
    private val popups = mutableListOf<Intent>()

    private fun collectPopups(): List<Intent> {
        while (true) {
            val started = shadowOf(app).nextStartedActivity ?: return popups
            if (started.component?.className == CasePopupActivity::class.java.name) popups += started
        }
    }

    private fun caseNotification() = notifications.allNotifications.find { it.channelId == "case" }

    private fun setUp(isCompanion: Boolean = true) {
        if (isCompanion) {
            shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, true)
            shadowOf(app.getSystemService<CompanionDeviceManager>()).addAssociation(TestApplication.ADDRESS)
        }
        app.graph.engine.updateSettings { it.copy(hasFinishedSetup = true) }
        app.graph.engine.choose(TestApplication.ADDRESS, "Test AirPods")
        app.graph.engine.watch()
        app.advance(60_000)
    }

    @Test
    fun `a companion app opens the popup, and notices when Android silently refuses`() {
        setUp()
        app.moveLid(isOpen = true)
        val popup = collectPopups().single()
        assertEquals(LID_OPENED.name, popup.getStringExtra("cause"))
        assertNull(caseNotification())
        // Robolectric only records the start, just like Android when it blocks one.
        app.advance(3_000)
        assertNotNull(caseNotification())
        assertEquals("one popup is enough", 1, collectPopups().size)
    }

    @Test
    fun `without the entitlement a notification stands in`() {
        setUp(isCompanion = false)
        app.moveLid(isOpen = true)
        assertTrue(collectPopups().isEmpty())
        val notification = caseNotification()!!
        assertEquals("Test AirPods", shadowOf(notification).contentTitle)
        assertEquals("L 90 %  ·  R 80 %  ·  Case 60 %", shadowOf(notification).contentText)
        assertEquals("as careful as the popup", "A case of this model opened nearby", notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        assertNotNull("tapping it opens the popup", notification.contentIntent)
    }

    @Test
    fun `it can be switched off, with immediate effect`() {
        setUp(isCompanion = false)
        app.graph.engine.updateSettings { it.copy(showsPopup = false) }
        app.advance()
        app.moveLid(isOpen = true)
        assertNull(caseNotification())
        app.graph.engine.updateSettings { it.copy(showsPopup = true) }
        app.advance(1_000)
        app.moveLid(isOpen = true)
        assertNotNull(caseNotification())
    }

    @Test
    fun `a locked phone waits for its owner`() {
        setUp(isCompanion = false)
        val keyguard = shadowOf(app.getSystemService<KeyguardManager>())
        keyguard.setKeyguardLocked(true)
        app.moveLid(isOpen = true)
        assertNull(caseNotification())
        keyguard.setKeyguardLocked(false)
        app.advance(4_000)
        app.moveLid(isOpen = true)
        assertNotNull("the case is still open", caseNotification())
    }

    @Test
    fun `with the screen off nothing happens`() {
        setUp(isCompanion = false)
        @Suppress("DEPRECATION")
        shadowOf(app.getSystemService<PowerManager>()).setIsInteractive(false)
        app.moveLid(isOpen = true)
        app.surroundings.presence.value = Presence.HERE
        app.advance(3_000)
        assertNull(caseNotification())
    }

    @Test
    fun `an open case is announced once, and again after it was closed`() {
        setUp(isCompanion = false)
        app.moveLid(isOpen = true)
        val manager = app.getSystemService<NotificationManager>()!!
        assertNotNull(caseNotification())
        manager.cancelAll()
        repeat(10) {
            app.advance(3_000)
            app.moveLid(isOpen = true)
        }
        assertNull(caseNotification())
        app.advance(1_000)
        app.moveLid(isOpen = false)
        app.advance(1_000)
        app.moveLid(isOpen = true)
        assertNotNull(caseNotification())
    }

}
