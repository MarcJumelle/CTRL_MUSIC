package com.ytm.cmdwidget

import java.io.File
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.util.Locale

/** Utilitaires de sécurité : validation d'IDs YouTube, chemins de cache bornés et connexions HTTPS anti-SSRF. */
object SecurityUtils {
    private const val MAX_REDIRECTS = 3
    private val YT_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val SAFE_CACHE_KEY_REGEX = Regex("[^A-Za-z0-9_-]")
    private val BLOCKED_HOSTS = setOf("localhost", "metadata.google.internal")

    /** Vérifie qu'un identifiant vidéo YouTube respecte exactement le format standard (11 caractères URL-safe). */
    fun isValidYoutubeVideoId(videoId: String?): Boolean {
        if (videoId.isNullOrBlank()) return false
        return YT_VIDEO_ID_REGEX.matches(videoId.trim())
    }

    /** Construit un chemin de fichier de cache garanti à l'intérieur de [baseDir] (protection contre le path traversal). */
    fun safeCacheFile(baseDir: File, prefix: String, rawId: String, suffix: String): File {
        val sanitized = rawId.replace(SAFE_CACHE_KEY_REGEX, "_").take(80).ifBlank { "unknown" }
        val candidate = File(baseDir, "$prefix$sanitized$suffix")
        val baseCanonical = baseDir.canonicalPath
        val targetCanonical = candidate.canonicalPath
        require(targetCanonical.startsWith(baseCanonical + File.separator)) {
            "Unsafe cache path rejected"
        }
        return candidate
    }

    /** Valide la syntaxe d'une URL HTTPS publique (sans identifiants intégrés, hôtes locaux ou IP privées). */
    fun isSafeHttpsUrlSyntax(urlString: String?): Boolean {
        if (urlString.isNullOrBlank()) return false
        val uri = try {
            URI(urlString.trim())
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https") return false
        if (!uri.rawUserInfo.isNullOrEmpty()) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (host.isBlank() || host in BLOCKED_HOSTS || host.endsWith(".local")) return false
        if (isPrivateOrLoopbackLiteral(host)) return false
        return true
    }

    private fun isPrivateOrLoopbackLiteral(host: String): Boolean {
        val bare = host.removePrefix("[").removeSuffix("]")
        if (bare == "127.0.0.1" || bare == "0.0.0.0" || bare == "::1" || bare == "169.254.169.254") {
            return true
        }
        val parts = bare.split(".")
        if (parts.size == 4 && parts.all { p -> p.toIntOrNull()?.let { it in 0..255 } == true }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 10 || a == 127 || a == 0 ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168)
        }
        return false
    }

    private fun resolvesToPublicAddress(host: String): Boolean {
        return try {
            val addresses = InetAddress.getAllByName(host)
            addresses.isNotEmpty() && addresses.none { addr ->
                addr.isLoopbackAddress ||
                    addr.isAnyLocalAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isMulticastAddress
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Ouvre une connexion HTTPS sécurisée en validant chaque redirection (pas de downgrade HTTP,
     * pas d'accès loopback/privé/link-local). L'appelant doit appeler conn.disconnect().
     */
    fun openSafeHttpsConnection(
        urlString: String,
        timeoutMs: Int,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        doOutput: Boolean = false,
        fixedContentLength: Int? = null
    ): HttpURLConnection? {
        var currentUrl = urlString.trim()
        for (hop in 0..MAX_REDIRECTS) {
            if (!isSafeHttpsUrlSyntax(currentUrl)) return null
            val uri = try { URI(currentUrl) } catch (_: Exception) { return null }
            val host = uri.host ?: return null
            if (!resolvesToPublicAddress(host)) return null

            val conn = try {
                (URL(currentUrl).openConnection() as? HttpURLConnection) ?: return null
            } catch (_: Exception) {
                return null
            }
            conn.apply {
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = method
                this.doOutput = doOutput
                if (fixedContentLength != null) {
                    setFixedLengthStreamingMode(fixedContentLength)
                }
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }

            if (doOutput || method != "GET") {
                return conn
            }

            val code = try {
                conn.responseCode
            } catch (_: Exception) {
                conn.disconnect()
                return null
            }

            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || hop == MAX_REDIRECTS) return null
                currentUrl = try {
                    URI(currentUrl).resolve(location).toString()
                } catch (_: Exception) {
                    return null
                }
                continue
            }
            return conn
        }
        return null
    }

    /** Lit un flux jusqu'à [maxBytes] octets ; retourne null si la taille dépasse le plafond (anti-OOM). */
    fun readBytesWithLimit(input: InputStream, maxBytes: Int): ByteArray? {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
