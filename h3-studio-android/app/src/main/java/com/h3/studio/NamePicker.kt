package com.h3.studio

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class NamedChoice(val name: String, val summary: String = "")

@Composable
internal fun PickerSearchField(query: String, onQueryChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    TextField(
        value = query, onValueChange = onQueryChange, modifier = modifier,
        label = label, useLabelAsPlaceholder = true, singleLine = true,
        insideMargin = DpSize(8.dp, 10.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        leadingIcon = {
            Icon(MiuixIcons.Symbol.Search.toImageVector(), null, Modifier.padding(start = 12.dp).size(20.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton(onClick = { onQueryChange("") }, minWidth = 44.dp, minHeight = 44.dp) {
                Icon(MiuixIcons.Symbol.Close1.toImageVector(), contentDescription = "清除搜索", modifier = Modifier.size(16.dp))
            }
        }),
    )
}

@Composable
internal fun NamePicker(
    choices: List<NamedChoice>, selected: String, searchLabel: String, emptyText: String, onChoose: (String) -> Unit,
    modifier: Modifier = Modifier, loading: Boolean = false, error: String? = null, onRetry: (() -> Unit)? = null,
    onCreate: ((String) -> Unit)? = null, creating: Boolean = false,
    deleteSummary: String = "",
    canDelete: (NamedChoice) -> Boolean = { true },
    onDelete: (suspend (String) -> Unit)? = null,
) {
    var query by rememberSaveable(searchLabel) { mutableStateOf("") }
    val term = query.trim()
    val matches = remember(choices, selected, term) {
        if (term.isEmpty()) choices.sortedByDescending { it.name == selected }
        else choices.filter { it.name.contains(term, ignoreCase = true) }
            .sortedByDescending { it.name.equals(term, ignoreCase = true) }
    }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val selection = rememberMultiSelection(Store.server, searchLabel)
    val deletable = choices.filter(canDelete).map { it.name }.toSet()
    LaunchedEffect(deletable, loading, error) {
        if (!loading && error == null) selection.retain(deletable)
    }
    val status = when {
        loading && choices.isEmpty() -> "正在读取…"
        choices.isEmpty() -> emptyText
        matches.isEmpty() -> "没有匹配的名称"
        term.isNotEmpty() -> "匹配 ${matches.size} / ${choices.size}"
        else -> "全部 · ${choices.size}"
    }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PickerSearchField(query, onQueryChange = {
                query = it
                list.requestScrollToItem(0)
            }, label = searchLabel, modifier = Modifier.weight(1f))
            if (onCreate != null) {
                val exactMatch = matches.firstOrNull()?.name.equals(term, ignoreCase = true)
                TextButton(
                    text = if (creating) "创建中…" else "新建",
                    enabled = term.isNotEmpty() && !exactMatch && !loading && !creating && !selection.active,
                    onClick = { focus.clearFocus(); onCreate(term) },
                )
            }
        }
        if (onDelete != null) SelectionToolbar(
            selection = selection,
            visibleKeys = matches.filter(canDelete).map { it.name },
            status = status,
            deleteSummary = deleteSummary,
            delete = onDelete,
        ) else Text(status, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().selectableGroup(), state = list, contentPadding = PaddingValues(bottom = 12.dp)) {
            if (error != null) item {
                if (onRetry != null) ArrowPreference(title = "读取失败，点按重试", summary = error, onClick = onRetry)
                else Text(error, modifier = Modifier.padding(12.dp), color = MiuixTheme.colorScheme.error)
            }
            items(matches, key = { it.name }) { choice ->
                val isCurrent = choice.name == selected
                val isMarked = choice.name in selection.keys
                val enabled = !creating && !selection.busy && (!selection.active || choice.name in deletable)
                BasicComponent(
                    title = choice.name, summary = choice.summary.ifEmpty { null }, enabled = enabled,
                    titleColor = BasicComponentDefaults.titleColor(if (isCurrent && !selection.active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground),
                    summaryColor = BasicComponentDefaults.summaryColor(if (isCurrent && !selection.active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary),
                    modifier = Modifier.fillMaxWidth().combinedClickable(
                        enabled = enabled,
                        hapticFeedbackEnabled = false,
                        role = if (selection.active) Role.Checkbox else Role.RadioButton,
                        onLongClickLabel = if (onDelete != null) "多选项目" else null,
                        onLongClick = if (onDelete != null && choice.name in deletable) ({
                            focus.clearFocus()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            selection.start(choice.name)
                        }) else null,
                        onClick = {
                            focus.clearFocus()
                            if (selection.active) selection.toggle(choice.name) else onChoose(choice.name)
                        },
                    ).semantics {
                        if (selection.active) toggleableState = if (isMarked) ToggleableState.On else ToggleableState.Off
                        else this.selected = isCurrent
                    },
                    endActions = {
                        if (selection.active) SelectionMarker(isMarked)
                        else RadioButton(selected = isCurrent, onClick = null, enabled = enabled)
                    },
                )
            }
        }
    }
}
