package app.chuan

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GlassTabBar(
    networks: List<Network>,
    selected: Network,
    select: (Network) -> Unit,
    openMenu: (() -> Unit)?,
    modifier: Modifier = Modifier,
    longPressLabel: String = "功能菜单"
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
        drag?.coerceIn(0f, count - 1f) ?: target.toFloat(),
        spring(dampingRatio = .8f, stiffness = if (drag != null) 1200f else 500f),
        label = "selection"
    )
    val overshoot = drag?.let { it - it.coerceIn(0f, count - 1f) } ?: 0f
    val pull by animateFloatAsState(overshoot / (1f + abs(overshoot)), spring(.66f, 650f), label = "edge")
    val lift by animateFloatAsState(if (pressed >= 0 || drag != null) 1f else 0f, spring(.72f, 720f), label = "lift")
    val glass = remember { Brush.verticalGradient(listOf(Color(0x1CFFFFFF), Color(0x04FFFFFF), Color(0x0FFFFFFF))) }
    val rim = remember { Brush.linearGradient(listOf(Color(0x90FFFFFF), Color(0x24192948), Color(0x38FFFFFF), Color(0x99FFFFFF))) }
    Box(
        modifier.height(GlassBarHeight).width(tabWidth * count + 6.dp)
            .graphicsLayer {
                translationX = (if (rtl) -1 else 1) * pull * 11.dp.toPx()
                scaleX = 1 + .05f * abs(pull) + .04f * lift
                scaleY = 1 + .04f * lift
            }
            .shadow(6.dp, CircleShape, clip = false, ambientColor = Color(0x55223344), spotColor = Color(0x44223344))
            .background(glass, CircleShape)
            .border(.8.dp, rim, CircleShape)
            .padding(horizontal = 3.dp)
            .selectableGroup()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val next = when (event.key) {
                    Key.DirectionLeft -> (active + if (rtl) 1 else count - 1) % count
                    Key.DirectionRight -> (active + if (rtl) count - 1 else 1) % count
                    Key.MoveHome -> 0
                    Key.MoveEnd -> count - 1
                    else -> return@onPreviewKeyEvent false
                }
                if (next != active) select(networks[next])
                true
            }
            .pointerInput(networks, rtl) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = dragPosition(it.x, size.width.toFloat(), count, rtl) },
                    onDragCancel = { drag = null },
                    onDragEnd = {
                        val next = drag?.let { nearestTab(it, count) }
                        drag = null
                        if (next != null && next != currentIndex) currentSelect(networks[next])
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        drag = dragPosition(change.position.x, size.width.toFloat(), count, rtl)
                    }
                )
            }
    ) {
        // Translucent cool light keeps the blue symbol legible over a dark Reel or a white feed.
        val stretch = (2f * abs(position - position.roundToInt())).coerceIn(0f, 1f)
        Box(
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
                val chosen = selected == site
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .semantics {
                            contentDescription = site.title
                            this.selected = chosen
                        }
                        .combinedClickable(
                            interactionSource = sources[index], indication = null, role = Role.Tab,
                            onLongClickLabel = if (chosen && openMenu != null) longPressLabel else null,
                            onLongClick = if (chosen) openMenu else null,
                            onClick = { select(site) }
                        ),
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
