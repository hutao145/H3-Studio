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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import top.yukonga.miuix.kmp.blur.LayerBackdrop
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
    Main(""), VideoCut("视频裁切"), CutSources("选择源视频"), VideoJoin("长视频拼接"), Connection("连接电脑"), Appearance("外观个性化"), Preferences("使用偏好"), Help("使用说明"),
    About("关于"), Licenses("开源代码许可"), Advanced("高级设置"), Loras("风格模型"), Prompt("编辑描述"),
}

data class CutSource(val path: String, val external: Boolean = false) : java.io.Serializable {
    val name get() = path.substringAfterLast('/').substringAfterLast('\\')
    fun inputs() = JSONObject().put("video", if (external) "" else path).put("custom_path", if (external) path else "")
}

data class CutPreviewPage(val source: CutSource) : NavKey

data class ComputerFilesPage(val kind: String, val forCut: Boolean = false) : NavKey

data class LicensePage(val name: String) : NavKey

data class PromptReferencesPage(val mode: String) : NavKey

data class PromptReferencePage(val name: String) : NavKey

data class MediaPage(val output: Output, val url: String) : NavKey

class AppNavigator(val stack: NavBackStack, val cutSource: MutableState<CutSource?>) {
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
                    is ComputerFilesPage -> JSONObject().put("computer", page.kind).put("forCut", page.forCut)
                    is CutPreviewPage -> JSONObject().put("cutPath", page.source.path).put("external", page.source.external)
                    is LicensePage -> JSONObject().put("license", page.name)
                    is PromptReferencesPage -> JSONObject().put("promptReferences", page.mode)
                    is PromptReferencePage -> JSONObject().put("promptReference", page.name)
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
                    page.has("computer") -> ComputerFilesPage(page.getString("computer"), page.optBoolean("forCut"))
                    page.has("cutPath") -> CutPreviewPage(CutSource(page.getString("cutPath"), page.getBoolean("external")))
                    page.has("license") -> LicensePage(page.getString("license"))
                    page.has("promptReferences") -> PromptReferencesPage(page.getString("promptReferences"))
                    page.has("promptReference") -> PromptReferencePage(page.getString("promptReference"))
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
    val cutSource = rememberSaveable(Store.server) { mutableStateOf<CutSource?>(null) }
    return remember(stack, cutSource) { AppNavigator(stack, cutSource) }
}

@Composable
internal fun rememberPageBackdrop(): LayerBackdrop? =
    if (Store.blurMode == BackgroundBlur.Off) null else rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)

internal fun Modifier.recordBackdrop(backdrop: LayerBackdrop?): Modifier =
    if (backdrop == null) this else layerBackdrop(backdrop)

@Composable
fun SecondaryPage(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    backdrop: LayerBackdrop? = rememberPageBackdrop(),
    content: LazyListScope.() -> Unit,
) {
    val navigator = LocalNavigator.current
    val behavior = MiuixScrollBehavior()
    val state = rememberLazyListState()
    val compact = LocalConfiguration.current.screenHeightDp < 500 || WindowInsets.isImeVisible
    val backButton: @Composable () -> Unit = {
        IconButton(onClick = { navigator.back() }, modifier = Modifier.padding(start = 12.dp)) {
            Icon(MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "返回")
        }
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            if (backdrop != null) GlassTopAppBar(
                title = title, expandable = !compact, scrollBehavior = behavior,
                backdrop = backdrop, progressiveBlur = Store.blurMode == BackgroundBlur.Progressive, isContentScrolled = state.canScrollBackward,
                navigationIcon = backButton, actions = actions,
            ) else TopAppBar(title = title, expandable = !compact, scrollBehavior = behavior, navigationIcon = backButton, actions = actions)
        },
    ) { padding ->
        CompositionLocalProvider(LocalMenuBackdrop provides backdrop) {
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().recordBackdrop(backdrop).scrollEndHaptic().overScrollVertical()
                    .nestedScroll(behavior.nestedScrollConnection),
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
                overscrollEffect = null,
                content = content,
            )
        }
    }
}
