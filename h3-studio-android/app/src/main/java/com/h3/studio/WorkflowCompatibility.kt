package com.h3.studio

import org.json.JSONArray
import org.json.JSONObject

/** Compatibility for the Toolbox nodes used by the three bundled phone workflows. */
internal object WorkflowCompatibility {
    private const val PREFIX = "AmiaomiaoH3_"
    private const val SECOND_PASS_INPUTS = "H3PhoneSecondPassInputs"
    private const val MOTION_STAGE_PICKER = "H3PhoneMotionStagePicker"
    private const val PICKER = PREFIX + "MiniMaxClipStagePickerMotionV2"
    private const val MOTION = PREFIX + "MiniMaxH3MotionContextClipStreamV2"
    private const val HOLD = PREFIX + "MiniMaxH3MotionContextPreparedHoldV2"
    private const val RESTORE = PREFIX + "MiniMaxH3OverlapRestoreClipStreamV2"
    private const val TRIM = PREFIX + "MiniMaxH3MotionContextTrimClipStreamV2"

    private fun managed(type: String) =
        type.startsWith(PREFIX) || type == SECOND_PASS_INPUTS || type == MOTION_STAGE_PICKER

    fun apply(graph: WorkflowGraph, mode: String, objectInfo: JSONObject, motionV16: Boolean) {
        require(objectInfo.length() > 0) { "未取得当前 ComfyUI 的 /object_info，无法核对 H3 工作流。请重新连接后再生成。" }
        if (mode != "image" && !motionV16 && listOf(PICKER, MOTION, HOLD, RESTORE, TRIM).all { objectInfo.has(it) }) {
            motionV2(graph)
        }
        validate(graph, mode, objectInfo)
        for (id in graph.prompt.keys()) {
            val type = graph.prompt.getJSONObject(id).getString("class_type")
            if (managed(type)) graph.syncH3Node(id, objectInfo.getJSONObject(type))
        }
        if (mode != "image") graph.syncLinks()
    }

    private fun motionV2(graph: WorkflowGraph) = with(graph) {
        if (prompt.getJSONObject("6108").getString("class_type") == PICKER) {
            // V2 templates already wire PreparedHold and define the defaults for new/continued clips.
            // Refinement must inherit the per-pass settings saved with the selected draft.
            if (inputs("6108").optString("refine_clip").isNotBlank()) {
                for (id in listOf("36", "42")) {
                    set(id, "hold_mode", "inherit")
                    set(id, "geiru_drop", "inherit")
                }
            }
            return@with
        }
        replace("6108", PICKER)
        inputs("6108").put("hold_mode", "pinned").put("geiru_drop", false)
        // inherit is essential for refining drafts that already saved per-pass V2 settings.
        for ((motion, deferred) in listOf("36" to false, "42" to true)) {
            replace(motion, MOTION)
            inputs(motion).put("defer_hold", deferred).put("hold_mode", "inherit").put("geiru_drop", "inherit")
        }
        val separator = if (prompt.has("6011:6008")) ":" else "_"
        wire("6011${separator}6008", "latent_image", "36", 2)
        add("6211", HOLD, JSONObject(), near = "41")
        wire("6211", "latent", "41", 0)
        wire("6211", "link", "42", 5)
        wire("6211", "trim_frames", "42", 1)
        wire("6211", "context_latent", "6108", 1)
        wire("6005${separator}5996", "latent_image", "6211", 0)
        for ((restore, motion) in listOf("6010" to "36", "6004" to "42")) {
            replace(restore, RESTORE)
            // V2 intentionally has no experimental color compensation controls.
            for (key in listOf("color_compensation", "color_strength", "color_fade_frames", "color_follow_overlap")) inputs(restore).remove(key)
            wire(restore, "context_latent", motion, 4)
            wire(restore, "link", motion, 5)
        }
        for ((trim, motion) in listOf("39${separator}5900" to "36", "6012${separator}6001" to "42")) {
            replace(trim, TRIM)
            wire(trim, "tail_drop", motion, 3)
        }
    }

    private fun validate(graph: WorkflowGraph, mode: String, objectInfo: JSONObject) {
        val label = when (mode) { "image" -> "生图"; "motion" -> "动作迁移"; else -> "视频" }
        fun fail(id: String, message: String): Nothing {
            val type = graph.prompt.getJSONObject(id).getString("class_type")
            val packageName = if (type in listOf(SECOND_PASS_INPUTS, MOTION_STAGE_PICKER)) "ComfyUI-H3-Phone-Files" else "H3 Toolbox 与工作流依赖"
            throw IllegalArgumentException("$label 工作流不兼容：节点 #$id（$type）$message。请检查电脑端的 $packageName 并重启 ComfyUI。")
        }
        for (id in graph.prompt.keys()) {
            val type = graph.prompt.getJSONObject(id).getString("class_type")
            if (!managed(type)) continue
            val info = objectInfo.optJSONObject(type) ?: fail(id, "未出现在 /object_info 中")
            val specs = h3InputSpecs(info)
            val values = graph.inputs(id)
            val required = info.getJSONObject("input").optJSONObject("required")
            required?.keys()?.forEach { key ->
                if (!values.has(key) || values.isNull(key)) fail(id, "缺少必填输入「$key」")
            }
            for (key in values.keys()) {
                val spec = specs[key] ?: fail(id, "当前接口已不接受输入「$key」")
                val value = values.get(key)
                if (value is JSONArray) continue
                val kind = h3InputType(spec)
                val options = spec.optJSONObject(1) ?: JSONObject()
                val choices = spec.opt(0) as? JSONArray ?: options.optJSONArray("options")
                if (choices != null && (0 until choices.length()).none { choices.get(it) == value }) {
                    fail(id, "输入「$key」的值「$value」不在当前可选项中：$choices")
                }
                val validType = when (kind) {
                    "INT" -> value is Number && value.toDouble() == value.toLong().toDouble()
                    "FLOAT" -> value is Number
                    "BOOLEAN" -> value is Boolean
                    "STRING" -> value is String
                    else -> true
                }
                if (!validType) fail(id, "输入「$key」需要 $kind，当前值为「$value」")
                if (value is Number) {
                    val number = value.toDouble()
                    if (!number.isFinite() || (options.has("min") && number < options.getDouble("min")) ||
                        (options.has("max") && number > options.getDouble("max"))) {
                        fail(id, "输入「$key」的值 $value 超出当前范围 ${options.opt("min") ?: "不限"}～${options.opt("max") ?: "不限"}")
                    }
                }
            }
        }
        // Inspect connections that use the H3 workflow nodes and their outputs.
        for (id in graph.prompt.keys()) {
            val type = graph.prompt.getJSONObject(id).getString("class_type")
            for (key in graph.inputs(id).keys()) {
                val link = graph.inputs(id).optJSONArray(key) ?: continue
                val sourceId = link.getString(0)
                val source = graph.prompt.optJSONObject(sourceId) ?: fail(id, "输入「$key」引用了不存在的节点 #$sourceId")
                val sourceType = source.getString("class_type")
                if (!managed(type) && !managed(sourceType)) continue
                val sourceInfo = objectInfo.optJSONObject(sourceType) ?: fail(id, "输入「$key」依赖的节点 #$sourceId（$sourceType）未安装")
                val outputs = sourceInfo.getJSONArray("output")
                val slot = link.getInt(1)
                if (slot !in 0 until outputs.length()) fail(id, "输入「$key」引用 #$sourceId 的输出 $slot，但当前只有 ${outputs.length()} 个输出")
                val actual = outputs.getString(slot)
                val targetInfo = objectInfo.optJSONObject(type)
                val spec = targetInfo?.let { h3InputSpecs(it)[key] }
                val expected = spec?.let(::h3InputType) ?: graph.nodes[id]?.cards("inputs")?.firstOrNull { it.optString("name") == key }?.optString("type")
                if (expected != null && expected != "COMBO" && actual != "*" && expected != "*" &&
                    actual.split(',').none { it in expected.split(',') }) {
                    fail(id, "输入「$key」需要 $expected，但 #$sourceId 的输出 $slot 已是 $actual")
                }
            }
        }
    }
}
