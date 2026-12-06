package com.example.media

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.model.LanServerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-Kotlin Coroutine HTTP/1.1 Media Range Server & Kuro Web Companion.
 *
 * Powers:
 * 1. Zero-Cloud LAN Wi-Fi Watch Parties (other phones, laptops, smart TVs on Wi-Fi stream directly).
 * 2. Local-File Casting Bridge (serves `content://` / `file://` over HTTP Range to Chromecast/DLNA/AirPlay).
 * 3. Tokenized per-session security + RFC 7233 `206 Partial Content` / `416 Range Not Satisfiable`.
 * 4. Built-in Mint Obsidian HTML5 Web Companion at `/` with live `/api/sync` polling.
 */
class KuroLanHttpServer(
    private val context: Context? = null
) {
    interface StreamSource {
        val totalLength: Long
        val mimeType: String
        val fileName: String
        fun openAt(offset: Long): InputStream
    }

    data class SyncSnapshot(
        val title: String = "Kuro LAN Theater",
        val playing: Boolean = false,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val playbackSpeed: Float = 1f,
        val updatedAtMs: Long = System.currentTimeMillis()
    )

    private val _status = MutableStateFlow(LanServerStatus())
    val status: StateFlow<LanServerStatus> = _status.asStateFlow()

    @Volatile
    private var activeSource: StreamSource? = null

    @Volatile
    private var activeSubtitleVtt: String = ""

    @Volatile
    private var syncSnapshot: SyncSnapshot = SyncSnapshot()

    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private val activeConnections = AtomicInteger(0)

    fun updateSyncSnapshot(snapshot: SyncSnapshot) {
        syncSnapshot = snapshot
    }

    fun updateSubtitleVtt(vttContent: String) {
        activeSubtitleVtt = vttContent
    }

    fun startWithLocalUri(
        sourceUrl: String,
        title: String,
        preferredPort: Int = 0
    ): Result<LanServerStatus> {
        val ctx = context ?: return Result.failure(IllegalStateException("Context required for URI streaming"))
        val source = buildUriStreamSource(ctx, sourceUrl, title)
            ?: return Result.failure(IllegalArgumentException("Unable to open local media file for LAN hosting"))
        return start(source, title, preferredPort)
    }

    fun start(
        source: StreamSource,
        title: String,
        preferredPort: Int = 0
    ): Result<LanServerStatus> {
        stop()
        return runCatching {
            val ss = ServerSocket(preferredPort).apply {
                reuseAddress = true
            }
            val actualPort = ss.localPort
            val hostIp = resolveLocalWifiIpv4()
            val token = generateSessionToken()

            activeSource = source
            syncSnapshot = syncSnapshot.copy(title = title)
            serverSocket = ss

            val srvScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = srvScope
            acceptJob = srvScope.launch {
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: SocketException) {
                        break
                    } catch (e: Exception) {
                        Log.w("KuroLanHttpServer", "Accept error: ${e.message}")
                        continue
                    }
                    srvScope.launch {
                        handleClient(client, token)
                    }
                }
            }

            val streamUrl = "http://$hostIp:$actualPort/stream?token=$token"
            val webUrl = "http://$hostIp:$actualPort/?token=$token"
            val newStatus = LanServerStatus(
                running = true,
                hostIp = hostIp,
                port = actualPort,
                sessionToken = token,
                streamUrl = streamUrl,
                webCompanionUrl = webUrl,
                activeTitle = title,
                connectedClients = 0,
                error = null
            )
            _status.value = newStatus
            newStatus
        }.onFailure { err ->
            _status.value = LanServerStatus(running = false, error = err.message ?: "Failed to start LAN server")
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSource = null
        activeConnections.set(0)
        _status.value = LanServerStatus()
    }

    private fun handleClient(socket: Socket, expectedToken: String) {
        val count = activeConnections.incrementAndGet()
        _status.value = _status.value.copy(connectedClients = count)
        try {
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]

            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            val path = rawTarget.substringBefore("?")
            val queryParams = parseQueryParams(rawTarget.substringAfter("?", ""))
            val providedToken = queryParams["token"] ?: headers["x-kuro-token"].orEmpty()

            if (providedToken != expectedToken) {
                writeSimpleResponse(output, 403, "Forbidden", "text/plain", "Invalid or missing Kuro LAN session token.")
                return
            }

            when (path) {
                "/", "/index.html" -> {
                    val html = buildWebCompanionHtml(expectedToken, syncSnapshot.title)
                    writeSimpleResponse(output, 200, "OK", "text/html; charset=utf-8", html)
                }
                "/api/sync" -> {
                    val snap = syncSnapshot
                    val safeTitle = snap.title
                        .replace("\\", "\\\\")
                        .replace("\"", "\\\"")
                        .replace("\n", " ")
                        .replace("\r", " ")
                    val json = "{" +
                        "\"title\":\"$safeTitle\"," +
                        "\"playing\":${snap.playing}," +
                        "\"positionMs\":${snap.positionMs}," +
                        "\"durationMs\":${snap.durationMs}," +
                        "\"playbackSpeed\":${snap.playbackSpeed.toDouble()}," +
                        "\"serverNowMs\":${System.currentTimeMillis()}," +
                        "\"updatedAtMs\":${snap.updatedAtMs}" +
                        "}"
                    writeSimpleResponse(output, 200, "OK", "application/json; charset=utf-8", json)
                }
                "/subtitles.vtt" -> {
                    val vtt = activeSubtitleVtt.ifBlank { "WEBVTT\n\n" }
                    writeSimpleResponse(output, 200, "OK", "text/vtt; charset=utf-8", vtt)
                }
                "/stream" -> {
                    val src = activeSource
                    if (src == null) {
                        writeSimpleResponse(output, 404, "Not Found", "text/plain", "No active stream")
                        return
                    }
                    serveMediaStream(output, method, headers["range"], src)
                }
                else -> {
                    writeSimpleResponse(output, 404, "Not Found", "text/plain", "Not Found")
                }
            }
        } catch (_: Exception) {
            // Client closed connection or timed out cleanly
        } finally {
            runCatching { socket.close() }
            val remaining = activeConnections.decrementAndGet().coerceAtLeast(0)
            if (_status.value.running) {
                _status.value = _status.value.copy(connectedClients = remaining)
            }
        }
    }

    private fun serveMediaStream(
        output: OutputStream,
        method: String,
        rangeHeader: String?,
        source: StreamSource
    ) {
        val total = source.totalLength
        if (total <= 0L) {
            writeSimpleResponse(output, 500, "Internal Server Error", "text/plain", "Empty media source")
            return
        }

        val range = parseByteRange(rangeHeader, total)
        if (rangeHeader != null && range == null) {
            val resp = buildString {
                append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                append("Content-Range: bytes */$total\r\n")
                append("Content-Length: 0\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(resp.toByteArray(Charsets.US_ASCII))
            output.flush()
            return
        }

        val start = range?.first ?: 0L
        val end = range?.last ?: (total - 1L)
        val contentLength = (end - start + 1L).coerceAtLeast(0L)
        val isPartial = range != null

        val headerStr = buildString {
            if (isPartial) {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Range: bytes $start-$end/$total\r\n")
            } else {
                append("HTTP/1.1 200 OK\r\n")
            }
            append("Content-Type: ${source.mimeType}\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLength\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headerStr.toByteArray(Charsets.US_ASCII))
        output.flush()

        if (method == "HEAD") return

        source.openAt(start).use { stream ->
            val buf = ByteArray(64 * 1024)
            var remaining = contentLength
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val n = stream.read(buf, 0, toRead)
                if (n <= 0) break
                output.write(buf, 0, n)
                remaining -= n
            }
            output.flush()
        }
    }

    private fun writeSimpleResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: String
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val hdr = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(hdr.toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun readAsciiLine(input: InputStream): String? {
        val sb = StringBuilder()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) {
                if (prev == '\r'.code && sb.isNotEmpty()) sb.setLength(sb.length - 1)
                return sb.toString()
            }
            sb.append(b.toChar())
            prev = b
            if (sb.length > 4096) return sb.toString()
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
            val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            k to v
        }.toMap()
    }

    private fun buildWebCompanionHtml(token: String, title: String): String {
        val safeTitle = title.replace("<", "&lt;").replace(">", "&gt;")
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>Kuro LAN Theater — $safeTitle</title>
              <style>
                :root { --mint:#CCFFEE; --bg:#040808; --card:#0B1413; --text:#EEFAF6; --sub:#84A89E; }
                * { box-sizing:border-box; margin:0; padding:0; }
                body { background:var(--bg); color:var(--text); font-family:system-ui,-apple-system,sans-serif; min-height:100vh; display:flex; flex-direction:column; align-items:center; padding:18px; }
                .shell { width:100%; max-width:980px; background:var(--card); border:1px solid rgba(204,255,238,0.16); border-radius:22px; padding:18px; box-shadow:0 20px 60px rgba(0,0,0,0.65); }
                .hdr { display:flex; justify-content:space-between; align-items:center; gap:12px; margin-bottom:14px; flex-wrap:wrap; }
                .badge { background:rgba(204,255,238,0.14); color:var(--mint); border:1px solid rgba(204,255,238,0.35); border-radius:999px; padding:4px 12px; font-size:12px; font-weight:700; }
                h1 { font-size:18px; font-weight:700; color:var(--mint); }
                video { width:100%; max-height:70vh; border-radius:16px; background:#000; outline:none; }
                .bar { display:flex; justify-content:space-between; align-items:center; margin-top:12px; font-size:13px; color:var(--sub); gap:10px; flex-wrap:wrap; }
                button { background:var(--mint); color:#041510; border:none; border-radius:999px; padding:8px 16px; font-weight:700; cursor:pointer; }
              </style>
            </head>
            <body>
              <div class="shell">
                <div class="hdr">
                  <h1>$safeTitle</h1>
                  <span class="badge" id="syncBadge">LAN DIRECT SYNC</span>
                </div>
                <video id="vid" controls playsinline preload="metadata" src="/stream?token=$token">
                  <track kind="subtitles" srclang="en" label="Kuro Subtitles" src="/subtitles.vtt?token=$token" default/>
                </video>
                <div class="bar">
                  <span id="statusText">Connected to Kuro Host over Wi-Fi LAN</span>
                  <button onclick="syncNow(true)">Resync Now</button>
                </div>
              </div>
              <script>
                const vid = document.getElementById('vid');
                const badge = document.getElementById('syncBadge');
                const statusText = document.getElementById('statusText');
                async function syncNow(force) {
                  try {
                    const r = await fetch('/api/sync?token=$token');
                    const d = await r.json();
                    const targetSec = (d.positionMs || 0) / 1000.0;
                    const drift = Math.abs((vid.currentTime || 0) - targetSec);
                    if (force || drift > 1.2) { vid.currentTime = targetSec; }
                    if (d.playing && vid.paused) { vid.play().catch(()=>{}); }
                    if (!d.playing && !vid.paused) { vid.pause(); }
                    badge.textContent = d.playing ? 'SYNCED • PLAYING' : 'SYNCED • PAUSED';
                    statusText.textContent = d.title + ' • Drift ' + Math.round(drift * 1000) + 'ms';
                  } catch (e) { badge.textContent = 'RECONNECTING…'; }
                }
                setInterval(() => syncNow(false), 2000);
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildUriStreamSource(ctx: Context, sourceUrl: String, title: String): StreamSource? {
        val mime = guessMimeType(title.ifBlank { sourceUrl })
        return when {
            sourceUrl.startsWith("file://") -> {
                val path = Uri.parse(sourceUrl).path ?: return null
                val file = File(path)
                if (!file.exists()) return null
                FileStreamSource(file, mime)
            }
            sourceUrl.startsWith("content://") -> {
                val uri = Uri.parse(sourceUrl)
                val len = runCatching {
                    ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                }.getOrDefault(-1L)
                if (len <= 0L) return null
                object : StreamSource {
                    override val totalLength: Long = len
                    override val mimeType: String = mime
                    override val fileName: String = title
                    override fun openAt(offset: Long): InputStream {
                        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r")
                            ?: throw java.io.IOException("Unable to open SAF descriptor")
                        val fis = FileInputStream(pfd.fileDescriptor)
                        if (offset > 0L) {
                            fis.channel.position(offset)
                        }
                        return object : InputStream() {
                            override fun read(): Int = fis.read()
                            override fun read(b: ByteArray, off: Int, l: Int): Int = fis.read(b, off, l)
                            override fun close() {
                                runCatching { fis.close() }
                                runCatching { pfd.close() }
                            }
                        }
                    }
                }
            }
            else -> null
        }
    }

    class FileStreamSource(
        private val file: File,
        override val mimeType: String = guessMimeType(file.name)
    ) : StreamSource {
        override val totalLength: Long = file.length()
        override val fileName: String = file.name
        override fun openAt(offset: Long): InputStream {
            val raf = RandomAccessFile(file, "r")
            if (offset > 0L) raf.seek(offset)
            return object : InputStream() {
                override fun read(): Int = raf.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int = raf.read(b, off, len)
                override fun close() {
                    runCatching { raf.close() }
                }
            }
        }
    }

    class ByteArrayStreamSource(
        private val data: ByteArray,
        override val fileName: String = "video.mp4",
        override val mimeType: String = "video/mp4"
    ) : StreamSource {
        override val totalLength: Long = data.size.toLong()
        override fun openAt(offset: Long): InputStream {
            val off = offset.toInt().coerceIn(0, data.size)
            return java.io.ByteArrayInputStream(data, off, data.size - off)
        }
    }

    companion object {
        private val secureRandom = SecureRandom()

        fun generateSessionToken(): String {
            val bytes = ByteArray(12)
            secureRandom.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        /**
         * Parses RFC 7233 single byte range headers (`bytes=0-1023`, `bytes=500-`, `bytes=-256`).
         * Returns null when the range is syntactically invalid or unsatisfiable (caller emits 416).
         */
        fun parseByteRange(rangeHeader: String?, totalLength: Long): LongRange? {
            if (rangeHeader.isNullOrBlank() || totalLength <= 0L) return null
            val trimmed = rangeHeader.trim()
            if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
            val spec = trimmed.substring(6).substringBefore(",").trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return null
            val startPart = spec.substring(0, dash).trim()
            val endPart = spec.substring(dash + 1).trim()

            return when {
                startPart.isEmpty() && endPart.isNotEmpty() -> {
                    val suffixLen = endPart.toLongOrNull() ?: return null
                    if (suffixLen <= 0L) return null
                    val start = (totalLength - suffixLen).coerceAtLeast(0L)
                    start until totalLength
                }
                startPart.isNotEmpty() -> {
                    val start = startPart.toLongOrNull() ?: return null
                    if (start < 0L || start >= totalLength) return null
                    val end = if (endPart.isEmpty()) {
                        totalLength - 1L
                    } else {
                        val parsedEnd = endPart.toLongOrNull() ?: return null
                        if (parsedEnd < start) return null
                        minOf(parsedEnd, totalLength - 1L)
                    }
                    start..end
                }
                else -> null
            }
        }

        fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "mkv" -> "video/x-matroska"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "ts" -> "video/mp2t"
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> "application/octet-stream"
        }

        fun resolveLocalWifiIpv4(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val preferred = interfaces.firstOrNull { iface ->
                    iface.isUp && !iface.isLoopback &&
                        (iface.name.startsWith("wlan") || iface.name.startsWith("eth") || iface.name.startsWith("ap"))
                }
                val candidates = listOfNotNull(preferred) + interfaces.filter { it.isUp && !it.isLoopback }
                for (iface in candidates) {
                    val addr = iface.inetAddresses.toList()
                        .filterIsInstance<Inet4Address>()
                        .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    if (addr != null) return addr.hostAddress ?: "127.0.0.1"
                }
                "127.0.0.1"
            }.getOrDefault("127.0.0.1")
        }
    }
}
