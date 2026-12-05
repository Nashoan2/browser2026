package com.safar.browser.ui

import android.content.Context
import android.net.Uri
import android.net.http.SslCertificate
import android.os.Build
import com.safar.browser.R
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertPathBuilder
import java.security.cert.CertStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.CollectionCertStoreParameters
import java.security.cert.PKIXBuilderParameters
import java.security.cert.PKIXCertPathBuilderResult
import java.security.cert.TrustAnchor
import java.security.cert.X509CertSelector
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

object TlsChainVerifier {

    private const val AIA_OID = "1.3.6.1.5.5.7.1.1"
    private val CA_ISSUERS_OID_DER = byteArrayOf(
        0x06, 0x08, 0x2B, 0x06, 0x01, 0x05, 0x05, 0x07, 0x30, 0x02
    )
    private const val DEFAULT_HTTPS_PORT = 443
    private const val MAX_AIA_CERTS_PROCESSED = 16
    private const val MAX_AIA_URLS = 16
    private const val MAX_TOTAL_CANDIDATE_CERTS = 24
    private const val MAX_REDIRECTS = 5
    private const val MAX_CERT_BYTES = 512 * 1024
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 6000
    private const val NEGATIVE_CACHE_MS = 15_000L

    private val verifiedHostFingerprints = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val failedHostFingerprints = ConcurrentHashMap<String, Long>()
    private val inFlightLocks = ConcurrentHashMap<String, Any>()
    private val fetchedCertCache = ConcurrentHashMap<String, List<X509Certificate>>()
    private val cachedAnchors: Set<TrustAnchor> by lazy { loadSystemTrustAnchorsInternal() }
    private val bundledAnchorsLock = Any()
    @Volatile
    private var cachedBundledAnchors: Set<TrustAnchor>? = null

    fun preloadAnchors(context: Context) {
        cachedAnchors
        ensureBundledAnchorsLoaded(context)
    }

    private fun ensureBundledAnchorsLoaded(context: Context): Set<TrustAnchor> {
        cachedBundledAnchors?.let { return it }
        synchronized(bundledAnchorsLock) {
            cachedBundledAnchors?.let { return it }
            val loaded = runCatching {
                context.applicationContext.resources.openRawResource(R.raw.safar_public_roots).use { stream ->
                    loadTrustAnchorsFromPemStream(stream)
                }
            }.getOrDefault(emptySet())
            cachedBundledAnchors = loaded
            return loaded
        }
    }

    internal fun loadTrustAnchorsFromPemStream(input: InputStream): Set<TrustAnchor> = runCatching {
        val cf = CertificateFactory.getInstance("X.509")
        cf.generateCertificates(input)
            .filterIsInstance<X509Certificate>()
            .filter { cert ->
                runCatching { cert.checkValidity() }.isSuccess && cert.basicConstraints >= 0
            }
            .map { TrustAnchor(it, null) }
            .toSet()
    }.getOrDefault(emptySet())

    @Suppress("DEPRECATION")
    fun extractX509Certificate(sslCert: SslCertificate?): X509Certificate? {
        if (sslCert == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            sslCert.x509Certificate?.let { return it }
        }
        val bundle = SslCertificate.saveState(sslCert)
        val bytes = bundle.getByteArray("x509-certificate") ?: return null
        return runCatching {
            CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(bytes)) as? X509Certificate
        }.getOrNull()
    }

    private val hexDigits = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )

    fun fingerprintSha256(cert: X509Certificate?): String {
        if (cert == null) return ""
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            val chars = CharArray(digest.size * 2)
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                chars[i * 2] = hexDigits[v ushr 4]
                chars[i * 2 + 1] = hexDigits[v and 0x0F]
            }
            String(chars)
        }.getOrDefault("")
    }

    fun verifyWithAia(
        host: String?,
        sslCert: SslCertificate?,
        port: Int = DEFAULT_HTTPS_PORT,
        context: Context? = null
    ): Boolean {
        val cleanHost = host?.trim()?.trimEnd('.')?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() } ?: return false
        val safePort = if (port in 1..65535) port else DEFAULT_HTTPS_PORT
        val leafCert = extractX509Certificate(sslCert) ?: return false
        val fingerprint = fingerprintSha256(leafCert)
        val extraAnchors = context?.let(::ensureBundledAnchorsLoaded)
            ?: cachedBundledAnchors
            ?: emptySet()
        val cacheKey = "$cleanHost:$safePort|$fingerprint|${extraAnchors.size}"

        if (fingerprint.isNotEmpty() && verifiedHostFingerprints.contains(cacheKey)) {
            return true
        }
        val failedAt = if (fingerprint.isNotEmpty()) failedHostFingerprints[cacheKey] else null
        if (failedAt != null && System.currentTimeMillis() - failedAt < NEGATIVE_CACHE_MS) {
            return false
        }

        if (inFlightLocks.size > 256) {
            inFlightLocks.clear()
        }
        val lock = inFlightLocks.computeIfAbsent(cacheKey) { Any() }
        synchronized(lock) {
            if (fingerprint.isNotEmpty() && verifiedHostFingerprints.contains(cacheKey)) {
                return true
            }
            val recentFail = if (fingerprint.isNotEmpty()) failedHostFingerprints[cacheKey] else null
            if (recentFail != null && System.currentTimeMillis() - recentFail < NEGATIVE_CACHE_MS) {
                return false
            }

            val mergedAnchors = if (extraAnchors.isEmpty()) {
                cachedAnchors
            } else {
                LinkedHashSet<TrustAnchor>(cachedAnchors.size + extraAnchors.size).apply {
                    addAll(cachedAnchors)
                    addAll(extraAnchors)
                }
            }

            val valid = verifyChainInternal(
                cleanHost = cleanHost,
                leafCert = leafCert,
                anchors = mergedAnchors,
                handshakeCertsProvider = { fetchServerHandshakeChain(cleanHost, safePort) },
                aiaCertFetcher = { url -> fetchCertificates(CertificateFactory.getInstance("X.509"), url) }
            )

            if (fingerprint.isNotEmpty()) {
                if (valid) {
                    if (verifiedHostFingerprints.size > 512) verifiedHostFingerprints.clear()
                    verifiedHostFingerprints.add(cacheKey)
                    failedHostFingerprints.remove(cacheKey)
                } else {
                    if (failedHostFingerprints.size > 512) failedHostFingerprints.clear()
                    failedHostFingerprints[cacheKey] = System.currentTimeMillis()
                }
            }
            return valid
        }
    }

    internal fun verifyChainInternal(
        cleanHost: String,
        leafCert: X509Certificate,
        anchors: Set<TrustAnchor>,
        handshakeCertsProvider: () -> List<X509Certificate>,
        aiaCertFetcher: (String) -> List<X509Certificate>
    ): Boolean {
        return runCatching {
            leafCert.checkValidity()
            if (!matchesHostname(cleanHost, leafCert)) return@runCatching false
            if (anchors.isEmpty()) return@runCatching false

            val candidateCerts = LinkedHashMap<String, X509Certificate>()
            val leafFp = fingerprintSha256(leafCert)
            if (leafFp.isEmpty()) return@runCatching false
            candidateCerts[leafFp] = leafCert

            fun addCandidate(cert: X509Certificate): Boolean {
                val fp = fingerprintSha256(cert)
                if (fp.isEmpty() || candidateCerts.containsKey(fp)) return false
                val isValidDate = runCatching { cert.checkValidity() }.isSuccess
                if (!isValidDate) return false
                // Only add CA certificates as intermediate candidates
                if (cert.basicConstraints < 0) return false
                candidateCerts[fp] = cert
                return true
            }

            // 1. Direct leaf -> trust anchor check
            if (buildAndValidatePath(leafCert, candidateCerts.values, anchors)) {
                return@runCatching true
            }

            // 2. Inspect server-sent TLS handshake chain (SslError.certificate only carries the leaf)
            val aiaQueue = ArrayDeque<X509Certificate>()
            aiaQueue.addLast(leafCert)

            val peerCerts = runCatching { handshakeCertsProvider() }.getOrDefault(emptyList())
            if (peerCerts.isNotEmpty()) {
                val peerLeafMatches = peerCerts[0].encoded.contentEquals(leafCert.encoded)
                val intermediates = if (peerLeafMatches) peerCerts.drop(1) else peerCerts.filter { it.basicConstraints >= 0 }
                for (peerCert in intermediates) {
                    if (addCandidate(peerCert) && !isSelfSigned(peerCert)) {
                        aiaQueue.addLast(peerCert)
                    }
                }
                if (buildAndValidatePath(leafCert, candidateCerts.values, anchors)) {
                    return@runCatching true
                }
            }

            // 3. BFS AIA (caIssuers) resolution across leaf and discovered intermediates
            val visitedUrls = mutableSetOf<String>()
            var processedCerts = 0

            while (aiaQueue.isNotEmpty() &&
                processedCerts < MAX_AIA_CERTS_PROCESSED &&
                visitedUrls.size < MAX_AIA_URLS &&
                candidateCerts.size < MAX_TOTAL_CANDIDATE_CERTS
            ) {
                val current = aiaQueue.removeFirst()
                processedCerts++

                val aiaUrls = extractAiaCaIssuersUrls(current)
                    .filter { it !in visitedUrls }
                if (aiaUrls.isEmpty()) continue

                for (aiaUrl in aiaUrls) {
                    if (visitedUrls.size >= MAX_AIA_URLS) break
                    visitedUrls.add(aiaUrl)

                    val downloaded = runCatching { aiaCertFetcher(aiaUrl) }.getOrDefault(emptyList())
                    var addedFromUrl = false
                    for (candidate in downloaded) {
                        if (candidateCerts.size >= MAX_TOTAL_CANDIDATE_CERTS) break
                        if (addCandidate(candidate)) {
                            addedFromUrl = true
                            if (!isSelfSigned(candidate)) {
                                aiaQueue.addLast(candidate)
                            }
                        }
                    }

                    if (addedFromUrl && buildAndValidatePath(leafCert, candidateCerts.values, anchors)) {
                        return@runCatching true
                    }
                }
            }

            buildAndValidatePath(leafCert, candidateCerts.values, anchors)
        }.getOrDefault(false)
    }

    internal fun buildAndValidatePath(
        leafCert: X509Certificate,
        candidates: Collection<X509Certificate>,
        anchors: Set<TrustAnchor>
    ): Boolean {
        val selector = X509CertSelector().apply {
            certificate = leafCert
        }
        val storeCerts = LinkedHashMap<String, X509Certificate>()
        val leafFp = fingerprintSha256(leafCert)
        if (leafFp.isNotEmpty()) {
            storeCerts[leafFp] = leafCert
        }
        for (cert in candidates) {
            if (cert.encoded.contentEquals(leafCert.encoded)) continue
            if (isSelfSigned(cert)) continue
            val fp = fingerprintSha256(cert)
            if (fp.isNotEmpty()) {
                storeCerts[fp] = cert
            }
        }

        val store = runCatching {
            CertStore.getInstance(
                "Collection",
                CollectionCertStoreParameters(storeCerts.values.toList())
            )
        }.getOrNull() ?: return false

        val params = runCatching {
            PKIXBuilderParameters(anchors, selector).apply {
                isRevocationEnabled = false
                maxPathLength = 8
                addCertStore(store)
            }
        }.getOrNull() ?: return false

        return runCatching {
            val builder = CertPathBuilder.getInstance("PKIX")
            val result = builder.build(params) as? PKIXCertPathBuilderResult
            result != null && result.trustAnchor != null
        }.getOrDefault(false)
    }

    private fun isSelfSigned(cert: X509Certificate): Boolean =
        cert.subjectX500Principal == cert.issuerX500Principal

    private fun loadSystemTrustAnchorsInternal(): Set<TrustAnchor> {
        val byEncoded = LinkedHashMap<String, X509Certificate>()

        runCatching {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            val x509Tm = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
            x509Tm?.acceptedIssuers?.forEach { cert ->
                val fp = fingerprintSha256(cert)
                if (fp.isNotEmpty()) byEncoded.putIfAbsent(fp, cert)
            }
        }

        runCatching {
            val ks = KeyStore.getInstance("AndroidCAStore")
            ks.load(null, null)
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                val cert = ks.getCertificate(alias) as? X509Certificate ?: continue
                val fp = fingerprintSha256(cert)
                if (fp.isNotEmpty()) byEncoded.putIfAbsent(fp, cert)
            }
        }

        return byEncoded.values.map { TrustAnchor(it, null) }.toSet()
    }

    private fun fetchServerHandshakeChain(host: String, port: Int): List<X509Certificate> {
        val publicAddrs = BrowserSecurityHelper.resolveAllPublicAddresses(host)
        if (publicAddrs.isEmpty()) return emptyList()
        val captured = AtomicReference<List<X509Certificate>>(emptyList())

        // Capture-only probe TrustManager: always throws CertificateException so no session
        // is ever accepted or cached; captured certificates are strictly validated via PKIX.
        val captureTrustManager = object : X509ExtendedTrustManager() {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (!chain.isNullOrEmpty()) {
                    captured.set(chain.toList())
                }
                throw CertificateException("Inspection probe only")
            }

            override fun checkClientTrusted(
                chain: Array<out X509Certificate>?,
                authType: String?,
                socket: Socket?
            ) {}

            override fun checkServerTrusted(
                chain: Array<out X509Certificate>?,
                authType: String?,
                socket: Socket?
            ) {
                checkServerTrusted(chain, authType)
            }

            override fun checkClientTrusted(
                chain: Array<out X509Certificate>?,
                authType: String?,
                engine: SSLEngine?
            ) {}

            override fun checkServerTrusted(
                chain: Array<out X509Certificate>?,
                authType: String?,
                engine: SSLEngine?
            ) {
                checkServerTrusted(chain, authType)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = runCatching {
            SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(captureTrustManager), null)
            }
        }.getOrNull() ?: return emptyList()

        // Try IPv4 addresses first on dual-stack Android networks where IPv6 routes may time out
        val orderedAddrs = publicAddrs.sortedBy { it.address.size }
        for (addr in orderedAddrs.take(4)) {
            runCatching {
                Socket().use { rawSocket ->
                    rawSocket.connect(InetSocketAddress(addr, port), 3000)
                    rawSocket.soTimeout = 3500
                    val sslSocket = (sslContext.socketFactory.createSocket(
                        rawSocket,
                        host,
                        port,
                        true
                    ) as SSLSocket)
                    sslSocket.use { s ->
                        if (!isIpLiteral(host)) {
                            runCatching {
                                val params = s.sslParameters
                                params.serverNames = listOf(SNIHostName(host))
                                s.sslParameters = params
                            }
                        }
                        runCatching { s.startHandshake() }
                    }
                }
            }
            val result = captured.get()
            if (result.isNotEmpty()) return result
        }
        return captured.get()
    }

    private fun fetchCertificates(
        certFactory: CertificateFactory,
        rawUrl: String
    ): List<X509Certificate> {
        fetchedCertCache[rawUrl]?.let { return it }

        val bytes = downloadCertBytesWithSafeRedirects(rawUrl, maxRedirects = MAX_REDIRECTS)
        if (bytes.isEmpty()) return emptyList()

        val certs = decodeCertificates(certFactory, bytes)
        if (certs.isNotEmpty()) {
            if (fetchedCertCache.size >= 128) {
                fetchedCertCache.clear()
            }
            fetchedCertCache[rawUrl] = certs
        }
        return certs
    }

    internal fun decodeCertificates(
        certFactory: CertificateFactory,
        rawBytes: ByteArray
    ): List<X509Certificate> {
        if (rawBytes.isEmpty()) return emptyList()
        val bytes = stripUtf8Bom(rawBytes)

        val direct = runCatching {
            certFactory.generateCertificates(ByteArrayInputStream(bytes))
                .filterIsInstance<X509Certificate>()
        }.getOrDefault(emptyList())
        if (direct.isNotEmpty()) return direct

        val pkcs7Der = runCatching {
            certFactory.generateCertPath(ByteArrayInputStream(bytes), "PKCS7")
                .certificates
                .filterIsInstance<X509Certificate>()
        }.getOrDefault(emptyList())
        if (pkcs7Der.isNotEmpty()) return pkcs7Der

        val text = runCatching { String(bytes, StandardCharsets.US_ASCII).trim() }.getOrNull()
        if (!text.isNullOrEmpty()) {
            val beginCertIdx = text.indexOf("-----BEGIN CERTIFICATE-----")
            if (beginCertIdx > 0) {
                val trimmedPem = text.substring(beginCertIdx).toByteArray(StandardCharsets.US_ASCII)
                val pemCerts = runCatching {
                    certFactory.generateCertificates(ByteArrayInputStream(trimmedPem))
                        .filterIsInstance<X509Certificate>()
                }.getOrDefault(emptyList())
                if (pemCerts.isNotEmpty()) return pemCerts
            }

            val pkcs7Block = extractPemBlock(text, "PKCS7") ?: extractPemBlock(text, "CMS")
            if (pkcs7Block != null) {
                val decoded = decodeBase64(pkcs7Block)
                if (decoded.isNotEmpty()) {
                    val pemPkcs7 = runCatching {
                        certFactory.generateCertPath(ByteArrayInputStream(decoded), "PKCS7")
                            .certificates
                            .filterIsInstance<X509Certificate>()
                    }.getOrDefault(emptyList())
                    if (pemPkcs7.isNotEmpty()) return pemPkcs7
                }
            }

            if (!text.contains("-----BEGIN")) {
                val bareDecoded = decodeBase64(text)
                if (bareDecoded.isNotEmpty()) {
                    val bareX509 = runCatching {
                        certFactory.generateCertificates(ByteArrayInputStream(bareDecoded))
                            .filterIsInstance<X509Certificate>()
                    }.getOrDefault(emptyList())
                    if (bareX509.isNotEmpty()) return bareX509

                    val barePkcs7 = runCatching {
                        certFactory.generateCertPath(ByteArrayInputStream(bareDecoded), "PKCS7")
                            .certificates
                            .filterIsInstance<X509Certificate>()
                    }.getOrDefault(emptyList())
                    if (barePkcs7.isNotEmpty()) return barePkcs7
                }
            }
        }
        return emptyList()
    }

    private fun stripUtf8Bom(bytes: ByteArray): ByteArray {
        return if (bytes.size >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB &&
            (bytes[2].toInt() and 0xFF) == 0xBF
        ) {
            bytes.copyOfRange(3, bytes.size)
        } else {
            bytes
        }
    }

    private fun extractPemBlock(text: String, label: String): String? {
        val startMarker = "-----BEGIN $label-----"
        val endMarker = "-----END $label-----"
        val start = text.indexOf(startMarker)
        if (start == -1) return null
        val contentStart = start + startMarker.length
        val end = text.indexOf(endMarker, contentStart)
        if (end == -1) return null
        return text.substring(contentStart, end)
    }

    private fun decodeBase64(input: String): ByteArray {
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bitsCollected = 0
        for (ch in input) {
            if (ch.isWhitespace()) continue
            if (ch == '=') break
            val value = when (ch) {
                in 'A'..'Z' -> ch.code - 'A'.code
                in 'a'..'z' -> ch.code - 'a'.code + 26
                in '0'..'9' -> ch.code - '0'.code + 52
                '+' -> 62
                '/' -> 63
                else -> return ByteArray(0)
            }
            buffer = (buffer shl 6) or value
            bitsCollected += 6
            if (bitsCollected >= 8) {
                bitsCollected -= 8
                out.write((buffer shr bitsCollected) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    internal fun resolveRedirectUrl(baseUrl: String, locationHeader: String): String? = runCatching {
        URL(URL(baseUrl), locationHeader.trim()).toString()
    }.getOrNull()

    private fun downloadCertBytesWithSafeRedirects(startUrl: String, maxRedirects: Int): ByteArray {
        var currentUrl = startUrl
        for (hop in 0..maxRedirects) {
            val parsed = runCatching { Uri.parse(currentUrl) }.getOrNull() ?: return ByteArray(0)
            val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return ByteArray(0)
            if (scheme != "http" && scheme != "https") return ByteArray(0)
            val host = parsed.host?.takeIf { it.isNotBlank() } ?: return ByteArray(0)
            if (resolvePublicAddress(host) == null) return ByteArray(0)

            val result = runCatching {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty(
                        "Accept",
                        "application/pkix-cert, application/x-x509-ca-cert, application/pkcs7-mime, application/x-pem-file, */*;q=0.8"
                    )
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    )
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val location = conn.getHeaderField("Location")?.takeIf { it.isNotBlank() }
                        return@runCatching location to null
                    }
                    if (code !in 200..299) return@runCatching null to ByteArray(0)
                    val bytes = conn.inputStream.use { input ->
                        val buffer = ByteArray(4096)
                        val out = ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_CERT_BYTES) return@use ByteArray(0)
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }
                    null to bytes
                } finally {
                    conn.disconnect()
                }
            }.getOrNull() ?: return ByteArray(0)

            val nextLocation = result.first
            val data = result.second
            if (data != null) return data
            if (nextLocation.isNullOrBlank()) return ByteArray(0)
            currentUrl = resolveRedirectUrl(currentUrl, nextLocation) ?: return ByteArray(0)
        }
        return ByteArray(0)
    }

    private fun resolvePublicAddress(host: String): InetAddress? =
        BrowserSecurityHelper.resolvePublicAddress(host)

    private fun isIpLiteral(host: String): Boolean {
        val clean = host.removePrefix("[").removeSuffix("]")
        if (clean.contains(':')) return true
        val parts = clean.split('.')
        return parts.size == 4 && parts.all { part ->
            part.toIntOrNull()?.let { it in 0..255 } == true
        }
    }

    internal fun matchesHostname(host: String, cert: X509Certificate): Boolean {
        val normalizedHost = host.trim().trimEnd('.').lowercase(Locale.ROOT)
        val sans = runCatching { cert.subjectAlternativeNames }.getOrNull()
        if (!sans.isNullOrEmpty()) {
            var hasDnsOrIpSan = false
            for (entry in sans) {
                if (entry.size < 2) continue
                val type = entry[0] as? Int ?: continue
                val value = (entry[1] as? String)?.trim()?.trimEnd('.')?.lowercase(Locale.ROOT)
                    ?: continue
                if (type == 2) { // dNSName
                    hasDnsOrIpSan = true
                    if (matchesDnsPattern(normalizedHost, value)) return true
                } else if (type == 7) { // iPAddress
                    hasDnsOrIpSan = true
                    if (normalizedHost == value) return true
                }
            }
            if (hasDnsOrIpSan) return false
        }
        val cn = extractCommonName(cert.subjectX500Principal.name) ?: return false
        return matchesDnsPattern(normalizedHost, cn.trimEnd('.').lowercase(Locale.ROOT))
    }

    private fun matchesDnsPattern(host: String, pattern: String): Boolean {
        if (host == pattern) return true
        if (!pattern.startsWith("*.")) return false
        val suffix = pattern.removePrefix("*") // e.g. ".example.com"
        if (suffix.count { it == '.' } < 2) return false
        if (!host.endsWith(suffix)) return false
        val prefix = host.removeSuffix(suffix)
        return prefix.isNotEmpty() && !prefix.contains('.')
    }

    private fun extractCommonName(dn: String): String? {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var escaped = false
        for (ch in dn) {
            if (escaped) {
                current.append(ch)
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == ',') {
                tokens.add(current.toString())
                current.clear()
            } else {
                current.append(ch)
            }
        }
        if (current.isNotEmpty()) {
            tokens.add(current.toString())
        }
        for (part in tokens) {
            val trimmed = part.trim()
            if (trimmed.startsWith("CN=", ignoreCase = true)) {
                return trimmed.substring(3).trim()
            }
        }
        return null
    }

    internal fun extractAiaCaIssuersUrls(cert: X509Certificate): List<String> {
        val extBytes = cert.getExtensionValue(AIA_OID) ?: return emptyList()
        val innerBytes = unwrapDerOctetString(extBytes) ?: return emptyList()
        val urls = mutableListOf<String>()

        var i = 0
        while (i <= innerBytes.size - CA_ISSUERS_OID_DER.size - 2) {
            var matched = true
            for (j in CA_ISSUERS_OID_DER.indices) {
                if (innerBytes[i + j] != CA_ISSUERS_OID_DER[j]) {
                    matched = false
                    break
                }
            }
            if (matched) {
                val tagPos = i + CA_ISSUERS_OID_DER.size
                if (tagPos < innerBytes.size && (innerBytes[tagPos].toInt() and 0xFF) == 0x86) {
                    val lenInfo = readDerLength(innerBytes, tagPos + 1)
                    if (lenInfo != null) {
                        val (len, contentStart) = lenInfo
                        if (len in 1..2048 && contentStart + len <= innerBytes.size) {
                            val candidate = String(
                                innerBytes,
                                contentStart,
                                len,
                                StandardCharsets.US_ASCII
                            ).trim()
                            if (candidate.startsWith("http://", ignoreCase = true) ||
                                candidate.startsWith("https://", ignoreCase = true)
                            ) {
                                urls.add(candidate)
                            }
                            i = contentStart + len
                            continue
                        }
                    }
                }
            }
            i++
        }
        return urls
    }

    private fun unwrapDerOctetString(bytes: ByteArray): ByteArray? {
        if (bytes.size < 2 || (bytes[0].toInt() and 0xFF) != 0x04) return null
        val (len, start) = readDerLength(bytes, 1) ?: return null
        if (start + len > bytes.size) return null
        return bytes.copyOfRange(start, start + len)
    }

    private fun readDerLength(bytes: ByteArray, offset: Int): Pair<Int, Int>? {
        if (offset >= bytes.size) return null
        val first = bytes[offset].toInt() and 0xFF
        if (first < 0x80) return first to (offset + 1)
        val numBytes = first and 0x7F
        if (numBytes !in 1..3 || offset + 1 + numBytes > bytes.size) return null
        var len = 0
        for (i in 0 until numBytes) {
            len = (len shl 8) or (bytes[offset + 1 + i].toInt() and 0xFF)
        }
        return len to (offset + 1 + numBytes)
    }
}
