package at.linuxio.pylon.api

import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient
import okhttp3.internal.tls.OkHostnameVerifier

/** The SHA-256 of a certificate, written as Proxmox shows it under System, Certificates. */
fun fingerprint(certificate: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString(":") { "%02X".format(it) }

/**
 * Which certificates count: those the phone trusts for the name that was asked for, and those whose fingerprint somebody has
 * compared once. A Proxmox server signs its own, so the second is the usual case. Each node of a cluster has another one.
 */
class Trust(private val pins: () -> Set<String>, private val phone: X509TrustManager = ofPhone()) : X509TrustManager, HostnameVerifier {
    /** The fingerprint of the certificate that was refused last. */
    @Volatile var refused: String? = null
        private set

    fun forget() {
        refused = null
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        if (chain.isEmpty()) throw CertificateException("no certificate")
        val own = fingerprint(chain[0])
        if (own in pins()) return
        try {
            phone.checkServerTrusted(chain, authType)
        } catch (e: CertificateException) {
            refused = own
            throw e
        }
    }

    /** A pinned certificate is the known server, whatever name it is reached by. */
    override fun verify(hostname: String, session: SSLSession): Boolean {
        val own = runCatching { session.peerCertificates.first() as X509Certificate }.getOrNull() ?: return false
        val print = fingerprint(own)
        if (print in pins() || OkHostnameVerifier.verify(hostname, own)) return true
        refused = print
        return false
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = throw CertificateException("no clients here")
    override fun getAcceptedIssuers(): Array<X509Certificate> = phone.acceptedIssuers

    fun into(client: OkHttpClient.Builder): OkHttpClient.Builder {
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(this@Trust), null) }
        return client.sslSocketFactory(context.socketFactory, this).hostnameVerifier(this)
    }

    companion object {
        fun ofPhone(): X509TrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run {
            init(null as KeyStore?)
            trustManagers.firstNotNullOf { it as? X509TrustManager }
        }
    }
}
