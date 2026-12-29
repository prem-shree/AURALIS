/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.transport

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Has to run on a real Android runtime, because only that enforces the restriction on hidden
 * methods: `./gradlew :bluetooth:connectedDebugAndroidTest`. No AirPods needed.
 */
class HiddenApiOnDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun hiddenBluetoothMethodsAreReachable() {
        val before = runCatching { BluetoothDevice::class.java.getDeclaredMethod("createInsecureL2capSocket", Int::class.javaPrimitiveType) }
        Log.i("AuralisTest", "API ${Build.VERSION.SDK_INT}: reachable without unlocking: ${before.isSuccess}")
        assertTrue("the runtime accepted the exemption", HiddenApi.isUnlocked)
        BluetoothDevice::class.java.getMethod("isConnected")
        BluetoothA2dp::class.java.getMethod("connect", BluetoothDevice::class.java)

        val adapter = checkNotNull(context.getSystemService(BluetoothManager::class.java).adapter)
        val variants = ClassicSockets.variants(adapter.getRemoteDevice("00:11:22:33:44:55"), adapter)
        assertEquals(listOf("secured", "plain"), variants.map { it.name })
        variants.forEach { it.create().close() }
    }
}
