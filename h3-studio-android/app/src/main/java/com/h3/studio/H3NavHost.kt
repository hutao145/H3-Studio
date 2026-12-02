package com.h3.studio

import android.os.Build
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlin.math.abs
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius

@Composable
internal fun H3NavHost(
    navigator: AppNavigator,
    modifier: Modifier = Modifier.fillMaxSize(),
    content: NavEntryBuilder.() -> Unit,
) {
    val parent = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
    val bridge = remember(parent) { H3BackBridge() }
    val swipeInput = remember(parent) { DirectNavigationEventInput() }
    val top = navigator.stack.last()
    val sheetOpen = top !is ComputerFilesPage && Ui.sheet != null
    val systemPredictive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        Store.predictiveBackEnabled
    SideEffect {
        bridge.systemPredictive = systemPredictive
        bridge.sheetOpen = sheetOpen
    }
    DisposableEffect(parent, bridge) {
        bridge.navigationEventDispatcher.addInput(bridge)
        parent?.addHandler(bridge.handler)
        parent?.addInput(swipeInput)
        onDispose {
            parent?.removeInput(swipeInput)
            bridge.handler.remove()
            bridge.navigationEventDispatcher.dispose()
        }
    }

    val swipe = if (parent != null && Store.swipeBackEnabled && navigator.stack.size > 1 &&
        !sheetOpen && top !is MediaPage
    ) {
        val direction = LocalLayoutDirection.current
        val density = LocalDensity.current
        val insets = WindowInsets.systemGestures
        val fromLeft = direction == LayoutDirection.Ltr
        val systemEdge = if (fromLeft) insets.getLeft(density, direction) else insets.getRight(density, direction)
        Modifier.edgeSwipe(top, fromLeft, systemEdge, parent, bridge, swipeInput)
    } else {
        Modifier
    }

    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides bridge) {
        NavDisplay(
            backStack = navigator.stack,
            modifier = modifier.then(swipe),
            onBack = navigator::back,
            effects = NavDisplayEffects(cornerClipRadius = rememberNavSystemCornerRadius()),
            content = content,
        )
    }
}

// NavDisplay always listens for predictive events. Filter the system stream before it
// reaches NavDisplay while keeping the activity's dispatch order for sibling overlays.
private class H3BackBridge : NavigationEventInput(), NavigationEventDispatcherOwner {
    override val navigationEventDispatcher = NavigationEventDispatcher()
    var systemPredictive = false
    var startingEdgeSwipe = false
    var sheetOpen = false
        set(value) {
            field = value
            handler.isBackEnabled = hasEnabledBackHandlers && !value
        }
    private var hasEnabledBackHandlers = false
    private var forwardProgress = false

    val handler = object : NavigationEventHandler<NavigationEventInfo>(
        initialInfo = NavigationEventInfo.None,
        isBackEnabled = false,
        isForwardEnabled = false,
    ) {
        override fun onBackStarted(event: NavigationEvent) {
            forwardProgress = systemPredictive || startingEdgeSwipe
            if (forwardProgress) dispatchOnBackStarted(event)
        }

        override fun onBackProgressed(event: NavigationEvent) {
            if (forwardProgress) dispatchOnBackProgressed(event)
        }

        override fun onBackCompleted() {
            forwardProgress = false
            dispatchOnBackCompleted()
        }

        override fun onBackCancelled() {
            if (forwardProgress) dispatchOnBackCancelled()
            forwardProgress = false
        }
    }

    override fun onHasEnabledHandlersChanged(hasEnabledHandlers: Boolean) {
        hasEnabledBackHandlers = hasEnabledHandlers
        handler.isBackEnabled = hasEnabledHandlers && !sheetOpen
    }
}

private fun Modifier.edgeSwipe(
    top: NavKey,
    fromLeft: Boolean,
    systemEdge: Int,
    dispatcher: NavigationEventDispatcher,
    bridge: H3BackBridge,
    input: DirectNavigationEventInput,
): Modifier = pointerInput(top, fromLeft, systemEdge, dispatcher) {
    val swipeEdge = if (fromLeft) NavigationEvent.EDGE_LEFT else NavigationEvent.EDGE_RIGHT
    val sign = if (fromLeft) 1 else -1
    val edgeWidth = 24.dp.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val insetDistance = if (fromLeft) down.position.x else size.width - down.position.x
        // Leave the outermost strip to Android, even when both switches are on.
        if (insetDistance < systemEdge || insetDistance >= systemEdge + edgeWidth) return@awaitEachGesture

        var started = false
        try {
            while (true) {
                // Let child controls claim the drag before navigation does.
                val event = awaitPointerEvent(if (started) PointerEventPass.Initial else PointerEventPass.Final)
                val change = event.changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed) break
                val delta = change.position - down.position
                val travel = sign * delta.x
                val progress = ((travel - slop) / size.width).coerceIn(0f, 1f)
                if (!change.pressed) {
                    if (started) change.consume()
                    if (started && progress >= 0.30f) {
                        started = false
                        input.backCompleted()
                    }
                    break
                }
                if (!started) {
                    if (travel < -slop || (abs(delta.y) > slop && abs(delta.y) > travel)) break
                    if (travel <= slop) continue
                    if (dispatcher.transitionState.value != NavigationEventTransitionState.Idle) break
                    started = true
                    bridge.startingEdgeSwipe = true
                    try {
                        input.backStarted(NavigationEvent(swipeEdge, 0f, down.position.x, down.position.y, down.uptimeMillis))
                    } finally {
                        bridge.startingEdgeSwipe = false
                    }
                }
                change.consume()
                input.backProgressed(NavigationEvent(swipeEdge, progress, change.position.x, change.position.y, change.uptimeMillis))
            }
        } finally {
            if (started) input.backCancelled()
        }
    }
}
