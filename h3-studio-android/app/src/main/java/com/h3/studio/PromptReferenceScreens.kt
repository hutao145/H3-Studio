package com.h3.studio

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PromptReferencesScreen(mode: String) {
    val navigator = LocalNavigator.current
    SecondaryPage("提示词参考") {
        section(if (mode == "motion") "动作迁移" else "生图", "references") {
            PromptReference.entries.filter { it.mode == mode }.forEach { reference ->
                ArrowPreference(
                    title = reference.title,
                    summary = reference.summary,
                    onClick = { navigator.open(PromptReferencePage(reference.name)) },
                )
            }
        }
    }
}

@Composable
internal fun PromptReferenceScreen(name: String) {
    val reference = PromptReference.valueOf(name)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val backdrop = rememberPageBackdrop()
    val text by produceState<String?>(null, reference) {
        value = withContext(Dispatchers.IO) {
            context.assets.open(reference.assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }
    val copyText: () -> Unit = {
        text?.let { content ->
            clipboard.setText(AnnotatedString(content))
            Store.message = "已复制${reference.title}"
        }
    }
    SecondaryPage(reference.title, backdrop = backdrop, actions = {
        if (backdrop != null && text != null) {
            GlassIconButton(
                onClick = copyText,
                modifier = Modifier.padding(end = 16.dp).widthIn(min = 100.dp),
            ) {
                Text("复制全文", style = MiuixTheme.textStyles.button, maxLines = 1)
            }
        } else TextButton(
            text = "复制全文", enabled = text != null, onClick = copyText,
            modifier = Modifier.padding(end = 16.dp).widthIn(min = 100.dp),
        )
    }) {
        item(key = "usage") {
            Text(
                reference.usage,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
            )
        }
        item(key = "text") {
            Panel(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                insideMargin = PaddingValues(16.dp),
            ) {
                SelectionContainer {
                    Text(text ?: "正在读取…", style = MiuixTheme.textStyles.body2)
                }
            }
        }
    }
}
