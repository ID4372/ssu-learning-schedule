package io.github.chlwhdtn03.internal

import io.github.chlwhdtn03.client
import io.ktor.client.request.get
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertPathBuilderException
import java.security.cert.CertPathValidatorException
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.*
import org.junit.Test

class TransportTlsValidationTest {
    @Test fun actualLmsTransportRejectsUntrustedCertificateOnLoopback() = runBlocking {
        val server = createServer()
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "synthetic-tls-server").apply { isDaemon = true }
        }
        val task = executor.submit {
            runCatching {
                (server.accept() as SSLSocket).use { socket ->
                    socket.soTimeout = 5_000
                    socket.startHandshake()
                    socket.outputStream.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK".toByteArray())
                }
            }
        }
        try {
            // Use the actual shared LMS HttpClient, with no school account/cookie or remote host.
            val failure = runCatching {
                withTimeout(10_000) { client.get("https://127.0.0.1:${server.localPort}/") }
            }.exceptionOrNull()
            assertNotNull("An untrusted certificate must not yield an HTTP response", failure)
            val causes = generateSequence(failure) { it.cause }.toList()
            assertTrue("Failure must concern certificate trust, not timeout or connection refusal: " +
                causes.joinToString { it.javaClass.name + ": " + it.message },
                causes.any { it is CertificateException || it is CertPathBuilderException || it is CertPathValidatorException ||
                    (it.javaClass.simpleName == "TLSException" &&
                        it.message.orEmpty().contains("certificate", ignoreCase = true)) })
        } finally {
            server.close()
            task.cancel(true)
            executor.shutdownNow()
            executor.awaitTermination(5, TimeUnit.SECONDS)
        }
    }

    private fun createServer(): SSLServerSocket {
        val random = SecureRandom()
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val name = X500Name("CN=localhost")
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(name, BigInteger.ONE,
            Date(now - 60_000), Date(now + 600_000), name, keys.public)
        builder.addExtension(Extension.subjectAlternativeName, false,
            GeneralNames(GeneralName(GeneralName.iPAddress, "127.0.0.1")))
        val certificate = JcaX509CertificateConverter().getCertificate(
            builder.build(JcaContentSignerBuilder("SHA256withRSA").build(keys.private)))
        val password = CharArray(24) { ('a'.code + random.nextInt(26)).toChar() }
        val store = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("synthetic", keys.private, password, arrayOf(certificate))
        }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(store, password)
        }
        password.fill('\u0000')
        val context = SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, random) }
        return (context.serverSocketFactory.createServerSocket(0, 1,
            java.net.InetAddress.getByName("127.0.0.1")) as SSLServerSocket).apply { soTimeout = 5_000 }
    }
}
