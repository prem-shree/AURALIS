/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * The constructor signatures per Android version were collected by LibrePods, Copyright (C) 2025
 * LibrePods contributors, GPL-3.0-or-later. Reimplemented for Auralis, December 2026.
 */
package app.auralis.bluetooth.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.ParcelUuid
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.InvocationTargetException
import java.util.UUID

/** The part of [BluetoothSocket] the transport needs, so that tests can stand in for it. */
interface ClassicSocket : Closeable {
    /** Blocks until connected. */
    @Throws(IOException::class)
    fun connect()
    val input: InputStream
    val output: OutputStream
}

/** One way to create a socket. [name] ends up in the log. */
class SocketVariant(val name: String, val create: () -> ClassicSocket)

/** Ways to open a classic L2CAP channel to the accessory's control service, best first. */
object ClassicSockets {
    /** Fixed channel number of the control service. */
    const val CONTROL_PSM = 0x1001

    /** Service record that tells AirPods apart from other audio devices. */
    val CONTROL_SERVICE: UUID = UUID.fromString("74ec2172-0bad-4d01-8f77-997b2be0722a")

    private const val TYPE_L2CAP = BluetoothSocket.TYPE_L2CAP
    private val int = Int::class.javaPrimitiveType!!
    private val boolean = Boolean::class.javaPrimitiveType!!

    /**
     * Only variants whose method exists on this phone. The public `BluetoothSocketSettings` of
     * Android 17 is not among them: it is documented to accept channel numbers for LE only.
     */
    @SuppressLint("DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
    fun variants(device: BluetoothDevice, adapter: BluetoothAdapter): List<SocketVariant> {
        HiddenApi.isUnlocked
        val service = ParcelUuid(CONTROL_SERVICE)
        val constructor = listOf(
            arrayOf(BluetoothAdapter::class.java, BluetoothDevice::class.java, int, boolean, boolean, int, ParcelUuid::class.java) to
                arrayOf(adapter, device, TYPE_L2CAP, true, true, CONTROL_PSM, service),
            arrayOf(BluetoothDevice::class.java, int, boolean, boolean, int, ParcelUuid::class.java) to
                arrayOf<Any>(device, TYPE_L2CAP, true, true, CONTROL_PSM, service),
            arrayOf(BluetoothDevice::class.java, int, int, boolean, boolean, int, ParcelUuid::class.java) to
                arrayOf<Any>(device, TYPE_L2CAP, 1, true, true, CONTROL_PSM, service),
            arrayOf(int, int, boolean, boolean, BluetoothDevice::class.java, int, ParcelUuid::class.java) to
                arrayOf<Any>(TYPE_L2CAP, 1, true, true, device, CONTROL_PSM, service),
            arrayOf(int, boolean, boolean, BluetoothDevice::class.java, int, ParcelUuid::class.java) to
                arrayOf<Any>(TYPE_L2CAP, true, true, device, CONTROL_PSM, service),
        ).firstNotNullOfOrNull { (types, arguments) ->
            val found = runCatching { BluetoothSocket::class.java.getDeclaredConstructor(*types) }.getOrNull()
            found?.let { SocketVariant("secured") { wrap(it.apply { isAccessible = true }.newInstance(*arguments)) } }
        }
        val method = runCatching { BluetoothDevice::class.java.getDeclaredMethod("createInsecureL2capSocket", int) }.getOrNull()
            ?.let { SocketVariant("plain") { wrap(it.apply { isAccessible = true }.invoke(device, CONTROL_PSM)) } }
        return listOfNotNull(constructor, method)
    }

    private fun wrap(socket: Any?): ClassicSocket = SystemSocket(socket as BluetoothSocket)

    /** Unpacks what reflection wrapped, so that callers see the original problem. */
    internal fun unwrap(e: Exception): Throwable = if (e is InvocationTargetException) e.cause ?: e else e

    @SuppressLint("MissingPermission") // the transport maps SecurityException to a failure
    private class SystemSocket(private val socket: BluetoothSocket) : ClassicSocket {
        override fun connect() = socket.connect()
        override val input: InputStream get() = socket.inputStream
        override val output: OutputStream get() = socket.outputStream
        override fun close() = socket.close()
    }
}
