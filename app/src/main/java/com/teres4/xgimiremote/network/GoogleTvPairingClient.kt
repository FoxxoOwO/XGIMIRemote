package com.teres4.xgimiremote.network

import android.util.Log
import com.teres4.xgimiremote.gtv.GtvFraming
import com.teres4.xgimiremote.gtv.GtvPairing
import com.teres4.xgimiremote.gtv.GtvTlsCredentials
import com.teres4.xgimiremote.model.GtvPairingException
import java.io.InputStream
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Performs the one-time pairing exchange with the Android TV Remote Service so that later
 * control connections are accepted without a PIN prompt.
 *
 * The flow (mirroring the official remote protocol):
 * 1. `pairing_request` → TV answers `pairing_request_ack`
 * 2. `options` (hexadecimal input, 6 symbols) → TV answers `options`
 * 3. `configuration` → TV answers `configuration_ack` and shows the code on screen
 * 4. `secret` = SHA-256 over both RSA keys + the code → TV answers `secret_ack`
 */
class GoogleTvPairingClient(private val credentials: GtvTlsCredentials) {

    data class Outcome(val serverName: String?)

    @Volatile private var activeSocket: SSLSocket? = null

    /** Aborts a running pairing attempt (e.g. the user closed the dialog). */
    fun cancel() {
        runCatching { activeSocket?.close() }
        activeSocket = null
    }

    /**
     * @param onCodeRequired suspends until the user typed the code shown on the TV;
     *   returning null aborts the attempt.
     */
    suspend fun pair(
        host: String,
        clientName: String,
        onCodeRequired: suspend () -> String?,
    ): Result<Outcome> = withContext(Dispatchers.IO) {
        var socket: SSLSocket? = null
        try {
            val ssl = credentials.openSocket(host, PAIRING_PORT, CONNECT_TIMEOUT_MS, STEP_TIMEOUT_MS)
            socket = ssl
            activeSocket = ssl
            val input = ssl.inputStream
            val output = ssl.outputStream

            GtvFraming.write(output, GtvPairing.request(clientName))
            val ack = awaitMessage(input) { it.requestAckServerName != null }
            val serverName = ack.requestAckServerName

            GtvFraming.write(output, GtvPairing.options())
            awaitMessage(input) { it.hasOptions }

            GtvFraming.write(output, GtvPairing.configuration())
            awaitMessage(input) { it.hasConfigurationAck }

            // The TV now displays the 6-symbol code; waiting for the user may take a while.
            ssl.soTimeout = 0
            val code = onCodeRequired()
                ?: return@withContext Result.failure(
                    GtvPairingException("Párování zrušeno"),
                )

            val clientKey = credentials.keyPair().public as java.security.interfaces.RSAPublicKey
            val serverKey = credentials.serverPublicKey(ssl)
                ?: return@withContext Result.failure(
                    GtvPairingException("Televize neposlala platný certifikát"),
                )
            val secret = GtvPairing.computeSecret(clientKey, serverKey, code)
                ?: return@withContext Result.failure(
                    GtvPairingException("Kód nesouhlasí, zkuste to znovu"),
                )

            ssl.soTimeout = STEP_TIMEOUT_MS
            GtvFraming.write(output, GtvPairing.secret(secret))
            awaitMessage(input) { it.hasSecretAck }

            Log.i(TAG, "Párování s $host dokončeno (${serverName ?: "neznámé zařízení"})")
            Result.success(Outcome(serverName))
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Párování s $host selhalo", e)
            Result.failure(e)
        } finally {
            activeSocket = null
            runCatching { socket?.close() }
        }
    }

    private fun awaitMessage(
        input: InputStream,
        predicate: (GtvPairing.Incoming) -> Boolean,
    ): GtvPairing.Incoming {
        var last: GtvPairing.Incoming? = null
        repeat(MAX_MESSAGES) {
            val payload = GtvFraming.read(input)
                ?: throw GtvPairingException("Televize ukončila spojení")
            val message = GtvPairing.parse(payload)
            last = message
            if (!message.isOk) {
                throw GtvPairingException(
                    "Televize odmítla párování (status ${message.status})",
                    message.status,
                )
            }
            if (predicate(message)) return message
        }
        throw GtvPairingException("Neočekávaná odpověď televize: $last")
    }

    private companion object {
        const val TAG = "GoogleTvPairingClient"
        const val PAIRING_PORT = 6467
        const val CONNECT_TIMEOUT_MS = 4_000
        const val STEP_TIMEOUT_MS = 10_000
        const val MAX_MESSAGES = 16
    }
}
