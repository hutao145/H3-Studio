package com.h3.studio

import org.json.JSONArray
import org.json.JSONObject

/** Edits the API graph and the saved workflow together. */
internal class WorkflowGraph(val prompt: JSONObject, val workflow: JSONObject) {
    val nodes = workflow.cards("nodes").associateBy { it.get("id").toString() }.toMutableMap()

    init {
        // New exports keep widget order in the named values; older assets store it explicitly.
        for (node in nodes.values) {
            val named = node.optJSONObject("widgets_values_named") ?: continue
            val properties = node.getJSONObject("properties")
            if (!properties.has("h3_phone_widget_names")) {
                properties.put("h3_phone_widget_names", JSONArray(named.keys().asSequence().toList()))
            }
        }
    }

    fun inputs(id: String): JSONObject = prompt.getJSONObject(id).getJSONObject("inputs")

    fun set(id: String, key: String, value: Any) {
        inputs(id).put(key, value)
        val node = nodes.getValue(id)
        val named = node.optJSONObject("widgets_values_named") ?: return
        if (!named.has(key)) return
        named.put(key, value)
        when (val widgets = node.opt("widgets_values")) {
            is JSONArray -> widgets.put(widgetNames(node).indexOf(key), value)
            is JSONObject -> widgets.put(key, value)
        }
    }

    fun addLoras(id: String, loras: List<JSONObject>) {
        if (loras.isEmpty()) return
        val node = nodes.getValue(id)
        val names = widgetNames(node).toMutableList()
        val widgets = node.getJSONArray("widgets_values")
        val values = (0 until widgets.length()).map { widgets.get(it) }.toMutableList()
        val named = node.getJSONObject("widgets_values_named")
        val offset = inputs(id).keys().asSequence()
            .mapNotNull { Regex("lora_(\\d+)").matchEntire(it)?.groupValues?.get(1)?.toInt() }
            .maxOrNull() ?: 0
        val at = names.indexOfLast { it.startsWith("divider") }
        loras.forEachIndexed { index, lora ->
            val key = "lora_${offset + index + 1}"
            val value = JSONObject().put("on", lora.optBoolean("enabled", true)).put("lora", lora.getString("name"))
                .put("strength", lora.getDouble("strength")).put("strengthTwo", JSONObject.NULL)
            inputs(id).put(key, value)
            named.put(key, value)
            names.add(at + index, key)
            values.add(at + index, value)
        }
        node.getJSONObject("properties").put("h3_phone_widget_names", JSONArray(names))
        node.put("widgets_values", JSONArray(values))
        node.put("widgets_values_named", JSONObject().also { ordered ->
            names.forEach { key -> ordered.put(key, named.get(key)) }
        })
    }

    fun wire(id: String, key: String, source: String, slot: Int) {
        inputs(id).put(key, JSONArray().put(source).put(slot))
    }

    fun replace(id: String, type: String) {
        prompt.getJSONObject(id).put("class_type", type)
    }

    fun add(id: String, type: String, values: JSONObject, near: String) {
        prompt.put(id, JSONObject().put("class_type", type).put("inputs", values))
        val position = nodes.getValue(near).getJSONArray("pos")
        val node = JSONObject().put("id", id.toInt()).put("type", type)
            .put("pos", JSONArray().put(position.getDouble(0) + 360).put(position.getDouble(1) + 180))
            .put("size", JSONArray().put(340).put(160)).put("flags", JSONObject()).put("mode", 0)
            .put("order", nodes.size).put("properties", JSONObject())
        workflow.getJSONArray("nodes").put(node)
        workflow.put("last_node_id", maxOf(workflow.getInt("last_node_id"), id.toInt()))
        nodes[id] = node
    }

    /** object_info supplies socket and widget order; linked widgets retain their local value. */
    fun syncH3Node(id: String, info: JSONObject) {
        val node = nodes.getValue(id)
        val api = prompt.getJSONObject(id)
        val type = api.getString("class_type")
        val oldNamed = node.optJSONObject("widgets_values_named") ?: JSONObject()
        val oldInputs = node.cards("inputs").associateBy { it.getString("name") }
        val oldOutputs = node.cards("outputs")
        val ports = JSONArray()
        val named = JSONObject()
        val names = mutableListOf<String>()
        val values = JSONArray()
        for ((key, spec) in h3InputSpecs(info)) {
            val options = spec.optJSONObject(1) ?: JSONObject()
            val kind = h3InputType(spec)
            val widget = kind in listOf("INT", "FLOAT", "STRING", "BOOLEAN", "COMBO") && !options.optBoolean("forceInput")
            val value = inputs(id).opt(key)
            if (!widget || value is JSONArray) {
                val port = JSONObject().put("name", key).put("type", kind).put("link", oldInputs[key]?.opt("link") ?: JSONObject.NULL)
                if (widget) port.put("widget", JSONObject().put("name", key))
                if (info.getJSONObject("input").optJSONObject("optional")?.has(key) == true) port.put("shape", 7)
                ports.put(port)
            }
            if (widget) {
                val local = if (value != null && value !is JSONArray) value else oldNamed.opt(key) ?: options.opt("default") ?: when (kind) {
                    "COMBO" -> (spec.opt(0) as? JSONArray ?: options.optJSONArray("options"))?.opt(0) ?: ""
                    "BOOLEAN" -> false
                    "INT", "FLOAT" -> 0
                    else -> ""
                }
                names.add(key)
                named.put(key, local)
                values.put(local)
            }
        }
        val outputs = JSONArray()
        val types = info.getJSONArray("output")
        for (slot in 0 until types.length()) {
            outputs.put(JSONObject().put("name", info.optJSONArray("output_name")?.optString(slot) ?: types.getString(slot))
                .put("type", types.getString(slot)).put("links", oldOutputs.getOrNull(slot)?.opt("links") ?: JSONObject.NULL).put("slot_index", slot))
        }
        if (node.getString("type") != type || !node.has("title")) {
            val title = info.optString("display_name", type)
            node.put("title", title)
            api.put("_meta", JSONObject().put("title", title))
            node.getJSONObject("properties").remove("ver")
            node.getJSONObject("properties").remove("cnr_id")
        }
        node.put("type", type).put("inputs", ports).put("outputs", outputs)
            .put("widgets_values", values).put("widgets_values_named", named)
        node.getJSONObject("properties").put("Node name for S&R", type).put("h3_phone_widget_names", JSONArray(names))
    }

    // Rebuild API links while retaining UI-only nodes such as MarkdownNote.
    fun syncLinks() {
        nodes.values.forEach { node ->
            node.cards("inputs").forEach { it.put("link", JSONObject.NULL) }
            node.cards("outputs").forEach { it.put("links", JSONObject.NULL) }
        }
        val links = JSONArray()
        for (id in prompt.keys()) {
            val target = nodes.getValue(id)
            for (key in inputs(id).keys()) {
                val value = inputs(id).optJSONArray(key) ?: continue
                val source = nodes.getValue(value.getString(0))
                val slot = value.getInt(1)
                val output = source.getJSONArray("outputs").getJSONObject(slot)
                val ports = target.getJSONArray("inputs")
                var inputSlot = target.cards("inputs").indexOfFirst { it.getString("name") == key }
                if (inputSlot < 0) {
                    inputSlot = ports.length()
                    val port = JSONObject().put("name", key).put("type", output.getString("type"))
                    if (target.optJSONObject("widgets_values_named")?.has(key) == true) port.put("widget", JSONObject().put("name", key))
                    ports.put(port)
                }
                val link = links.length() + 1
                ports.getJSONObject(inputSlot).put("link", link)
                val outgoing = output.optJSONArray("links") ?: JSONArray().also { output.put("links", it) }
                outgoing.put(link)
                links.put(JSONArray().put(link).put(source.get("id")).put(slot).put(target.get("id")).put(inputSlot).put(output.getString("type")))
            }
        }
        workflow.put("links", links).put("last_link_id", links.length())
    }

    private fun widgetNames(node: JSONObject): List<String> {
        val names = node.getJSONObject("properties").getJSONArray("h3_phone_widget_names")
        return (0 until names.length()).map { names.getString(it) }
    }
}

internal fun h3InputSpecs(info: JSONObject): Map<String, JSONArray> = buildMap {
    val input = info.getJSONObject("input")
    for (group in listOf("required", "optional")) {
        val specs = input.optJSONObject(group) ?: continue
        val order = info.optJSONObject("input_order")?.optJSONArray(group)
        val names = if (order == null) specs.keys().asSequence().toList() else (0 until order.length()).map { order.getString(it) }
        names.forEach { put(it, specs.getJSONArray(it)) }
    }
}

internal fun h3InputType(spec: JSONArray): String = if (spec.opt(0) is JSONArray) "COMBO" else spec.getString(0)
