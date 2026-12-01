package com.h3.studio

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

enum class AppPage(val title: String) : NavKey {
    Main(""), Connection("连接电脑"), Preferences("界面与使用"), Help("使用说明"),
    About("关于"), Licenses("开源代码许可"), Advanced("高级设置"), Loras("风格模型"), Prompt("编辑描述"),
}

data class LicensePage(val name: String) : NavKey

data class MediaPage(val output: Output, val url: String) : NavKey

class AppNavigator(val stack: NavBackStack) {
    fun open(page: NavKey) {
        val existing = stack.indexOf(page)
        if (existing < 0) stack.add(page)
        else while (stack.lastIndex > existing) stack.removeAt(stack.lastIndex)
    }

    fun media(output: Output) {
        Ui.close()
        open(MediaPage(output, Store.mediaUrl(output)))
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
}

val LocalNavigator = staticCompositionLocalOf<AppNavigator> { error("Navigation host is missing") }

@Composable
fun rememberAppNavigator(initialPage: AppPage): AppNavigator {
    val saver = remember {
        listSaver<NavBackStack, String>(
            save = { stack -> stack.map { page ->
                when (page) {
                    is AppPage -> JSONObject().put("page", page.name)
                    is LicensePage -> JSONObject().put("license", page.name)
                    is MediaPage -> JSONObject().put("url", page.url).put("id", page.output.id)
                        .put("filename", page.output.filename).put("subfolder", page.output.subfolder).put("type", page.output.type)
                        .put("video", page.output.video).put("audio", page.output.audio).put("name", page.output.displayName)
                    else -> error("Unknown navigation page")
                }.toString()
            } },
            restore = { pages -> navBackStackOf(*pages.map { encoded ->
                val page = JSONObject(encoded)
                when {
                    page.has("page") -> AppPage.valueOf(page.getString("page"))
                    page.has("license") -> LicensePage(page.getString("license"))
                    else -> MediaPage(Output(id = page.getString("id"), filename = page.getString("filename"),
                        subfolder = page.getString("subfolder"), type = page.getString("type"), video = page.getBoolean("video"),
                        audio = page.getBoolean("audio"), displayName = page.getString("name"), sourceUrl = page.getString("url")), page.getString("url"))
                }
            }.toTypedArray()) },
        )
    }
    val stack = rememberSaveable(saver = saver) {
        if (initialPage == AppPage.Main) navBackStackOf(AppPage.Main) else navBackStackOf(AppPage.Main, initialPage)
    }
    return remember(stack) { AppNavigator(stack) }
}

@Composable
fun SecondaryPage(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val navigator = LocalNavigator.current
    val behavior = MiuixScrollBehavior()
    val state = rememberLazyListState()
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val compact = LocalConfiguration.current.screenHeightDp < 500 || WindowInsets.isImeVisible
    val backButton: @Composable () -> Unit = {
        IconButton(onClick = { navigator.back() }, modifier = Modifier.padding(start = 12.dp)) {
            Icon(MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "返回")
        }
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            if (Store.glassEnabled) GlassTopAppBar(
                title = title, expandable = !compact, scrollBehavior = behavior,
                backdrop = backdrop, progressiveBlur = true, isContentScrolled = state.canScrollBackward,
                navigationIcon = backButton, actions = actions,
            ) else TopAppBar(title = title, expandable = !compact, scrollBehavior = behavior, navigationIcon = backButton, actions = actions)
        },
    ) { padding ->
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop).scrollEndHaptic().overScrollVertical()
                .nestedScroll(behavior.nestedScrollConnection),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            overscrollEffect = null,
            content = content,
        )
    }
}
