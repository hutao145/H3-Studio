package com.h3.studio

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.TimeUnit

data class DiscoveredServer(
    val address: String,
    val host: String,
    val port: Int,
    val comfyVersion: String = "",
    val deviceName: String = "",
    val vramFreeGb: Double? = null,
    val toolboxReady: Boolean = false,
    val latencyMs: Long = 0L,
) {
    val displayAddress: String
        get() = address.substringAfter("://")

    val displayTitle: String
        get() = deviceName.ifBlank { displayAddress }

    val displaySummary: String
        get() = buildList {
            if (deviceName.isNotBlank()) add(displayAddress)
            if (comfyVersion.isNotBlank()) add("ComfyUI $comfyVersion")
            if (toolboxReady) add("H3 配套已就绪")
            vramFreeGb?.let { add("可用显存 ${String.format("%.1f", it)} GB") }
        }.joinToString(" · ").ifBlank { "ComfyUI 服务" }
}

sealed interface LanScanOutcome {
    data class Completed(val servers: List<DiscoveredServer>) : LanScanOutcome
    data class Unavailable(val reason: String) : LanScanOutcome
}

object LanDiscovery {
    private const val DEFAULT_PORT = 8188
    private const val TCP_TIMEOUT_MS = 450
    private const val MAX_CONCURRENCY = 48

    private val probeClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(1200, TimeUnit.MILLISECONDS)
        .readTimeout(1800, TimeUnit.MILLISECONDS)
        .writeTimeout(1200, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private data class LocalIpv4(val addressInt: Int, val prefixLength: Int)

    suspend fun scan(
        context: Context,
        currentServer: String,
        recentServers: List<String>,
        onFound: suspend (DiscoveredServer) -> Unit,
    ): LanScanOutcome = withContext(Dispatchers.IO) {
        val localInterfaces = findLocalIpv4Interfaces(context)
        if (localInterfaces.isEmpty()) {
            return@withContext LanScanOutcome.Unavailable("未连接到局域网 Wi-Fi，请确认手机与电脑在同一网络")
        }

        val currentUrl = currentServer.toHttpUrlOrNull()
        val ports = linkedSetOf<Int>().apply {
            currentUrl?.port?.takeIf { it in 1..65535 }?.let(::add)
            add(DEFAULT_PORT)
        }.toList()

        val targets = LinkedHashSet<Pair<String, Int>>()

        // 1. Prioritize current server and recently connected servers.
        (listOf(currentServer) + recentServers).forEach { raw ->
            val url = raw.toHttpUrlOrNull() ?: return@forEach
            if (url.scheme == "http" && isPrivateHost(url.host)) {
                targets.add(url.host to url.port)
            }
        }

        val localIpStrings = localInterfaces.map { intToIp(it.addressInt) }.toSet()

        // 2. Expand each active local /24 subnet (for larger subnets like /16, scan the device's own /24).
        val scannedPrefixes = HashSet<Int>()
        for (iface in localInterfaces) {
            val effectivePrefix = iface.prefixLength.coerceIn(24, 30)
            val mask = if (effectivePrefix == 0) 0 else (-1 shl (32 - effectivePrefix))
            val network = iface.addressInt and mask
            if (!scannedPrefixes.add(network)) continue
            val hostCount = (1 shl (32 - effectivePrefix)) - 2
            for (offset in 1..hostCount.coerceAtMost(254)) {
                val ip = intToIp(network or offset)
                if (ip in localIpStrings) continue
                for (port in ports) targets.add(ip to port)
            }
        }

        // 3. If current server is in a different private /24 on a wider network (e.g. 10.x.y.z/16),
        // also include its /24 neighborhood so IP drift within that subnet is caught.
        currentUrl?.host?.let(::ipToIntOrNull)?.let { savedInt ->
            val savedNetwork24 = savedInt and 0xFFFFFF00.toInt()
            if (scannedPrefixes.add(savedNetwork24) && localInterfaces.any { sameLanBlock(it.addressInt, savedInt) }) {
                for (offset in 1..254) {
                    val ip = intToIp(savedNetwork24 or offset)
                    if (ip in localIpStrings) continue
                    for (port in ports) targets.add(ip to port)
                }
            }
        }

        val found = mutableListOf<DiscoveredServer>()
        val foundLock = Mutex()
        val semaphore = Semaphore(MAX_CONCURRENCY)

        coroutineScope {
            targets.map { (host, port) ->
                async {
                    semaphore.withPermit {
                        val server = probeHost(host, port) ?: return@withPermit
                        val added = foundLock.withLock {
                            if (found.none { it.address == server.address }) {
                                found.add(server)
                                true
                            } else false
                        }
                        if (added) onFound(server)
                    }
                }
            }.awaitAll()
        }

        LanScanOutcome.Completed(
            found.sortedWith(
                compareByDescending<DiscoveredServer> { it.toolboxReady }
                    .thenByDescending { it.address == currentServer }
                    .thenBy { it.latencyMs }
            )
        )
    }

    private fun probeHost(host: String, port: Int): DiscoveredServer? {
        val started = System.nanoTime()
        val reachable = try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), TCP_TIMEOUT_MS)
            }
            true
        } catch (_: Exception) {
            false
        }
        if (!reachable) return null

        val address = "http://$host:$port"
        val stats = fetchJson("$address/system_stats", address) ?: return null
        val system = stats.optJSONObject("system") ?: return null
        val version = system.optString("comfyui_version").trim()
        val firstDevice = stats.optJSONArray("devices")?.optJSONObject(0)
        val deviceName = firstDevice?.optString("name")?.trim().orEmpty()
            .substringBefore(" : ")
            .trim()
        val vramFreeBytes = firstDevice?.optDouble("vram_free", Double.NaN)
        val vramFreeGb = vramFreeBytes?.takeIf { !it.isNaN() && it > 0.0 }?.div(1073741824.0)

        val toolbox = fetchJson("$address/h3-phone/toolbox/capabilities", address)
        val toolboxReady = toolbox != null &&
            toolbox.optInt("bridge_protocol") == 1 &&
            toolbox.optBoolean("compatible")

        val latencyMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
        return DiscoveredServer(
            address = address,
            host = host,
            port = port,
            comfyVersion = version,
            deviceName = deviceName,
            vramFreeGb = vramFreeGb,
            toolboxReady = toolboxReady,
            latencyMs = latencyMs,
        )
    }

    private fun fetchJson(url: String, origin: String): JSONObject? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Origin", origin)
                .build()
            probeClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun findLocalIpv4Interfaces(context: Context): List<LocalIpv4> {
        val result = LinkedHashSet<LocalIpv4>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            val networks = buildList {
                cm.activeNetwork?.let(::add)
                cm.allNetworks.forEach { if (it !in this) add(it) }
            }
            for (network in networks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                val isLan = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                if (!isLan) continue
                val link = cm.getLinkProperties(network) ?: continue
                for (linkAddr in link.linkAddresses) {
                    val addr = linkAddr.address as? Inet4Address ?: continue
                    if (addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                    val intVal = bytesToInt(addr.address)
                    if (isPrivateIpv4(intVal)) {
                        result.add(LocalIpv4(intVal, linkAddr.prefixLength))
                    }
                }
            }
        }
        if (result.isNotEmpty()) return result.toList()

        // Fallback via NetworkInterface for devices/emulators where LinkProperties is sparse.
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (ni in interfaces.toList()) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                for (ia in ni.interfaceAddresses) {
                    val addr = ia.address as? Inet4Address ?: continue
                    if (addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                    val intVal = bytesToInt(addr.address)
                    if (isPrivateIpv4(intVal)) {
                        result.add(LocalIpv4(intVal, ia.networkPrefixLength.toInt().coerceIn(8, 30)))
                    }
                }
            }
        } catch (_: Exception) {
        }
        return result.toList()
    }

    private fun isPrivateHost(host: String): Boolean {
        val intVal = ipToIntOrNull(host) ?: return false
        return isPrivateIpv4(intVal)
    }

    private fun isPrivateIpv4(ip: Int): Boolean {
        val a = (ip ushr 24) and 0xFF
        val b = (ip ushr 16) and 0xFF
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    private fun sameLanBlock(ip1: Int, ip2: Int): Boolean {
        val a1 = (ip1 ushr 24) and 0xFF
        val a2 = (ip2 ushr 24) and 0xFF
        if (a1 != a2) return false
        return when (a1) {
            10 -> ((ip1 ushr 16) and 0xFF) == ((ip2 ushr 16) and 0xFF)
            172 -> ((ip1 ushr 16) and 0xFF) == ((ip2 ushr 16) and 0xFF)
            192 -> ((ip1 ushr 16) and 0xFF) == ((ip2 ushr 16) and 0xFF)
            else -> false
        }
    }

    private fun bytesToInt(bytes: ByteArray): Int =
        ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)

    private fun ipToIntOrNull(ip: String): Int? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        val nums = parts.map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return null }
        return (nums[0] shl 24) or (nums[1] shl 16) or (nums[2] shl 8) or nums[3]
    }

    private fun intToIp(ip: Int): String =
        "${(ip ushr 24) and 0xFF}.${(ip ushr 16) and 0xFF}.${(ip ushr 8) and 0xFF}.${ip and 0xFF}"
}
