package com.teres4.xgimiremote.gtv

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.teres4.xgimiremote.network.SoftwareCertificateGenerator
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedTrustManager
import java.net.Socket as PlainSocket

/**
 * Client credentials for the Android TV Remote Service.
 *
 * The TV pairs with a *certificate*, not a password: we generate one RSA key pair on first
 * use, present a self-signed certificate derived from it on every TLS connection, and the
 * pairing handshake binds that certificate to the TV. Deleting the key pair therefore
 * forces a fresh pairing.
 */
class GtvTlsCredentials(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile private var cachedKeyPair: KeyPair? = null
    @Volatile private var cachedContext: SSLContext? = null

    val hasKeyPair: Boolean
        get() = prefs.contains(KEY_PRIVATE) && prefs.contains(KEY_CERTIFICATE)

    @Synchronized
    fun keyPair(): KeyPair {
        cachedKeyPair?.let { return it }
        val stored = loadKeyPair()
        if (stored != null) {
            cachedKeyPair = stored
            return stored
        }
        val generated = generateKeyPair()
        val certificate = SoftwareCertificateGenerator.generateSelfSignedCertificate(generated)
        prefs.edit()
            .putString(KEY_PRIVATE, encode(generated.private.encoded))
            .putString(KEY_CERTIFICATE, encode(certificate.encoded))
            .apply()
        cachedKeyPair = generated
        return generated
    }

    @Synchronized
    fun certificate(): X509Certificate {
        prefs.getString(KEY_CERTIFICATE, null)?.let { stored ->
            runCatching { decodeCertificate(decode(stored)) }.getOrNull()?.let { return it }
        }
        keyPair()
        val encoded = prefs.getString(KEY_CERTIFICATE, null)
            ?: error("Client certificate missing")
        return decodeCertificate(decode(encoded))
    }

    @Synchronized
    fun forget() {
        prefs.edit().remove(KEY_PRIVATE).remove(KEY_CERTIFICATE).apply()
        cachedKeyPair = null
        cachedContext = null
    }

    @Synchronized
    fun sslContext(): SSLContext {
        cachedContext?.let { return it }
        val pair = keyPair()
        val certificate = certificate()
        val password = PASSWORD
        val keyStore = KeyStore.getInstance(KEYSTORE_TYPE).apply {
            load(null, null)
            setKeyEntry(ALIAS, pair.private, password, arrayOf(certificate))
        }
        val keyManagerFactory = KeyManagerFactory.getInstance(
            KeyManagerFactory.getDefaultAlgorithm(),
        ).apply { init(keyStore, password) }
        val context = SSLContext.getInstance("TLS").apply {
            init(keyManagerFactory.keyManagers, arrayOf<TrustManager>(TRUST_ALL), null)
        }
        cachedContext = context
        return context
    }

    /**
     * Opens a TLS connection to the TV. The service uses a self-signed server certificate,
     * so hostname verification must stay off — the pairing certificate is what authenticates.
     */
    fun openSocket(
        host: String,
        port: Int,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = 0,
    ): SSLSocket = upgradeToTls(
        openPlainSocket(host, port, connectTimeoutMs),
        host,
        port,
        readTimeoutMs,
    )

    /**
     * Plain TCP connection. The pairing port speaks unencrypted protobuf first and only
     * switches to TLS for the secret exchange, so it cannot use [openSocket].
     */
    fun openPlainSocket(
        host: String,
        port: Int,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    ): PlainSocket {
        val plain = PlainSocket()
        plain.tcpNoDelay = true
        plain.connect(InetSocketAddress(host, port), connectTimeoutMs)
        return plain
    }

    /** Upgrades an already connected plain socket to TLS in place (StartTLS style). */
    fun upgradeToTls(
        plain: PlainSocket,
        host: String,
        port: Int,
        readTimeoutMs: Int = 0,
    ): SSLSocket {
        plain.soTimeout = readTimeoutMs
        val factory = sslContext().socketFactory as SSLSocketFactory
        val socket = factory.createSocket(plain, host, port, true) as SSLSocket
        socket.useClientMode = true
        socket.soTimeout = readTimeoutMs
        socket.startHandshake()
        return socket
    }

    fun serverPublicKey(socket: SSLSocket): java.security.interfaces.RSAPublicKey? {
        val peer = socket.session.peerCertificates.firstOrNull() as? X509Certificate ?: return null
        return peer.publicKey as? java.security.interfaces.RSAPublicKey
    }

    private fun loadKeyPair(): KeyPair? = runCatching {
        val privateEncoded = prefs.getString(KEY_PRIVATE, null) ?: return null
        val certificateEncoded = prefs.getString(KEY_CERTIFICATE, null) ?: return null
        val privateKey: PrivateKey = KeyFactory.getInstance("RSA")
            .generatePrivate(PKCS8EncodedKeySpec(decode(privateEncoded)))
        val certificate = decodeCertificate(decode(certificateEncoded))
        KeyPair(certificate.publicKey, privateKey)
    }.onFailure { Log.w(TAG, "Uložený pár klíčů nelze načíst, vygeneruji nový", it) }
        .getOrNull()

    private fun generateKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("RSA").apply { initialize(KEY_SIZE) }.generateKeyPair()

    private fun decodeCertificate(bytes: ByteArray): X509Certificate =
        CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(value: String): ByteArray = Base64.getDecoder().decode(value)

    private companion object {
        const val TAG = "GtvTlsCredentials"
        const val PREFS_NAME = "xgimi_gtv_pairing_credentials"
        const val KEY_PRIVATE = "client_private_key"
        const val KEY_CERTIFICATE = "client_certificate"
        const val ALIAS = "gtv-client"
        const val KEYSTORE_TYPE = "PKCS12"
        const val KEY_SIZE = 2048
        const val CONNECT_TIMEOUT_MS = 3_000
        val PASSWORD = "xgimi-remote".toCharArray()

        /** The TV certificate is self-signed; trust is established by the pairing exchange. */
        val TRUST_ALL: X509ExtendedTrustManager = object : X509ExtendedTrustManager() {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun checkClientTrusted(
                chain: Array<X509Certificate>?,
                authType: String?,
                socket: Socket?,
            ) = Unit

            override fun checkServerTrusted(
                chain: Array<X509Certificate>?,
                authType: String?,
                socket: Socket?,
            ) = Unit

            override fun checkClientTrusted(
                chain: Array<X509Certificate>?,
                authType: String?,
                engine: javax.net.ssl.SSLEngine?,
            ) = Unit

            override fun checkServerTrusted(
                chain: Array<X509Certificate>?,
                authType: String?,
                engine: javax.net.ssl.SSLEngine?,
            ) = Unit

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
    }
}
