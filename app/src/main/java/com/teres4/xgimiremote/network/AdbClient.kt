package com.teres4.xgimiremote.network

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

class AdbClient(private val context: Context) {

    companion object {
        const val A_CNXN = 0x4e584e43
        const val A_OPEN = 0x4e45504f
        const val A_OKAY = 0x59414b4f
        const val A_CLSE = 0x45534c43
        const val A_AUTH = 0x48545541

        const val A_AUTH_TOKEN = 1
        const val A_AUTH_SIGNATURE = 2
        const val A_AUTH_RSAPUBKEY = 3

        const val A_VERSION = 0x01000000
        const val MAX_PAYLOAD = 4096

        private const val PREF_ADB_KEYS = "adb_keys_pref"
        private const val KEY_PRIVATE = "adb_private_key"
        private const val KEY_PUBLIC = "adb_public_key"

        private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
            0x30.toByte(), 0x21.toByte(), 0x30.toByte(), 0x09.toByte(),
            0x06.toByte(), 0x05.toByte(), 0x2b.toByte(), 0x0e.toByte(),
            0x03.toByte(), 0x02.toByte(), 0x1a.toByte(), 0x05.toByte(),
            0x00.toByte(), 0x04.toByte(), 0x14.toByte()
        )

        @Volatile
        private var cachedKeyPair: KeyPair? = null

        fun getOrCreateKeyPair(context: Context): KeyPair {
            cachedKeyPair?.let { return it }
            synchronized(this) {
                cachedKeyPair?.let { return it }

                val prefs = context.applicationContext.getSharedPreferences(PREF_ADB_KEYS, Context.MODE_PRIVATE)
                val privBase64 = prefs.getString(KEY_PRIVATE, null)
                val pubBase64 = prefs.getString(KEY_PUBLIC, null)

                if (!privBase64.isNullOrEmpty() && !pubBase64.isNullOrEmpty()) {
                    try {
                        val keyFactory = KeyFactory.getInstance("RSA")
                        val privSpec = PKCS8EncodedKeySpec(Base64.decode(privBase64, Base64.NO_WRAP))
                        val pubSpec = X509EncodedKeySpec(Base64.decode(pubBase64, Base64.NO_WRAP))
                        val privKey = keyFactory.generatePrivate(privSpec)
                        val pubKey = keyFactory.generatePublic(pubSpec)
                        val kp = KeyPair(pubKey, privKey)
                        cachedKeyPair = kp
                        return kp
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }

                val kpg = KeyPairGenerator.getInstance("RSA")
                kpg.initialize(2048)
                val kp = kpg.generateKeyPair()

                val privEncoded = Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP)
                val pubEncoded = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP)

                prefs.edit()
                    .putString(KEY_PRIVATE, privEncoded)
                    .putString(KEY_PUBLIC, pubEncoded)
                    .apply()

                cachedKeyPair = kp
                return kp
            }
        }

        fun signAdbToken(privateKey: PrivateKey, token: ByteArray): ByteArray {
            val digestInfo = ByteArray(SHA1_DIGEST_INFO_PREFIX.size + token.size)
            System.arraycopy(SHA1_DIGEST_INFO_PREFIX, 0, digestInfo, 0, SHA1_DIGEST_INFO_PREFIX.size)
            System.arraycopy(token, 0, digestInfo, SHA1_DIGEST_INFO_PREFIX.size, token.size)

            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, privateKey)
            return cipher.doFinal(digestInfo)
        }

        fun convertRsaPublicKeyToAdbFormat(pubKey: RSAPublicKey): ByteArray {
            val N = pubKey.modulus
            val E = pubKey.publicExponent

            val r32 = BigInteger.valueOf(2).pow(32)

            val n0 = N.remainder(r32)
            val n0inv = r32.subtract(n0.modInverse(r32)).remainder(r32).toLong()

            val R2 = BigInteger.valueOf(2).pow(4096).mod(N)

            val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(64)
            buf.putInt(n0inv.toInt())

            var currentN = N
            repeat(64) {
                val word = currentN.remainder(r32).toLong()
                buf.putInt(word.toInt())
                currentN = currentN.divide(r32)
            }

            var currentR2 = R2
            repeat(64) {
                val word = currentR2.remainder(r32).toLong()
                buf.putInt(word.toInt())
                currentR2 = currentR2.divide(r32)
            }

            buf.putInt(E.toInt())

            val structBytes = buf.array()
            val base64Key = Base64.encodeToString(structBytes, Base64.NO_WRAP)
            return ("$base64Key user@xgimiremote\u0000").toByteArray(StandardCharsets.UTF_8)
        }
    }

    @Volatile
    private var activeSocket: Socket? = null
    @Volatile
    private var activeInput: InputStream? = null
    @Volatile
    private var activeOutput: OutputStream? = null
    @Volatile
    private var activeTargetIp: String? = null

    private val connectionMutex = Mutex()

    private fun closeActiveSession() {
        try {
            activeSocket?.close()
        } catch (_: Exception) {}
        activeSocket = null
        activeInput = null
        activeOutput = null
        activeTargetIp = null
    }

    private suspend fun getOrConnectSession(ipAddress: String, timeoutMs: Int = 1200): Pair<InputStream, OutputStream>? =
        connectionMutex.withLock {
            val currentSocket = activeSocket
            if (currentSocket != null && currentSocket.isConnected && !currentSocket.isClosed && activeTargetIp == ipAddress) {
                val inStream = activeInput
                val outStream = activeOutput
                if (inStream != null && outStream != null) {
                    return@withLock Pair(inStream, outStream)
                }
            }

            closeActiveSession()

            try {
                val socket = Socket()
                socket.connect(InetSocketAddress(ipAddress, 5555), timeoutMs)
                socket.soTimeout = timeoutMs
                val input = socket.getInputStream()
                val output = socket.getOutputStream()

                val cnxnData = "host::\u0000".toByteArray(StandardCharsets.UTF_8)
                val cnxnMsg = AdbMessage(A_CNXN, A_VERSION, MAX_PAYLOAD, cnxnData)
                output.write(cnxnMsg.toByteArray())
                output.flush()

                val respHeader = readNBytes(input, 24) ?: return@withLock null
                val respBuf = ByteBuffer.wrap(respHeader).order(ByteOrder.LITTLE_ENDIAN)
                var respCmd = respBuf.getInt()
                val respArg0 = respBuf.getInt()
                respBuf.getInt()
                var dataLen = respBuf.getInt()

                var tokenPayload = if (dataLen > 0) readNBytes(input, dataLen) ?: byteArrayOf() else byteArrayOf()

                if (respCmd == A_AUTH) {
                    val keyPair = getOrCreateKeyPair(context)

                    if (respArg0 == A_AUTH_TOKEN && tokenPayload.isNotEmpty()) {
                        val signatureBytes = signAdbToken(keyPair.private, tokenPayload)
                        val authSigMsg = AdbMessage(A_AUTH, A_AUTH_SIGNATURE, 0, signatureBytes)
                        output.write(authSigMsg.toByteArray())
                        output.flush()

                        val sigRespHeader = readNBytes(input, 24)
                        if (sigRespHeader != null) {
                            val sigBuf = ByteBuffer.wrap(sigRespHeader).order(ByteOrder.LITTLE_ENDIAN)
                            respCmd = sigBuf.getInt()
                            val sigArg0 = sigBuf.getInt()
                            sigBuf.getInt()
                            dataLen = sigBuf.getInt()
                            if (dataLen > 0) {
                                tokenPayload = readNBytes(input, dataLen) ?: byteArrayOf()
                            }

                            if (respCmd == A_AUTH && sigArg0 == A_AUTH_TOKEN) {
                                val rsaPub = keyPair.public as RSAPublicKey
                                val pubKeyPayload = convertRsaPublicKeyToAdbFormat(rsaPub)
                                val authPubMsg = AdbMessage(A_AUTH, A_AUTH_RSAPUBKEY, 0, pubKeyPayload)
                                output.write(authPubMsg.toByteArray())
                                output.flush()

                                socket.soTimeout = 30000

                                val finalHeader = readNBytes(input, 24)
                                if (finalHeader != null) {
                                    val finalBuf = ByteBuffer.wrap(finalHeader).order(ByteOrder.LITTLE_ENDIAN)
                                    respCmd = finalBuf.getInt()
                                    val finalLen = finalBuf.getInt()
                                    if (finalLen > 0) readNBytes(input, finalLen)
                                }

                                socket.soTimeout = timeoutMs
                            }
                        }
                    }

                    if (respCmd != A_CNXN) {
                        socket.close()
                        return@withLock null
                    }
                }

                activeSocket = socket
                activeInput = input
                activeOutput = output
                activeTargetIp = ipAddress
                return@withLock Pair(input, output)

            } catch (_: Exception) {
                closeActiveSession()
                return@withLock null
            }
        }

    class AdbMessage(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray = byteArrayOf()
    ) {
        fun toByteArray(): ByteArray {
            val buf = ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(command)
            buf.putInt(arg0)
            buf.putInt(arg1)
            buf.putInt(payload.size)

            var checksum = 0
            for (b in payload) {
                checksum += (b.toInt() and 0xFF)
            }
            buf.putInt(checksum)
            buf.putInt(command.inv())

            if (payload.isNotEmpty()) {
                buf.put(payload)
            }
            return buf.array()
        }
    }

    suspend fun sendShellCommand(
        ipAddress: String,
        commandStr: String,
        timeoutMs: Int = 800
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val session = getOrConnectSession(ipAddress, timeoutMs)
                ?: return@withContext Result.failure(Exception("ADB spojení nelze navázat."))

            val output = session.second

            val shellData = "shell:$commandStr\u0000".toByteArray(StandardCharsets.UTF_8)
            val streamId = ((System.currentTimeMillis() and 0xFFFF).toInt() % 30000) + 1
            val openMsg = AdbMessage(A_OPEN, streamId, 0, shellData)

            output.write(openMsg.toByteArray())
            output.flush()

            Result.success(Unit)
        } catch (_: Exception) {
            closeActiveSession()
            Result.failure(Exception("ADB relace byla obnovena."))
        }
    }

    suspend fun sendKeyevent(ipAddress: String, keyCode: Int, timeoutMs: Int = 800): Result<Unit> =
        sendShellCommand(ipAddress, "input keyevent $keyCode", timeoutMs)

    private fun readNBytes(input: InputStream, n: Int): ByteArray? {
        val buffer = ByteArray(n)
        var totalRead = 0
        while (totalRead < n) {
            val read = input.read(buffer, totalRead, n - totalRead)
            if (read == -1) break
            totalRead += read
        }
        return if (totalRead == n) buffer else null
    }
}
