package com.teres4.xgimiremote.network

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.KeyPair
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

object SoftwareCertificateGenerator {

    /**
     * Builds a self-signed X.509 v3 Certificate (CN=atvremote) for an RSA KeyPair in pure Kotlin.
     */
    fun generateSelfSignedCertificate(keyPair: KeyPair): X509Certificate {
        val pubEncoded = keyPair.public.encoded // SubjectPublicKeyInfo DER bytes

        // 1. Build Issuer / Subject DN: "CN=atvremote"
        val cnValue = "atvremote".toByteArray(Charsets.UTF_8)
        val dnSeq = ByteArrayOutputStream().apply {
            write(0x30) // SEQUENCE
            write(cnValue.size + 11)
            write(0x31) // SET
            write(cnValue.size + 9)
            write(0x30) // SEQUENCE
            write(cnValue.size + 7)
            write(byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03)) // OID 2.5.4.3 (commonName)
            write(0x0c) // UTF8String
            write(cnValue.size)
            write(cnValue)
        }.toByteArray()

        // 2. Validity: UTCTime "200101000000Z" to "490101000000Z"
        val notBefore = "200101000000Z".toByteArray(Charsets.US_ASCII)
        val notAfter = "490101000000Z".toByteArray(Charsets.US_ASCII)
        val validitySeq = ByteArrayOutputStream().apply {
            write(0x30) // SEQUENCE
            write(notBefore.size + notAfter.size + 4)
            write(0x17) // UTCTime
            write(notBefore.size)
            write(notBefore)
            write(0x17) // UTCTime
            write(notAfter.size)
            write(notAfter)
        }.toByteArray()

        // 3. AlgorithmIdentifier: sha256WithRSAEncryption
        val algId = byteArrayOf(
            0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x0b, 0x05, 0x00
        )

        // 4. Build TBSCertificate
        val tbsStream = ByteArrayOutputStream()
        // Version v3: [0] { INTEGER 2 }
        tbsStream.write(byteArrayOf(0xa0.toByte(), 0x03, 0x02, 0x01, 0x02))
        // Serial number: INTEGER 1
        tbsStream.write(byteArrayOf(0x02, 0x01, 0x01))
        // Signature algorithm
        tbsStream.write(algId)
        // Issuer
        tbsStream.write(dnSeq)
        // Validity
        tbsStream.write(validitySeq)
        // Subject
        tbsStream.write(dnSeq)
        // SubjectPublicKeyInfo
        tbsStream.write(pubEncoded)

        val tbsBody = tbsStream.toByteArray()
        val tbsCert = ByteArrayOutputStream().apply {
            write(0x30) // SEQUENCE
            writeDerLength(this, tbsBody.size)
            write(tbsBody)
        }.toByteArray()

        // 5. Sign TBSCertificate with RSA private key
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(keyPair.private)
        signer.update(tbsCert)
        val signatureBytes = signer.sign()

        // 6. Build final Certificate SEQUENCE
        val certStream = ByteArrayOutputStream()
        certStream.write(tbsCert)
        certStream.write(algId)
        // BIT STRING for signature
        certStream.write(0x03)
        writeDerLength(certStream, signatureBytes.size + 1)
        certStream.write(0x00)
        certStream.write(signatureBytes)

        val certBody = certStream.toByteArray()
        val finalCertBytes = ByteArrayOutputStream().apply {
            write(0x30) // SEQUENCE
            writeDerLength(this, certBody.size)
            write(certBody)
        }.toByteArray()

        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(finalCertBytes)) as X509Certificate
    }

    private fun writeDerLength(os: ByteArrayOutputStream, length: Int) {
        if (length < 128) {
            os.write(length)
        } else if (length < 256) {
            os.write(0x81)
            os.write(length)
        } else if (length < 65536) {
            os.write(0x82)
            os.write(length shr 8)
            os.write(length and 0xFF)
        } else {
            os.write(0x83)
            os.write(length shr 16)
            os.write((length shr 8) and 0xFF)
            os.write(length and 0xFF)
        }
    }
}
