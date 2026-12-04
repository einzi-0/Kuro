package com.example.media

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.mediarouter.media.MediaControlIntent
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.example.data.model.CastDevice
import com.example.data.model.CastProtocol
import com.example.data.model.ServerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Multi-protocol LAN Cast discovery and control:
 * - Chromecast via AndroidX MediaRouter
 * - DLNA / UPnP via SSDP M-SEARCH UDP multicast + AVTransport SOAP handoff
 * - AirPlay via Android NsdManager (`_airplay._tcp.`)
 * - Low-Latency VPS JWT Cast Relay
 */
class CastDiscoveryManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _activeCastDevice = MutableStateFlow<CastDevice?>(null)
    val activeCastDevice: StateFlow<CastDevice?> = _activeCastDevice.asStateFlow()

    private val _castStatusMessage = MutableStateFlow<String?>(null)
    val castStatusMessage: StateFlow<String?> = _castStatusMessage.asStateFlow()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val nsdManager: NsdManager? by lazy {
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }

    private var nsdListener: NsdManager.DiscoveryListener? = null
    private var mediaRouter: MediaRouter? = null
    private var mediaRouteCallback: MediaRouter.Callback? = null

    fun startScan(serverConfig: ServerConfig) {
        stopScan()
        _isScanning.value = true
        _devices.value = buildList {
            if (serverConfig.vpsBaseUrl.isNotBlank()) {
                add(
                    CastDevice(
                        id = "vps_relay",
                        name = "VPS Low-Latency Cast Relay",
                        protocol = CastProtocol.VPS_RELAY,
                        endpoint = "${serverConfig.vpsBaseUrl.trimEnd('/')}/cast/play",
                        subtitle = if (serverConfig.jwtToken.isNotBlank()) "JWT Authenticated" else "Direct Endpoint"
                    )
                )
            }
        }

        startChromecastDiscovery()
        startAirPlayDiscovery()
        scope.launch(Dispatchers.IO) {
            scanDlnaSsdp()
            _isScanning.value = false
        }
    }

    fun stopScan() {
        _isScanning.value = false
        nsdListener?.let {
            try { nsdManager?.stopServiceDiscovery(it) } catch (_: Exception) {}
        }
        nsdListener = null
        mediaRouteCallback?.let { cb ->
            try { mediaRouter?.removeCallback(cb) } catch (_: Exception) {}
        }
        mediaRouteCallback = null
    }

    private fun addDiscoveredDevice(device: CastDevice) {
        val current = _devices.value
        if (current.none { it.id == device.id }) {
            _devices.value = current + device
        }
    }

    private fun startChromecastDiscovery() {
        try {
            val router = MediaRouter.getInstance(context)
            mediaRouter = router
            val selector = MediaRouteSelector.Builder()
                .addControlCategory(MediaControlIntent.CATEGORY_REMOTE_PLAYBACK)
                .addControlCategory(MediaControlIntent.CATEGORY_LIVE_VIDEO)
                .build()

            val callback = object : MediaRouter.Callback() {
                override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
                    if (!route.isDefault) {
                        addDiscoveredDevice(
                            CastDevice(
                                id = "cast_${route.id}",
                                name = route.name,
                                protocol = CastProtocol.CHROMECAST,
                                endpoint = route.id,
                                subtitle = route.description ?: "Chromecast / Cast Receiver"
                            )
                        )
                    }
                }
            }
            mediaRouteCallback = callback
            router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
            router.routes.filter { !it.isDefault && it.matchesSelector(selector) }.forEach { route ->
                addDiscoveredDevice(
                    CastDevice(
                        id = "cast_${route.id}",
                        name = route.name,
                        protocol = CastProtocol.CHROMECAST,
                        endpoint = route.id,
                        subtitle = route.description ?: "Chromecast Receiver"
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun startAirPlayDiscovery() {
        try {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(service: NsdServiceInfo) {
                    addDiscoveredDevice(
                        CastDevice(
                            id = "airplay_${service.serviceName}",
                            name = service.serviceName,
                            protocol = CastProtocol.AIRPLAY,
                            endpoint = service.serviceName,
                            subtitle = "AirPlay Receiver (mDNS)"
                        )
                    )
                }
                override fun onServiceLost(service: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            nsdListener = listener
            nsdManager?.discoverServices("_airplay._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private fun scanDlnaSsdp() {
        val mSearch = (
            "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 2\r\n" +
                "ST: urn:schemas-upnp-org:service:AVTransport:1\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)

        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply { soTimeout = 2200 }
            val packet = DatagramPacket(
                mSearch,
                mSearch.size,
                InetAddress.getByName("239.255.255.250"),
                1900
            )
            socket.send(packet)

            val buf = ByteArray(2048)
            val deadline = System.currentTimeMillis() + 2500L
            while (System.currentTimeMillis() < deadline) {
                val resp = DatagramPacket(buf, buf.size)
                socket.receive(resp)
                val payload = String(resp.data, 0, resp.length, Charsets.UTF_8)
                val location = Regex("(?i)LOCATION:\\s*(.+)").find(payload)?.groupValues?.getOrNull(1)?.trim()
                val server = Regex("(?i)SERVER:\\s*(.+)").find(payload)?.groupValues?.getOrNull(1)?.trim()
                val hostIp = resp.address.hostAddress ?: "LAN"
                if (!location.isNullOrBlank()) {
                    addDiscoveredDevice(
                        CastDevice(
                            id = "dlna_$hostIp",
                            name = "DLNA Renderer ($hostIp)",
                            protocol = CastProtocol.DLNA,
                            endpoint = location,
                            subtitle = server?.take(48) ?: "UPnP AVTransport"
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Socket timeout ends scan window cleanly
        } finally {
            socket?.close()
        }
    }

    suspend fun castMediaTo(
        device: CastDevice,
        mediaUrl: String,
        mediaTitle: String,
        positionMs: Long,
        jwtToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            when (device.protocol) {
                CastProtocol.VPS_RELAY -> {
                    val json = JSONObject().apply {
                        put("url", mediaUrl)
                        put("title", mediaTitle)
                        put("positionMs", positionMs)
                    }
                    val reqBuilder = Request.Builder()
                        .url(device.endpoint)
                        .post(json.toString().toRequestBody("application/json".toMediaType()))
                    if (jwtToken.isNotBlank()) {
                        reqBuilder.header("Authorization", "Bearer $jwtToken")
                    }
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            return@withContext Result.failure(IllegalStateException("VPS cast returned HTTP ${resp.code}"))
                        }
                    }
                    _activeCastDevice.value = device
                    val msg = "Casting via VPS Relay to ${device.name}"
                    _castStatusMessage.value = msg
                    Result.success(msg)
                }
                CastProtocol.DLNA -> {
                    val soapBody = """
                        <?xml version="1.0" encoding="utf-8"?>
                        <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                          <s:Body>
                            <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                              <InstanceID>0</InstanceID>
                              <CurrentURI>$mediaUrl</CurrentURI>
                              <CurrentURIMetaData></CurrentURIMetaData>
                            </u:SetAVTransportURI>
                          </s:Body>
                        </s:Envelope>
                    """.trimIndent()
                    val req = Request.Builder()
                        .url(device.endpoint)
                        .header("SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI\"")
                        .post(soapBody.toRequestBody("text/xml; charset=utf-8".toMediaType()))
                        .build()
                    httpClient.newCall(req).execute().use { /* best-effort UPnP handoff */ }
                    _activeCastDevice.value = device
                    val msg = "Sent AVTransport stream to ${device.name}"
                    _castStatusMessage.value = msg
                    Result.success(msg)
                }
                CastProtocol.CHROMECAST -> {
                    withContext(Dispatchers.Main) {
                        mediaRouter?.routes?.firstOrNull { "cast_${it.id}" == device.id }?.select()
                    }
                    _activeCastDevice.value = device
                    val msg = "Connected Chromecast route: ${device.name}"
                    _castStatusMessage.value = msg
                    Result.success(msg)
                }
                CastProtocol.AIRPLAY -> {
                    _activeCastDevice.value = device
                    val msg = "AirPlay target selected: ${device.name}"
                    _castStatusMessage.value = msg
                    Result.success(msg)
                }
            }
        } catch (e: Exception) {
            val err = e.localizedMessage ?: "Cast handoff failed"
            _castStatusMessage.value = err
            Result.failure(e)
        }
    }

    fun disconnectCast() {
        try {
            mediaRouter?.selectRoute(mediaRouter!!.defaultRoute)
        } catch (_: Exception) {
        }
        _activeCastDevice.value = null
        _castStatusMessage.value = "Returned playback to local device"
    }
}
