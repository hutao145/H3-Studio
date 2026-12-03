package com.h3.studio

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random
import kotlin.math.round
import kotlin.math.sqrt

internal fun JSONObject.refinesMotionV16() =
    optString("action") == "refine" && optString("refineWorkflow") == "motion-v1.6"

object Submission {
    // objectInfo must describe the same ComfyUI connection that receives this submission.
    fun build(
        templates: JSONObject,
        mode: String,
        f: JSONObject,
        clientId: String,
        objectInfo: JSONObject,
    ): JSONObject {
        val refiningV16 = mode == "motion" && f.refinesMotionV16()
        val motionV16 = mode == "motion" && (f.optString("action") != "refine" || refiningV16)
        val motionStage = motionV16 && (refiningV16 || f.optBoolean("draft"))
        val template = templates.getJSONObject(if (motionV16) "motionV16" else mode)
        val prompt = template.getJSONObject("output").copy()
        val workflow = template.getJSONObject("workflow").copy()
        val graph = WorkflowGraph(prompt, workflow)
        fun set(id: String, key: String, value: Any) = graph.set(id, key, value)

        val seed = f.optLong("seed", -1)
        val random = if (f.optBoolean("random", true) || seed < 0) Random.nextLong(1125899906842624L) else seed
        val images = JSONArray(f.cards("images"))
        if (mode == "image") {
            set("24", "value", f.optString("prompt"))
            set("30", "media_files", images.toString())
            set("30", "target_megapixels", f.get("refMP"))
            set("31", "aspect_ratio", f.getString("ratio"))
            set("31", "megapixels", f.get("mp"))
            set("44", "boolean", f.optBoolean("optimize", true))
            set("61", "seed", random)
        } else if (motionV16) {
            if (!refiningV16) MotionV16.configure(graph, f, images, random, objectInfo)
            if (motionStage) MotionV16.useProjectArchive(graph, f)
        } else {
            val motion = mode == "motion"
            val videos = f.cards("videos").map { if (motion) it.copy().put("use_audio", false) else it }
            val refs = JSONObject().put("version", 1).put("images", images)
                .put("audios", if (motion) JSONArray() else JSONArray(f.cards("audios")))
                .put("videos", JSONArray(videos)).put("ui", JSONObject().put("page", "image"))
            set("27", "text", f.optString("prompt"))
            set("5994", "references", refs.toString())
            set("5994", "target_megapixels", f.get("refMP"))
            mapOf(
                "seconds" to f.get("seconds"), "ratio" to f.get("ratio"), "orientation" to f.get("orientation"),
                "megapixels" to f.get("mp"), "upscale" to f.get("upscale"),
                "follow_reference" to (motion || f.optBoolean("follow")), "pad_reference" to f.optBoolean("pad"),
                "custom_width" to f.get("customWidth"), "custom_height" to f.get("customHeight"),
            ).forEach { (k, v) -> set("21", k, v) }
            // Also persist local values so the embedded graph agrees if the picker link is disconnected.
            for (nodeId in listOf("36", "42")) {
                set(nodeId, "context_length", f.get("context"))
                set(nodeId, "enable_audio_context", !motion && f.optBoolean("audioContext"))
                set(nodeId, "audio_context_length", f.get("audioFrames"))
            }
            set("22", "first_steps", f.get("first"))
            set("22", "second_steps", f.get("second"))
            set("38", "seed", random)
            val action = f.optString("action")
            mapOf(
                "project_name" to f.optString("project"),
                "mode" to if (action == "continue") "接续前段" else "全新段落",
                "clip_selection" to f.optString("selection").ifEmpty { "latest" },
                "draft_only" to f.optBoolean("draft"),
                "refine_clip" to if (action == "refine") f.optString("refine") else "",
                "refine_revision" to if (action == "refine") f.optString("revision") else "",
                "stage_plan" to "",
                "context_length" to f.get("context"),
                "enable_audio_context" to (!motion && f.optBoolean("audioContext")),
                "audio_context_length" to f.get("audioFrames"),
            ).forEach { (k, v) -> set("6108", k, v) }
            if (motion) {
                val video = f.cards("videos").first { !it.optBoolean("skip") }
                set("6152", "value", f.optBoolean("secondReference"))
                set("6153", "value", f.optString("detailPrompt"))
                if (!f.optBoolean("keepAudio", true)) {
                    for (trim in listOf("39_5900", "6012_6001")) graph.inputs(trim).remove("audio")
                }
                set("6201", "project_name", video.getString("project"))
                set("6201", "segment_id", video.getInt("segment_id"))
                set("6201", "source_mode", video.getString("source"))
                val side = video.optInt("max_side")
                set("6201", "output_size", if (side == 0 || side == 8192) "原始（不缩放）" else "自定义（自己填最长边）")
                set("6201", "custom_max_side", if (side == 0 || side == 8192) 1920 else side)
            }
        }
        for (nodeId in when {
            refiningV16 -> emptyList()
            mode == "image" -> listOf("58")
            motionV16 -> listOf("5901", "5902")
            else -> listOf("17", "18")
        }) {
            graph.addLoras(nodeId, f.cards("loras"))
        }
        WorkflowCompatibility.apply(graph, mode, objectInfo, motionV16)
        val extra = JSONObject().put("extra_pnginfo", JSONObject().put("workflow", workflow))
            .put("h3_phone", JSONObject().put("mode", mode).put("created_at", System.currentTimeMillis()))
        if (mode == "image") extra.put("preview_method", "auto")
        return JSONObject().put("prompt", prompt).put("client_id", clientId).put("extra_data", extra).apply {
            if (motionV16) {
                put("partial_execution_targets", JSONArray(if (motionStage) listOf("5143") else listOf("5143", "5900", "426")))
            }
        }
    }
}

private object MotionV16 {
    fun configure(graph: WorkflowGraph, f: JSONObject, images: JSONArray, seed: Long, objectInfo: JSONObject) = with(graph) {
        set("5518", "value", f.getString("prompt"))
        set("5881", "value", f.getString("detailPrompt"))
        set("5828", "media_files", images.toString())
        set("5828", "target_megapixels", f.get("refMP"))
        configureSize(graph, f, objectInfo)
        set("5421", "value", f.get("upscale"))
        set("5354", "value", f.get("first"))
        set("5540", "value", f.get("second"))
        set("5778", "seed", seed)
        for (id in listOf("5358", "5368")) set(id, "context_length", f.getString("context"))

        val continuing = f.optString("action") == "continue"
        set("5142", "project_name", f.getString("project"))
        set("5142", "mode", if (continuing) "Strict Chaining (严格接续，空库报错)" else "Force Initial (强制首段，无上下文)")
        set("5142", "clip_selection", f.optString("selection").ifBlank { "latest" })

        val video = f.cards("videos").first { !it.optBoolean("skip") }
        set("5759", "project_name", video.getString("project"))
        set("5759", "segment_id", video.getInt("segment_id"))
        set("5759", "source_mode", video.getString("source"))
        val side = video.optInt("max_side")
        val originalSize = side == 0 || side == 8192
        set("5759", "output_size", if (originalSize) "原始（不缩放）" else "自定义（自己填最长边）")
        set("5759", "custom_max_side", if (originalSize) 1920 else side)
        if (!f.optBoolean("keepAudio", true)) {
            for (id in listOf("5847", "5740", "5899", "5900")) inputs(id).remove("audio")
            inputs("5143").remove("audio_二采")
        }
    }

    fun useProjectArchive(graph: WorkflowGraph, form: JSONObject) = with(graph) {
        replace("5142", "H3PhoneMotionStagePicker")
        set("5142", "project_name", form.getString("project"))
        set("5142", "mode", if (form.optString("action") == "continue") "接续前段" else "全新段落")
        set("5142", "context_length", form.getString("context"))
        set("5142", "refine_clip", if (form.refinesMotionV16()) form.getString("refine") else "")
        set("5142", "refine_revision", if (form.refinesMotionV16()) form.getString("revision") else "")
        replace("5143", "AmiaomiaoH3_MiniMaxClipSaverV2")
        prompt.getJSONObject("5143").put("inputs", JSONObject().put("shot_tag", "Auto"))
        wire("5143", "link", "5142", 2)
        wire("5143", "latent_1", "5908", 0)
        wire("5143", "latent_2", "5909", 0)
        wire("5143", "video", "5900", 0)
        wire("5143", "prompt", "5518", 0)
    }

    private fun configureSize(graph: WorkflowGraph, form: JSONObject, info: JSONObject) = with(graph) {
        val ratio = form.getString("ratio")
        if (ratio == "自定义") {
            set("261", "width", align(form.getDouble("customWidth")))
            set("261", "height", align(form.getDouble("customHeight")))
            return@with
        }
        val (w, h) = ratio.split(':')
        val (width, height) = if (form.getString("orientation") == "竖") h to w else w to h
        val options = info.getJSONObject("ResolutionSelector").getJSONObject("input")
            .getJSONObject("required").getJSONArray("aspect_ratio").getJSONObject(1).getJSONArray("options")
        val match = (0 until options.length()).map(options::getString)
            .firstOrNull { it.substringBefore(' ') == "$width:$height" }
        val megapixels = form.getDouble("mp")
        if (match != null) {
            set("115", "aspect_ratio", match)
            set("115", "megapixels", megapixels)
        } else {
            val scale = sqrt(megapixels * 1024 * 1024 / (width.toDouble() * height.toDouble()))
            set("261", "width", align(width.toDouble() * scale))
            set("261", "height", align(height.toDouble() * scale))
        }
    }

    private fun align(size: Double) = (round(size / 32).toInt() * 32).coerceAtLeast(32)
}
