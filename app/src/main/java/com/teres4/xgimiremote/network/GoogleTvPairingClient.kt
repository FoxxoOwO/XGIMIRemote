package com.teres4.xgimiremote.network

import android.util.Log
import com.teres4.xgimiremote.gtv.GtvFraming
import com.teres4.xgimiremote.gtv.GtvPairing
import com.teres4.xgimiremote.gtv.GtvTlsCredentials
import com.teres4.xgimiremote.model.GtvPairingException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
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

    @Volatile private var activeSocket: Socket? = null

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
        var socket: Socket? = null
        try {
            // Port 6467 is TLS from the first byte (checked against @kud/androidtv-remote).
            val ssl = connectWithRetry(host)
            socket = ssl
            activeSocket = ssl
            val input: InputStream = ssl.inputStream
            val output: OutputStream = ssl.outputStream

            GtvFraming.write(output, GtvPairing.request(clientName))
            // The ack is often empty on Google TV firmware, so presence of the field is enough.
            val ack = awaitMessage(input) { it.hasRequestAck }
            val serverName = ack.requestAckServerName ?: "Google TV"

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

            ssl.soTimeout = STEP_TIMEOUT_MS
            val clientKey = credentials.keyPair().public as java.security.interfaces.RSAPublicKey
            val serverKey = credentials.serverPublicKey(ssl)
                ?: return@withContext Result.failure(
                    GtvPairingException("Televize neposlala platný certifikát"),
                )
            val secret = GtvPairing.computeSecret(clientKey, serverKey, code)
                ?: return@withContext Result.failure(
                    GtvPairingException("Kód nesouhlasí, zkuste to znovu"),
                )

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

    /**
     * A dozing TV drops the SYN until it wakes, so retry like the reference client does.
     */
    private fun connectWithRetry(host: String): SSLSocket {
        var last: Throwable? = null
        repeat(MAX_CONNECT_ATTEMPTS) { attempt ->
            try {
                return credentials.openSocket(host, PAIRING_PORT, CONNECT_TIMEOUT_MS, STEP_TIMEOUT_MS)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                Log.i(TAG, "Připojení k $host selhalo (pokus ${attempt + 1}/$MAX_CONNECT_ATTEMPTS)", e)
                if (attempt < MAX_CONNECT_ATTEMPTS - 1) Thread.sleep(RETRY_DELAY_MS)
            }
        }
        throw GtvPairingException(
            "Nepodařilo se spojit s televizí na $host:$PAIRING_PORT. " +
                "Zkontrolujte, že je zapnutá a že má v nastavení zapnuté „Ovládání na dálku“.",
        ).apply { last?.let { initCause(it) } }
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
            Log.d(TAG, "< status=${message.status} v=${message.protocolVersion} ack=" +
                "${message.requestAckServerName} opt=${message.hasOptions} " +
                "cfg=${message.hasConfigurationAck} sec=${message.hasSecretAck}")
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
        const val MAX_CONNECT_ATTEMPTS = 5
        const val RETRY_DELAY_MS = 1_000L
    }
}
