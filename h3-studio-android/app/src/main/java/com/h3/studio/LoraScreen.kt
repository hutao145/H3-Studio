package com.h3.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun LoraScreen() {
    var names by remember { mutableStateOf<List<String>>(emptyList()) }
    var query by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }
    LaunchedEffect(Store.server, revision) {
        loading = true
        error = null
        try {
            val input = Store.api.get("/object_info/LoraLoaderModelOnly").getJSONObject("LoraLoaderModelOnly")
                .getJSONObject("input").getJSONObject("required").getJSONArray("lora_name")
            val options = if (input.optJSONArray(0) != null) input.getJSONArray(0) else input.getJSONObject(1).getJSONArray("options")
            names = List(options.length()) { options.getString(it) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "读取模型失败" }
        finally { loading = false }
    }
    val mode = Store.mode
    val selected = Store.form(mode).cards("loras")
    val filtered = names.filter { name -> name.contains(query, ignoreCase = true) && selected.none { it.optString("name") == name } }
    SecondaryPage("风格模型（LoRA）") {
        item(key = "selected-title") { SmallTitle("已选 · ${selected.size}") }
        if (selected.isEmpty()) item(key = "selected-empty") {
            Text("未添加额外风格模型", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp))
        }
        items(selected, key = { "selected:${it.getString("name")}" }) { lora ->
            val index = selected.indexOf(lora)
            fun edit(update: JSONObject.() -> Unit) = Store.edit(mode) {
                val next = cards("loras")
                next[index].apply(update)
                putCards("loras", next)
            }
            Panel(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), insideMargin = PaddingValues(0.dp)) {
                SwitchPreference(title = lora.getString("name"), checked = lora.optBoolean("enabled", true), onCheckedChange = { value -> edit { put("enabled", value) } })
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                    NumberField("强度", lora.optString("strength")) { value -> value.toDoubleOrNull()?.let { edit { put("strength", it) } } }
                    TextButton(text = "移除", onClick = { Store.removeCard("loras", index) }, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        item(key = "search") {
            Column {
                SmallTitle("电脑模型 · ${filtered.size}")
                TextField(value = query, onValueChange = { query = it }, label = "搜索 LoRA", singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp))
            }
        }
        if (error != null || filtered.isEmpty()) item(key = "status") {
            Column(Modifier.padding(24.dp)) {
                Text(error ?: if (loading) "正在加载…" else "没有匹配的模型", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                if (error != null) TextButton(text = "重试", onClick = { revision++ }, modifier = Modifier.padding(top = 8.dp))
            }
        }
        items(filtered, key = { "available:$it" }) { name ->
            Panel(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(title = name, onClick = {
                    Store.edit(mode) { putCards("loras", cards("loras") + JSONObject().put("name", name).put("enabled", true).put("strength", 1.0)) }
                })
            }
        }
    }
}
