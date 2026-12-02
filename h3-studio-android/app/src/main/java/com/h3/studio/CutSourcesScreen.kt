package com.h3.studio

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Keyboard
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun rememberPhoneVideoPicker(onPicked: (Uri) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onPicked) }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
}

private fun inputVideoUrl(path: String) = Store.api.view(path.substringAfterLast('/'), path.substringBeforeLast('/', ""), "input")

@Composable
internal fun CutSourcesScreen() {
    val navigator = LocalNavigator.current
    var folder by rememberSaveable(Store.server) { mutableStateOf("") }
    var directory by remember(Store.server, folder) { mutableStateOf<JSONObject?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember(folder) { mutableStateOf<String?>(null) }
    var manualPath by rememberSaveable { mutableStateOf("") }
    val pickPhone = rememberPhoneVideoPicker { uri ->
        val server = Store.server
        Store.uploading = true
        Store.launch {
            try {
                val source = Store.uploadCutSource(uri)
                if (server == Store.server && navigator.stack.lastOrNull() == AppPage.CutSources) navigator.open(CutPreviewPage(source))
            } finally { Store.uploading = false }
        }
    }
    LaunchedEffect(Store.server, folder, revision) {
        error = null
        try { directory = Store.api.get("/amiaomiao_h3/lvm/video_files", "directory" to folder) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "无法读取输入目录" }
    }
    SecondaryPage("选择源视频") {
        section(null, "cut-pickers") {
            DeviceSourceRows(
                phoneTitle = if (Store.uploading) "正在上传视频…" else "手机视频",
                enabled = !Store.uploading, onPhone = pickPhone,
                onComputer = { navigator.open(ComputerFilesPage("video", forCut = true)) },
            )
            FoldoutPreference("输入电脑文件路径", startAction = { PreferenceIcon(MiuixIcons.Symbol.Keyboard.toImageVector()) }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                    TextField(value = manualPath, onValueChange = { manualPath = it }, label = "视频完整路径", singleLine = true, modifier = Modifier.fillMaxWidth())
                    val path = manualPath.trim().trim('"')
                    TextButton(text = "预览视频", onClick = { navigator.open(CutPreviewPage(CutSource(path, external = true))) },
                        enabled = path.isNotBlank(), modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        section("ComfyUI 输入目录", "cut-input") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(folder.ifBlank { "input" }, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (folder.isNotBlank()) TextButton(text = "上一级", onClick = { folder = folder.substringBeforeLast('/', "") })
                TextButton(text = "刷新", onClick = { revision++ })
            }
        }
        val listing = directory
        val dirs = listing?.cards("directories").orEmpty()
        val files = listing?.cards("files").orEmpty()
        dirs.forEach { dir ->
            item(key = "dir:${dir.getString("path")}") {
                Panel(Modifier.padding(horizontal = 16.dp)) {
                    ArrowPreference(title = dir.getString("name"), onClick = { folder = dir.getString("path") })
                }
            }
        }
        files.chunked(2).forEach { row ->
            item(key = row.first().getString("path")) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { file ->
                        val path = file.getString("path")
                        val name = file.getString("name")
                        Column(Modifier.weight(1f)) {
                            VideoPoster(inputVideoUrl(path) + "&v=" + file.optLong("modified_ns"), name, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                                navigator.open(CutPreviewPage(CutSource(path)))
                            }
                            Text(name, style = MiuixTheme.textStyles.footnote1, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (error != null || dirs.isEmpty() && files.isEmpty()) item {
            Text(error ?: if (listing == null) "正在读取目录…" else "这个目录没有视频", modifier = Modifier.padding(16.dp))
        }
    }
}

@Composable
internal fun CutPreviewScreen(source: CutSource) {
    val navigator = LocalNavigator.current
    var url by remember(source) { mutableStateOf(if (source.external) "" else inputVideoUrl(source.path)) }
    var error by remember(source) { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(source, revision) {
        if (!source.external) return@LaunchedEffect
        error = null
        try {
            val preview = Store.api.post("/amiaomiao_h3/lvm/source_preview", source.inputs())
            url = Store.api.absolute(preview.getString("url"))
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "无法读取视频" }
    }
    fun choose() {
        navigator.cutSource.value = source
        navigator.open(AppPage.VideoCut)
    }
    if (url.isEmpty()) {
        SecondaryPage("源视频预览") {
            section(null, "cut-preview") {
                Text(source.name, modifier = Modifier.padding(16.dp))
                Text(error ?: "正在读取视频…", modifier = Modifier.padding(horizontal = 16.dp))
                if (error != null) TextButton(text = "重试", onClick = { revision++ })
            }
        }
    } else {
        val output = Output(id = source.path, filename = source.name, sourceUrl = url, video = true, displayName = source.name)
        MediaPlayerScreen(output, url, onBack = { navigator.back() }) {
            Button(onClick = ::choose, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("使用这个视频裁切") }
        }
    }
}
