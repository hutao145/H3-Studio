package com.h3.studio

import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.h3.studio.effect.ColorBlendToken
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.utils.springAnimateToPage

class MainActivity : ComponentActivity() {
    private val localNetworkPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) Store.resume() else Store.networkPermissionDenied()
    }

    private fun ensureNetworkPermission() {
        if (Build.VERSION.SDK_INT >= 37 && checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) {
            Store.networkPermissionDenied()
            localNetworkPermission.launch("android.permission.ACCESS_LOCAL_NETWORK")
        } else {
            Store.resume()
        }
    }

    override fun onStart() {
        super.onStart()
        ensureNetworkPermission()
    }

    override fun onStop() {
        Store.suspendConnection()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Store.requestConnection = { ensureNetworkPermission() }
        setContent {
            H3Theme {
                if (Store.onboarded) App() else Onboarding()
            }
        }
    }
}

@Composable
fun App(initialPage: AppPage = AppPage.Main) {
    val snackbar = remember { SnackbarHostState() }
    val message = Store.message
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            Store.message = null
        }
    }
    val navigator = rememberAppNavigator(initialPage)
    val view = LocalView.current
    val keepAwake = Store.keepAwake && (Store.running > 0 || Store.busy || Store.uploading)
    DisposableEffect(view, keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }
    val sheetsAllowed = navigator.stack.last() !is ComputerFilesPage
    val sheetOpen = sheetsAllowed && Ui.sheet != null
    var sheetMounted by remember(sheetsAllowed) { mutableStateOf(false) }
    if (sheetOpen) SideEffect { sheetMounted = true }
    // Keep the page available to the glass until the closing animation has finished.
    val sheetBackdrop = if (sheetOpen || sheetMounted) rememberPageBackdrop() else null
    val librarySessionOpen = sheetOpen || sheetMounted || !sheetsAllowed
    val libraries = remember(Store.server, Store.libraryVersion, librarySessionOpen) { LibrarySession() }
    val resultProjects = remember(Store.server) {
        ResultsProjectSession(Store.form(if (Store.mode == "image") "video" else Store.mode).optString("project"))
    }
    CompositionLocalProvider(
        LocalNavigator provides navigator,
        LocalLibrarySession provides libraries,
        LocalResultsProjects provides resultProjects,
    ) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.padding(bottom = 150.dp)) }) {
            H3NavHost(navigator, Modifier.fillMaxSize().recordBackdrop(sheetBackdrop)) {
                entry<AppPage> { screen ->
                    when (screen) {
                        AppPage.Main -> MainTabs()
                        AppPage.About -> AboutScreen()
                        AppPage.Licenses -> SecondaryPage(screen.title) { licensesPage() }
                        AppPage.Connection -> ConnectionScreen()
                        AppPage.Appearance -> AppearanceScreen()
                        AppPage.Preferences -> PreferencesScreen()
                        AppPage.Help -> SecondaryPage(screen.title) { helpPage() }
                        AppPage.Advanced -> AdvancedScreen()
                        AppPage.Loras -> LoraScreen()
                        AppPage.Prompt -> PromptScreen()
                        AppPage.VideoCut -> VideoCutScreen()
                        AppPage.CutSources -> CutSourcesScreen()
                        AppPage.VideoJoin -> VideoJoinScreen()
                    }
                }
                entry<CutPreviewPage> { page -> CutPreviewScreen(page.source) }
                entry<ComputerFilesPage> { page -> ComputerFilesScreen(page) }
                entry<LicensePage> { page -> LicenseScreen(page.name) }
                entry<PromptReferencesPage> { page -> PromptReferencesScreen(page.mode) }
                entry<PromptReferencePage> { page -> PromptReferenceScreen(page.name) }
                entry<MediaPage>(swipeDismiss = NavSwipeDirection.None) { page -> MediaScreen(page.output, page.url) }
            }
            if (sheetsAllowed) Sheets(sheetBackdrop, onDismissFinished = { sheetMounted = false })
            CrashReport()
        }
    }
}

@Composable
private fun CrashReport() {
    val text = Store.crash ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    androidx.compose.runtime.DisposableEffect(text) {
        val dialog = android.app.AlertDialog.Builder(context)
            .setTitle("上次闪退")
            .setMessage(text)
            .setPositiveButton("复制错误信息") { _, _ ->
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                    Store.clearCrash()
                    Store.message = "已复制错误信息"
            }
            .setNegativeButton("关闭") { _, _ -> Store.clearCrash() }
            .setOnCancelListener { Store.clearCrash() }
            .show()
        onDispose { dialog.dismiss() }
    }
}

@Composable
private fun MainTabs() {
    val page = rememberPageBackdrop()
    val tab = Store.tab
    val pager = rememberPagerState(initialPage = tab) { H3Tab.entries.size }
    val focus = LocalFocusManager.current
    val keyboardVisible = WindowInsets.isImeVisible
    val compact = LocalConfiguration.current.screenHeightDp < 500 || keyboardVisible
    LaunchedEffect(tab) {
        focus.clearFocus()
        pager.springAnimateToPage(tab)
    }
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = !keyboardVisible,
                enter = expandVertically(tween(UiTransitionMillis, easing = UiEasing)) + fadeIn(tween(UiFadeMillis)),
                exit = shrinkVertically(tween(UiTransitionMillis, easing = UiEasing)) + fadeOut(tween(UiFadeMillis)),
            ) { H3BottomBar(tab, { Store.tab = it }, page) }
        },
    ) { insets ->
        val bottom = insets.calculateBottomPadding()
        CompositionLocalProvider(LocalMenuBackdrop provides page) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().recordBackdrop(page),
                userScrollEnabled = false,
                beyondViewportPageCount = 1,
                verticalAlignment = Alignment.Top,
                key = { it },
            ) { index ->
                if (index == 0) {
                    CreateWorkspace(bottom)
                } else {
                    val behavior = MiuixScrollBehavior()
                    val state = rememberLazyListState()
                    Column(Modifier.fillMaxSize()) {
                        TopAppBar(
                            title = H3Tab.entries[index].label,
                            expandable = !compact,
                            scrollBehavior = behavior,
                            actions = {
                                if (index == 1) ResultsRefreshAction()
                            },
                        )
                        if (index == 1) {
                            ResultsPage(Modifier.weight(1f).nestedScroll(behavior.nestedScrollConnection), bottom)
                        } else LazyColumn(
                            state = state,
                            modifier = Modifier.weight(1f).fillMaxWidth().scrollEndHaptic().overScrollVertical()
                                .nestedScroll(behavior.nestedScrollConnection),
                            contentPadding = PaddingValues(bottom = bottom + 16.dp),
                            overscrollEffect = null,
                        ) {
                            settingsPage()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutScreen() {
    val navigator = LocalNavigator.current
    val state = rememberLazyListState()
    var hero by remember { mutableIntStateOf(1) }
    val progress by remember { derivedStateOf { state.collapse(hero) } }
    val page = rememberPageBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().recordBackdrop(page)) {
            HeroPage("H3 创作", "版本 ${BuildConfig.VERSION_NAME}", state, { hero = it }, { progress }, 40) { aboutPage() }
        }
        CollapsedBar("关于", { progress }, page)
        IconButton(onClick = { navigator.back() }, modifier = Modifier.statusBarsPadding().padding(start = 12.dp, top = 6.dp)) {
            Icon(MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "返回")
        }
    }
}

@Composable
private fun CollapsedBar(title: String, progress: () -> Float, backdrop: LayerBackdrop?) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val tint = BlurColors(blendColors = if (isInDarkTheme()) ColorBlendToken.Overlay_Extra_Thin_Dark else ColorBlendToken.Pured_Regular_Light)
    val material = when {
        backdrop == null -> Modifier.background(MiuixTheme.colorScheme.surface)
        Store.blurMode == BackgroundBlur.Progressive -> Modifier.progressiveTextureBlur(backdrop, RectangleShape, 60f, colors = tint)
        else -> Modifier.textureBlur(backdrop, RectangleShape, 60f, colors = tint)
    }
    Box(
        Modifier.fillMaxWidth().height(top + 56.dp).graphicsLayer { alpha = progress() }.then(material),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 16.dp))
    }
}
