package com.h3.studio

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import okio.BufferedSink
import okio.ByteString
import okio.source

class H3Application : Application() {
    override fun onCreate() {
        super.onCreate()
        val crashFile = java.io.File(filesDir, "crash.txt")
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            crashFile.writeText("H3 ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\n" + android.util.Log.getStackTraceString(error))
            system?.uncaughtException(thread, error)
        }
        Store.crash = crashFile.takeIf { it.exists() }?.readText()
        Store.init(this)
    }
}

data class Output(
    val id: String,
    val filename: String = "",
    val subfolder: String = "",
    val type: String = "output",
    val video: Boolean = false,
    val stage: String = "",
    val error: String? = null,
    val thumbnail: String = "",
    val project: String = "",
    val clipId: String = "",
    val revision: String = "",
    val sourceUrl: String = "",
    val audio: Boolean = false,
    val displayName: String = "",
)

val Output.resultKey: String
    get() = JSONArray(listOf(id, type, subfolder, filename, if (error != null) "error" else "media")).toString()

val MODES = listOf("image", "video", "motion")
val MODE_NAMES = listOf("图片", "视频", "动作迁移")

fun JSONObject.cards(key: String): List<JSONObject> {
    val array = optJSONArray(key) ?: return emptyList()
    return List(array.length()) { array.getJSONObject(it) }
}

fun JSONObject.putCards(key: String, cards: List<JSONObject>) {
    put(key, JSONArray(cards))
}

fun JSONObject.copy() = JSONObject(toString())

internal fun JSONObject.selectRefinement(clip: JSONObject) {
    put("refine", clip.getString("clip_id"))
    put("revision", clip.getString("stage_revision"))
    put("refineWorkflow", clip.optString("phone_workflow"))
}

internal fun referenceIdentity(card: JSONObject) =
    Triple(card.optString("type", "input"), card.optString("subfolder"), card.optString("filename"))

private fun JSONObject.withReferencePath(saved: JSONObject) = copy()
    .put("filename", saved.getString("filename"))
    .put("subfolder", saved.optString("subfolder"))
    .put("type", saved.optString("type", "input"))

object Store {
    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences
    lateinit var templates: JSONObject
    val api = Api { server }
    private val scope = MainScope()
    private lateinit var clientId: String
    private var socket: WebSocket? = null
    private var connectionGeneration = 0
    private var reconnectJob: Job? = null
    private var pollingJob: Job? = null
    private val resultsMutex = Mutex()
    var requestConnection: () -> Unit = {}
    private var connectionCheck: Job? = null
    private var discoveryJob: Job? = null
    private var autoDiscoverWatchJob: Job? = null
    private var autoScanAttempted = false
    private var dismissedPromptAddresses = emptySet<String>()
    private var localNetworkPermitted = true
    private var recentServers = mutableListOf<String>()

    var server by mutableStateOf("")
    var autoDiscoverLan by mutableStateOf(true)
        private set
    var discoveredServers by mutableStateOf<List<DiscoveredServer>>(emptyList())
        private set
    var scanningLan by mutableStateOf(false)
        private set
    var lanScanError by mutableStateOf<String?>(null)
        private set
    var lanScanDone by mutableStateOf(false)
        private set
    var discoveryPromptServers by mutableStateOf<List<DiscoveredServer>>(emptyList())
        private set
    var mode by mutableStateOf("image")
    var tab by mutableStateOf(0)
    val forms = mutableStateMapOf<String, JSONObject>()
    var connected by mutableStateOf(false)
    var connectionStatus by mutableStateOf("未连接")
    var connectionError by mutableStateOf<String?>(null)
    var httpStatus by mutableStateOf("未检测")
    var toolboxStatus by mutableStateOf("未检测")
        private set
    var referenceDeleteFiles by mutableStateOf<Boolean?>(null)
        private set
    var checkingServer by mutableStateOf(false)
        private set
    var syncError by mutableStateOf<String?>(null)
        private set
    var serverInfo by mutableStateOf<JSONObject?>(null)
        private set
    var resultDensity by mutableStateOf(0)
        private set
    var cropThumbnails by mutableStateOf(false)
        private set
    var bottomBarStyle by mutableStateOf(BottomBarStyle.Liquid)
        private set
    var modeBarStyle by mutableStateOf(ModeBarStyle.Miuix)
        private set
    var blurMode by mutableStateOf(BackgroundBlur.Progressive)
        private set
    var predictiveBackEnabled by mutableStateOf(true)
        private set
    var swipeBackEnabled by mutableStateOf(true)
        private set
    var themeMode by mutableStateOf(ThemeMode.System)
        private set
    var monetEnabled by mutableStateOf(false)
        private set
    var themeSeed by mutableStateOf(ThemeSeed.Wallpaper)
        private set
    var keepAwake by mutableStateOf(false)
        private set
    var submissionError by mutableStateOf<String?>(null)
    var refreshing by mutableStateOf(false)
        private set
    var runningId by mutableStateOf<String?>(null)
    internal var runningOnAnotherClient by mutableStateOf(false)
        private set
    var running by mutableStateOf(0)
    var pending by mutableStateOf<List<String>>(emptyList())
    var progress by mutableStateOf<Float?>(null)
    internal var previewPromptId by mutableStateOf<String?>(null)
        private set
    internal var generationPreview by mutableStateOf<GenerationPreview?>(null)
        private set
    private var previewNode = ""
    var outputs by mutableStateOf<List<Pair<String, Output>>>(emptyList())
    var hiddenOutputKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    var selectedOutput by mutableStateOf<Output?>(null)
    var clips by mutableStateOf<List<JSONObject>>(emptyList())
    var busy by mutableStateOf(false)
    var uploading by mutableStateOf(false)
    var libraryVersion by mutableStateOf(0)
    var projectVersion by mutableStateOf(0)
    private var projectSnapshot = ""
    private var knownProjects = emptySet<String>()
    private var outputFileChecks = false
    val libraryProjects = mutableStateMapOf<String, String>()
    var videoLibrarySource by mutableStateOf("segments")
    var message by mutableStateOf<String?>(null)
    var onboarded by mutableStateOf(false)
    var crash by mutableStateOf<String?>(null)
    var lastFolder: String
        get() = prefs.getString("folder", "")!!
        set(value) = prefs.edit().putString("folder", value).apply()

    fun libraryProject(scope: String) = libraryProjects[scope].orEmpty()

    fun selectLibrary(scope: String, project: String) {
        libraryProjects[scope] = project
        prefs.edit().putString("library-$server-$scope", project).apply()
    }

    private fun loadLibrarySelection() {
        for (scope in listOf("image", "audio", "uploads", "segments")) {
            libraryProjects[scope] = prefs.getString("library-$server-$scope", "").orEmpty()
        }
    }

    private fun loadHiddenOutputs() {
        hiddenOutputKeys = prefs.getStringSet("hidden-outputs-$server", emptySet())!!.toSet()
    }

    fun updateResultDensity(value: Int) {
        resultDensity = value
        prefs.edit().putInt("result-density", value).apply()
    }

    fun updateCropThumbnails(value: Boolean) {
        cropThumbnails = value
        prefs.edit().putBoolean("crop-thumbnails", value).apply()
    }

    fun updateBottomBarStyle(value: BottomBarStyle) {
        bottomBarStyle = value
        prefs.edit().putString("bottom-bar-style", value.name).apply()
    }

    fun updateModeBarStyle(value: ModeBarStyle) {
        modeBarStyle = value
        prefs.edit().putString("mode-bar-style", value.name).apply()
    }

    fun updateBlurMode(value: BackgroundBlur) {
        blurMode = value
        prefs.edit().putString("background-blur", value.name).apply()
    }

    fun updatePredictiveBack(value: Boolean) {
        predictiveBackEnabled = value
        prefs.edit().putBoolean("predictive-back", value).apply()
    }

    fun updateSwipeBack(value: Boolean) {
        swipeBackEnabled = value
        prefs.edit().putBoolean("swipe-back", value).apply()
    }

    fun updateThemeMode(value: ThemeMode) {
        themeMode = value
        prefs.edit().putString("theme-mode", value.name).apply()
    }

    fun updateMonet(value: Boolean) {
        monetEnabled = value
        prefs.edit().putBoolean("monet-enabled", value).apply()
    }

    fun updateThemeSeed(value: ThemeSeed) {
        themeSeed = value
        prefs.edit().putString("theme-seed", value.name).apply()
    }

    fun updateKeepAwake(value: Boolean) {
        keepAwake = value
        prefs.edit().putBoolean("keep-awake", value).apply()
    }

    fun updateAutoDiscoverLan(value: Boolean) {
        autoDiscoverLan = value
        prefs.edit().putBoolean("auto-discover-lan", value).apply()
    }

    private fun recordRecentServer(address: String) {
        val normalized = runCatching { Api.normalizeAddress(address) }.getOrNull() ?: return
        recentServers.removeAll { it == normalized }
        recentServers.add(0, normalized)
        while (recentServers.size > 8) recentServers.removeAt(recentServers.lastIndex)
        prefs.edit().putString("recent-servers", recentServers.joinToString("\n")).apply()
    }

    fun hideOutput(output: Output) {
        hiddenOutputKeys = hiddenOutputKeys + output.resultKey
        prefs.edit().putStringSet("hidden-outputs-$server", hiddenOutputKeys).apply()
        message = "已移除，可在「已移除」中恢复"
    }

    fun restoreOutput(output: Output) {
        hiddenOutputKeys = hiddenOutputKeys - output.resultKey
        prefs.edit().putStringSet("hidden-outputs-$server", hiddenOutputKeys).apply()
        message = "已恢复到作品页"
    }

    fun lastFolder(kind: String) = prefs.getString("folder-$kind", if (kind == "image") lastFolder else "").orEmpty()

    fun saveFolder(kind: String, path: String) { prefs.edit().putString("folder-$kind", path).apply() }

    fun preview(app: Context, page: Int, previewMode: String = "image") {
        if (!::templates.isInitialized) load(app)
        tab = page
        mode = previewMode
        onboarded = true
        connected = true
        connectionStatus = "已连接电脑"
    }

    fun init(app: Context) {
        load(app)
    }

    private fun load(app: Context) {
        context = app
        prefs = app.getSharedPreferences("h3", Context.MODE_PRIVATE)
        clientId = prefs.getString("comfy-client-id", null)
            ?: ("app-" + java.util.UUID.randomUUID()).also { id ->
                prefs.edit { putString("comfy-client-id", id) }
            }
        resultDensity = prefs.getInt("result-density", 0)
        cropThumbnails = prefs.getBoolean("crop-thumbnails", false)
        val previousBlur = if (prefs.getBoolean("glass-enabled", true)) BackgroundBlur.Progressive else BackgroundBlur.Off
        bottomBarStyle = prefs.getString("bottom-bar-style", null)?.let(BottomBarStyle::valueOf) ?: BottomBarStyle.Liquid
        modeBarStyle = prefs.getString("mode-bar-style", null)?.let(ModeBarStyle::valueOf) ?: ModeBarStyle.Miuix
        blurMode = prefs.getString("background-blur", null)?.let(BackgroundBlur::valueOf) ?: previousBlur
        predictiveBackEnabled = prefs.getBoolean("predictive-back", true)
        swipeBackEnabled = prefs.getBoolean("swipe-back", true)
        themeMode = prefs.getString("theme-mode", null)?.let(ThemeMode::valueOf) ?: ThemeMode.System
        monetEnabled = prefs.getBoolean("monet-enabled", false)
        themeSeed = prefs.getString("theme-seed", null)?.let(ThemeSeed::valueOf) ?: ThemeSeed.Wallpaper
        keepAwake = prefs.getBoolean("keep-awake", false)
        autoDiscoverLan = prefs.getBoolean("auto-discover-lan", true)
        recentServers = prefs.getString("recent-servers", "").orEmpty()
            .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(8).toMutableList()
        templates = JSONObject(app.assets.open("workflows.json").bufferedReader().readText())
            .put("motionV16", JSONObject(app.assets.open("motion-v1.6.json").bufferedReader().use { it.readText() }))
        server = Api.normalizeAddress(prefs.getString("server", "http://192.168.1.10:8188")!!)
        loadLibrarySelection()
        loadHiddenOutputs()
        onboarded = prefs.getBoolean("onboarded", false)
        mode = prefs.getString("mode", "image")!!
        val defaultsVersion = prefs.getInt("workflow-defaults-version", 0)
        val previousDefaults = if (defaultsVersion < 1) {
            JSONObject(app.assets.open("workflow-defaults-0.123.json").bufferedReader().use { it.readText() })
        } else null
        val migration = prefs.edit()
        for (m in MODES) {
            val currentDefaults = defaults(m)
            val form = currentDefaults.copy()
            val previousMotion = if (m == "motion" && defaultsVersion < 2) defaults(m, motionV16 = false) else null
            prefs.getString("form-$m", null)?.let { saved ->
                val json = JSONObject(saved)
                json.keys().forEach { form.put(it, json.get(it)) }
                previousDefaults?.optJSONObject(m)?.let { previous ->
                    // Upgrade untouched defaults once; keep custom settings and selected materials.
                    for (key in previous.keys()) {
                        val old = previous.get(key)
                        val value = form.get(key)
                        val unchanged = if (old is Number && value is Number) old.toDouble() == value.toDouble() else old == value
                        if (unchanged) form.put(key, currentDefaults.get(key))
                    }
                }
                if (previousMotion != null) {
                    for (key in listOf("mp", "upscale", "first", "second", "refMP", "prompt", "detailPrompt")) {
                        val old = previousMotion.get(key)
                        val value = form.get(key)
                        val unchanged = if (old is Number && value is Number) old.toDouble() == value.toDouble() else old == value
                        if (unchanged) form.put(key, currentDefaults.get(key))
                    }
                }
            }
            forms[m] = form
            if ((previousDefaults != null && m != "image") || previousMotion != null) {
                migration.putString("form-$m", form.toString())
            }
        }
        if (defaultsVersion < 2) {
            migration.putInt("workflow-defaults-version", 2)
            migration.apply()
        }
    }

    private fun defaults(mode: String, motionV16: Boolean = true): JSONObject {
        val p = templates.getJSONObject(mode).getJSONObject("output")
        fun inputs(id: String) = p.getJSONObject(id).getJSONObject("inputs")
        if (mode == "image") return JSONObject()
            .put("prompt", "").put("images", JSONArray()).put("audios", JSONArray()).put("videos", JSONArray())
            .put("ratio", inputs("31").getString("aspect_ratio")).put("mp", 1.0).put("optimize", true)
            .put("seed", inputs("61").get("seed")).put("random", true)
            .put("refMP", inputs("30").get("target_megapixels"))
            .put("loras", JSONArray())
        val gen = inputs("21")
        val picker = inputs("6108")
        val motion = mode == "motion"
        val refs = JSONObject(inputs("5994").getString("references"))
        return refs.put("prompt", if (motion) inputs("27").getString("text") else "")
            .put("secondReference", motion && inputs("6152").getBoolean("value")).put("keepAudio", true)
            .put("detailPrompt", if (motion) inputs("6153").getString("value") else "")
            .put("images", JSONArray()).put("audios", JSONArray()).put("videos", JSONArray())
            .put("ratio", gen.get("ratio")).put("orientation", gen.get("orientation")).put("mp", gen.get("megapixels"))
            .put("seconds", gen.get("seconds")).put("upscale", gen.get("upscale"))
            .put("follow", gen.get("follow_reference")).put("pad", gen.get("pad_reference"))
            .put("customWidth", gen.get("custom_width")).put("customHeight", gen.get("custom_height"))
            .put("project", if (motion) "H3_动作迁移_手机" else "我的视频")
            .put("action", "new")
            .put("selection", "latest").put("refine", "").put("revision", "")
            .put("draft", picker.get("draft_only")).put("context", picker.get("context_length"))
            .put("audioContext", picker.get("enable_audio_context")).put("audioFrames", picker.get("audio_context_length"))
            .put("first", inputs("22").get("first_steps")).put("second", inputs("22").get("second_steps"))
            .put("seed", -1).put("random", true).put("refMP", inputs("5994").get("target_megapixels"))
            .put("loras", JSONArray())
            .apply {
                if (motion && motionV16) {
                    val v16 = templates.getJSONObject("motionV16").getJSONObject("output")
                    fun input(id: String, key: String) = v16.getJSONObject(id).getJSONObject("inputs").get(key)
                    put("prompt", input("5518", "value"))
                    put("detailPrompt", input("5881", "value"))
                    put("mp", input("115", "megapixels"))
                    put("upscale", input("5421", "value"))
                    put("first", input("5354", "value"))
                    put("second", input("5540", "value"))
                    put("refMP", input("5828", "target_megapixels"))
                }
            }
    }

    fun form(mode: String = this.mode): JSONObject = forms.getValue(mode)

    fun edit(mode: String = this.mode, block: JSONObject.() -> Unit) {
        val next = form(mode).copy().apply(block)
        forms[mode] = next
        prefs.edit().putString("form-$mode", next.toString()).apply()
    }

    fun switchMode(next: String) {
        mode = next
        prefs.edit().putString("mode", next).apply()
        clips = emptyList()
        if (next != "image") launch { loadClips() }
    }

    fun finishOnboarding(value: String) {
        val address = try { Api.normalizeAddress(value) } catch (error: IllegalArgumentException) {
            connectionError = error.message
            return
        }
        prefs.edit().putBoolean("onboarded", true).apply()
        onboarded = true
        updateServer(address)
    }

    fun updateServer(value: String): Boolean {
        val address = try { Api.normalizeAddress(value) } catch (error: IllegalArgumentException) {
            connectionError = error.message
            return false
        }
        server = address
        projectSnapshot = ""
        knownProjects = emptySet()
        outputFileChecks = false
        projectVersion++
        loadLibrarySelection()
        loadHiddenOutputs()
        selectedOutput = null
        prefs.edit().putString("server", server).apply()
        outputs = emptyList()
        clips = emptyList()
        pending = emptyList()
        running = 0
        runningId = null
        runningOnAnotherClient = false
        progress = null
        previewPromptId = null
        generationPreview = null
        previewNode = ""
        discoveryPromptServers = emptyList()
        dismissedPromptAddresses = emptySet()
        suspendConnection()
        httpStatus = "未检测"
        toolboxStatus = "未检测"
        referenceDeleteFiles = null
        serverInfo = null
        syncError = null
        connectionError = null
        requestConnection()
        return true
    }

    fun launch(block: suspend () -> Unit) = scope.launch { request(block) }

    suspend fun request(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            message = if (e is java.io.IOException) "连不上电脑，请检查地址和网络" else e.message ?: "出错了"
        }
    }

    fun resume() {
        localNetworkPermitted = true
        if (!onboarded) {
            if (!scanningLan && !lanScanDone) scanLanDevices(promptOnSwitch = false)
            return
        }
        if (!connected) {
            connect()
            checkServer()
            autoDiscoverWatchJob?.cancel()
            if (autoDiscoverLan && !autoScanAttempted) {
                autoDiscoverWatchJob = scope.launch {
                    delay(900)
                    if (!connected) triggerAutoLanDiscovery()
                }
            }
        }
        pollingJob?.cancel()
        pollingJob = scope.launch {
            while (isActive) {
                if (connected) {
                    try {
                        refreshResults()
                        if (mode != "image") loadClips()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        syncError = error.message
                    }
                }
                delay(5000)
            }
        }
    }

    fun suspendConnection() {
        pollingJob?.cancel()
        reconnectJob?.cancel()
        connectionCheck?.cancel()
        discoveryJob?.cancel()
        autoDiscoverWatchJob?.cancel()
        scanningLan = false
        autoScanAttempted = false
        checkingServer = false
        connectionGeneration++
        socket?.cancel()
        socket = null
        connected = false
        connectionStatus = "未连接"
    }

    fun networkPermissionDenied() {
        localNetworkPermitted = false
        suspendConnection()
        connectionStatus = "需要局域网权限"
        connectionError = "请在系统应用权限中允许 H3 创作访问附近设备／本地网络，然后重新连接。"
        lanScanError = "需要局域网权限后才能搜索附近设备"
    }

    fun scanLanDevices(promptOnSwitch: Boolean = false) {
        if (!localNetworkPermitted) {
            lanScanError = "需要局域网权限后才能搜索附近设备"
            return
        }
        discoveryJob?.cancel()
        val scanServer = server
        discoveryJob = scope.launch {
            scanningLan = true
            lanScanError = null
            lanScanDone = false
            discoveredServers = emptyList()
            var promptDebounceJob: Job? = null
            fun publishPromptIfNeeded() {
                if (!promptOnSwitch || !onboarded || connected || scanServer != server) return
                val candidates = discoveredServers.filter {
                    it.address != server && it.address !in dismissedPromptAddresses
                }
                if (candidates.isNotEmpty()) {
                    discoveryPromptServers = candidates
                }
            }
            try {
                val outcome = LanDiscovery.scan(
                    context = context,
                    currentServer = scanServer,
                    recentServers = recentServers.toList(),
                ) { found ->
                    withContext(Dispatchers.Main) {
                        val next = (discoveredServers.filterNot { it.address == found.address } + found)
                            .sortedWith(
                                compareByDescending<DiscoveredServer> { it.toolboxReady }
                                    .thenByDescending { it.address == server }
                                    .thenBy { it.latencyMs }
                            )
                        discoveredServers = next
                        if (promptOnSwitch && onboarded && !connected && scanServer == server &&
                            found.address != server && found.address !in dismissedPromptAddresses
                        ) {
                            if (discoveryPromptServers.isNotEmpty()) {
                                publishPromptIfNeeded()
                            } else if (promptDebounceJob == null) {
                                promptDebounceJob = scope.launch {
                                    delay(350)
                                    publishPromptIfNeeded()
                                }
                            }
                        }
                    }
                }
                promptDebounceJob?.cancel()
                when (outcome) {
                    is LanScanOutcome.Unavailable -> {
                        lanScanError = outcome.reason
                    }
                    is LanScanOutcome.Completed -> {
                        discoveredServers = outcome.servers
                        lanScanDone = true
                        publishPromptIfNeeded()
                    }
                }
            } catch (cancelled: CancellationException) {
                promptDebounceJob?.cancel()
                throw cancelled
            } catch (error: Exception) {
                promptDebounceJob?.cancel()
                lanScanError = error.message ?: "局域网搜索失败"
            } finally {
                scanningLan = false
            }
        }
    }

    private fun triggerAutoLanDiscovery() {
        if (!onboarded || !autoDiscoverLan || !localNetworkPermitted || connected || autoScanAttempted || scanningLan) return
        autoScanAttempted = true
        scanLanDevices(promptOnSwitch = true)
    }

    fun dismissDiscoveryPrompt() {
        dismissedPromptAddresses = dismissedPromptAddresses + discoveryPromptServers.map { it.address }
        discoveryPromptServers = emptyList()
    }

    fun acceptDiscoveredServer(target: DiscoveredServer) {
        discoveryPromptServers = emptyList()
        if (updateServer(target.address)) {
            message = "已切换到 ${target.displayAddress}"
        }
    }

    fun checkServer() {
        connectionCheck?.cancel()
        val address = server
        connectionCheck = scope.launch {
            checkingServer = true
            httpStatus = "正在检测"
            toolboxStatus = "正在检测"
            referenceDeleteFiles = null
            serverInfo = null
            try {
                val stats = api.get("/system_stats")
                require(stats.has("system")) { "此地址没有返回 ComfyUI 服务信息" }
                if (address == server) {
                    httpStatus = "ComfyUI 接口可访问"
                    serverInfo = stats
                    recordRecentServer(address)
                }
                try {
                    val toolbox = api.toolboxCapabilities(refresh = true)
                    if (address == server) {
                        toolboxStatus = when {
                            toolbox.optInt("bridge_protocol") == 0 -> "可更新电脑端配套插件以启用项目访问适配"
                            toolbox.optInt("bridge_protocol") != 1 -> "电脑配套接口已更新，请更新 H3 创作"
                            !toolbox.optBoolean("compatible") -> toolbox.optJSONArray("issues")?.let { issues ->
                                (0 until issues.length()).joinToString("；") { issues.getString(it) }
                            }.orEmpty().ifBlank { "Toolbox 接口已变化，请更新电脑端配套插件" }
                            else -> "已适配"
                        }
                        if (toolbox.optInt("bridge_protocol") == 1 && toolbox.optBoolean("compatible")) {
                            referenceDeleteFiles = toolbox.getBoolean("reference_delete_files")
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (address == server) toolboxStatus = error.message ?: "Toolbox 接口检测失败"
                }
                val capabilities = try { api.get("/h3-phone/files/capabilities") }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: ApiException) {
                    if (error.statusCode != 404) throw error
                    JSONObject()
                }
                if (address == server) outputFileChecks = capabilities.optBoolean("output_exists")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (address == server && isActive) {
                    httpStatus = error.message ?: "接口连接失败"
                    if (toolboxStatus == "正在检测") toolboxStatus = "未完成检测"
                    triggerAutoLanDiscovery()
                }
            } finally {
                if (address == server && isActive) checkingServer = false
            }
        }
    }

    fun clearCrash() {
        crash = null
        java.io.File(context.filesDir, "crash.txt").delete()
    }

    private fun beginPreview(id: String) {
        if (previewPromptId == id) return
        if (generationPreview?.promptId != id) generationPreview = null
        previewPromptId = id
        previewNode = ""
        progress = null
    }

    private fun acceptPreview(generation: Int, frame: PreviewMedia?) {
        if (frame == null) return
        scope.launch {
            if (generation != connectionGeneration) return@launch
            val id = previewPromptId ?: frame.promptId?.takeIf { it == runningId } ?: return@launch
            if (frame.promptId != null && frame.promptId != id) return@launch
            beginPreview(id)
            generationPreview = GenerationPreview(id, previewNode, frame)
        }
    }

    private fun connect(reconnecting: Boolean = false) {
        val generation = ++connectionGeneration
        reconnectJob?.cancel()
        socket?.cancel()
        connected = false
        connectionStatus = if (reconnecting) "正在重连" else "正在连接"
        socket = api.socket(clientId, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"type":"feature_flags","data":{"supports_preview_metadata":true}}""")
                scope.launch {
                    if (generation != connectionGeneration) return@launch
                    connected = true
                    connectionStatus = "已连接"
                    connectionError = null
                    autoDiscoverWatchJob?.cancel()
                    discoveryPromptServers = emptyList()
                    recordRecentServer(server)
                    if (!checkingServer) checkServer()
                    Store.launch { refreshResults(); if (mode != "image") loadClips() }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val json = runCatching { JSONObject(text) }.getOrNull() ?: return
                val type = json.optString("type")
                val data = json.optJSONObject("data")
                if (type == "kj_preview_override") {
                    acceptPreview(generation, data?.let { PreviewMedia.fromKj(it) })
                    return
                }
                scope.launch {
                    if (generation != connectionGeneration) return@launch
                    val promptId = data?.optString("prompt_id")?.takeIf { it.isNotBlank() }
                    when (type) {
                        "amiaomiao_h3/clip_bin/changed" -> {
                            projectVersion++
                            Store.launch { refreshResults(); if (mode != "image") loadClips() }
                        }
                        "amiaomiao_h3/lvm/changed", "amiaomiao_h3/lvm/uploads_changed" -> libraryVersion++
                        "h3-phone/outputs_changed" -> {
                            libraryVersion++
                            Store.launch { refreshResults() }
                        }
                        "progress" -> {
                            promptId?.let(::beginPreview)
                            val max = data?.optInt("max") ?: 0
                            if (max > 0) progress = data!!.optInt("value").toFloat() / max
                        }
                        "executed" -> data?.optJSONObject("output")?.cards("h3v3_cut")?.firstOrNull()?.let { cut ->
                            libraryVersion++
                            message = listOf("已裁切 ${cut.optInt("segments")} 段，存入「${cut.optString("project")}」", cut.optString("warning"))
                                .filter { it.isNotBlank() }.joinToString("\n")
                        }
                        "execution_start" -> {
                            promptId?.let(::beginPreview)
                            progress = null
                            Store.launch { refreshResults() }
                        }
                        "status" -> Store.launch { refreshResults() }
                        "execution_success", "execution_error", "execution_interrupted" -> {
                            if (promptId == previewPromptId) previewPromptId = null
                            Store.launch { refreshResults() }
                        }
                        "executing" -> if (data != null) {
                            if (data.isNull("node")) {
                                if (promptId == null || promptId == previewPromptId) previewPromptId = null
                                progress = null
                                Store.launch { refreshResults() }
                                if (mode != "image") Store.launch { loadClips() }
                            } else {
                                promptId?.let(::beginPreview)
                                previewNode = data.optString("node")
                            }
                        }
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) =
                acceptPreview(generation, PreviewMedia.fromComfy(bytes))

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = retry(
                if (response != null) "实时连接失败：HTTP ${response.code} · ${t.message}" else "实时连接失败：${t.message}",
            )
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = retry(reason)

            fun retry(reason: String?) {
                scope.launch {
                    if (generation != connectionGeneration) return@launch
                    connected = false
                    connectionStatus = "正在重连"
                    connectionError = reason
                    triggerAutoLanDiscovery()
                    reconnectJob?.cancel()
                    reconnectJob = scope.launch {
                        delay(3000)
                        if (generation == connectionGeneration) connect(reconnecting = true)
                    }
                }
            }
        })
    }

    suspend fun refreshResults() = resultsMutex.withLock {
        val current = server
        val previewAtRequest = previewPromptId
        val queue = api.get("/queue")
        if (current != server) return@withLock
        val executing = queue.getJSONArray("queue_running")
        val activeJob = executing.optJSONArray(0)
        val nextId = activeJob?.optString(1)
        val activeClient = activeJob?.optJSONObject(3)?.optString("client_id").orEmpty()
        if (previewPromptId == previewAtRequest) {
            if (nextId != null && activeClient == clientId) beginPreview(nextId)
            else if (nextId != previewAtRequest) previewPromptId = null
        }
        if (runningId != nextId && (nextId == null || previewPromptId != nextId)) progress = null
        runningId = nextId
        running = executing.length()
        runningOnAnotherClient = activeClient.isNotEmpty() && activeClient != clientId
        val waiting = queue.getJSONArray("queue_pending")
        pending = List(waiting.length()) { waiting.getJSONArray(it).getString(1) }

        val history = api.get("/history", "max_items" to 40)
        val projectList = api.get("/amiaomiao_h3/clip_bin/projects", "asset_kind" to "stage_dual").cards("projects")
        if (current != server) return@withLock
        val nextSnapshot = JSONArray(projectList).toString()
        val existingProjects = projectList.map { it.getString("name") }.toSet()
        val deletedProjects = knownProjects - existingProjects
        MODES.filter { it != "image" && form(it).optString("project") in deletedProjects }.forEach { target ->
            edit(target) { put("project", "").put("action", "new").put("selection", "latest").put("refine", "").put("revision", "") }
        }
        knownProjects = existingProjects
        if (projectSnapshot != nextSnapshot) {
            projectSnapshot = nextSnapshot
            projectVersion++
        }
        val items = mutableListOf<Pair<String, Output>>()
        val projects = mutableMapOf<String, List<JSONObject>>()
        val addedClips = mutableSetOf<Pair<String, String>>()
        for (id in history.keys().asSequence().toList().reversed()) {
            val job = history.getJSONObject(id)
            val promptInfo = job.optJSONArray("prompt")
            val graph = promptInfo?.optJSONObject(2) ?: JSONObject()
            val types = graph.keys().asSequence().map { graph.getJSONObject(it).optString("class_type") }.toSet()
            val kind = promptInfo?.optJSONObject(3)?.optJSONObject("h3_phone")?.optString("mode")?.takeIf { it.isNotEmpty() }
                ?: when {
                    CUT_NODE in types || JOIN_NODE in types -> "video"
                    "PH3ImageConditioning" in types -> "image"
                    (graph.has("6152") && graph.has("6201")) || (graph.has("5142") && graph.has("5759")) -> "motion"
                    "AmiaomiaoH3_MiniMaxClipStagePicker" in types -> "video"
                    else -> null
            } ?: continue
            if (kind !in MODES) continue
            val outputsJson = job.optJSONObject("outputs") ?: JSONObject()
            if (JOIN_NODE in types) {
                for (nodeId in outputsJson.keys()) {
                    for (film in outputsJson.getJSONObject(nodeId).cards("h3v3_film")) {
                        items += kind to Output(id, filename = film.getString("filename"), subfolder = film.getString("subfolder"), video = true, stage = "拼接成片")
                    }
                }
            }
            val seen = mutableSetOf<String>()
            val archived = outputsJson.optJSONObject("50")?.cards("h3_clip_v2").orEmpty() +
                outputsJson.optJSONObject("5143")?.cards("h3_clip_v2").orEmpty() +
                outputsJson.optJSONObject("5143")?.cards("images").orEmpty().map { preview ->
                    val path = preview.getString("subfolder").replace('\\', '/')
                    JSONObject().put("project", path.substringBeforeLast('/').substringAfterLast('/'))
                        .put("clip_id", path.substringAfterLast('/'))
                }
            for (record in archived) {
                val project = record.getString("project")
                if (project !in existingProjects) continue
                val saved = projects[project] ?: api.get("/amiaomiao_h3/clip_bin/list", "project" to project, "asset_kind" to "stage_dual", "strict" to 1)
                    .cards("clips").also { projects[project] = it }
                val clip = saved.firstOrNull { it.optString("clip_id") == record.optString("clip_id") } ?: continue
                if (!clip.optBoolean("has_video")) continue
                val filename = clip.optString("video_file")
                if (filename.isBlank()) continue
                if (addedClips.add(project to clip.getString("clip_id"))) items += kind to clipOutput(clip, id)
            }
            val outputNodes = when {
                kind == "image" -> listOf("76")
                graph.has("5142") && graph.has("5759") -> listOf("5900", "5899")
                else -> listOf("46", "45")
            }
            for (node in outputNodes) {
                val out = outputsJson.optJSONObject(node) ?: continue
                for (key in listOf("images", "gifs", "videos")) {
                    val list = out.optJSONArray(key) ?: continue
                    for (i in 0 until list.length()) {
                        val entry = list.getJSONObject(i)
                        val name = entry.optString("filename")
                        if (archived.isNotEmpty()) continue
                        if (name.isEmpty() || !seen.add(entry.optString("subfolder") + "/" + name)) continue
                        items += kind to Output(
                            id = id,
                            filename = name,
                            subfolder = entry.optString("subfolder"),
                            type = entry.optString("type", "output"),
                            video = Regex("\\.(mp4|webm|mov)$", RegexOption.IGNORE_CASE).containsMatchIn(name),
                            stage = if (kind == "image") "图片" else if (node in listOf("45", "5899")) "预览草稿" else "成片",
                        )
                    }
                }
            }
            val status = job.optJSONObject("status")
            if (status?.optString("status_str") == "error") {
                val messages = status.optJSONArray("messages") ?: JSONArray()
                val reason = (0 until messages.length()).map { messages.getJSONArray(it) }
                    .firstOrNull { it.optString(0) in listOf("execution_error", "execution_interrupted") }?.let { event ->
                        if (event.optString(0) == "execution_interrupted") "生成已停止"
                        else event.optJSONObject(1)?.optString("exception_message")
                    }
                items += kind to Output(id = id, error = reason ?: "生成失败")
            }
        }
        if (outputFileChecks && current == server) {
            fun fileKey(output: Output) = Triple(output.type, output.subfolder, output.filename)
            val files = items.map { it.second }.filter { it.error == null && it.clipId.isBlank() && it.type in listOf("output", "temp") }
                .distinctBy(::fileKey)
            val missing = mutableSetOf<Triple<String, String, String>>()
            for (batch in files.chunked(1000)) {
                val response = api.post("/h3-phone/output/exists", JSONObject().put("files", JSONArray(batch.map {
                    JSONObject().put("filename", it.filename).put("subfolder", it.subfolder).put("type", it.type)
                }))).getJSONArray("exists")
                batch.forEachIndexed { index, output -> if (!response.getBoolean(index)) missing += fileKey(output) }
            }
            items.removeAll { fileKey(it.second) in missing }
        }
        if (current == server) {
            outputs = items
            syncError = null
        }
    }

    suspend fun submitVideoTool(nodeType: String, inputs: JSONObject) {
        val graph = JSONObject().put("1", JSONObject().put("class_type", nodeType).put("inputs", inputs))
        api.post("/prompt", JSONObject().put("prompt", graph).put("client_id", clientId)
            .put("extra_data", JSONObject().put("h3_phone", JSONObject().put("mode", "video"))))
        message = if (nodeType == CUT_NODE) "裁切任务已加入队列" else "拼接任务已加入队列"
        tab = 1
        launch { refreshResults() }
    }

    suspend fun loadClips() {
        val target = mode
        val current = server
        val project = form().optString("project")
        if (project.isBlank()) { clips = emptyList(); return }
        val projects = api.get("/amiaomiao_h3/clip_bin/projects", "asset_kind" to "stage_dual").cards("projects")
        if (projects.none { it.optString("name") == project }) {
            if (current == server && target == mode && form(target).optString("project") == project) clips = emptyList()
            return
        }
        val data = api.get("/amiaomiao_h3/clip_bin/list", "project" to project, "asset_kind" to "stage_dual", "strict" to 1)
        if (current == server && mode == target && form(target).optString("project") == project) clips = data.cards("clips")
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        launch {
            try {
                refreshResults()
                if (mode != "image") loadClips()
            } finally {
                refreshing = false
            }
        }
    }

    fun clipOutput(clip: JSONObject, id: String = clip.getString("clip_id")) = Output(
        id = id, filename = clip.optString("video_file"), subfolder = clip.optString("subfolder"), video = true,
        stage = if (clip.optString("clip_stage") == "draft") "预览草稿" else "成片",
        thumbnail = clip.optString("thumbnail_url"), project = clip.optString("project_name"),
        clipId = clip.optString("clip_id"), revision = clip.optString("stage_revision"),
    )

    fun useClip(clip: JSONObject, refine: Boolean) {
        val target = when {
            clip.optString("phone_workflow") == "motion-v1.6" -> "motion"
            mode == "image" -> "video"
            else -> mode
        }
        edit(target) {
            put("project", clip.getString("project_name"))
            put("action", if (refine) "refine" else "continue")
            put("selection", clip.getString("clip_id"))
            if (refine) selectRefinement(clip) else put("refine", "").put("revision", "")
        }
        if (target != mode) switchMode(target) else {
            clips = emptyList()
            launch { loadClips() }
        }
        tab = 0
        Ui.close()
    }

    fun stop() = launch {
        val id = runningId ?: return@launch
        api.post("/interrupt", JSONObject().put("prompt_id", id))
        message = "已请求停止"
        refreshResults()
    }

    fun cancel(id: String) = launch {
        api.post("/queue", JSONObject().put("delete", JSONArray().put(id)))
        refreshResults()
    }

    private fun fileOf(uri: Uri): Pair<String, RequestBody> {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "phone-${System.currentTimeMillis()}"
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val body = object : RequestBody() {
            override fun contentType() = mime.toMediaType()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                resolver.openInputStream(uri)!!.use { input -> input.source().use { sink.writeAll(it) } }
            }
        }
        return name to body
    }

    private suspend fun uploadToInput(name: String, body: RequestBody, folder: String) = api.upload(
        "/upload/image", mapOf("type" to "input", "subfolder" to folder), "image", name, body,
    )

    suspend fun uploadCutSource(uri: Uri): CutSource {
        val (name, body) = withContext(Dispatchers.IO) { fileOf(uri) }
        val file = uploadToInput(name, body, "h3-phone/cut")
        return CutSource(listOf(file.optString("subfolder"), file.getString("name")).filter(String::isNotBlank).joinToString("/"))
    }

    fun uploadFiles(uris: List<Uri>, kind: String, target: String, project: String) {
        if (uris.isEmpty()) return
        if (project.isBlank()) { message = "请先选择或新建素材库"; return }
        uploading = true
        launch {
            try {
                for (uri in uris) {
                    val (name, body) = withContext(Dispatchers.IO) { fileOf(uri) }
                    if (kind == "video") {
                        val record = api.upload("/amiaomiao_h3/lvm/uploads/import", mapOf("project" to project), "file", name, body)
                        val videos = api.get("/amiaomiao_h3/lvm/uploads", "project" to project).cards("videos")
                        val video = videos.first { it.getString("storage_name") == record.getString("storage_name") }
                        addVideo(target, videoCard(video, project, "uploads"))
                        videoLibrarySource = "uploads"
                        libraryVersion++
                    } else {
                        val result = uploadToInput(name, body, "amiaomiao-h3-refs/$kind/$project")
                        val card = JSONObject().put("filename", result.getString("name")).put("subfolder", result.optString("subfolder"))
                            .put("type", result.optString("type", "input")).put("name", name).put("label", name)
                        val saved = appendLibrary(kind, project, listOf(card))
                        addReferences(target, kind, saved)
                    }
                }
                message = "已存入「$project」并添加到本次创作"
            } finally {
                uploading = false
            }
        }
    }

    internal val libraryMutex = Mutex()

    suspend fun appendLibrary(kind: String, project: String, entries: List<JSONObject>): List<JSONObject> = libraryMutex.withLock {
        if (entries.isEmpty()) return@withLock emptyList()
        val address = server
        val saved = api.get("/amiaomiao_h3/lvm/ref_presets", "kind" to kind, "project" to project, "strict" to 1)
        check(address == server) { "连接的电脑已切换，请重新选择素材库" }
        check(!saved.isNull("revision")) { "素材库已不存在，请重新选择或新建" }
        val existing = saved.cards("references")
        val known = existing.map(::referenceIdentity).toSet()
        val added = entries.filter { referenceIdentity(it) !in known }.distinctBy(::referenceIdentity)
            .map { it.copy().put("skip", true) }
        val submitted = existing + added
        val canonical = if (added.isEmpty()) existing else {
            val result = api.post("/amiaomiao_h3/lvm/ref_presets", JSONObject()
                .put("kind", kind).put("project", project).put("entries", JSONArray(submitted))
                .put("expected_revision", saved.opt("revision") ?: JSONObject.NULL))
            // 新版按提交顺序返回归档后的路径；旧版不归档，也不返回 entries。
            if (result.has("entries")) result.cards("entries") else submitted
        }
        check(address == server) { "连接的电脑已切换，请重新选择素材库" }
        val paths = submitted.zip(canonical).associate { (before, after) -> referenceIdentity(before) to after }
        libraryVersion++
        entries.map { it.withReferencePath(paths.getValue(referenceIdentity(it))) }
    }

    suspend fun saveReferencesToLibrary(target: String, kind: String, project: String): List<JSONObject> {
        val key = if (kind == "image") "images" else "audios"
        val entries = form(target).cards(key).filter { !it.optBoolean("skip") }
        val saved = appendLibrary(kind, project, entries)
        val paths = entries.zip(saved).associate { (before, after) -> before.getString("id") to after }
        // 只更新选中草稿卡片的文件位置，不覆盖期间编辑的备注、用途、裁切或停用状态。
        edit(target) {
            putCards(key, cards(key).map { card ->
                paths[card.getString("id")]?.let { card.withReferencePath(it) } ?: card
            })
        }
        return saved
    }

    fun addReferences(target: String, kind: String, entries: List<JSONObject>) {
        if (kind == "image") addImages(target, entries) else entries.forEach { addAudio(target, it) }
    }

    suspend fun importComputer(kind: String, paths: List<String>, project: String, target: String) {
        for (path in paths) {
            val result = api.post("/h3-phone/files/import", JSONObject().put("paths", JSONArray().put(path)).put("kind", kind).put("project", project))
            if (kind == "video") {
                result.cards("videos").forEach { addVideo(target, videoCard(it, project, "uploads")) }
                videoLibrarySource = "uploads"
                libraryVersion++
            } else {
                val entries = result.cards(if (kind == "image") "images" else "audios")
                val saved = appendLibrary(kind, project, entries)
                addReferences(target, kind, saved)
            }
        }
    }

    fun addImages(target: String, images: List<JSONObject>) = edit(target) {
        putCards("images", cards("images") + images.mapIndexed { i, image ->
            image.copy().put("id", "image-${System.currentTimeMillis()}-$i").put("skip", false)
                .put("purpose", image.optString("purpose")).put("note", image.optString("note"))
        })
    }

    fun addVideo(target: String, card: JSONObject) = edit(target) {
        val videos = cards("videos")
        if (target == "motion") videos.forEach { it.put("skip", true) }
        putCards("videos", videos + card)
    }

    fun addAudio(target: String, card: JSONObject) = edit(target) {
        putCards("audios", cards("audios") + card.copy().put("id", "audio-${System.nanoTime()}")
            .put("skip", false).put("start", card.optDouble("start", 0.0)).put("duration", card.optDouble("duration", 0.0)))
    }

    fun moveCard(key: String, index: Int, destination: Int) = edit {
        val next = cards(key).toMutableList()
        next.add(destination, next.removeAt(index))
        putCards(key, next)
    }

    fun videoCard(record: JSONObject, project: String, source: String): JSONObject {
        val id = record.optInt("segment_id")
        val key = when {
            source == "uploads" -> record.optString("storage_name")
            record.optString("uid").isNotEmpty() -> "uid:" + record.getString("uid")
            else -> record.optString("dir") + "|" + record.optString("saved_at")
        }
        val name = listOf("original_name", "label", "tag").map { record.optString(it) }.firstOrNull { it.isNotEmpty() } ?: "视频 $id"
        return JSONObject().put("id", "video-${System.currentTimeMillis()}-$id").put("source", source).put("project", project)
            .put("segment_id", id).put("key", key).put("use_audio", false).put("max_side", 0).put("name", name)
            .put("skip", false).put("purpose", "").put("note", "")
            .put("view", JSONObject()
                .put("video_url", record.optString("video_url").ifEmpty { record.optString("mp4_url") })
                .put("cover_url", record.optString("cover_url").ifEmpty { record.optString("thumbnail_url") }))
    }

    fun removeCard(key: String, index: Int) = edit {
        putCards(key, cards(key).filterIndexed { i, _ -> i != index })
    }

    fun mediaUrl(output: Output) = output.sourceUrl.takeIf { it.isNotBlank() }?.let { api.absolute(it) }
        ?: api.view(output.filename, output.subfolder, output.type)

    fun cardOutput(key: String, card: JSONObject) = Output(
            id = card.optString("id"), filename = card.optString("filename"), subfolder = card.optString("subfolder"),
            type = card.optString("type", "input"), video = key == "videos", audio = key == "audios",
            sourceUrl = if (key == "videos") card.optJSONObject("view")?.optString("video_url").orEmpty() else "",
            displayName = card.optString("name"),
        )

    fun save(output: Output) {
        val manager = context.getSystemService(DownloadManager::class.java)
        val url = mediaUrl(output)
        val name = output.filename.substringAfterLast('/').ifBlank {
            Uri.parse(url).lastPathSegment?.takeIf { it.contains('.') } ?: "H3-${System.currentTimeMillis()}.${if (output.audio) "m4a" else "mp4"}"
        }
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(output.displayName.ifBlank { name })
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(
                when { output.audio -> Environment.DIRECTORY_MUSIC; output.video -> Environment.DIRECTORY_MOVIES; else -> Environment.DIRECTORY_PICTURES },
                "H3/$name",
            )
        try {
            manager.enqueue(request)
            message = "正在保存到相册"
        } catch (error: IllegalArgumentException) {
            message = error.message ?: "保存失败"
        }
    }

    fun generate() {
        if (busy || uploading || !connected) return
        val f = form().copy()
        val active = { key: String -> f.cards(key).filter { !it.optBoolean("skip") } }
        if (mode == "motion" && !f.refinesMotionV16() && (active("images").isEmpty() || active("videos").size != 1)) {
            message = "请选择角色图片和一个动作视频"
            return
        }
        if (f.optString("action") != "refine" && f.optString("prompt").isBlank()) {
            message = "先写下画面描述"
            return
        }
        if (mode != "image" && f.optString("action") == "refine" && (f.optString("refine").isEmpty() || f.optString("revision").isEmpty())) {
            message = "先选择要提升画质的片段"
            return
        }
        if (mode != "image" && f.optString("project").isBlank()) { message = "请选择视频项目"; return }
        if (!f.refinesMotionV16() && (f.optDouble("mp") <= 0 || f.optDouble("refMP") <= 0)) { message = "像素量需大于 0"; return }
        val submitMode = mode
        busy = true
        launch {
            try {
                val address = server
                val objectInfo = api.get("/object_info")
                val submission = withContext(Dispatchers.Default) {
                    Submission.build(templates, submitMode, f, clientId, objectInfo)
                }
                check(address == server) { "连接的电脑已切换，请重新提交" }
                api.post("/prompt", submission)
                message = "已加入生成队列"
                tab = 1
                launch { refreshResults() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                submissionError = if (error is java.io.IOException) "提交时连接中断，请先刷新队列，确认任务是否已加入后再重试。" else error.message
                Ui.open("submission-error")
            } finally {
                busy = false
            }
        }
    }
}
