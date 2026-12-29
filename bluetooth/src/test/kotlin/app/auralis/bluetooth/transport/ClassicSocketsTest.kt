/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.transport

import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric runs the genuine framework classes of each Android version, so this proves that the
 * hidden signatures exist there. It says nothing about what the native stack does with them.
 */
@RunWith(RobolectricTestRunner::class)
class ClassicSocketsTest {

    @Test
    @Config(sdk = [29, 31, 33, 34, 35, 36])
    fun `both ways to create the socket exist`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val adapter = context.getSystemService<BluetoothManager>()!!.adapter
        val variants = ClassicSockets.variants(adapter.getRemoteDevice("00:11:22:33:44:55"), adapter)
        assertEquals(listOf("secured", "plain"), variants.map { it.name })
        variants.forEach { it.create().close() }
    }
}
