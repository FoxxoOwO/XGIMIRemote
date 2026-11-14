package com.teres4.xgimiremote.network

import android.util.Log
import com.teres4.xgimiremote.gtv.GtvFraming
import com.teres4.xgimiremote.gtv.GtvRemote
import com.teres4.xgimiremote.gtv.GtvTlsCredentials
import com.teres4.xgimiremote.model.GtvNeedsPairingException
import com.teres4.xgimiremote.model.GtvState
import com.teres4.xgimiremote.model.GtvStatus
import java.io.IOException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Talks to the Android TV Remote Service control port (TLS, port 6466).
 *
 * Unlike ADB this is an official, always-on interface: it needs one pairing (see
 * [GoogleTvPairingClient]) and afterwards accepts key injection without debug being enabled.
 * The TV closes idle connections after ~15 s, so sessions are opened on demand and kept for
 * a short idle window to make repeated presses cheap.
 */
class GoogleTvRemoteClient(
    private val credentials: GtvTlsCredentials,
    private val clientName: String = "XGIMI Remote",
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _state = MutableStateFlow(GtvState())
    val state: StateFlow<GtvState> = _state.asStateFlow()

    @Volatile private var session: Session? = null

    /** Sends a single key press (SHORT direction) and returns whether the TV accepted it. */
    suspend fun sendKey(host: String, keyCode: Int): Result<Unit> = withContext(Dispatchers.IO) {
        val target = ensureSession(host).getOrElse { return@withContext Result.failure(it) }
        runCatching { target.send(GtvRemote.keyInject(keyCode)) }
            .onFailure { handleFailure(host, target, it) }
    }

    /** Launches an app by deeplink (e.g. `https://www.netflix.com/title/`). */
    suspend fun launchApp(host: String, appLink: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val target = ensureSession(host).getOrElse { return@withContext Result.failure(it) }
            runCatching { target.send(GtvRemote.appLink(appLink)) }
                .onFailure { handleFailure(host, target, it) }
        }

    /**
     * Connects just long enough to learn whether the TV is awake.
     * @return true when the service reports the device as started, null when unknown.
     */
    suspend fun probePower(host: String): Result<Boolean?> = withContext(Dispatchers.IO) {
        val target = ensureSession(host).getOrElse { return@withContext Result.failure(it) }
        val started = withTimeoutOrNull(PROBE_TIMEOUT_MS) { target.started.await() }
        Result.success(started ?: target.isOn)
    }

    fun disconnect() {
        val current = session
        session = null
        current?.close()
        _state.update { it.copy(status = GtvStatus.IDLE) }
    }

    fun close() {
        disconnect()
        scope.cancel()
    }

    private fun handleFailure(host: String, failed: Session, error: Throwable) {
        Log.w(TAG, "Google TV spojení selhalo, zkusím znovu", error)
        if (session === failed) session = null
        failed.close()
        _state.update {
            it.copy(
                status = if (error is GtvNeedsPairingException) GtvStatus.NEEDS_PAIRING else GtvStatus.ERROR,
                error = error.message,
            )
        }
    }

    private suspend fun ensureSession(host: String): Result<Session> = mutex.withLock {
        val existing = session
        if (existing != null && existing.host == host && existing.isUsable) {
            return Result.success(existing)
        }
        existing?.close()
        session = null
        _state.update { it.copy(status = GtvStatus.CONNECTING, error = null) }

        val socket = try {
            credentials.openSocket(host, REMOTE_PORT, CONNECT_TIMEOUT_MS, SOCKET_TIMEOUT_MS)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val mapped = if (e is SSLException) {
                GtvNeedsPairingException("Televize nezná tento telefon – nejprve jej spárujte")
            } else {
                e
            }
            _state.update {
                it.copy(
                    status = if (mapped is GtvNeedsPairingException) {
                        GtvStatus.NEEDS_PAIRING
                    } else {
                        GtvStatus.ERROR
                    },
                    error = mapped.message,
                )
            }
            return Result.failure(mapped)
        }

        val created = Session(host, socket)
        session = created
        val ready = withTimeoutOrNull(HANDSHAKE_TIMEOUT_MS) { created.ready.await() } != null
        if (!ready) {
            created.close()
            session = null
            val error = IOException("Google TV neodpověděla na handshake")
            _state.update { it.copy(status = GtvStatus.ERROR, error = error.message) }
            return Result.failure(error)
        }
        Result.success(created)
    }

    private inner class Session(val host: String, private val socket: SSLSocket) {

        private val output = socket.outputStream
        private val input = socket.inputStream
        private val writeLock = Any()

        val ready = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Boolean>()

        @Volatile var isOn: Boolean? = null
        @Volatile private var closed = false
        @Volatile private var lastActivityAt = System.currentTimeMillis()

        val isUsable: Boolean
            get() = !closed

        private val reader: Job = scope.launch { readLoop() }
        private val watchdog: Job = scope.launch { watchIdle() }

        fun send(payload: ByteArray) {
            synchronized(writeLock) {
                if (closed) throw IOException("Spojení s Google TV je uzavřené")
                GtvFraming.write(output, payload)
                lastActivityAt = System.currentTimeMillis()
            }
        }

        fun close() {
            closed = true
            reader.cancel()
            watchdog.cancel()
            runCatching { socket.close() }
            _state.update { it.copy(status = GtvStatus.IDLE) }
        }

        private suspend fun watchIdle() {
            while (scope.isActive && !closed) {
                delay(IDLE_CHECK_MS)
                if (System.currentTimeMillis() - lastActivityAt > IDLE_TIMEOUT_MS) {
                    close()
                    if (session === this) session = null
                    return
                }
            }
        }

        private fun readLoop() {
            try {
                while (!closed) {
                    val payload = GtvFraming.read(input) ?: break
                    lastActivityAt = System.currentTimeMillis()
                    handle(GtvRemote.parse(payload))
                }
            } catch (e: Throwable) {
                if (!closed) Log.d(TAG, "Google TV stream ukončen: ${e.message}")
            } finally {
                closed = true
                ready.complete(Unit)
                if (session === this) {
                    session = null
                    _state.update { it.copy(status = GtvStatus.IDLE) }
                }
                runCatching { socket.close() }
            }
        }

        private fun handle(message: GtvRemote.Incoming?) {
            when (message) {
                is GtvRemote.Incoming.Configure -> {
                    send(GtvRemote.configure(GtvRemote.DEFAULT_FEATURES, clientName))
                    _state.update {
                        it.copy(
                            status = GtvStatus.CONNECTED,
                            deviceName = message.packageName ?: it.deviceName,
                            model = message.model ?: message.vendor ?: it.model,
                            features = message.features,
                            error = null,
                        )
                    }
                }
                is GtvRemote.Incoming.SetActive -> {
                    send(GtvRemote.setActive(GtvRemote.DEFAULT_FEATURES))
                    ready.complete(Unit)
                }
                is GtvRemote.Incoming.PingRequest -> send(GtvRemote.pingResponse(message.val1))
                is GtvRemote.Incoming.Started -> {
                    isOn = message.started
                    started.complete(message.started)
                    ready.complete(Unit)
                    _state.update { it.copy(isOn = message.started, status = GtvStatus.CONNECTED) }
                }
                is GtvRemote.Incoming.Volume -> Unit
                is GtvRemote.Incoming.Error -> {
                    Log.w(TAG, "Google TV ohlásila chybu")
                    close()
                }
                else -> Unit
            }
        }
    }

    private companion object {
        const val TAG = "GoogleTvRemoteClient"
        const val REMOTE_PORT = 6466
        const val CONNECT_TIMEOUT_MS = 3_000
        const val SOCKET_TIMEOUT_MS = 15_000
        const val HANDSHAKE_TIMEOUT_MS = 3_000L
        const val PROBE_TIMEOUT_MS = 2_500L
        const val IDLE_TIMEOUT_MS = 12_000L
        const val IDLE_CHECK_MS = 3_000L
    }
}
