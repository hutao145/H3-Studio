package com.h3.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun LoraSheet() {
    var names by remember { mutableStateOf<List<String>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        Store.request {
            try {
                val input = Store.api.get("/object_info/LoraLoaderModelOnly").getJSONObject("LoraLoaderModelOnly")
                    .getJSONObject("input").getJSONObject("required").getJSONArray("lora_name")
                val options = if (input.optJSONArray(0) != null) input.getJSONArray(0) else input.getJSONObject(1).getJSONArray("options")
                names = List(options.length()) { options.getString(it) }
            } finally { loading = false }
        }
    }
    val selected = Store.form().cards("loras")
    Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
        selected.forEachIndexed { index, lora ->
            key(index, lora.getString("name")) {
                fun edit(update: JSONObject.() -> Unit) = Store.edit {
                    val next = cards("loras")
                    next[index].apply(update)
                    putCards("loras", next)
                }
                SwitchPreference(title = lora.getString("name"), checked = lora.optBoolean("enabled", true), onCheckedChange = { value -> edit { put("enabled", value) } })
                NumberField("强度", lora.optString("strength")) { value -> value.toDoubleOrNull()?.let { edit { put("strength", it) } } }
                TextButton(text = "移除", onClick = { Store.removeCard("loras", index) })
            }
        }
        TextField(value = query, onValueChange = { query = it }, label = "搜索 LoRA", singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        val filtered = names.filter { it.contains(query, ignoreCase = true) && selected.none { lora -> lora.optString("name") == it } }
        if (filtered.isEmpty()) Text(if (loading) "正在加载…" else "没有匹配的模型", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(20.dp))
        filtered.forEach { name ->
            ArrowPreference(title = name, onClick = {
                Store.edit { putCards("loras", cards("loras") + JSONObject().put("name", name).put("enabled", true).put("strength", 1.0)) }
            })
        }
    }
}
