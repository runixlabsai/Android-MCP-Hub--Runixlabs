package com.example.protocol

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DiscoveredLanService(
    val serviceName: String,
    val serviceType: String,
    val host: String,
    val port: Int,
) {
    val endpointUrl: String get() = "http://$host:$port/mcp"
}

/**
 * Zero-permission LAN/Wi-Fi MCP server discovery via Android Network Service Discovery (mDNS/NSD).
 */
class LanDiscoveryManager(context: Context) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val _services = MutableStateFlow<List<DiscoveredLanService>>(emptyList())
    val services: StateFlow<List<DiscoveredLanService>> = _services.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val serviceTypes = listOf("_mcp._tcp.", "_mcphub._tcp.", "_http._tcp.")

    fun startScan() {
        stopScan()
        val mgr = nsdManager ?: return
        _services.value = emptyList()
        _isScanning.value = true

        serviceTypes.forEach { type ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { mgr.stopServiceDiscovery(this) }
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    _services.value = _services.value.filterNot { it.serviceName == serviceInfo.serviceName }
                }
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    val lower = serviceInfo.serviceName.lowercase()
                    val isMcpCandidate = type != "_http._tcp." ||
                        lower.contains("mcp") || lower.contains("hub") || lower.contains("agent")
                    if (!isMcpCandidate) return
                    runCatching {
                        @Suppress("DEPRECATION")
                        mgr.resolveService(
                            serviceInfo,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                                override fun onServiceResolved(info: NsdServiceInfo) {
                                    @Suppress("DEPRECATION")
                                    val host = info.host?.hostAddress ?: return
                                    val entry = DiscoveredLanService(
                                        serviceName = info.serviceName,
                                        serviceType = info.serviceType,
                                        host = host,
                                        port = info.port,
                                    )
                                    val current = _services.value.filterNot { it.host == host && it.port == info.port }
                                    _services.value = current + entry
                                }
                            },
                        )
                    }
                }
            }
            activeListeners.add(listener)
            runCatching { mgr.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
        }
    }

    fun stopScan() {
        val mgr = nsdManager
        activeListeners.forEach { listener ->
            runCatching { mgr?.stopServiceDiscovery(listener) }
        }
        activeListeners.clear()
        _isScanning.value = false
    }
}
