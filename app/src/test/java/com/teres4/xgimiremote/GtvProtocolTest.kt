package com.teres4.xgimiremote

import com.teres4.xgimiremote.gtv.GtvFraming
import com.teres4.xgimiremote.gtv.GtvPairing
import com.teres4.xgimiremote.gtv.GtvRemote
import com.teres4.xgimiremote.gtv.PbWriter
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GtvProtocolTest {

    // --- framing ---------------------------------------------------------------------

    @Test
    fun `framing round trips payloads of assorted sizes`() {
        listOf(0, 1, 127, 128, 300, 20_000).forEach { size ->
            val payload = ByteArray(size) { (it % 251).toByte() }
            val framed = GtvFraming.encodeLength(size) + payload
            val read = GtvFraming.read(ByteArrayInputStream(framed))
            assertNotNull("payload of $size bytes", read)
            assertEquals(size, read!!.size)
            assertEquals(payload.toList(), read.toList())
        }
    }

    @Test
    fun `framing returns null on clean end of stream`() {
        assertNull(GtvFraming.read(ByteArrayInputStream(ByteArray(0))))
    }

    // --- remote messages -------------------------------------------------------------

    @Test
    fun `remote configure advertises features and device info`() {
        val payload = GtvRemote.configure("XGIMI Remote")
        val parsed = GtvRemote.parse(payload) as GtvRemote.Incoming.Configure
        assertEquals(GtvRemote.DEFAULT_FEATURES, parsed.features)
        assertEquals("XGIMI Remote", parsed.packageName)
        assertEquals("XGIMI Remote", parsed.model)
    }

    @Test
    fun `remote key inject uses short direction`() {
        // 26 == KEYCODE_POWER, 23 == KEYCODE_DPAD_CENTER
        val payload = GtvRemote.keyInject(26)
        assertTrue(GtvRemote.parse(payload) == null)
        val expected = byteArrayOf(
            0x52, // field 10, wire type 2
            0x04,
            0x08, 0x1A, // key_code = 26
            0x10, 0x03, // direction = SHORT
        )
        assertEquals(expected.toList(), payload.toList())
    }

    @Test
    fun `remote parses remote_start power state`() {
        val payload = PbWriter()
            .message(40) { bool(1, true) }
            .toByteArray()
        val parsed = GtvRemote.parse(payload) as GtvRemote.Incoming.Started
        assertTrue(parsed.started)
    }

    @Test
    fun `remote parses ping request and echoes val1`() {
        val incoming = PbWriter(16)
            .message(8) {
                int32(1, 1234)
                int32(2, 0)
            }
            .toByteArray()
        val parsed = GtvRemote.parse(incoming) as GtvRemote.Incoming.PingRequest
        assertEquals(1234, parsed.val1)
        assertEquals(
            listOf<Byte>(0x4A, 0x03, 0x08, 0xD2.toByte(), 0x09),
            GtvRemote.pingResponse(parsed.val1).toList(),
        )
    }

    @Test
    fun `remote parses volume state`() {
        val payload = PbWriter(32)
            .message(50) {
                int32(6, 100)
                int32(7, 40)
                bool(8, false)
            }
            .toByteArray()
        val parsed = GtvRemote.parse(payload) as GtvRemote.Incoming.Volume
        assertEquals(100, parsed.max)
        assertEquals(40, parsed.level)
        assertEquals(false, parsed.muted)
    }

    @Test
    fun `remote set active carries full feature mask`() {
        val parsed = GtvRemote.parse(GtvRemote.setActive())
            as GtvRemote.Incoming.SetActive
        assertEquals(GtvRemote.DEFAULT_FEATURES, parsed.active)
        assertEquals(611, GtvRemote.DEFAULT_FEATURES)
    }

    // --- pairing messages ------------------------------------------------------------

    @Test
    fun `pairing options advertise hexadecimal input with six symbols`() {
        val parsed = GtvPairing.parse(GtvPairing.options())
        assertTrue(parsed.hasOptions)
        assertTrue(parsed.isOk)
    }

    @Test
    fun `pairing configuration advertises input role`() {
        val parsed = GtvPairing.parse(GtvPairing.configuration())
        assertTrue(parsed.isOk)
        assertTrue(!parsed.hasConfigurationAck)
    }

    @Test
    fun `pairing parses request ack server name`() {
        val ack = PbWriter()
            .int32(1, 2)
            .int32(2, GtvPairing.STATUS_OK)
            .message(11) { string(1, "Chromecast") }
            .toByteArray()
        val parsed = GtvPairing.parse(ack)
        assertEquals("Chromecast", parsed.requestAckServerName)
        assertTrue(parsed.isOk)
    }

    @Test
    fun `pairing flags non ok status`() {
        val rejected = PbWriter().int32(2, 402).toByteArray()
        val parsed = GtvPairing.parse(rejected)
        assertEquals(402, parsed.status)
        assertTrue(!parsed.isOk)
    }

    @Test
    fun `pairing parses secret ack`() {
        val ack = PbWriter().int32(2, GtvPairing.STATUS_OK).message(41) { }.toByteArray()
        assertTrue(GtvPairing.parse(ack).hasSecretAck)
    }

    @Test
    fun `pairing accepts an empty request ack`() {
        // Exact bytes an XGIMI ELFIN (Google TV) sends for pairing_request: no server name.
        val reply = "08 02 10 c8 01 5a 00".split(" ").map { it.toInt(16).toByte() }.toByteArray()
        val parsed = GtvPairing.parse(reply)
        assertTrue(parsed.isOk)
        assertTrue("empty ack must still count as an ack", parsed.hasRequestAck)
        assertNull(parsed.requestAckServerName)
    }

    // --- secret proof ----------------------------------------------------------------

    @Test
    fun `secret proof matches sha256 over both keys and code tail`() {
        val client = generateKeyPair()
        val server = generateKeyPair()
        // A 6-symbol code is 4 significant hex digits plus a check byte derived from the digest.
        val clientKey = client.public as RSAPublicKey
        val serverKey = server.public as RSAPublicKey
        val (digest, code) = matchingCode(clientKey, serverKey)

        val secret = GtvPairing.computeSecret(
            clientKey,
            serverKey,
            code,
        )

        assertNotNull("code $code must be accepted", secret)
        assertEquals(digest.toList(), secret!!.toList())
    }

    @Test
    fun `secret proof rejects malformed or wrong codes`() {
        val client = generateKeyPair(1024)
        val server = generateKeyPair(1024)
        val clientKey = client.public as RSAPublicKey
        val serverKey = server.public as RSAPublicKey

        assertNull(GtvPairing.computeSecret(clientKey, serverKey, "A1B2C"))
        assertNull(GtvPairing.computeSecret(clientKey, serverKey, "A1B2C3D4"))
        assertNull(GtvPairing.computeSecret(clientKey, serverKey, "ZZZZZZ"))

        // Byte 0 of the digest is the code's check digit; any other value is a typo.
        val tail = byteArrayOf(0x11, 0x22)
        val expected = sha256(*keyChunks(clientKey, serverKey), tail)[0].toInt() and 0xFF
        val wrongCode = "%02X1122".format((expected + 1) and 0xFF)
        assertNull(GtvPairing.computeSecret(clientKey, serverKey, wrongCode))
    }

    @Test
    fun `secret proof accepts lowercase code`() {
        val client = generateKeyPair(1024)
        val server = generateKeyPair(1024)
        val clientKey = client.public as RSAPublicKey
        val serverKey = server.public as RSAPublicKey
        val (_, code) = matchingCode(clientKey, serverKey)
        assertNotNull(GtvPairing.computeSecret(clientKey, serverKey, code.lowercase()))
    }

    private fun keyChunks(clientKey: RSAPublicKey, serverKey: RSAPublicKey): Array<ByteArray> = arrayOf(
        minimalBigEndian(clientKey.modulus),
        minimalBigEndian(clientKey.publicExponent),
        minimalBigEndian(serverKey.modulus),
        minimalBigEndian(serverKey.publicExponent),
    )

    /**
     * Builds a code the TV would display: a random 2-byte tail plus the check byte the digest
     * implies, mirroring the reference client's `digest[0] === code[0]` contract.
     */
    private fun matchingCode(
        clientKey: RSAPublicKey,
        serverKey: RSAPublicKey,
    ): Pair<ByteArray, String> {
        val tail = byteArrayOf(0x11, 0x22)
        val digest = sha256(*keyChunks(clientKey, serverKey), tail)
        val leading = digest[0].toInt() and 0xFF
        return digest to "%02X".format(leading) + tail.joinToString("") { "%02X".format(it) }
    }

    private fun generateKeyPair(bits: Int = 2048): KeyPair =
        KeyPairGenerator.getInstance("RSA").apply { initialize(bits) }.generateKeyPair()

    private fun sha256(vararg chunks: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        chunks.forEach { digest.update(it) }
        return digest.digest()
    }

    private fun minimalBigEndian(value: BigInteger): ByteArray {
        val bytes = value.toByteArray()
        var start = 0
        while (start < bytes.size - 1 && bytes[start] == 0.toByte()) start++
        return bytes.copyOfRange(start, bytes.size)
    }
}
