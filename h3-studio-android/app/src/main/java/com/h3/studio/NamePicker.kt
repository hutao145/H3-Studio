package com.h3.studio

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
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
    itemActions: @Composable (NamedChoice) -> Unit = {},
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
                    enabled = term.isNotEmpty() && !exactMatch && !loading && !creating,
                    onClick = { focus.clearFocus(); onCreate(term) },
                )
            }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().selectableGroup(), state = list, contentPadding = PaddingValues(bottom = 12.dp)) {
            if (error != null) item {
                if (onRetry != null) ArrowPreference(title = "读取失败，点按重试", summary = error, onClick = onRetry)
                else Text(error, modifier = Modifier.padding(12.dp), color = MiuixTheme.colorScheme.error)
            }
            if (matches.isNotEmpty() || error == null) item {
                val status = when {
                    loading && choices.isEmpty() -> "正在读取…"
                    choices.isEmpty() -> emptyText
                    matches.isEmpty() -> "没有匹配的名称"
                    term.isNotEmpty() -> "匹配 ${matches.size} / ${choices.size}"
                    else -> "全部 · ${choices.size}"
                }
                Text(status, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            items(matches, key = { it.name }) { choice ->
                val isCurrent = choice.name == selected
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButtonPreference(
                        title = choice.name, summary = choice.summary.ifEmpty { null }, selected = isCurrent, enabled = !creating,
                        modifier = Modifier.weight(1f).semantics { this.selected = isCurrent }, radioButtonLocation = RadioButtonLocation.End,
                        onClick = { focus.clearFocus(); onChoose(choice.name) },
                    )
                    itemActions(choice)
                }
            }
        }
    }
}
