package com.safar.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class TlsChainVerifierTest {

    private val certFactory = CertificateFactory.getInstance("X.509")

    @Test
    fun resolvesReversedMultiIntermediateBundleWithExpiredCrossSign() {
        val now = System.currentTimeMillis()
        val rootKeys = generateRsaKeyPair()
        val int2Keys = generateRsaKeyPair()
        val int1Keys = generateRsaKeyPair()
        val leafKeys = generateRsaKeyPair()
        val rogueKeys = generateRsaKeyPair()

        val rootCert = buildCert(
            subjectCn = "Test Trusted Root",
            issuerCn = "Test Trusted Root",
            subjectKeys = rootKeys,
            issuerKeys = rootKeys,
            serial = 1L,
            notBefore = Date(now - 86_400_000L * 30),
            notAfter = Date(now + 86_400_000L * 365),
            isCa = true
        )

        val int2Cert = buildCert(
            subjectCn = "Test Intermediate 2",
            issuerCn = "Test Trusted Root",
            subjectKeys = int2Keys,
            issuerKeys = rootKeys,
            serial = 2L,
            notBefore = Date(now - 86_400_000L * 10),
            notAfter = Date(now + 86_400_000L * 180),
            isCa = true
        )

        val int1Cert = buildCert(
            subjectCn = "Test Intermediate 1",
            issuerCn = "Test Intermediate 2",
            subjectKeys = int1Keys,
            issuerKeys = int2Keys,
            serial = 3L,
            notBefore = Date(now - 86_400_000L * 10),
            notAfter = Date(now + 86_400_000L * 180),
            isCa = true,
            aiaUrl = "http://ca.example.com/int2.crt"
        )

        val expiredCrossSign = buildCert(
            subjectCn = "Expired Cross Sign",
            issuerCn = "Test Trusted Root",
            subjectKeys = rogueKeys,
            issuerKeys = rootKeys,
            serial = 4L,
            notBefore = Date(now - 86_400_000L * 100),
            notAfter = Date(now - 86_400_000L * 10),
            isCa = true
        )

        val leafCert = buildCert(
            subjectCn = "sbs.beinsports.net",
            issuerCn = "Test Intermediate 1",
            subjectKeys = leafKeys,
            issuerKeys = int1Keys,
            serial = 5L,
            notBefore = Date(now - 86_400_000L * 2),
            notAfter = Date(now + 86_400_000L * 60),
            isCa = false,
            sanDns = "sbs.beinsports.net",
            aiaUrl = "http://ca.example.com/bundle.crt"
        )

        val anchors = setOf(TrustAnchor(rootCert, null))
        val result = TlsChainVerifier.verifyChainInternal(
            cleanHost = "sbs.beinsports.net",
            leafCert = leafCert,
            anchors = anchors,
            handshakeCertsProvider = { emptyList() },
            aiaCertFetcher = { url ->
                when (url) {
                    "http://ca.example.com/bundle.crt" -> listOf(expiredCrossSign, rootCert, int1Cert)
                    "http://ca.example.com/int2.crt" -> listOf(int2Cert)
                    else -> emptyList()
                }
            }
        )
        assertTrue(result)
    }

    @Test
    fun resolvesServerHandshakeIntermediateChainingToAia() {
        val now = System.currentTimeMillis()
        val rootKeys = generateRsaKeyPair()
        val int2Keys = generateRsaKeyPair()
        val int1Keys = generateRsaKeyPair()
        val leafKeys = generateRsaKeyPair()

        val rootCert = buildCert(
            subjectCn = "Handshake Root",
            issuerCn = "Handshake Root",
            subjectKeys = rootKeys,
            issuerKeys = rootKeys,
            serial = 11L,
            notBefore = Date(now - 86_400_000L * 30),
            notAfter = Date(now + 86_400_000L * 365),
            isCa = true
        )
        val int2Cert = buildCert(
            subjectCn = "Handshake Int 2",
            issuerCn = "Handshake Root",
            subjectKeys = int2Keys,
            issuerKeys = rootKeys,
            serial = 12L,
            notBefore = Date(now - 86_400_000L * 10),
            notAfter = Date(now + 86_400_000L * 180),
            isCa = true
        )
        val int1Cert = buildCert(
            subjectCn = "Handshake Int 1",
            issuerCn = "Handshake Int 2",
            subjectKeys = int1Keys,
            issuerKeys = int2Keys,
            serial = 13L,
            notBefore = Date(now - 86_400_000L * 10),
            notAfter = Date(now + 86_400_000L * 180),
            isCa = true,
            aiaUrl = "http://ca.example.com/hs-int2.crt"
        )
        // Leaf intentionally has NO AIA URL; server handshake provides int1 which has AIA to int2
        val leafCert = buildCert(
            subjectCn = "sbs.beinsports.net",
            issuerCn = "Handshake Int 1",
            subjectKeys = leafKeys,
            issuerKeys = int1Keys,
            serial = 14L,
            notBefore = Date(now - 86_400_000L * 2),
            notAfter = Date(now + 86_400_000L * 60),
            isCa = false,
            sanDns = "sbs.beinsports.net"
        )

        val result = TlsChainVerifier.verifyChainInternal(
            cleanHost = "sbs.beinsports.net",
            leafCert = leafCert,
            anchors = setOf(TrustAnchor(rootCert, null)),
            handshakeCertsProvider = { listOf(leafCert, int1Cert) },
            aiaCertFetcher = { url ->
                if (url == "http://ca.example.com/hs-int2.crt") listOf(int2Cert) else emptyList()
            }
        )
        assertTrue(result)
    }

    @Test
    fun rejectsUntrustedRootAndWrongHostnameAndExpiredLeaf() {
        val now = System.currentTimeMillis()
        val trustedRootKeys = generateRsaKeyPair()
        val untrustedRootKeys = generateRsaKeyPair()
        val leafKeys = generateRsaKeyPair()

        val trustedRoot = buildCert(
            subjectCn = "Trusted Root",
            issuerCn = "Trusted Root",
            subjectKeys = trustedRootKeys,
            issuerKeys = trustedRootKeys,
            serial = 21L,
            notBefore = Date(now - 86_400_000L * 30),
            notAfter = Date(now + 86_400_000L * 365),
            isCa = true
        )
        val untrustedRoot = buildCert(
            subjectCn = "Untrusted Root",
            issuerCn = "Untrusted Root",
            subjectKeys = untrustedRootKeys,
            issuerKeys = untrustedRootKeys,
            serial = 22L,
            notBefore = Date(now - 86_400_000L * 30),
            notAfter = Date(now + 86_400_000L * 365),
            isCa = true
        )
        val untrustedLeaf = buildCert(
            subjectCn = "sbs.beinsports.net",
            issuerCn = "Untrusted Root",
            subjectKeys = leafKeys,
            issuerKeys = untrustedRootKeys,
            serial = 23L,
            notBefore = Date(now - 86_400_000L * 2),
            notAfter = Date(now + 86_400_000L * 60),
            isCa = false,
            sanDns = "sbs.beinsports.net"
        )
        val wrongHostLeaf = buildCert(
            subjectCn = "other.example.com",
            issuerCn = "Trusted Root",
            subjectKeys = leafKeys,
            issuerKeys = trustedRootKeys,
            serial = 24L,
            notBefore = Date(now - 86_400_000L * 2),
            notAfter = Date(now + 86_400_000L * 60),
            isCa = false,
            sanDns = "other.example.com"
        )
        val expiredLeaf = buildCert(
            subjectCn = "sbs.beinsports.net",
            issuerCn = "Trusted Root",
            subjectKeys = leafKeys,
            issuerKeys = trustedRootKeys,
            serial = 25L,
            notBefore = Date(now - 86_400_000L * 20),
            notAfter = Date(now - 86_400_000L * 1),
            isCa = false,
            sanDns = "sbs.beinsports.net"
        )

        val anchors = setOf(TrustAnchor(trustedRoot, null))
        assertFalse(
            TlsChainVerifier.verifyChainInternal(
                cleanHost = "sbs.beinsports.net",
                leafCert = untrustedLeaf,
                anchors = anchors,
                handshakeCertsProvider = { listOf(untrustedLeaf, untrustedRoot) },
                aiaCertFetcher = { emptyList() }
            )
        )
        assertFalse(
            TlsChainVerifier.verifyChainInternal(
                cleanHost = "sbs.beinsports.net",
                leafCert = wrongHostLeaf,
                anchors = anchors,
                handshakeCertsProvider = { emptyList() },
                aiaCertFetcher = { emptyList() }
            )
        )
        assertFalse(
            TlsChainVerifier.verifyChainInternal(
                cleanHost = "sbs.beinsports.net",
                leafCert = expiredLeaf,
                anchors = anchors,
                handshakeCertsProvider = { emptyList() },
                aiaCertFetcher = { emptyList() }
            )
        )
    }

    @Test
    fun extractsAiaUrlsAndResolvesRelativeRedirectsAndBareBase64Certs() {
        val now = System.currentTimeMillis()
        val keys = generateRsaKeyPair()
        val cert = buildCert(
            subjectCn = "aia.example.com",
            issuerCn = "aia.example.com",
            subjectKeys = keys,
            issuerKeys = keys,
            serial = 31L,
            notBefore = Date(now - 86_400_000L),
            notAfter = Date(now + 86_400_000L),
            isCa = true,
            aiaUrl = "http://pki.example.com/certs/intermediate.crt"
        )

        assertEquals(
            listOf("http://pki.example.com/certs/intermediate.crt"),
            TlsChainVerifier.extractAiaCaIssuersUrls(cert)
        )
        assertEquals(
            "https://pki.example.com/v2/intermediate.crt",
            TlsChainVerifier.resolveRedirectUrl(
                "http://pki.example.com/certs/intermediate.crt",
                "https://pki.example.com/v2/intermediate.crt"
            )
        )
        assertEquals(
            "http://pki.example.com/v2/intermediate.crt",
            TlsChainVerifier.resolveRedirectUrl(
                "http://pki.example.com/certs/intermediate.crt",
                "/v2/intermediate.crt"
            )
        )

        val base64Body = encodeBase64(cert.encoded)
        val decoded = TlsChainVerifier.decodeCertificates(
            certFactory,
            base64Body.toByteArray(StandardCharsets.US_ASCII)
        )
        assertEquals(1, decoded.size)
        assertTrue(decoded[0].encoded.contentEquals(cert.encoded))
    }

    @Test
    fun loadsPemTrustAnchorsAndVerifiesWithCdnSiblingHandshakeIntermediates() {
        val now = System.currentTimeMillis()
        val modernRootKeys = generateRsaKeyPair()
        val expiredRootKeys = generateRsaKeyPair()
        val intKeys = generateRsaKeyPair()
        val leafKeys = generateRsaKeyPair()
        val siblingLeafKeys = generateRsaKeyPair()

        val modernRoot = buildCert(
            subjectCn = "Modern WebPKI Root",
            issuerCn = "Modern WebPKI Root",
            subjectKeys = modernRootKeys,
            issuerKeys = modernRootKeys,
            serial = 41L,
            notBefore = Date(now - 86_400_000L * 30),
            notAfter = Date(now + 86_400_000L * 365),
            isCa = true
        )
        val expiredRoot = buildCert(
            subjectCn = "Expired Legacy Root",
            issuerCn = "Expired Legacy Root",
            subjectKeys = expiredRootKeys,
            issuerKeys = expiredRootKeys,
            serial = 42L,
            notBefore = Date(now - 86_400_000L * 90),
            notAfter = Date(now - 86_400_000L * 2),
            isCa = true
        )
        val intermediate = buildCert(
            subjectCn = "Modern WebPKI Intermediate",
            issuerCn = "Modern WebPKI Root",
            subjectKeys = intKeys,
            issuerKeys = modernRootKeys,
            serial = 43L,
            notBefore = Date(now - 86_400_000L * 10),
            notAfter = Date(now + 86_400_000L * 180),
            isCa = true
        )
        val leaf = buildCert(
            subjectCn = "sbs.beinsports.net",
            issuerCn = "Modern WebPKI Intermediate",
            subjectKeys = leafKeys,
            issuerKeys = intKeys,
            serial = 44L,
            notBefore = Date(now - 86_400_000L * 2),
            notAfter = Date(now + 86_400_000L * 60),
            isCa = false,
            sanDns = "sbs.beinsports.net"
        )
        val siblingLeaf = buildCert(
            subjectCn = "sbs.beinsports.net",
            issuerCn = "Modern WebPKI Intermediate",
            subjectKeys = siblingLeafKeys,
            issuerKeys = intKeys,
            serial = 45L,
            notBefore = Date(now - 86_400_000L * 2),
            notAfter = Date(now + 86_400_000L * 60),
            isCa = false,
            sanDns = "sbs.beinsports.net"
        )

        val pemBundle = buildString {
            append("-----BEGIN CERTIFICATE-----\n")
            append(encodeBase64(modernRoot.encoded).chunked(64).joinToString("\n"))
            append("\n-----END CERTIFICATE-----\n")
            append("-----BEGIN CERTIFICATE-----\n")
            append(encodeBase64(expiredRoot.encoded).chunked(64).joinToString("\n"))
            append("\n-----END CERTIFICATE-----\n")
            append("-----BEGIN CERTIFICATE-----\n")
            append(encodeBase64(leaf.encoded).chunked(64).joinToString("\n"))
            append("\n-----END CERTIFICATE-----\n")
        }

        val loadedAnchors = TlsChainVerifier.loadTrustAnchorsFromPemStream(
            ByteArrayInputStream(pemBundle.toByteArray(StandardCharsets.US_ASCII))
        )
        // Expired CA and non-CA leaf must be excluded, keeping only valid CA anchor
        assertEquals(1, loadedAnchors.size)

        // Simulates Android 10 outdated system anchors (empty for modern root) + loaded PEM roots
        val verified = TlsChainVerifier.verifyChainInternal(
            cleanHost = "sbs.beinsports.net",
            leafCert = leaf,
            anchors = loadedAnchors,
            handshakeCertsProvider = { listOf(siblingLeaf, intermediate) },
            aiaCertFetcher = { emptyList() }
        )
        assertTrue(verified)
    }

    private fun generateRsaKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    private fun buildCert(
        subjectCn: String,
        issuerCn: String,
        subjectKeys: KeyPair,
        issuerKeys: KeyPair,
        serial: Long,
        notBefore: Date,
        notAfter: Date,
        isCa: Boolean,
        sanDns: String? = null,
        aiaUrl: String? = null
    ): X509Certificate {
        val sha256WithRsaOid = derOid(1, 2, 840, 113549, 1, 1, 11)
        val algId = derSeq(sha256WithRsaOid, byteArrayOf(0x05, 0x00))

        val issuerDn = derName(issuerCn)
        val subjectDn = derName(subjectCn)
        val validity = derSeq(derUtcTime(notBefore), derUtcTime(notAfter))

        val extensionsList = mutableListOf<ByteArray>()
        // BasicConstraints (2.5.29.19)
        val bcValue = if (isCa) derSeq(byteArrayOf(0x01, 0x01, 0xFF.toByte())) else derSeq()
        extensionsList.add(
            derSeq(
                derOid(2, 5, 29, 19),
                byteArrayOf(0x01, 0x01, 0xFF.toByte()),
                derOctet(bcValue)
            )
        )
        // SubjectAltName (2.5.29.17)
        if (sanDns != null) {
            val dnsBytes = sanDns.toByteArray(StandardCharsets.US_ASCII)
            val sanValue = derSeq(derTag(0x82, dnsBytes))
            extensionsList.add(derSeq(derOid(2, 5, 29, 17), derOctet(sanValue)))
        }
        // AuthorityInfoAccess (1.3.6.1.5.5.7.1.1) -> caIssuers (1.3.6.1.5.5.7.48.2)
        if (aiaUrl != null) {
            val uriBytes = aiaUrl.toByteArray(StandardCharsets.US_ASCII)
            val accessDesc = derSeq(
                derOid(1, 3, 6, 1, 5, 5, 7, 48, 2),
                derTag(0x86, uriBytes)
            )
            val aiaValue = derSeq(accessDesc)
            extensionsList.add(derSeq(derOid(1, 3, 6, 1, 5, 5, 7, 1, 1), derOctet(aiaValue)))
        }

        val tbs = derSeq(
            derTag(0xA0, derInteger(BigInteger.valueOf(2))), // v3
            derInteger(BigInteger.valueOf(serial)),
            algId,
            issuerDn,
            validity,
            subjectDn,
            subjectKeys.public.encoded,
            derTag(0xA3, derSeq(*extensionsList.toTypedArray()))
        )

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(issuerKeys.private)
            update(tbs)
        }.sign()

        val bitString = ByteArrayOutputStream().apply {
            write(0x00) // unused bits
            write(sig)
        }.toByteArray()

        val certDer = derSeq(tbs, algId, derTag(0x03, bitString))
        return certFactory.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    private fun derName(cn: String): ByteArray {
        val cnAttr = derSeq(derOid(2, 5, 4, 3), derTag(0x0C, cn.toByteArray(StandardCharsets.UTF_8)))
        val rdn = derTag(0x31, cnAttr)
        return derSeq(rdn)
    }

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTag(0x17, fmt.format(date).toByteArray(StandardCharsets.US_ASCII))
    }

    private fun derInteger(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())

    private fun derOctet(content: ByteArray): ByteArray = derTag(0x04, content)

    private fun derSeq(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (item in items) out.write(item)
        return derTag(0x30, out.toByteArray())
    }

    private fun derOid(vararg arcs: Int): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val chunks = mutableListOf<Int>()
            chunks.add(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                chunks.add((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            for (c in chunks.reversed()) body.write(c)
        }
        return derTag(0x06, body.toByteArray())
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        if (len < 0x80) {
            out.write(len)
        } else {
            val lenBytes = mutableListOf<Int>()
            var rem = len
            while (rem > 0) {
                lenBytes.add(rem and 0xFF)
                rem = rem ushr 8
            }
            out.write(0x80 or lenBytes.size)
            for (b in lenBytes.reversed()) out.write(b)
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun encodeBase64(bytes: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(alphabet[(triple ushr 18) and 0x3F])
            sb.append(alphabet[(triple ushr 12) and 0x3F])
            sb.append(if (i + 1 < bytes.size) alphabet[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (i + 2 < bytes.size) alphabet[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }
}
