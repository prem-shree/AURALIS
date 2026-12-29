/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.transport

import android.bluetooth.BluetoothSocketException
import android.os.Build
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.device.session.AacpTransport
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.TransportException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.coroutines.resume

/**
 * Control channel over classic L2CAP.
 *
 * Blocking calls live on threads of their own. Cancelling or closing shuts the socket, which is the
 * only thing that makes a blocked Bluetooth call return.
 *
 * @param variants called for every attempt, because Bluetooth may have been restarted in between
 */
class L2capTransport(
    private val journal: Journal,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val connectTimeoutMillis: Long = 6_000,
    private val variants: () -> List<SocketVariant>,
) : AacpTransport {

    @Volatile
    private var socket: ClassicSocket? = null

    @Volatile
    private var isClosed = false

    private val frames = Channel<ByteArray>(Channel.UNLIMITED)

    override suspend fun open() {
        val available = variants()
        if (available.isEmpty()) {
            throw TransportException(LinkFailure.API_BLOCKED, "No usable socket API on this Android build")
        }
        var failure: TransportException? = null
        for (variant in available) {
            try {
                val connected = connect(variant)
                socket = connected
                // close() may have been called while the connection was being set up.
                if (isClosed) connected.closeQuietly()
                startReading(connected)
                journal.record(JournalCategory.SOCKET, "Channel open (${variant.name})")
                return
            } catch (e: TransportException) {
                journal.record(JournalCategory.SOCKET, "Channel not opened (${variant.name}): ${e.message}")
                failure = e
                // Another variant helps against a refusal, not against silence or a missing permission.
                if (e.failure != LinkFailure.STACK_REJECTED && e.failure != LinkFailure.API_BLOCKED) break
            }
        }
        throw checkNotNull(failure)
    }

    private suspend fun connect(variant: SocketVariant): ClassicSocket {
        val candidate = try {
            variant.create()
        } catch (e: Exception) {
            throw classify(ClassicSockets.unwrap(e), whenUnknown = LinkFailure.API_BLOCKED)
        }
        try {
            withTimeout(connectTimeoutMillis) { connectOnThread(candidate) }?.let { throw it }
        } catch (e: TimeoutCancellationException) {
            throw TransportException(LinkFailure.TIMED_OUT, "No connection within $connectTimeoutMillis ms", e)
        } catch (e: Throwable) {
            candidate.closeQuietly()
            throw e
        }
        return candidate
    }

    /** Null on success. Cancellation closes the socket, so the thread does not linger. */
    private suspend fun connectOnThread(candidate: ClassicSocket): TransportException? =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { candidate.closeQuietly() }
            thread(name = "auralis-connect", isDaemon = true) {
                val failure = try {
                    candidate.connect()
                    null
                } catch (e: Exception) {
                    classify(e, whenUnknown = LinkFailure.STACK_REJECTED)
                }
                continuation.resume(failure)
            }
        }

    private fun startReading(source: ClassicSocket) {
        thread(name = "auralis-receive", isDaemon = true) {
            // The stack hands out one frame per read as long as the buffer can hold it.
            val buffer = ByteArray(BUFFER_SIZE)
            try {
                val input = source.input
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) frames.trySend(buffer.copyOf(count))
                }
            } catch (e: Exception) {
                // Some Android builds fail with unchecked exceptions when a socket dies mid-read.
                if (!isClosed) journal.record(JournalCategory.SOCKET, "Channel lost: ${e.message}")
            } finally {
                frames.close()
            }
        }
    }

    override suspend fun send(frame: ByteArray) {
        val target = socket ?: throw TransportException(LinkFailure.DROPPED, "The channel is not open")
        try {
            withContext(io) {
                target.output.write(frame)
                target.output.flush()
            }
        } catch (e: IOException) {
            throw TransportException(LinkFailure.DROPPED, e.message ?: "Write failed", e)
        } catch (e: NullPointerException) {
            // The system socket loses its stream when it is closed from the other side.
            throw TransportException(LinkFailure.DROPPED, "The channel was closed", e)
        }
    }

    override suspend fun receive(): ByteArray? = frames.receiveCatching().getOrNull()

    override fun close() {
        isClosed = true
        frames.close()
        socket?.closeQuietly()
    }

    private fun ClassicSocket.closeQuietly() {
        try {
            close()
        } catch (_: Exception) {
            // Nothing left to release.
        }
    }

    private fun classify(e: Throwable, whenUnknown: LinkFailure): TransportException {
        val failure = if (e is SecurityException) LinkFailure.PERMISSION_MISSING else whenUnknown
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && e is BluetoothSocketException) {
            " (code ${e.errorCode})"
        } else {
            ""
        }
        return TransportException(failure, "${e.javaClass.simpleName}: ${e.message}$code", e)
    }

    private companion object {
        /** Far above the largest message seen (sensor directories of about 1.2 kB). */
        const val BUFFER_SIZE = 8_192
    }
}
