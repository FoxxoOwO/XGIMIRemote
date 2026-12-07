package com.teres4.xgimiremote.gtv

import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/**
 * Codec for the Android TV / Google TV *pairing* protocol (pairing port 6467).
 *
 * Wire format mirrors the official `pairingmessage.proto` of the Android TV Remote
 * Service: no message type / payload envelope, just named protobuf fields.
 */
internal object GtvPairing {

    const val STATUS_OK = 200

    private const val PROTOCOL_VERSION = 2

    private const val FIELD_PROTOCOL_VERSION = 1
    private const val FIELD_STATUS = 2
    private const val FIELD_PAIRING_REQUEST = 10
    private const val FIELD_PAIRING_REQUEST_ACK = 11
    private const val FIELD_OPTIONS = 20
    private const val FIELD_CONFIGURATION = 30
    private const val FIELD_CONFIGURATION_ACK = 31
    private const val FIELD_SECRET = 40
    private const val FIELD_SECRET_ACK = 41

    private const val ENCODING_TYPE_HEXADECIMAL = 3
    private const val SYMBOL_LENGTH = 6
    private const val ROLE_INPUT = 1

    const val SERVICE_NAME = "atvremote"

    /** Client → TV: ask to start pairing. */
    fun request(clientName: String, serviceName: String = SERVICE_NAME): ByteArray =
        PbWriter()
            .int32(FIELD_PROTOCOL_VERSION, PROTOCOL_VERSION)
            .int32(FIELD_STATUS, STATUS_OK)
            .message(FIELD_PAIRING_REQUEST) {
                string(1, serviceName)
                string(2, clientName)
            }
            .toByteArray()

    /** Client → TV: we want to be the input side, 6 hex digits entered by the user. */
    fun options(): ByteArray =
        PbWriter()
            .int32(FIELD_PROTOCOL_VERSION, PROTOCOL_VERSION)
            .int32(FIELD_STATUS, STATUS_OK)
            .message(FIELD_OPTIONS) {
                message(1) {
                    int32(1, ENCODING_TYPE_HEXADECIMAL)
                    int32(2, SYMBOL_LENGTH)
                }
                int32(3, ROLE_INPUT)
            }
            .toByteArray()

    /** Client → TV: confirm chosen encoding/role so the TV displays the code. */
    fun configuration(): ByteArray =
        PbWriter()
            .int32(FIELD_PROTOCOL_VERSION, PROTOCOL_VERSION)
            .int32(FIELD_STATUS, STATUS_OK)
            .message(FIELD_CONFIGURATION) {
                message(1) {
                    int32(1, ENCODING_TYPE_HEXADECIMAL)
                    int32(2, SYMBOL_LENGTH)
                }
                int32(2, ROLE_INPUT)
            }
            .toByteArray()

    /** Client → TV: prove knowledge of the displayed code. */
    fun secret(secret: ByteArray): ByteArray =
        PbWriter()
            .int32(FIELD_PROTOCOL_VERSION, PROTOCOL_VERSION)
            .int32(FIELD_STATUS, STATUS_OK)
            .message(FIELD_SECRET) { bytes(1, secret) }
            .toByteArray()

    data class Incoming(
        val status: Int,
        val protocolVersion: Int,
        val requestAckServerName: String?,
        val hasRequestAck: Boolean,
        val hasOptions: Boolean,
        val hasConfigurationAck: Boolean,
        val hasSecretAck: Boolean,
    ) {
        val isOk: Boolean get() = status == 0 || status == STATUS_OK
    }

    fun parse(payload: ByteArray): Incoming {
        val reader = PbReader(payload)
        var status = 0
        var protocolVersion = 0
        var serverName: String? = null
        var requestAck = false
        var options = false
        var configurationAck = false
        var secretAck = false
        while (!reader.atEnd) {
            val tag = reader.readTag()
            val wireType = PbWire.wireType(tag)
            when (PbWire.fieldNumber(tag)) {
                FIELD_PROTOCOL_VERSION -> protocolVersion = reader.readVarint().toInt()
                FIELD_STATUS -> status = reader.readVarint().toInt()
                FIELD_PAIRING_REQUEST_ACK -> {
                    requestAck = true
                    val nested = PbReader(reader.readBytes())
                    while (!nested.atEnd) {
                        val inner = nested.readTag()
                        if (PbWire.fieldNumber(inner) == 1) {
                            serverName = nested.readString()
                        } else {
                            nested.skip(PbWire.wireType(inner))
                        }
                    }
                }
                FIELD_OPTIONS -> {
                    reader.skip(wireType)
                    options = true
                }
                FIELD_CONFIGURATION_ACK -> {
                    reader.skip(wireType)
                    configurationAck = true
                }
                FIELD_SECRET_ACK -> {
                    reader.skip(wireType)
                    secretAck = true
                }
                else -> reader.skip(wireType)
            }
        }
        return Incoming(
            status = status,
            protocolVersion = protocolVersion,
            requestAckServerName = serverName,
            hasRequestAck = requestAck,
            hasOptions = options,
            hasConfigurationAck = configurationAck,
            hasSecretAck = secretAck,
        )
    }

    /**
     * SHA-256 over the four big-endian RSA components plus the alphanumeric part of the
     * code. Returns null when the code cannot be valid, exactly like the reference client
     * (the first byte of the digest must equal the two hex digits following the first two).
     */
    fun computeSecret(
        clientKey: RSAPublicKey,
        serverKey: RSAPublicKey,
        pairingCode: String,
    ): ByteArray? {
        val code = pairingCode.trim().uppercase()
        if (code.length != SYMBOL_LENGTH) return null
        if (!code.all { it in '0'..'9' || it in 'A'..'F' }) return null
        val leading = code.substring(0, 2).toIntOrNull(16) ?: return null
        val tail = hexToBytes(code.substring(2)) ?: return null

        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(minimalBigEndian(clientKey.modulus))
        digest.update(minimalBigEndian(clientKey.publicExponent))
        digest.update(minimalBigEndian(serverKey.modulus))
        digest.update(minimalBigEndian(serverKey.publicExponent))
        // Only the last two code bytes are hashed; the leading pair is the checksum the TV derives
        // from this digest, so including it here would never match.
        digest.update(tail)
        val secret = digest.digest()
        return if (secret[0].toInt() and 0xFF == leading) secret else null
    }

    /**
     * Big-endian bytes without sign padding; the reference implementation encodes the RSA
     * integers via bit_length, so a leading 0x00 (as [BigInteger.toByteArray] adds for
     * positive numbers with the high bit set) would break the digest.
     */
    private fun minimalBigEndian(value: BigInteger): ByteArray {
        val bytes = value.toByteArray()
        var start = 0
        while (start < bytes.size - 1 && bytes[start] == 0.toByte()) start++
        return bytes.copyOfRange(start, bytes.size)
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val value = hex.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            out[i] = value.toByte()
        }
        return out
    }
}
