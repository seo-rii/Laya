package com.music.laya.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.net.UnknownHostException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.nio.channels.UnresolvedAddressException
import java.time.Duration
import javax.net.ssl.SSLException

/** Optional HTTP CONNECT endpoint for HTTPS traffic to YouTube and its media hosts. */
internal class YouTubeProxy(
    private val address: InetSocketAddress,
    private val system: ProxySelector?,
) : ProxySelector() {
    private val route = listOf(Proxy(Proxy.Type.HTTP, address))

    private fun applies(uri: URI): Boolean {
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        return domains.any { host == it || host.endsWith(".$it") }
    }

    override fun select(uri: URI): List<Proxy> =
        if (applies(uri)) route else system?.select(uri) ?: listOf(Proxy.NO_PROXY)

    override fun connectFailed(uri: URI, sa: SocketAddress, ioe: IOException) {
        if (!applies(uri)) system?.connectFailed(uri, sa, ioe)
    }

    companion object {
        private val domains = listOf("youtube.com", "youtubei.googleapis.com", "googlevideo.com", "ytimg.com")

        /** Accept a hostname or bracketed IPv6 and a port. Credentials, paths and queries are never saved. */
        fun parse(input: String): InetSocketAddress? {
            val raw = input.trim()
            if (raw.isEmpty() || raw.length > 260) return null
            val uri = runCatching { URI("http://$raw") }.getOrNull() ?: return null
            if (uri.rawAuthority != raw) return null
            if (uri.rawUserInfo != null || uri.rawPath.isNotEmpty() || uri.rawQuery != null || uri.rawFragment != null) return null
            val host = uri.host?.removeSurrounding("[", "]") ?: return null
            if (uri.port !in 1..65535) return null
            return InetSocketAddress.createUnresolved(host, uri.port)
        }
    }
}

internal object DesktopNetwork {
    private const val PROXY = "youtube_https_proxy"
    private const val VIDEO_SEARCH = "general_youtube_search"
    private val store = DesktopPersistence()
    private val general = MutableStateFlow(store.boolean(VIDEO_SEARCH, false))
    val generalYouTube = general.asStateFlow()
    val atStartup = store.string(PROXY)
    val configured get() = store.string(PROXY)
    private val system = ProxySelector.getDefault()

    /** Both shared OkHttp and the desktop's range reader capture their selector at construction. */
    fun install() {
        val address = YouTubeProxy.parse(atStartup) ?: return
        ProxySelector.setDefault(YouTubeProxy(address, system))
    }

    fun setGeneralYouTube(enabled: Boolean) {
        store.saveBoolean(VIDEO_SEARCH, enabled)
        general.value = enabled
    }

    fun saveProxy(input: String): Boolean {
        if (input.isNotBlank() && YouTubeProxy.parse(input) == null) return false
        return runCatching {
            store.saveString(PROXY, input.trim())
            store.preferences.flush()
        }.isSuccess
    }

    /** The probe uses no account client, cookies, playback URLs, redirects, or response body. */
    suspend fun diagnose(input: String): String = runInterruptible(Dispatchers.IO) {
        val endpoint = YouTubeProxy.parse(input)
        require(input.isBlank() || endpoint != null)
        val http = HttpClient.newBuilder().apply {
            connectTimeout(Duration.ofSeconds(4))
            followRedirects(HttpClient.Redirect.NEVER)
            if (endpoint != null) proxy(YouTubeProxy(endpoint, system))
            else proxy(system ?: HttpClient.Builder.NO_PROXY)
        }.build()
        buildString {
            appendLine(if (endpoint == null) "Route: system" else "Route: HTTP CONNECT")
            for (host in listOf("music.youtube.com", "www.youtube.com")) {
                val start = System.nanoTime()
                val request = HttpRequest.newBuilder(URI("https://$host/"))
                    .timeout(Duration.ofSeconds(6))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .build()
                val result = try {
                    "HTTP " + http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
                } catch (e: IOException) {
                    diagnosticFailure(e)
                }
                val elapsedMs = (System.nanoTime() - start) / 1_000_000
                appendLine("$host  $result  ${elapsedMs}ms")
            }
        }.trimEnd()
    }

    /** Existing profiles and permissions stay with the installed client or network settings. */
    suspend fun openWireGuard(): Boolean = runInterruptible(Dispatchers.IO) {
        val commands = when {
            DesktopPlatform.isMac -> listOf(listOf("/usr/bin/open", "-a", "WireGuard"))
            DesktopPlatform.isWindows -> {
                val programs = System.getenv("ProgramFiles") ?: return@runInterruptible false
                listOf(listOf(File(programs, "WireGuard/WireGuard.exe").absolutePath))
            }
            DesktopPlatform.isLinux -> listOf(
                listOf("/usr/bin/nm-connection-editor"),
                listOf("/usr/bin/gnome-control-center", "network"),
                listOf("/usr/bin/systemsettings", "kcm_networkmanagement"),
            )
            else -> emptyList()
        }
        commands.any { args ->
            if (!File(args.first()).canExecute()) return@any false
            try {
                val process = ProcessBuilder(args).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start()
                !process.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS) || process.exitValue() == 0
            } catch (_: IOException) {
                false
            }
        }
    }
}

/** Only bounded categories may be shown or copied. Throwable messages can contain private network data. */
internal fun diagnosticFailure(error: Throwable): String = when (error) {
    is HttpTimeoutException -> "TIMEOUT"
    is UnknownHostException, is UnresolvedAddressException -> "DNS_ERROR"
    is SSLException -> "TLS_ERROR"
    is ConnectException -> if (error.cause is UnresolvedAddressException || error.cause is UnknownHostException) {
        "DNS_ERROR"
    } else {
        "CONNECT_ERROR"
    }
    else -> "NETWORK_ERROR"
}
