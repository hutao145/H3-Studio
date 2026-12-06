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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Computer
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
    val discoveryServers = Store.discoveryPromptServers
    val discoveryOpen = discoveryServers.isNotEmpty() && navigator.stack.last() != AppPage.Connection
    var discoveryMounted by remember { mutableStateOf(false) }
    if (discoveryOpen) SideEffect { discoveryMounted = true }
    // Keep the page available to the glass until closing animations have finished.
    val overlayBackdrop = if (sheetOpen || sheetMounted || discoveryOpen || discoveryMounted) rememberPageBackdrop() else null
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
            H3NavHost(navigator, Modifier.fillMaxSize().recordBackdrop(overlayBackdrop)) {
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
                entry<GenerationPreviewPage> { page -> GenerationPreviewScreen(page.promptId) }
                entry<MediaPage>(swipeDismiss = NavSwipeDirection.None) { page -> MediaScreen(page.output, page.url) }
            }
            if (sheetsAllowed) Sheets(overlayBackdrop, onDismissFinished = { sheetMounted = false })
            LanDiscoveryDialog(
                show = discoveryOpen,
                servers = discoveryServers,
                backdrop = overlayBackdrop,
                onDismissFinished = { discoveryMounted = false },
            )
            CrashReport()
        }
    }
}

@Composable
private fun LanDiscoveryDialog(
    show: Boolean,
    servers: List<DiscoveredServer>,
    backdrop: LayerBackdrop?,
    onDismissFinished: () -> Unit,
) {
    var cachedServers by remember { mutableStateOf(servers) }
    if (servers.isNotEmpty()) SideEffect { cachedServers = servers }
    val shown = if (servers.isNotEmpty()) servers else cachedServers
    var selectedAddress by remember(shown) { mutableStateOf(shown.firstOrNull()?.address) }
    val selected = shown.firstOrNull { it.address == selectedAddress } ?: shown.firstOrNull()
    val title = if (shown.size <= 1) "发现局域网电脑" else "发现 ${shown.size} 台局域网电脑"
    val summary = "原地址 ${Store.server.substringAfter("://")} 暂时无法连接，是否切换到新发现的 ComfyUI？"

    GlassDialog(
        show = show,
        backdrop = backdrop,
        onDismissRequest = { Store.dismissDiscoveryPrompt() },
        onDismissFinished = onDismissFinished,
        title = title,
        summary = summary,
    ) {
        if (shown.isNotEmpty()) {
            Panel(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                insideMargin = PaddingValues(0.dp),
            ) {
                Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    shown.forEach { target ->
                        val isSelected = target.address == selected?.address
                        BasicComponent(
                            title = target.displayTitle,
                            summary = target.displaySummary,
                            startAction = { PreferenceIcon(MiuixIcons.Symbol.Computer.toImageVector()) },
                            endActions = if (shown.size > 1) {
                                {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { selectedAddress = target.address },
                                    )
                                }
                            } else {
                                {}
                            },
                            onClick = { selectedAddress = target.address },
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(
                onClick = { Store.dismissDiscoveryPrompt() },
                modifier = Modifier.weight(1f),
            ) { Text("暂不切换") }
            GlassDialogButton(
                onClick = { selected?.let(Store::acceptDiscoveredServer) },
                enabled = selected != null,
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.weight(1f),
            ) { Text("切换并连接") }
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
                when (index) {
                    0 -> CreateWorkspace(bottom)
                    1 -> ResultsPage(bottom)
                    else -> SettingsWorkspace(bottom)
                }
            }
        }
    }
}

@Composable
private fun SettingsWorkspace(bottomBarHeight: Dp) {
    val backdrop = rememberPageBackdrop()
    val behavior = MiuixScrollBehavior()
    val state = rememberLazyListState()
    Scaffold(
        topBar = {
            H3TopAppBar(
                title = "设置", backdrop = backdrop, scrollBehavior = behavior,
                isContentScrolled = state.canScrollBackward,
            )
        },
    ) { padding ->
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().recordBackdrop(backdrop).scrollEndHaptic().overScrollVertical()
                .nestedScroll(behavior.nestedScrollConnection),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = bottomBarHeight + 16.dp),
            overscrollEffect = null,
        ) { settingsPage() }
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
            HeroPage(
                title = "H3 创作", subtitle = "${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})",
                state = state, onHeroHeight = { hero = it }, progress = { progress }, bottomPadding = 40,
            ) { aboutPage() }
        }
        H3TopAppBar(
            title = "关于", backdrop = page, expandable = false, isContentScrolled = state.canScrollBackward,
            titleAlpha = { progress }, backgroundAlpha = { progress },
            navigationIcon = {
                IconButton(onClick = { navigator.back() }, modifier = Modifier.padding(start = 12.dp)) {
                    Icon(MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "返回")
                }
            },
        )
    }
}
