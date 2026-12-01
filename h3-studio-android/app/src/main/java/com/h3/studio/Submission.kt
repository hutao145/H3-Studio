package com.h3.studio

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

object Submission {
    fun build(templates: JSONObject, mode: String, f: JSONObject, clientId: String): JSONObject {
        val template = templates.getJSONObject(mode)
        val prompt = template.getJSONObject("output").copy()
        val workflow = template.getJSONObject("workflow").copy()
        val nodes = workflow.cards("nodes").associateBy { it.get("id").toString() }

        fun set(id: String, key: String, value: Any) {
            prompt.getJSONObject(id).getJSONObject("inputs").put(key, value)
            val named = nodes[id]?.optJSONObject("widgets_values_named") ?: return
            if (!named.has(key)) return
            val index = named.keys().asSequence().indexOf(key)
            named.put(key, value)
            when (val widgets = nodes.getValue(id).opt("widgets_values")) {
                is JSONArray -> widgets.put(index, value)
                is JSONObject -> widgets.put(key, value)
            }
        }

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
            val inputs = prompt.getJSONObject(nodeId).getJSONObject("inputs")
            val node = nodes.getValue(nodeId)
            val offset = inputs.keys().asSequence().count { Regex("lora_\\d+").matches(it) }
            val widgets = node.getJSONArray("widgets_values")
            val appended = f.cards("loras").mapIndexed { index, lora ->
                val value = JSONObject().put("on", lora.optBoolean("enabled", true)).put("lora", lora.getString("name"))
                    .put("strength", lora.getDouble("strength")).put("strengthTwo", JSONObject.NULL)
                val key = "lora_${offset + index + 1}"
                inputs.put(key, value)
                node.getJSONObject("widgets_values_named").put(key, value)
                value
            }
            val values = (0 until widgets.length()).map { widgets.get(it) }.toMutableList()
            values.addAll(values.size - 2, appended)
            node.put("widgets_values", JSONArray(values))
        }
        return JSONObject().put("prompt", prompt).put("client_id", clientId).put(
            "extra_data",
            JSONObject().put("extra_pnginfo", JSONObject().put("workflow", workflow))
                .put("h3_phone", JSONObject().put("mode", mode).put("created_at", System.currentTimeMillis())),
        )
    }
}
