package com.h3.studio

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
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
    private const val NIO_BATCH_SIZE = 128
    private const val NIO_CONNECT_TIMEOUT_MS = 320L
    private const val HTTP_VERIFY_CONCURRENCY = 16

    private val probeClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(900, TimeUnit.MILLISECONDS)
        .readTimeout(1400, TimeUnit.MILLISECONDS)
        .writeTimeout(900, TimeUnit.MILLISECONDS)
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

        val seenTargets = HashSet<Pair<String, Int>>()
        val found = mutableListOf<DiscoveredServer>()
        val foundLock = Mutex()
        val httpSemaphore = Semaphore(HTTP_VERIFY_CONCURRENCY)

        suspend fun probeBatch(batch: List<Pair<String, Int>>) {
            if (batch.isEmpty()) return
            val openPorts = findOpenPortsNio(batch)
            if (openPorts.isEmpty()) return
            coroutineScope {
                openPorts.map { (host, port, tcpMs) ->
                    async {
                        httpSemaphore.withPermit {
                            val server = verifyComfyServer(host, port, tcpMs) ?: return@withPermit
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
        }

        // Wave 1: Current server + recently connected servers (completes in ~30-320ms).
        val priorityTargets = buildList {
            (listOf(currentServer) + recentServers).forEach { raw ->
                val url = raw.toHttpUrlOrNull() ?: return@forEach
                if (url.scheme == "http" && isPrivateHost(url.host)) {
                    val pair = url.host to url.port
                    if (seenTargets.add(pair)) add(pair)
                }
            }
        }
        probeBatch(priorityTargets)

        val localIpStrings = localInterfaces.map { intToIp(it.addressInt) }.toSet()

        // Wave 2: Active local /24 subnet(s) via NIO non-blocking batches (128 sockets at once).
        val scannedPrefixes = HashSet<Int>()
        val primaryTargets = ArrayList<Pair<String, Int>>(256)
        for (iface in localInterfaces) {
            val effectivePrefix = iface.prefixLength.coerceIn(24, 30)
            val mask = if (effectivePrefix == 0) 0 else (-1 shl (32 - effectivePrefix))
            val network = iface.addressInt and mask
            if (!scannedPrefixes.add(network)) continue
            val hostCount = ((1 shl (32 - effectivePrefix)) - 2).coerceAtMost(254)
            for (port in ports) {
                for (offset in 1..hostCount) {
                    val ip = intToIp(network or offset)
                    if (ip in localIpStrings) continue
                    val pair = ip to port
                    if (seenTargets.add(pair)) primaryTargets.add(pair)
                }
            }
        }
        for (chunk in primaryTargets.chunked(NIO_BATCH_SIZE)) {
            currentCoroutineContext().ensureActive()
            probeBatch(chunk)
        }

        // Wave 3 (fallback only): If nothing found yet and saved server is in a neighbor /24
        // of the same wider private network (e.g. 10.0.x.x/16), scan that /24 too.
        val hasResult = foundLock.withLock { found.isNotEmpty() }
        if (!hasResult) {
            currentUrl?.host?.let(::ipToIntOrNull)?.let { savedInt ->
                val savedNetwork24 = savedInt and 0xFFFFFF00.toInt()
                if (scannedPrefixes.add(savedNetwork24) && localInterfaces.any { sameLanBlock(it.addressInt, savedInt) }) {
                    val fallbackTargets = ArrayList<Pair<String, Int>>(256)
                    for (port in ports) {
                        for (offset in 1..254) {
                            val ip = intToIp(savedNetwork24 or offset)
                            if (ip in localIpStrings) continue
                            val pair = ip to port
                            if (seenTargets.add(pair)) fallbackTargets.add(pair)
                        }
                    }
                    for (chunk in fallbackTargets.chunked(NIO_BATCH_SIZE)) {
                        currentCoroutineContext().ensureActive()
                        probeBatch(chunk)
                    }
                }
            }
        }

        LanScanOutcome.Completed(
            found.sortedWith(
                compareByDescending<DiscoveredServer> { it.toolboxReady }
                    .thenByDescending { it.address == currentServer }
                    .thenBy { it.latencyMs }
            )
        )
    }

    private data class OpenEndpoint(val host: String, val port: Int, val tcpMs: Long)

    private suspend fun findOpenPortsNio(targets: List<Pair<String, Int>>): List<OpenEndpoint> {
        val open = ArrayList<OpenEndpoint>()
        val channels = ArrayList<SocketChannel>(targets.size)
        val startedNs = System.nanoTime()
        var selector: Selector? = null
        try {
            selector = Selector.open()
            for ((host, port) in targets) {
                currentCoroutineContext().ensureActive()
                val channel = try {
                    SocketChannel.open().apply {
                        configureBlocking(false)
                    }
                } catch (_: Exception) {
                    continue
                }
                channels.add(channel)
                try {
                    val connectedImmediately = channel.connect(InetSocketAddress(host, port))
                    if (connectedImmediately) {
                        val elapsedMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(1L)
                        open.add(OpenEndpoint(host, port, elapsedMs))
                        runCatching { channel.close() }
                    } else {
                        channel.register(selector, SelectionKey.OP_CONNECT, host to port)
                    }
                } catch (_: Exception) {
                    runCatching { channel.close() }
                }
            }

            val deadlineMs = System.nanoTime() / 1_000_000L + NIO_CONNECT_TIMEOUT_MS
            while (selector.keys().isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val remaining = deadlineMs - System.nanoTime() / 1_000_000L
                if (remaining <= 0L) break
                val ready = selector.select(remaining.coerceAtMost(80L))
                if (ready <= 0) continue
                val iterator = selector.selectedKeys().iterator()
                while (iterator.hasNext()) {
                    val key = iterator.next()
                    iterator.remove()
                    val ch = key.channel() as? SocketChannel ?: continue
                    @Suppress("UNCHECKED_CAST")
                    val target = key.attachment() as? Pair<String, Int> ?: continue
                    try {
                        if (key.isValid && key.isConnectable && ch.finishConnect()) {
                            val elapsedMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(1L)
                            open.add(OpenEndpoint(target.first, target.second, elapsedMs))
                        }
                    } catch (_: Exception) {
                    } finally {
                        key.cancel()
                        runCatching { ch.close() }
                    }
                }
            }
        } finally {
            channels.forEach { runCatching { it.close() } }
            runCatching { selector?.close() }
        }
        return open
    }

    private fun verifyComfyServer(host: String, port: Int, tcpMs: Long): DiscoveredServer? {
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

        return DiscoveredServer(
            address = address,
            host = host,
            port = port,
            comfyVersion = version,
            deviceName = deviceName,
            vramFreeGb = vramFreeGb,
            toolboxReady = toolboxReady,
            latencyMs = tcpMs,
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
