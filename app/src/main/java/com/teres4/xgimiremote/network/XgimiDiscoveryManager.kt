package com.teres4.xgimiremote.network

import android.content.Context
import android.net.wifi.WifiManager
import com.teres4.xgimiremote.model.DiscoveredDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class XgimiDiscoveryManager {

    /**
     * Ports commonly open on XGIMI projectors:
     * - 16788: XGIMI UDP/TCP remote control port
     * - 8080: XGIMI Web/API service port
     * - 554: RTSP (used by XGIMI screen mirroring / streaming)
     * - 80: HTTP service
     * - 5555: ADB (Android Debug Bridge for Android TV)
     * - 6466: Android TV Remote Control protocol
     */
    val probePorts = listOf(16788, 8080, 554, 80, 5555, 6466)

    /**
     * Checks whether a specific host and port is open.
     */
    suspend fun isPortOpen(ip: String, port: Int, timeoutMs: Int = PROBE_TIMEOUT_MS): Boolean =
        withContext(Dispatchers.IO) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), timeoutMs)
                    true
                }
            } catch (_: Exception) {
                false
            }
        }

    /**
     * Probes if a device at [ipAddress] is reachable on any of the target projector ports.
     */
    suspend fun probeDevice(
        ipAddress: String,
        timeoutMs: Int = PROBE_TIMEOUT_MS,
    ): ProbeResult = withContext(Dispatchers.IO) {
        val cleanIp = ipAddress.trim()
        if (cleanIp.isBlank()) return@withContext ProbeResult(isOnline = false)

        val openPorts = mutableListOf<Int>()
        for (port in probePorts) {
            if (isPortOpen(cleanIp, port, timeoutMs)) {
                openPorts.add(port)
            }
        }

        // ICMP ping fallback if port probe is closed
        val pingSuccess = if (openPorts.isEmpty()) {
            try {
                InetAddress.getByName(cleanIp).isReachable(timeoutMs)
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }

        ProbeResult(
            isOnline = openPorts.isNotEmpty() || pingSuccess,
            openPorts = openPorts,
            isLikelyXgimi = openPorts.contains(554) || openPorts.contains(16788) || openPorts.contains(8080)
        )
    }

    /**
     * Retrieves the local Wi-Fi IPv4 address of the Android device.
     */
    fun getLocalIpAddress(context: Context): String? {
        // Method 1: WifiManager
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiInfo = wifiManager?.connectionInfo
        val ipInt = wifiInfo?.ipAddress ?: 0
        if (ipInt != 0) {
            val ipStr = String.format(
                Locale.US, "%d.%d.%d.%d",
                ipInt and 0xff,
                ipInt shr 8 and 0xff,
                ipInt shr 16 and 0xff,
                ipInt shr 24 and 0xff
            )
            if (ipStr != "0.0.0.0") return ipStr
        }

        // Method 2: NetworkInterface
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                if (networkInterface.isLoopback || !networkInterface.isUp) continue
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && (addr is Inet4Address)) {
                        val host = addr.hostAddress
                        if (host != null && !host.startsWith("127.")) {
                            return host
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    /**
     * Scans the local subnet for active devices on ports 554, 16788, 8080.
     */
    suspend fun scanSubnet(
        context: Context,
        onProgress: ((scanned: Int, total: Int) -> Unit)? = null
    ): List<DiscoveredDevice> = withContext(Dispatchers.IO) {
        val localIp = getLocalIpAddress(context) ?: return@withContext emptyList()
        val subnetPrefix = localIp.substringBeforeLast(".") + "."

        val discoveredList = mutableListOf<DiscoveredDevice>()
        val totalHosts = 254
        val scannedCounter = AtomicInteger(0)
        val concurrencySemaphore = Semaphore(MAX_CONCURRENT_PROBES)

        coroutineScope {
            val jobs = (1..totalHosts).map { hostSuffix ->
                async {
                    concurrencySemaphore.withPermit {
                        val targetIp = "$subnetPrefix$hostSuffix"
                        // Skip local IP
                        if (targetIp != localIp) {
                            val probeResult = probeDevice(targetIp, SCAN_PROBE_TIMEOUT_MS)
                            if (probeResult.isOnline) {
                                synchronized(discoveredList) {
                                    discoveredList.add(
                                        DiscoveredDevice(
                                            ip = targetIp,
                                            openPorts = probeResult.openPorts,
                                            isLikelyXgimi = probeResult.isLikelyXgimi,
                                            deviceName = if (probeResult.isLikelyXgimi) {
                                                "XGIMI Projector ($targetIp)"
                                            } else {
                                                "Network Device ($targetIp)"
                                            }
                                        )
                                    )
                                }
                            }
                        }
                        val count = scannedCounter.incrementAndGet()
                        onProgress?.invoke(count, totalHosts)
                    }
                }
            }
            jobs.awaitAll()
        }

        // Sort candidates so likely XGIMI devices appear first
        discoveredList.sortedWith(
            compareByDescending<DiscoveredDevice> { it.isLikelyXgimi }
                .thenBy { it.ip }
        )
    }

    data class ProbeResult(
        val isOnline: Boolean,
        val openPorts: List<Int> = emptyList(),
        val isLikelyXgimi: Boolean = false
    )

    companion object {
        const val PROBE_TIMEOUT_MS = 800
        const val SCAN_PROBE_TIMEOUT_MS = 400
        const val MAX_CONCURRENT_PROBES = 30
    }
}
