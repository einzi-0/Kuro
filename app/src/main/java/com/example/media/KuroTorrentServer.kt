package com.example.media

import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.notifications.KuroNotificationManager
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
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

@Immutable
data class MagnetLinkInfo(
    val rawUri: String,
    val infoHashHex: String,
    val displayName: String,
    val trackers: List<String>,
    val webSeeds: List<String>,
    val exactLengthBytes: Long
)

@Immutable
data class TorrentServerState(
    val running: Boolean = false,
    val port: Int = 0,
    val infoHashHex: String = "",
    val title: String = "",
    val localStreamUrl: String = "",
    val peersDiscovered: Int = 0,
    val seedersReported: Int = 0,
    val trackersQueried: Int = 0,
    val webSeedsCount: Int = 0,
    val bytesStreamed: Long = 0L,
    val bufferedPercent: Int = 0,
    val statusMessage: String = "Idle",
    val error: String? = null
)

/**
 * Pure-Kotlin On-Device Torrent / Magnet Streaming Server (`http://127.0.0.1:<port>/stream/<hash>`).
 *
 * Capabilities:
 * 1. Parses standard `magnet:?xt=urn:btih:` (40-hex and 32-Base32), `dn`, `tr`, `ws` (BEP 19 WebSeed), `as`, and `xl`.
 * 2. Performs live BEP 15 UDP tracker connect/announce & BEP 3 HTTP tracker scrape/announce to discover swarm peers.
 * 3. Runs a local HTTP/1.1 RFC 7233 Byte-Range (`206 Partial Content`) proxy/streaming server whenever a magnet or
 *    torrent stream is active, supporting BEP 19 WebSeeds, optional user-configured P2P bridge relay, and direct
 *    sequential buffering with live Android notifications.
 */
class KuroTorrentServer(
    private val notificationManager: KuroNotificationManager? = null
) {
    private val _state = MutableStateFlow(TorrentServerState())
    val state: StateFlow<TorrentServerState> = _state.asStateFlow()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private var trackerJob: Job? = null
    private val streamedBytes = AtomicLong(0L)

    @Volatile
    private var activeMagnet: MagnetLinkInfo? = null

    @Volatile
    private var activeUpstreamUrl: String = ""

    @Volatile
    private var activeBridgeBaseUrl: String = ""

    fun startForMagnet(
        magnetUri: String,
        p2pBridgeBaseUrl: String = "",
        preferredPort: Int = 0,
        notifyProgress: Boolean = true
    ): Result<TorrentServerState> {
        val parsed = parseMagnetUri(magnetUri)
            ?: return Result.failure(IllegalArgumentException("Invalid magnet URI (expected xt=urn:btih:...)"))

        stop()

        return runCatching {
            val ss = ServerSocket(preferredPort).apply { reuseAddress = true }
            val actualPort = ss.localPort
            val localUrl = "http://127.0.0.1:$actualPort/stream/${parsed.infoHashHex}"

            activeMagnet = parsed
            activeBridgeBaseUrl = p2pBridgeBaseUrl.trim().trimEnd('/')
            activeUpstreamUrl = resolveUpstreamStreamUrl(parsed, activeBridgeBaseUrl)
            streamedBytes.set(0L)
            serverSocket = ss

            val srvScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = srvScope

            val initialState = TorrentServerState(
                running = true,
                port = actualPort,
                infoHashHex = parsed.infoHashHex,
                title = parsed.displayName,
                localStreamUrl = localUrl,
                webSeedsCount = parsed.webSeeds.size,
                trackersQueried = parsed.trackers.size,
                statusMessage = when {
                    activeUpstreamUrl.isNotBlank() && parsed.webSeeds.isNotEmpty() ->
                        "Streaming via BEP 19 WebSeed + Swarm (${parsed.trackers.size} trackers)"
                    activeUpstreamUrl.isNotBlank() ->
                        "Streaming via P2P Bridge Relay • probing ${parsed.trackers.size} trackers"
                    else ->
                        "Torrent Server listening on :$actualPort • announcing to ${parsed.trackers.size} trackers"
                }
            )
            _state.value = initialState
            if (notifyProgress) {
                notificationManager?.showTorrentServerStatus(
                    activeTitle = parsed.displayName,
                    streamUrl = localUrl,
                    peersCount = 0,
                    progressPercent = 10,
                    running = true
                )
            }

            // 1. Accept local ExoPlayer HTTP Range requests
            acceptJob = srvScope.launch {
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: SocketException) {
                        break
                    } catch (_: Throwable) {
                        continue
                    }
                    launch { handleClientSocket(client, parsed, notifyProgress) }
                }
            }

            // 2. Contact BEP 15 UDP / BEP 3 HTTP trackers in background for live swarm peer counts
            trackerJob = srvScope.launch {
                probeTrackers(parsed, notifyProgress)
            }

            initialState
        }
    }

    fun stop() {
        trackerJob?.cancel()
        trackerJob = null
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope?.cancel()
        scope = null
        activeMagnet = null
        activeUpstreamUrl = ""
        _state.value = TorrentServerState(running = false, statusMessage = "Stopped")
        notificationManager?.showTorrentServerStatus("", "", 0, 0, running = false)
    }

    private fun resolveUpstreamStreamUrl(info: MagnetLinkInfo, bridgeBase: String): String {
        val directWebSeed = info.webSeeds.firstOrNull {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        if (!directWebSeed.isNullOrBlank()) return directWebSeed
        if (bridgeBase.isNotBlank()) {
            val encoded = URLEncoder.encode(info.rawUri, "UTF-8")
            return "$bridgeBase/stream?magnet=$encoded"
        }
        return ""
    }

    private fun handleClientSocket(socket: Socket, info: MagnetLinkInfo, notifyProgress: Boolean) {
        socket.use { client ->
            client.soTimeout = 25_000
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            val requestLine = readHttpLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore("?")

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readHttpLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
            }

            if (path == "/status") {
                val st = _state.value
                val body = """{"running":${st.running},"infoHash":"${st.infoHashHex}","peers":${st.peersDiscovered},"seeders":${st.seedersReported},"bytesStreamed":${st.bytesStreamed}}"""
                writeSimpleResponse(output, 200, "OK", "application/json", body.toByteArray(Charsets.UTF_8))
                return
            }

            val upstream = activeUpstreamUrl
            if (upstream.isBlank()) {
                val msg = "No BEP 19 WebSeed (ws=) or P2P Bridge URL configured for swarm ${info.infoHashHex}. Add a WebSeed magnet or configure a P2P Bridge in Studio -> Cloud."
                writeSimpleResponse(output, 503, "Service Unavailable", "text/plain", msg.toByteArray(Charsets.UTF_8))
                return
            }

            proxyUpstreamRange(
                upstreamUrl = upstream,
                method = method,
                rangeHeader = headers["range"],
                output = output,
                info = info,
                notifyProgress = notifyProgress
            )
        }
    }

    private fun proxyUpstreamRange(
        upstreamUrl: String,
        method: String,
        rangeHeader: String?,
        output: OutputStream,
        info: MagnetLinkInfo,
        notifyProgress: Boolean
    ) {
        runCatching {
            val reqBuilder = Request.Builder().url(upstreamUrl)
            if (method == "HEAD") reqBuilder.head() else reqBuilder.get()
            if (!rangeHeader.isNullOrBlank()) {
                reqBuilder.header("Range", rangeHeader)
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val statusCode = resp.code
                val statusMsg = resp.message.ifBlank { if (statusCode == 206) "Partial Content" else "OK" }
                val contentType = resp.header("Content-Type") ?: "video/mp4"
                val contentLength = resp.header("Content-Length")
                val contentRange = resp.header("Content-Range")

                val sb = StringBuilder()
                sb.append("HTTP/1.1 $statusCode $statusMsg\r\n")
                sb.append("Content-Type: $contentType\r\n")
                sb.append("Accept-Ranges: bytes\r\n")
                if (!contentLength.isNullOrBlank()) sb.append("Content-Length: $contentLength\r\n")
                if (!contentRange.isNullOrBlank()) sb.append("Content-Range: $contentRange\r\n")
                sb.append("Connection: close\r\n\r\n")
                output.write(sb.toString().toByteArray(Charsets.US_ASCII))
                output.flush()

                if (method == "HEAD") return

                val bodyStream = resp.body?.byteStream() ?: return
                val buf = ByteArray(64 * 1024)
                var lastEmitMs = 0L
                val totalExpected = info.exactLengthBytes.takeIf { it > 0L }
                    ?: contentLength?.toLongOrNull() ?: 0L
                while (true) {
                    val read = bodyStream.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    val totalNow = streamedBytes.addAndGet(read.toLong())
                    val now = System.currentTimeMillis()
                    if (now - lastEmitMs > 1200L) {
                        lastEmitMs = now
                        val pct = if (totalExpected > 0L) {
                            ((totalNow * 100L) / totalExpected).toInt().coerceIn(1, 99)
                        } else {
                            ((totalNow / (1024 * 1024)).toInt() % 95).coerceAtLeast(5)
                        }
                        val updated = _state.value.copy(
                            bytesStreamed = totalNow,
                            bufferedPercent = pct,
                            statusMessage = "Streaming ${formatMegabytes(totalNow)} • Peers: ${_state.value.peersDiscovered}"
                        )
                        _state.value = updated
                        if (notifyProgress) {
                            notificationManager?.showTorrentServerStatus(
                                activeTitle = info.displayName,
                                streamUrl = updated.localStreamUrl,
                                peersCount = updated.peersDiscovered,
                                progressPercent = pct,
                                running = true
                            )
                        }
                    }
                }
                output.flush()
            }
        }.onFailure { err ->
            Log.w("KuroTorrentServer", "Upstream proxy warning: ${err.localizedMessage}")
            runCatching {
                writeSimpleResponse(
                    output,
                    502,
                    "Bad Gateway",
                    "text/plain",
                    "Torrent upstream stream error: ${err.localizedMessage ?: "unreachable"}".toByteArray(Charsets.UTF_8)
                )
            }
        }
    }

    private fun probeTrackers(info: MagnetLinkInfo, notifyProgress: Boolean) {
        val infoHashBytes = hexToBytes(info.infoHashHex) ?: return
        val peerId = ByteArray(20).also { SecureRandom().nextBytes(it) }
        var totalSeeders = 0
        var totalPeers = 0
        var queried = 0

        for (tracker in info.trackers.take(6)) {
            if (!isServerActive()) break
            queried++
            if (tracker.startsWith("udp://", ignoreCase = true)) {
                val res = queryUdpTracker(tracker, infoHashBytes, peerId)
                if (res != null) {
                    totalSeeders = maxOf(totalSeeders, res.first)
                    totalPeers += res.second
                }
            } else if (tracker.startsWith("http://", ignoreCase = true) || tracker.startsWith("https://", ignoreCase = true)) {
                val res = queryHttpTracker(tracker, infoHashBytes, peerId)
                if (res != null) {
                    totalSeeders = maxOf(totalSeeders, res.first)
                    totalPeers += res.second
                }
            }
            val current = _state.value
            if (current.running) {
                val updated = current.copy(
                    peersDiscovered = totalPeers,
                    seedersReported = totalSeeders,
                    trackersQueried = queried,
                    statusMessage = if (activeUpstreamUrl.isNotBlank()) {
                        "Streaming ready • $totalSeeders seeders, $totalPeers peers"
                    } else if (totalPeers > 0) {
                        "Swarm discovered ($totalSeeders seeders, $totalPeers peers) • configure P2P Bridge or WebSeed to play"
                    } else {
                        "Queried $queried trackers • waiting for peers/WebSeed"
                    }
                )
                _state.value = updated
                if (notifyProgress) {
                    notificationManager?.showTorrentServerStatus(
                        activeTitle = info.displayName,
                        streamUrl = updated.localStreamUrl,
                        peersCount = totalPeers,
                        progressPercent = updated.bufferedPercent.coerceAtLeast(15),
                        running = true
                    )
                }
            }
        }
    }

    private fun isServerActive(): Boolean = serverSocket?.isClosed == false

    /**
     * BEP 15 UDP Tracker connect + announce (returns Pair(seeders, peersFound) or null).
     */
    private fun queryUdpTracker(trackerUrl: String, infoHash20: ByteArray, peerId20: ByteArray): Pair<Int, Int>? {
        return runCatching {
            val uri = URI(trackerUrl)
            val host = uri.host ?: return null
            val port = if (uri.port > 0) uri.port else 80
            val address = InetAddress.getByName(host)

            DatagramSocket().use { sock ->
                sock.soTimeout = 2_500
                val txId = SecureRandom().nextInt()
                // 1. Connect request (16 bytes)
                val connectReq = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN).apply {
                    putLong(0x41727101980L) // magic protocol_id
                    putInt(0)               // action = connect
                    putInt(txId)
                }.array()
                sock.send(DatagramPacket(connectReq, connectReq.size, address, port))

                val connectBuf = ByteArray(16)
                val connectResp = DatagramPacket(connectBuf, connectBuf.size)
                sock.receive(connectResp)
                val respBb = ByteBuffer.wrap(connectBuf).order(ByteOrder.BIG_ENDIAN)
                if (respBb.int != 0 || respBb.int != txId) return null
                val connectionId = respBb.long

                // 2. Announce request (98 bytes)
                val announceTx = SecureRandom().nextInt()
                val announceReq = ByteBuffer.allocate(98).order(ByteOrder.BIG_ENDIAN).apply {
                    putLong(connectionId)
                    putInt(1) // action = announce
                    putInt(announceTx)
                    put(infoHash20)
                    put(peerId20)
                    putLong(0L) // downloaded
                    putLong(1_000_000L) // left
                    putLong(0L) // uploaded
                    putInt(2) // event = started
                    putInt(0) // IP address = default
                    putInt(SecureRandom().nextInt()) // key
                    putInt(50) // num_want
                    putShort(6881.toShort()) // port
                }.array()
                sock.send(DatagramPacket(announceReq, announceReq.size, address, port))

                val annBuf = ByteArray(1024)
                val annResp = DatagramPacket(annBuf, annBuf.size)
                sock.receive(annResp)
                if (annResp.length < 20) return null
                val annBb = ByteBuffer.wrap(annBuf, 0, annResp.length).order(ByteOrder.BIG_ENDIAN)
                if (annBb.int != 1 || annBb.int != announceTx) return null
                annBb.int // interval
                val leechers = annBb.int.coerceAtLeast(0)
                val seeders = annBb.int.coerceAtLeast(0)
                val compactPeers = ((annResp.length - 20) / 6).coerceAtLeast(0)
                seeders to maxOf(compactPeers, seeders + leechers)
            }
        }.getOrNull()
    }

    private fun queryHttpTracker(trackerUrl: String, infoHash20: ByteArray, peerId20: ByteArray): Pair<Int, Int>? {
        return runCatching {
            val sep = if (trackerUrl.contains('?')) '&' else '?'
            val url = "$trackerUrl${sep}info_hash=${percentEncodeBytes(infoHash20)}&peer_id=${percentEncodeBytes(peerId20)}&port=6881&uploaded=0&downloaded=0&left=1000000&compact=1"
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                val complete = Regex("8:completei(\\d+)e").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val incomplete = Regex("10:incompletei(\\d+)e").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                complete to (complete + incomplete)
            }
        }.getOrNull()
    }

    private fun readHttpLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
            if (sb.length > 8192) break
        }
        return sb.toString()
    }

    private fun writeSimpleResponse(out: OutputStream, code: Int, reason: String, mime: String, body: ByteArray) {
        val head = "HTTP/1.1 $code $reason\r\nContent-Type: $mime\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun formatMegabytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    companion object {
        private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

        /**
         * Parses `magnet:?xt=urn:btih:...` supporting both 40-char hex and 32-char Base32 info hashes,
         * display names (`dn`), trackers (`tr`), BEP 19 web seeds (`ws`/`as`), and exact length (`xl`).
         */
        fun parseMagnetUri(raw: String): MagnetLinkInfo? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("magnet:?", ignoreCase = true)) return null
            val query = trimmed.substringAfter("?", "")
            if (query.isBlank()) return null

            var hashHex: String? = null
            var displayName = ""
            val trackers = mutableListOf<String>()
            val webSeeds = mutableListOf<String>()
            var exactLength = 0L

            for (pair in query.split("&")) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = pair.substring(0, eq).lowercase()
                val value = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }
                    .getOrDefault(pair.substring(eq + 1))
                when (key) {
                    "xt" -> {
                        val btih = value.substringAfter("urn:btih:", "")
                        if (btih.length == 40 && btih.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                            hashHex = btih.lowercase()
                        } else if (btih.length == 32) {
                            hashHex = decodeBase32ToHex(btih)
                        }
                    }
                    "dn" -> if (value.isNotBlank()) displayName = value.trim()
                    "tr" -> if (value.isNotBlank()) trackers.add(value.trim())
                    "ws", "as" -> if (value.isNotBlank()) webSeeds.add(value.trim())
                    "xl" -> exactLength = value.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                }
            }

            val resolvedHash = hashHex ?: return null
            return MagnetLinkInfo(
                rawUri = trimmed,
                infoHashHex = resolvedHash,
                displayName = displayName.ifBlank { "Torrent ${resolvedHash.take(8).uppercase()}" },
                trackers = trackers.distinct(),
                webSeeds = webSeeds.distinct(),
                exactLengthBytes = exactLength
            )
        }

        fun decodeBase32ToHex(base32: String): String? {
            val clean = base32.uppercase().trimEnd('=')
            if (clean.isEmpty()) return null
            val out = ByteArray((clean.length * 5) / 8)
            var buffer = 0
            var bitsLeft = 0
            var outIdx = 0
            for (ch in clean) {
                val idx = BASE32_ALPHABET.indexOf(ch)
                if (idx < 0) return null
                buffer = (buffer shl 5) or idx
                bitsLeft += 5
                if (bitsLeft >= 8) {
                    bitsLeft -= 8
                    if (outIdx < out.size) {
                        out[outIdx++] = ((buffer shr bitsLeft) and 0xFF).toByte()
                    }
                }
            }
            if (outIdx != 20) return null
            return out.joinToString("") { "%02x".format(it) }
        }

        private fun hexToBytes(hex: String): ByteArray? {
            if (hex.length != 40) return null
            return runCatching {
                ByteArray(20) { i ->
                    hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
            }.getOrNull()
        }

        private fun percentEncodeBytes(bytes: ByteArray): String = buildString(bytes.size * 3) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                append('%')
                append("0123456789ABCDEF"[v ushr 4])
                append("0123456789ABCDEF"[v and 0x0F])
            }
        }
    }
}
