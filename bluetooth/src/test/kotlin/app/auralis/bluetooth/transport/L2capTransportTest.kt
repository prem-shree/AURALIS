/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.transport

import app.auralis.device.diagnostics.Journal
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.TransportException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue

/** Real threads against a socket that behaves like Android's, minus the radio. */
@RunWith(RobolectricTestRunner::class)
class L2capTransportTest {

    private class FakeSocket(val onConnect: () -> Unit = {}) : ClassicSocket {
        val inbound = LinkedBlockingQueue<ByteArray>()
        val sent = ByteArrayOutputStream()
        val closed = CountDownLatch(1)
        private val end = ByteArray(0)

        override fun connect() = onConnect()

        override val input = object : InputStream() {
            override fun read(): Int = throw UnsupportedOperationException("frames are read as a whole")
            override fun read(buffer: ByteArray): Int {
                val frame = inbound.take()
                if (frame === end) throw IOException("bt socket closed, read return: -1")
                frame.copyInto(buffer)
                return frame.size
            }
        }
        override val output get() = sent

        override fun close() {
            closed.countDown()
            inbound.put(end)
        }
    }

    private fun transport(vararg sockets: FakeSocket, timeout: Long = 2_000) =
        L2capTransport(Journal.None, connectTimeoutMillis = timeout) {
            sockets.mapIndexed { index, socket -> SocketVariant("variant $index") { socket } }
        }

    private suspend fun L2capTransport.expectFailure(): LinkFailure = try {
        open()
        throw AssertionError("open() should have failed")
    } catch (e: TransportException) {
        e.failure
    }

    @Test
    fun `frames keep their boundaries in both directions`() = runBlocking {
        val socket = FakeSocket()
        val transport = transport(socket)
        transport.open()
        socket.inbound.put(byteArrayOf(1, 2, 3))
        socket.inbound.put(byteArrayOf(4))
        assertArrayEquals(byteArrayOf(1, 2, 3), transport.receive())
        assertArrayEquals(byteArrayOf(4), transport.receive())
        transport.send(byteArrayOf(9, 8))
        assertArrayEquals(byteArrayOf(9, 8), socket.sent.toByteArray())
        transport.close()
    }

    @Test
    fun `a refused variant is followed by the next one`() = runBlocking {
        val refused = FakeSocket { throw IOException("read failed, socket might closed or timeout, read ret: -1") }
        val working = FakeSocket()
        val transport = transport(refused, working)
        transport.open()
        assertTrue("the failed socket is released", refused.closed.count == 0L)
        transport.send(byteArrayOf(1))
        assertEquals(1, working.sent.size())
        transport.close()
    }

    @Test
    fun `when all variants are refused the stack is to blame`() = runBlocking {
        val refusal = { throw IOException("read failed, socket might closed or timeout, read ret: -1") }
        assertEquals(LinkFailure.STACK_REJECTED, transport(FakeSocket(refusal), FakeSocket(refusal)).expectFailure())
    }

    @Test
    fun `a missing permission is named and not retried with another variant`() = runBlocking {
        val second = FakeSocket { fail("must not be tried") }
        val failure = transport(FakeSocket { throw SecurityException("need BLUETOOTH_CONNECT") }, second).expectFailure()
        assertEquals(LinkFailure.PERMISSION_MISSING, failure)
    }

    @Test
    fun `without any usable method the API is to blame`() = runBlocking {
        assertEquals(LinkFailure.API_BLOCKED, transport().expectFailure())
        val broken = L2capTransport(Journal.None) { listOf(SocketVariant("broken") { throw NoSuchMethodException() }) }
        assertEquals(LinkFailure.API_BLOCKED, broken.expectFailure())
    }

    @Test
    fun `a connect call that hangs is abandoned and its socket closed`() = runBlocking {
        lateinit var socket: FakeSocket
        socket = FakeSocket { socket.closed.await() }
        assertEquals(LinkFailure.TIMED_OUT, transport(socket, timeout = 100).expectFailure())
        assertEquals(0L, socket.closed.count)
    }

    @Test
    fun `cancelling while connecting closes the socket`() = runBlocking {
        lateinit var socket: FakeSocket
        socket = FakeSocket { socket.closed.await() }
        val job = launch { transport(socket).open() }
        delay(50)
        withTimeout(1_000) { job.cancelAndJoin() }
        assertEquals(0L, socket.closed.count)
    }

    @Test
    fun `closing wakes a pending receive`() = runBlocking {
        val transport = transport(FakeSocket())
        transport.open()
        val pending = async { transport.receive() }
        delay(50)
        transport.close()
        assertNull(withTimeout(1_000) { pending.await() })
    }

    @Test
    fun `losing the accessory ends the stream after the last frame`() = runBlocking {
        val socket = FakeSocket()
        val transport = transport(socket)
        transport.open()
        socket.inbound.put(byteArrayOf(1))
        socket.close()
        assertArrayEquals(byteArrayOf(1), transport.receive())
        assertNull(withTimeout(1_000) { transport.receive() })
    }

    @Test
    fun `an unchecked exception from the system socket ends the stream, not the app`() = runBlocking {
        val broken = object : ClassicSocket {
            override fun connect() = Unit
            override val input = object : InputStream() {
                override fun read(): Int = throw NullPointerException("mSocketIS")
                override fun read(buffer: ByteArray): Int = read()
            }
            override val output get() = throw NullPointerException("mSocketOS")
            override fun close() = throw IllegalStateException("already closed")
        }
        val transport = L2capTransport(Journal.None) { listOf(SocketVariant("broken") { broken }) }
        transport.open()
        assertNull(withTimeout(1_000) { transport.receive() })
        try {
            transport.send(byteArrayOf(1))
            fail("should have failed")
        } catch (e: TransportException) {
            assertEquals(LinkFailure.DROPPED, e.failure)
        }
        transport.close()
    }

    @Test
    fun `sending without a channel fails cleanly`() = runBlocking {
        try {
            transport(FakeSocket()).send(byteArrayOf(1))
            fail("should have failed")
        } catch (e: TransportException) {
            assertEquals(LinkFailure.DROPPED, e.failure)
        }
    }
}
