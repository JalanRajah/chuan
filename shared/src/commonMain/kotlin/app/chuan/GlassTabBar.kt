package app.chuan

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlin.math.abs
import kotlin.math.roundToInt

// The lens position is expressed in tabs. Only the final placement depends on pixel density.
internal fun dragPosition(x: Float, width: Float, count: Int, rtl: Boolean): Float =
    (if (rtl) width - x else x) * count / width.coerceAtLeast(1f) - .5f

internal fun nearestTab(location: Float, count: Int) = location.roundToInt().coerceIn(0, count - 1)

@Composable
internal fun GlassTabBar(
    networks: List<Network>,
    selected: Network,
    select: (Network) -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = isSystemInDarkTheme()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = MaterialTheme.colorScheme
    val active = networks.indexOf(selected)
    val count = networks.size
    val currentSelect by rememberUpdatedState(select)
    val currentIndex by rememberUpdatedState(active)
    var drag by remember { mutableStateOf<Float?>(null) }
    val position by animateFloatAsState(
        drag?.coerceIn(0f, count - 1f) ?: active.toFloat(),
        spring(dampingRatio = .8f, stiffness = if (drag != null) 1200f else 500f),
        label = "selection"
    )
    val overshoot = drag?.let { it - it.coerceIn(0f, count - 1f) } ?: 0f
    val pull by animateFloatAsState(overshoot / (1f + abs(overshoot)), spring(.66f, 650f), label = "edge")
    val sources = remember(networks) { networks.map { MutableInteractionSource() } }
    val down = sources.map { it.collectIsPressedAsState().value }.any { it }
    val lift by animateFloatAsState(if (down || drag != null) 1f else 0f, spring(.72f, 720f), label = "lift")
    val glass = if (dark) listOf(Color(0xFF353840), Color(0xFF1D2027))
        else listOf(Color.White, Color(0xFFF7F9FC))
    val rim = if (dark) Color.White.copy(alpha = .16f) else Color(0xFFDDE3ED)
    BoxWithConstraints(
        modifier.height(62.dp)
            .graphicsLayer {
                translationX = (if (rtl) -1 else 1) * pull * 11.dp.toPx()
                scaleX = 1 + .05f * abs(pull) + .012f * lift
                scaleY = 1 + .015f * lift
            }
            .shadow(8.dp, CircleShape, ambientColor = Color(0xFF647698), spotColor = Color(0xFF40567F))
            .background(Brush.verticalGradient(glass), CircleShape)
            .border(1.dp, rim, CircleShape)
            .padding(4.dp)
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
        val tabWidth = maxWidth / count
        val tint = colors.primary
        Box(
            Modifier.offset { IntOffset((position * tabWidth.toPx()).roundToInt(), 0) }
                .width(tabWidth).fillMaxHeight()
                .graphicsLayer {
                    scaleX = 1f + .05f * lift + .08f * abs(pull)
                    scaleY = 1f + .065f * lift
                    shadowElevation = lift * 4.dp.toPx()
                    shape = CircleShape
                }
                .background(Brush.verticalGradient(listOf(tint.copy(.09f), tint.copy(.145f))), CircleShape)
                .border(1.dp, tint.copy(.05f + lift * .16f), CircleShape)
        )
        Row(Modifier.fillMaxSize()) {
            networks.forEachIndexed { index, site ->
                val highlighted = (drag?.let { nearestTab(it, count) } ?: active) == index
                val foreground = if (highlighted) colors.primary else colors.onSurface
                CompositionLocalProvider(LocalContentColor provides foreground) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .selectable(selected == site, sources[index], null, role = Role.Tab) { select(site) }
                            .graphicsLayer {
                                val zoom = 1f + lift * .085f * (1f - abs(position - index)).coerceAtLeast(0f)
                                scaleX = zoom
                                scaleY = zoom
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                    ) {
                        PlatformIcon(site, Modifier.size(22.dp))
                        Text(site.title, color = foreground, fontSize = 11.sp, lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
