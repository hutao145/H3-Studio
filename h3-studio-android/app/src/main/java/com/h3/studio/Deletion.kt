package com.h3.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DeleteAction(
    name: String,
    summary: String,
    enabled: Boolean = true,
    onDeleted: () -> Unit = {},
    delete: suspend () -> Unit,
) {
    var show by remember(name, Store.server) { mutableStateOf(false) }
    var deleting by remember(name, Store.server) { mutableStateOf(false) }
    var error by remember(name, Store.server) { mutableStateOf<String?>(null) }
    ArrowPreference(title = "删除", enabled = enabled && !deleting, onClick = { error = null; show = true })
    DeleteConfirmation(
        show = show,
        title = "删除「$name」？",
        summary = summary,
        deleting = deleting,
        error = error,
        onDismiss = { show = false },
        onConfirm = {
            deleting = true
            error = null
            Store.launch {
                try {
                    delete()
                    show = false
                    onDeleted()
                    Store.message = "已删除「$name」"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure.message ?: "删除失败，请重试"
                } finally {
                    deleting = false
                }
            }
        },
    )
}

@Composable
internal fun DeleteConfirmation(
    show: Boolean,
    title: String,
    summary: String,
    deleting: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val occupied = Store.busy || Store.uploading || Store.running > 0 || Store.pending.isNotEmpty()
    GlassDialog(
        show = show,
        backdrop = LocalMenuBackdrop.current,
        onDismissRequest = { if (!deleting) onDismiss() },
        title = title,
        summary = summary,
    ) {
        if (occupied) Text("请等待当前生成、排队和上传完成后再删除。", modifier = Modifier.padding(bottom = 12.dp))
        error?.let { Text(it, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(bottom = 12.dp)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(onClick = onDismiss, enabled = !deleting, modifier = Modifier.weight(1f)) { Text("取消") }
            GlassDialogButton(
                enabled = !deleting && !occupied && Store.connected,
                role = GlassDialogButtonRole.Destructive,
                modifier = Modifier.weight(1f),
                onClick = onConfirm,
            ) { Text(if (deleting) "正在删除…" else "确认删除") }
        }
    }
}

internal suspend fun Store.requireIdleForDeletion() {
    val queue = api.get("/queue")
    check(queue.getJSONArray("queue_running").length() == 0 && queue.getJSONArray("queue_pending").length() == 0 && !busy && !uploading) {
        "电脑仍有生成、排队或上传任务，请完成后再删除。"
    }
}

internal suspend fun Store.deleteVideoProject(project: String) {
    requireIdleForDeletion()
    api.post("/amiaomiao_h3/clip_bin/project/delete", JSONObject().put("project", project).put("confirm", project))
    MODES.filter { it != "image" && form(it).optString("project") == project }.forEach { target ->
        edit(target) { put("project", "").put("action", "new").put("selection", "latest").put("refine", "").put("revision", "") }
    }
    clips = emptyList()
    outputs = outputs.filterNot { it.second.project == project }
    projectVersion++
    launch { refreshResults() }
}

internal suspend fun Store.deleteProjectClip(project: String, clip: JSONObject) {
    requireIdleForDeletion()
    val clipId = clip.getString("clip_id")
    api.post("/amiaomiao_h3/clip_bin/delete", JSONObject().put("project", project).put("clip_id", clipId))
    MODES.filter { it != "image" && form(it).optString("project") == project }.forEach { target ->
        if (form(target).optString("selection") == clipId || form(target).optString("refine") == clipId) {
            edit(target) { put("action", "new").put("selection", "latest").put("refine", "").put("revision", "") }
        }
    }
    clips = clips.filterNot { it.optString("clip_id") == clipId && it.optString("project_name") == project }
    outputs = outputs.filterNot { it.second.project == project && it.second.clipId == clipId }
    projectVersion++
    launch { refreshResults() }
}

internal fun libraryProjectDeleteSummary(scope: String): String = when (scope) {
    "image", "audio" -> when (Store.referenceDeleteFiles) {
        true -> "将删除所选素材库及其列表，并清理库内未被其他素材库引用的文件。草稿和已保存工作流中的引用不会阻止文件删除，相关参考可能失效。删除后不可恢复。"
        false -> "将删除所选素材库及其素材列表，电脑文件和当前草稿中的参考会保留。删除后不可恢复。"
        null -> "将删除所选素材库及其列表，也可能删除库内文件。草稿和已保存工作流中的相关参考可能失效。删除后不可恢复。"
    }
    else -> "将删除电脑上所选库托管的素材、列表及缓存，外部原文件会保留。删除后不可恢复。"
}

internal suspend fun Store.deleteLibraryProject(scope: String, project: String) {
    requireIdleForDeletion()
    api.post("/amiaomiao_h3/lvm/project/delete", JSONObject().put("scope", scope).put("project", project).put("confirm", project))
    if (libraryProject(scope) == project) selectLibrary(scope, "")
    if (scope == "uploads" || scope == "segments") removeLibraryVideos(scope, project)
    libraryVersion++
}

internal suspend fun Store.deleteLibraryItem(library: Library, record: JSONObject) {
    requireIdleForDeletion()
    val (source, project) = library
    if (source == "uploads" || source == "segments") {
        api.post(
            if (source == "uploads") "/amiaomiao_h3/lvm/uploads/delete" else "/amiaomiao_h3/lvm/delete",
            JSONObject().put("project", project).put("segment_id", record.get("segment_id")),
        )
        removeLibraryVideos(source, project, record.get("segment_id").toString())
    } else libraryMutex.withLock {
        val saved = api.get("/amiaomiao_h3/lvm/ref_presets", "kind" to source, "project" to project, "strict" to 1)
        val matches = saved.cards("references").filter { referenceIdentity(it) == referenceIdentity(record) }
        if (matches.isEmpty()) return@withLock
        var revision = saved.opt("revision") ?: JSONObject.NULL
        try {
            // 网格按文件去重，同一文件的重复引用也要一并移除。
            for (entry in matches) {
                val result = api.post("/amiaomiao_h3/lvm/ref_presets/remove_card", JSONObject()
                    .put("kind", source).put("project", project).put("entry", entry)
                    .put("delete_file", false).put("expected_revision", revision))
                revision = result.opt("revision") ?: JSONObject.NULL
            }
        } catch (error: ApiException) {
            if (error.statusCode != 404) throw error
            val entries = saved.cards("references").filterNot { referenceIdentity(it) == referenceIdentity(record) }
            api.post("/amiaomiao_h3/lvm/ref_presets", JSONObject().put("kind", source).put("project", project)
                .put("entries", JSONArray(entries)).put("expected_revision", revision))
        }
    }
    libraryVersion++
}

private fun Store.removeLibraryVideos(source: String, project: String, segmentId: String? = null) {
    MODES.forEach { target ->
        val videos = form(target).cards("videos")
        val retained = videos.filterNot { card ->
            card.optString("source") == source && card.optString("project") == project &&
                (segmentId == null || card.optString("segment_id") == segmentId)
        }
        if (retained.size != videos.size) edit(target) { put("videos", JSONArray(retained)) }
    }
}

internal suspend fun Store.deleteOutput(output: Output) {
    if (output.clipId.isNotBlank() && output.project.isNotBlank()) {
        deleteProjectClip(output.project, JSONObject().put("clip_id", output.clipId))
    } else {
        requireIdleForDeletion()
        check(api.get("/h3-phone/files/capabilities").optBoolean("output_delete")) {
            "请更新电脑端 H3 Phone Files 插件并重启 ComfyUI 后再删除作品。"
        }
        api.post("/h3-phone/output/delete", JSONObject().put("filename", output.filename)
            .put("subfolder", output.subfolder).put("type", output.type))
        outputs = outputs.filterNot { (_, existing) ->
            existing.filename == output.filename && existing.subfolder == output.subfolder && existing.type == output.type
        }
        libraryVersion++
        launch { refreshResults() }
    }
}
