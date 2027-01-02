package app.chuan

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

internal val GlassBarHeight = 48.dp
internal val tabWidth = 52.dp

// The lens position is expressed in tabs. Only the final placement depends on pixel density.
internal fun dragPosition(x: Float, width: Float, count: Int, rtl: Boolean): Float =
    (if (rtl) width - x else x) * count / width.coerceAtLeast(1f) - .5f

internal fun nearestTab(location: Float, count: Int) = location.roundToInt().coerceIn(0, count - 1)

// A short reselect belongs to the host. Consume the release of a stationary hold
// before the click handler sees it, leaving horizontal selection available.
private fun Modifier.ignoreHeldReselect(enabled: Boolean): Modifier = if (!enabled) this else pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(pass = PointerEventPass.Initial)
        val up = waitForUpOrCancellation(pass = PointerEventPass.Initial) ?: return@awaitEachGesture
        if (up.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) up.consume()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GlassTabBar(
    networks: List<Network>,
    selected: Network,
    select: (Network) -> Unit,
    openMenu: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val active = networks.indexOf(selected)
    val count = networks.size
    val currentSelect by rememberUpdatedState(select)
    val currentIndex by rememberUpdatedState(active)
    var drag by remember { mutableStateOf<Float?>(null) }
    val sources = remember(networks) { networks.map { MutableInteractionSource() } }
    val pressed = sources.map { it.collectIsPressedAsState().value }.indexOf(true)
    val target = drag?.let { nearestTab(it, count) } ?: pressed.takeIf { it >= 0 } ?: active
    val position by animateFloatAsState(
        drag?.coerceIn(0f, count - 1f) ?: target.coerceAtLeast(0).toFloat(),
        spring(dampingRatio = .8f, stiffness = if (drag != null) 1200f else 500f),
        label = "selection"
    )
    val overshoot = drag?.let { it - it.coerceIn(0f, count - 1f) } ?: 0f
    val pull by animateFloatAsState(overshoot / (1f + abs(overshoot)), spring(.66f, 650f), label = "edge")
    val lift by animateFloatAsState(if (pressed >= 0 || drag != null) 1f else 0f, spring(.72f, 720f), label = "lift")
    val gestures = Modifier
        .selectableGroup()
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val next = when (event.key) {
                Key.DirectionLeft -> if (active < 0) count - 1 else (active + if (rtl) 1 else count - 1) % count
                Key.DirectionRight -> if (active < 0) 0 else (active + if (rtl) count - 1 else 1) % count
                Key.MoveHome -> 0
                Key.MoveEnd -> count - 1
                else -> return@onPreviewKeyEvent false
            }
            if (next != active) select(networks[next])
            true
        }
        .pointerInput(networks, rtl) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // Cancel the pending click as soon as a swipe starts. Only a horizontal
                // start may move the lens, even if a vertical swipe later turns sideways.
                val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    ?: return@awaitEachGesture
                val delta = start.position - down.position
                if (abs(delta.y) >= abs(delta.x)) return@awaitEachGesture
                drag = dragPosition(start.position.x, size.width.toFloat(), count, rtl)
                try {
                    val released = horizontalDrag(start.id) { change ->
                        change.consume()
                        drag = dragPosition(change.position.x, size.width.toFloat(), count, rtl)
                    }
                    val next = drag?.let { nearestTab(it, count) }
                    if (released && next != null && next != currentIndex) currentSelect(networks[next])
                } finally {
                    drag = null
                }
            }
        }
    GlassBarFace(networks, target, position, modifier, gestures, lift, pull) { index, site ->
        val chosen = selected == site
        Modifier
            .semantics {
                contentDescription = site.title
                this.selected = chosen
            }
            .ignoreHeldReselect(chosen && openMenu == null)
            .combinedClickable(
                interactionSource = sources[index], indication = null, role = Role.Tab,
                onLongClickLabel = if (chosen && openMenu != null) "功能菜单" else null,
                onLongClick = if (chosen) openMenu else null,
                onClick = { select(site) }
            )
    }
}

@Composable
internal fun Modifier.glassBarSurface(clear: Boolean = false): Modifier {
    if (clear) return clearBarRim(isSystemInDarkTheme())
    val glass = remember { Brush.verticalGradient(listOf(Color(0x1CFFFFFF), Color(0x04FFFFFF), Color(0x0FFFFFFF))) }
    val rim = remember { Brush.linearGradient(listOf(Color(0x90FFFFFF), Color(0x24192948), Color(0x38FFFFFF), Color(0x99FFFFFF))) }
    return this
        .shadow(6.dp, CircleShape, clip = false, ambientColor = Color(0x55223344), spotColor = Color(0x44223344))
        .background(glass, CircleShape)
        .border(.8.dp, rim, CircleShape)
}

// A translucent wash and an elevation shadow both show through on a flat settings sheet.
// Keep the clear face unpainted. Only the curved edge catches light and casts a shadow.
private fun Modifier.clearBarRim(dark: Boolean) = drawWithCache {
    // When the search field grows into a list, keep its original end radius.
    val endRadius = minOf(GlassBarHeight.toPx(), size.minDimension) / 2
    val rim = Brush.linearGradient(
        0f to Color.White.copy(if (dark) .66f else 1f),
        .26f to Color(0x526e9bc5),
        .52f to Color.White.copy(if (dark) .17f else .93f),
        .76f to Color(0x46547499),
        1f to Color.White.copy(if (dark) .59f else 1f)
    )
    val shade = Brush.verticalGradient(
        listOf(Color(0xff6888a7), Color(0xff203a56), Color(0xff122a4a))
    )
    onDrawBehind {
        fun contour(inset: Float, width: Float, paint: Brush, strength: Float) {
            val pad = inset.dp.toPx()
            val bounds = Size(size.width - pad * 2, size.height - pad * 2)
            if (bounds.minDimension <= 0f) return
            drawRoundRect(paint, Offset(pad, pad), bounds, CornerRadius((endRadius - pad).coerceAtLeast(0f)),
                alpha = strength, style = Stroke(width.dp.toPx()))
        }
        contour(-2f, 4f, shade, .024f)
        contour(-.6f, 1.2f, shade, .058f)
        contour(1.6f, 2.4f, if (dark) rim else shade, if (dark) .14f else .055f)
        contour(.5f, 1f, rim, 1f)
    }
}

@Composable
private fun GlassBarFace(
    networks: List<Network>,
    target: Int,
    position: Float,
    modifier: Modifier,
    gestures: Modifier = Modifier,
    lift: Float = 0f,
    pull: Float = 0f,
    tabModifier: (Int, Network) -> Modifier = { _, _ -> Modifier }
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier.height(GlassBarHeight).width(tabWidth * networks.size + 6.dp)
            .graphicsLayer {
                translationX = (if (rtl) -1 else 1) * pull * 11.dp.toPx()
                scaleX = 1 + .05f * abs(pull) + .04f * lift
                scaleY = 1 + .04f * lift
            }
            .glassBarSurface()
            .padding(horizontal = 3.dp)
            .then(gestures)
    ) {
        // Translucent cool light keeps the blue symbol legible over a dark Reel or a white feed.
        val stretch = (2f * abs(position - position.roundToInt())).coerceIn(0f, 1f)
        if (target >= 0) Box(
            Modifier.offset { IntOffset((position * tabWidth.toPx()).roundToInt(), 0) }
                .width(tabWidth).fillMaxHeight().padding(vertical = 4.dp)
                .graphicsLayer {
                    scaleX = 1f + .25f * lift + .12f * stretch + .08f * abs(pull)
                    scaleY = 1f + .36f * lift - .08f * stretch
                    shadowElevation = lift.coerceIn(0f, 1f) * 4.dp.toPx()
                    shape = CircleShape
                }
                .background(Color(0x42B8D0F8), CircleShape)
                .border(.8.dp, Color.White.copy(.13f + lift * .55f), CircleShape)
        )
        Row(Modifier.fillMaxSize()) {
            networks.forEachIndexed { index, site ->
                val highlighted = target == index
                Box(
                    Modifier.weight(1f).fillMaxHeight().then(tabModifier(index, site)),
                    contentAlignment = Alignment.Center
                ) {
                    PlatformIcon(
                        site,
                        Modifier.size(if (highlighted) 23.dp else 20.dp).graphicsLayer {
                            val zoom = if (highlighted) 1f + lift * .16f else 1f
                            scaleX = zoom
                            scaleY = zoom
                        },
                        selectedInk = if (highlighted) Color(0xFF1281FA) else null
                    )
                }
            }
        }
    }
}
