package com.h3.studio

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

object Submission {
    // objectInfo must describe the same ComfyUI connection that receives this submission.
    fun build(
        templates: JSONObject,
        mode: String,
        f: JSONObject,
        clientId: String,
        objectInfo: JSONObject,
    ): JSONObject {
        val template = templates.getJSONObject(mode)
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
                "follow_reference" to (motion || f.optBoolean("follow")), "pad_reference" to (motion || f.optBoolean("pad")),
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
                set("6209", "value", f.optBoolean("keepAudio", true))
                set("6200", "media_files", images.toString())
                set("6200", "target_megapixels", f.get("refMP"))
                set("6201", "project_name", video.getString("project"))
                set("6201", "segment_id", video.getInt("segment_id"))
                set("6201", "source_mode", video.getString("source"))
                val side = video.optInt("max_side")
                set("6201", "output_size", if (side == 0 || side == 8192) "原始（不缩放）" else "自定义（自己填最长边）")
                set("6201", "custom_max_side", if (side == 0 || side == 8192) 1920 else side)
            }
        }
        for (nodeId in if (mode == "image") listOf("58") else listOf("17", "18")) {
            graph.addLoras(nodeId, f.cards("loras"))
        }
        WorkflowCompatibility.apply(graph, mode, objectInfo)
        return JSONObject().put("prompt", prompt).put("client_id", clientId).put(
            "extra_data",
            JSONObject().put("extra_pnginfo", JSONObject().put("workflow", workflow))
                .put("h3_phone", JSONObject().put("mode", mode).put("created_at", System.currentTimeMillis())),
        )
    }
}
