package com.autoroid.app.core.adb

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Concrete ADB TLS/TCP connection manager backed by a persistent 2048-bit RSA
 * keypair and self-signed X.509 certificate stored in app-private storage.
 */
class AutoroidAdbConnectionManager private constructor(
    context: Context
) : AbsAdbConnectionManager() {

    private val privateKey: PrivateKey
    private val certificate: Certificate
    private val deviceLabel: String

    init {
        setApi(Build.VERSION.SDK_INT)
        setTimeout(10, TimeUnit.SECONDS)
        setThrowOnUnauthorised(true)

        val safeModel = Build.MODEL.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "Android" }
        deviceLabel = "Autoroid@$safeModel"

        val filesDir = context.filesDir
        val keyFile = File(filesDir, PRIVATE_KEY_FILE)
        val certFile = File(filesDir, CERT_FILE)

        val loadedKey = loadPrivateKey(keyFile)
        val loadedCert = loadCertificate(certFile)

        if (loadedKey != null && loadedCert != null) {
            privateKey = loadedKey
            certificate = loadedCert
        } else {
            val generated = generateKeyPairAndCertificate()
            privateKey = generated.first
            certificate = generated.second
            saveBytes(keyFile, privateKey.encoded)
            saveBytes(certFile, certificate.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = privateKey

    override fun getCertificate(): Certificate = certificate

    override fun getDeviceName(): String = deviceLabel

    private fun generateKeyPairAndCertificate(): Pair<PrivateKey, Certificate> {
        val generator = KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048, SecureRandom())
        }
        val keyPair: KeyPair = generator.generateKeyPair()
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 60_000L)
        val notAfter = Date(now + 25L * 365L * 24L * 60L * 60L * 1000L)
        val subject = X500Name("CN=Autoroid")
        val serial = BigInteger(64, SecureRandom()).abs().max(BigInteger.ONE)

        val builder = JcaX509v3CertificateBuilder(
            subject,
            serial,
            notBefore,
            notAfter,
            subject,
            keyPair.public
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private)
        val holder = builder.build(signer)
        val cert = JcaX509CertificateConverter().getCertificate(holder)
        return Pair(keyPair.private, cert)
    }

    private fun loadPrivateKey(file: File): PrivateKey? {
        if (!file.exists()) return null
        return runCatching {
            val bytes = file.readBytes()
            KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes))
        }.getOrNull()
    }

    private fun loadCertificate(file: File): Certificate? {
        if (!file.exists()) return null
        return runCatching {
            file.inputStream().use { input ->
                CertificateFactory.getInstance("X.509").generateCertificate(input)
            }
        }.getOrNull()
    }

    private fun saveBytes(file: File, bytes: ByteArray) {
        runCatching {
            file.writeBytes(bytes)
        }
    }

    companion object {
        private const val PRIVATE_KEY_FILE = "autoroid_adb_private.der"
        private const val CERT_FILE = "autoroid_adb_cert.der"

        @Volatile
        private var instance: AutoroidAdbConnectionManager? = null

        fun getInstance(context: Context): AutoroidAdbConnectionManager {
            return instance ?: synchronized(this) {
                instance ?: AutoroidAdbConnectionManager(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
