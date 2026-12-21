package com.neuralkey.aikeyboard.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How far the side menu is in: 0 is closed, 1 is open. */
@Stable class SideMenuState(private val scope: CoroutineScope) {
    var progress by mutableFloatStateOf(0f)
        private set
    /** Where the menu is, or is on its way to. */
    var isOpen by mutableStateOf(false)
        private set
    internal val isVisible by derivedStateOf { progress > 0f }
    internal val covers by derivedStateOf { progress >= 1f }
    private var job: Job? = null

    fun open() = settle(true, 0f)
    fun close() = settle(false, 0f)
    fun jump(open: Boolean) { job?.cancel(); isOpen = open; progress = if (open) 1f else 0f }

    internal var isDragged = false

    internal fun drag(delta: Float) { job?.cancel(); progress = (progress + delta).coerceIn(0f, 1f) }

    /** [velocity] in screen widths a second, positive towards open. */
    internal fun settle(open: Boolean, velocity: Float) {
        job?.cancel()
        isOpen = open
        val target = if (open) 1f else 0f
        job = scope.launch {
            animate(progress, target, velocity, spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.001f)) { v, _ -> progress = v.coerceIn(0f, 1f) }
            progress = target
        }
    }
}

@Composable fun rememberSideMenuState(open: Boolean): SideMenuState {
    val scope = rememberCoroutineScope()
    return remember(scope) { SideMenuState(scope).apply { jump(open) } }
}

/**
 * The first app's navigation drawer: as wide as the screen, it comes in from the end side when that side is
 * pulled in and leaves when it is pushed back out. The finger may start anywhere, not only at the edge, because
 * phones with gesture navigation keep the edge for Back; the middle of the edge is asked back from the system.
 */
@Composable fun SideMenu(state: SideMenuState, onDragStart: () -> Unit, menu: @Composable () -> Unit, content: @Composable () -> Unit) {
    var width by remember { mutableIntStateOf(1) }
    val towardsOpen = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val fling = with(LocalDensity.current) { 400.dp.toPx() }
    val dragState = rememberDraggableState { state.drag(it * towardsOpen / width) }
    val dragStarts by rememberUpdatedState(onDragStart)
    // A busy phone can skip the finger's way and report only where it was lifted. The last stretch then still
    // counts, and a whole pull seen as one jump moves the menu instead of tapping the button it started on.
    val jumps = Modifier.pointerInput(state, towardsOpen) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var last = down.position
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (change.pressed) { last = change.position; continue }
                val jump = change.position.x - last.x
                val way = change.position - down.position
                if (abs(jump) < 2 * slop) break
                if (state.isDragged) state.drag(jump * towardsOpen / width)
                else if (last == down.position && abs(way.x) > 2 * abs(way.y)) {
                    change.consume()
                    dragStarts()
                    state.settle(way.x * towardsOpen > 0, 0f)
                }
                break
            }
        }
    }
    val drag = jumps.draggable(
        dragState, Orientation.Horizontal,
        onDragStarted = { state.isDragged = true; dragStarts() },
        onDragStopped = { v ->
            state.isDragged = false
            val velocity = v * towardsOpen
            state.settle(if (abs(velocity) > fling) velocity > 0 else state.progress > 0.5f, velocity / width)
        },
    )
    // One detector for both: a pull that starts while the menu is still leaving carries on when it is gone.
    Box(Modifier.fillMaxSize().onSizeChanged { width = it.width.coerceAtLeast(1) }.then(drag)) {
        Box(
            Modifier.fillMaxSize()
                .drawWithContent { if (!state.covers) drawContent() }
                .then(if (state.covers) Modifier.clearAndSetSemantics {} else Modifier),
        ) { content() }
        Box(Modifier.fillMaxSize().drawBehind { if (state.isVisible && !state.covers) drawRect(Color.Black, alpha = 0.6f * state.progress) })
        // Always measured, so that the first pull is smooth; out of the way (and of screen readers) while closed.
        Box(
            Modifier.layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                layout(p.width, p.height) {
                    if (state.isVisible) p.placeWithLayer(0, 0) { translationX = -towardsOpen * (1f - state.progress) * p.width }
                }
            }.fillMaxSize().pointerInput(Unit) {}, // taps beside its buttons do not reach Home
        ) { menu() }
        if (!state.isOpen) Box(Modifier.align(Alignment.CenterEnd).width(32.dp).height(200.dp).systemGestureExclusion())
    }
}
