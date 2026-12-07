package com.teres4.xgimiremote

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.teres4.xgimiremote.gtv.GtvFraming
import com.teres4.xgimiremote.gtv.GtvPairing
import com.teres4.xgimiremote.gtv.GtvTlsCredentials
import com.teres4.xgimiremote.network.GoogleTvNsdDiscovery
import com.teres4.xgimiremote.network.GoogleTvPairingClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetSocketAddress
import java.net.Socket

/**
 * On-device check that TCP + TLS + framing really reach a projector.
 * Run: ./gradlew :app:connectedDebugAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.class=com.teres4.xgimiremote.GtvPairingDiagnosticsTest
 */
@RunWith(AndroidJUnit4::class)
class GtvPairingDiagnosticsTest {

    private fun host(): String =
        InstrumentationRegistry.getArguments().getString("gtvHost") ?: "192.168.0.128"

    @Test
    fun probeTcpTargets() {
        listOf(host() to 6467, host() to 6466, "192.168.0.1" to 80, "192.168.0.1" to 443).forEach { (h, p) ->
            val started = System.currentTimeMillis()
            val result = runCatching {
                Socket().use { it.connect(InetSocketAddress(h, p), 4000) }
            }
            Log.i("GtvDiagnostics", "tcp $h:$p ok=${result.isSuccess} ms=${System.currentTimeMillis() - started} err=${result.exceptionOrNull()?.message}")
        }
    }

    @Test
    fun discoveryFindsProjector() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val found = GoogleTvNsdDiscovery(context).discover()
        Log.i("GtvDiagnostics", "mdns found=${found.size} ${found.joinToString { "${it.deviceName}@${it.ip}" }}")
        assertNotNull(found)
    }

    @Test
    fun pairingReachesCodePrompt() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val client = GoogleTvPairingClient(GtvTlsCredentials(context))
        var reached = false
        val outcome = client.pair(host(), "XGIMI Remote") {
            reached = true
            Log.i("GtvDiagnostics", "awaiting code from TV")
            null
        }
        Log.i("GtvDiagnostics", "pair result=$outcome reachedCodePrompt=$reached")
        assertTrue("pairing stopped before the code prompt", reached)
    }

    @Test
    fun pairingRequestIsAcknowledged() {
        val target = host()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val credentials = GtvTlsCredentials(context)

        val socket = credentials.openSocket(target, 6467, 5_000, 10_000)
        try {
            Log.i("GtvDiagnostics", "TLS ok: ${socket.session.protocol} localCerts=${socket.session.localCertificates?.size}")
            GtvFraming.write(socket.outputStream, GtvPairing.request("XGIMI Remote"))
            val reply = GtvFraming.read(socket.inputStream)
            Log.i("GtvDiagnostics", "reply=${reply?.joinToString(" ") { "%02x".format(it) }}")
            assertNotNull("TV neodpověděla", reply)
        } finally {
            runCatching { socket.close() }
        }
    }
}
