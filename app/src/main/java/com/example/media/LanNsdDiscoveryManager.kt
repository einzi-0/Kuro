package com.example.media

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import com.example.data.model.DiscoveredLanRoom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Android NSD (mDNS / DNS-SD) manager for Zero-Cloud LAN Watch Parties.
 * Advertises hosted rooms under `_kurostream._tcp.` and discovers nearby Kuro hosts on Wi-Fi.
 */
class LanNsdDiscoveryManager(context: Context) {

    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _discoveredRooms = MutableStateFlow<List<DiscoveredLanRoom>>(emptyList())
    val discoveredRooms: StateFlow<List<DiscoveredLanRoom>> = _discoveredRooms.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registeredServiceName: String = ""

    fun advertiseRoom(
        roomTitle: String,
        hostName: String,
        port: Int,
        sessionToken: String
    ) {
        stopAdvertising()
        val mgr = nsdManager ?: return
        val cleanName = "Kuro-${hostName.replace(Regex("[^a-zA-Z0-9]"), "").take(14).ifBlank { "Host" }}"
        val info = NsdServiceInfo().apply {
            serviceName = cleanName
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute("title", roomTitle.take(40))
            setAttribute("host", hostName.take(24))
            setAttribute("token", sessionToken)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                registeredServiceName = serviceInfo.serviceName
                Log.i("KuroNsd", "Registered LAN room: ${serviceInfo.serviceName}")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w("KuroNsd", "LAN room registration failed: $errorCode")
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                registeredServiceName = ""
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stopAdvertising() {
        val mgr = nsdManager ?: return
        val listener = registrationListener ?: return
        registrationListener = null
        runCatching { mgr.unregisterService(listener) }
    }

    fun startDiscovery() {
        stopDiscovery()
        val mgr = nsdManager ?: return
        _discoveredRooms.value = emptyList()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isScanning.value = true
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("kurostream", ignoreCase = true)) return
                if (serviceInfo.serviceName == registeredServiceName) return
                resolveServiceSafe(mgr, serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _discoveredRooms.value = _discoveredRooms.value.filterNot {
                    it.serviceName == serviceInfo.serviceName
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            _isScanning.value = false
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveServiceSafe(mgr: NsdManager, info: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                mgr.registerServiceInfoCallback(
                    info,
                    { runnable -> runnable.run() },
                    object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                        override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                            addResolvedRoom(serviceInfo)
                            runCatching { mgr.unregisterServiceInfoCallback(this) }
                        }
                        override fun onServiceLost() = Unit
                        override fun onServiceInfoCallbackUnregistered() = Unit
                    }
                )
            }
        } else {
            runCatching {
                mgr.resolveService(
                    info,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            addResolvedRoom(serviceInfo)
                        }
                    }
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun addResolvedRoom(resolved: NsdServiceInfo) {
        val ip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            resolved.hostAddresses.firstOrNull { it is java.net.Inet4Address }?.hostAddress
                ?: resolved.hostAddresses.firstOrNull()?.hostAddress
        } else {
            resolved.host?.hostAddress
        } ?: return
        val port = resolved.port
        if (port <= 0) return

        val attrs = resolved.attributes
        val title = attrs["title"]?.let { String(it, Charsets.UTF_8) }.orEmpty().ifBlank { resolved.serviceName }
        val host = attrs["host"]?.let { String(it, Charsets.UTF_8) }.orEmpty().ifBlank { "LAN Host" }
        val token = attrs["token"]?.let { String(it, Charsets.UTF_8) }.orEmpty()

        val room = DiscoveredLanRoom(
            serviceName = resolved.serviceName,
            hostName = host,
            hostIp = ip,
            port = port,
            roomTitle = title,
            webUrl = "http://$ip:$port/?token=$token",
            streamUrl = "http://$ip:$port/stream?token=$token"
        )
        _discoveredRooms.value = (_discoveredRooms.value.filterNot { it.serviceName == room.serviceName } + room)
    }

    fun stopDiscovery() {
        val mgr = nsdManager ?: return
        val listener = discoveryListener ?: return
        discoveryListener = null
        _isScanning.value = false
        runCatching { mgr.stopServiceDiscovery(listener) }
    }

    fun release() {
        stopAdvertising()
        stopDiscovery()
    }

    companion object {
        const val SERVICE_TYPE = "_kurostream._tcp."
    }
}
