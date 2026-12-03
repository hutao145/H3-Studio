package com.h3.studio

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.CancellationException
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Stable
internal class MultiSelection(initial: Set<String> = emptySet(), selecting: Boolean = false) {
    var active by mutableStateOf(selecting)
        private set
    var keys by mutableStateOf(initial)
        private set
    var busy by mutableStateOf(false)
        internal set

    fun start(key: String) {
        if (busy) return
        active = true
        keys = keys + key
    }

    fun toggle(key: String) {
        if (busy) return
        keys = if (key in keys) keys - key else keys + key
    }

    fun clear() {
        if (busy) return
        active = false
        keys = emptySet()
    }

    fun retain(validKeys: Set<String>) {
        if (!busy) keys = keys.intersect(validKeys)
    }

    internal fun removeDeleted(deleted: Set<String>) { keys = keys - deleted }
}

@Composable
internal fun rememberMultiSelection(vararg inputs: Any?): MultiSelection {
    val saver = remember {
        listSaver<MultiSelection, String>(
            save = { listOf(it.active.toString()) + it.keys },
            restore = { MultiSelection(it.drop(1).toSet(), it.first().toBoolean()) },
        )
    }
    return rememberSaveable(*inputs, saver = saver) { MultiSelection() }
}

@Composable
internal fun SelectionMarker(selected: Boolean, modifier: Modifier = Modifier) {
    Checkbox(
        state = if (selected) ToggleableState.On else ToggleableState.Off,
        onClick = null,
        modifier = modifier,
    )
}

@Composable
internal fun SelectionToolbar(
    selection: MultiSelection,
    visibleKeys: List<String>,
    status: String,
    deleteSummary: String,
    modifier: Modifier = Modifier,
    label: (String) -> String = { it },
    delete: suspend (String) -> Unit,
) {
    var pending by remember(selection) { mutableStateOf<List<String>?>(null) }
    var error by remember(selection) { mutableStateOf<String?>(null) }
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = selection.active && pending == null,
        onBackCompleted = selection::clear,
    )
    Row(modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (selection.active) {
            IconButton(onClick = selection::clear, enabled = !selection.busy, minHeight = 48.dp, minWidth = 48.dp) {
                Icon(MiuixIcons.Symbol.Close1.toImageVector(), "取消多选", Modifier.size(20.dp))
            }
            Text("已选 ${selection.keys.size}", modifier = Modifier.weight(1f), maxLines = 1,
                style = MiuixTheme.textStyles.body2, overflow = TextOverflow.Ellipsis)
            val allSelected = visibleKeys.isNotEmpty() && visibleKeys.all { it in selection.keys }
            IconButton(
                onClick = { visibleKeys.forEach { key -> if (allSelected || key !in selection.keys) selection.toggle(key) } },
                enabled = visibleKeys.isNotEmpty() && !selection.busy,
                modifier = Modifier.semantics {
                    role = Role.Checkbox
                    toggleableState = if (allSelected) ToggleableState.On else ToggleableState.Off
                },
                minHeight = 48.dp, minWidth = 48.dp,
            ) {
                Icon(MiuixIcons.Symbol.SelectAll.toImageVector(), if (allSelected) "取消全选当前结果" else "全选当前结果", Modifier.size(22.dp))
            }
            IconButton(
                onClick = { error = null; pending = selection.keys.toList() },
                enabled = selection.keys.isNotEmpty() && !selection.busy,
                modifier = Modifier.semantics { contentDescription = "删除所选 ${selection.keys.size} 项" },
                minHeight = 48.dp, minWidth = 48.dp,
            ) {
                Icon(MiuixIcons.Symbol.Delete.toImageVector(), null, Modifier.size(22.dp),
                    tint = if (selection.keys.isEmpty()) MiuixTheme.colorScheme.disabledOnSecondaryVariant else MiuixTheme.colorScheme.error)
            }
        } else {
            Text(status, modifier = Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Spacer(Modifier.size(8.dp))
            Text("长按多选", modifier = Modifier.padding(end = 12.dp), style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
    val requested = pending.orEmpty()
    DeleteConfirmation(
        show = pending != null,
        title = "删除所选 ${requested.size} 项？",
        summary = deleteSummary + if (requested.isEmpty()) "" else "\n" + requested.take(3).joinToString("、", transform = label) + if (requested.size > 3) " 等" else "",
        deleting = selection.busy,
        error = error,
        onDismiss = { pending = null; error = null },
        onConfirm = {
            val server = Store.server
            selection.busy = true
            error = null
            Store.launch {
                val deleted = mutableSetOf<String>()
                val failures = mutableListOf<String>()
                try {
                    for (key in requested) {
                        try {
                            check(Store.server == server) { "连接的电脑已切换，请重新选择" }
                            delete(key)
                            deleted += key
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            failures += "${label(key)}：${failure.message ?: "删除失败"}"
                        }
                    }
                } finally {
                    selection.removeDeleted(deleted)
                    selection.busy = false
                }
                if (failures.isEmpty()) {
                    pending = null
                    selection.clear()
                    Store.message = "已删除 ${deleted.size} 项"
                } else {
                    pending = requested.filterNot { it in deleted }
                    error = "已删除 ${deleted.size} 项，${failures.size} 项未删除。\n" + failures.take(3).joinToString("\n")
                }
            }
        },
    )
}
