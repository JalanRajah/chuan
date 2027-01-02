package app.chuan

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.*

/** Drawing data only. These cannot be used as a Network, a dock tab or a start page. */
data class CarouselSample(val label: String, val tile: Color, val path: String, val scale: Float)

val LocalCarouselSamples = staticCompositionLocalOf { lazyOf(emptyList<CarouselSample>()) }

@Composable
internal fun SampleIcon(sample: CarouselSample, modifier: Modifier) {
    val mark = remember(sample) { PathParser().parsePathString(sample.path).toPath() }
    Canvas(modifier) {
        val edge = size.minDimension
        drawRoundRect(sample.tile, cornerRadius = CornerRadius(edge * .24f))
        val inset = edge * (1f - sample.scale) / 2f
        translate(inset, inset) {
            scale(edge * sample.scale / 24f, pivot = Offset.Zero) {
                drawPath(mark, Color.White)
            }
        }
    }
}

/** Position is measured in platforms. This is a local preview, independent of the reader and start page. */
@Composable
internal fun PlatformCarousel(editor: DockEditor) {
    val count = editor.items.size
    val scope = rememberCoroutineScope()
    var position by remember(editor) { mutableFloatStateOf(0f) }
    var destination by remember(editor) { mutableIntStateOf(0) }
    var motion by remember(editor) { mutableStateOf<Job?>(null) }

    fun alignTo(target: Int) {
        motion?.cancel()
        destination = target
        if (position == target.toFloat()) return
        motion = scope.launch {
            animate(position, target.toFloat(), animationSpec = spring(dampingRatio = 1f, stiffness = 210f)) {
                value, _ -> position = value
            }
            // Preserve the same pose while bounding precision after repeated turns.
            destination = target.mod(count)
            position = destination.toFloat()
        }
    }

    fun focus(index: Int) {
        alignTo(index + ((position - index) / count).roundToInt() * count)
    }

    // A search can address a tile that is currently outside the visible arc.
    LaunchedEffect(editor, editor.revealId) {
        val id = editor.revealId ?: return@LaunchedEffect
        val index = editor.items.indexOfFirst { it.id == id }
        if (index >= 0) focus(index)
        editor.revealId = null
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val density = LocalDensity.current
        val ring = remember(count) { IconRing(count) }
        val height = minOf(maxWidth * .39f, maxHeight)
        // Half the previous front tile (51 dp on a 390 dp phone), independent of catalogue size.
        val size = minOf(maxWidth * .1363f, height / ring.rise, 76.dp)
        val pitch = with(density) { (size * ring.stride).toPx().coerceAtLeast(1f) }
        val current = position.roundToInt().mod(count)
        Box(
            Modifier.fillMaxWidth().height(height)
                .semantics { contentDescription = if (editor.items.all { it.network != null }) "支持的平台" else "平台图标预览" }
                .selectableGroup()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> alignTo(destination - 1)
                        Key.DirectionRight -> alignTo(destination + 1)
                        Key.MoveHome -> focus(0)
                        Key.MoveEnd -> focus(count - 1)
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }
                .pointerInput(editor, pitch) {
                    if (count < 2) return@pointerInput
                    val velocity = VelocityTracker()
                    var start = 0
                    detectHorizontalDragGestures(
                        onDragStart = {
                            motion?.cancel()
                            start = position.roundToInt()
                            velocity.resetTracking()
                        },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            velocity.addPosition(change.uptimeMillis, change.position)
                            position -= dx / pitch
                        },
                        onDragEnd = {
                            // A short flick can finish a step, but never spins through the list.
                            val glide = (-velocity.calculateVelocity().x * .10f / pitch).coerceIn(-.42f, .42f)
                            alignTo((position + glide).roundToInt())
                        },
                        onDragCancel = { alignTo(start) }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            repeat(count) { index ->
                val offset = ring.distance(index - position)
                val visibility = ring.visibility(abs(offset))
                if (visibility <= 0f) return@repeat
                val phase = offset * ring.step
                val depth = cos(phase)
                val side = sin(phase)
                val scale = ring.scaleAt(depth)
                val item = editor.items[index]
                val held = editor.drag?.takeIf { !it.fromDock && it.id == item.id }
                val picking = held?.carrying == false
                val tile = Modifier.size(size).zIndex(if (picking) 2f else depth)
                    .graphicsLayer {
                        val unit = this.size.width
                        translationX = unit * side * ring.radius * scale
                        translationY = unit * (depth * ring.lift * scale + ring.center)
                        scaleX = scale
                        scaleY = scale
                    }
                    // A tilted drawing should not tilt or displace the actual hit area.
                    .onPlaced { editor.tiles[item.id] = it }
                    .semantics {
                        contentDescription = item.title
                        if (item.id !in editor.order) customActions = listOf(
                            CustomAccessibilityAction("添加到底栏") { editor.place(item.id, editor.order.size) }
                        )
                    }
                    .selectable(
                        selected = current == index, role = Role.Tab, interactionSource = null, indication = null
                    ) { focus(index) }
                // The visible arc changes as it turns. A recycled node must not keep
                // the previous platform's hit area in the long-press lookup.
                key(item.id) {
                    DisposableEffect(editor) {
                        onDispose { editor.tiles.remove(item.id) }
                    }
                    val lift by animateFloatAsState(
                        if (picking) 1f else 0f,
                        tween(205, easing = CubicBezierEasing(.22f, .72f, .28f, 1f)),
                        label = "carousel pickup"
                    )
                    val art = tile.graphicsLayer {
                        val unit = this.size.width
                        rotationY = if (ring.windowed) offset * 18f else 39f * side
                        rotationX = -4f
                        cameraDistance = unit * ring.perspective / scale
                        shape = RoundedCornerShape(24)
                        val shade = if (ring.windowed) (1f - abs(offset)).coerceAtLeast(0f).pow(2)
                            else depth.coerceAtLeast(0f).pow(8)
                        val zoom = 1f + .10f * lift
                        scaleX = zoom
                        scaleY = zoom
                        shadowElevation = 4.dp.toPx() * shade
                        ambientShadowColor = Color(0x52223344)
                        spotShadowColor = Color(0x48223344)
                        clip = true
                        val faded = held?.carrying == true
                        val resting = visibility * (1f - .20f * ((1f - depth) * .5f).pow(1.25f))
                        alpha = if (faded) .27f else resting + (1f - resting) * lift
                    }
                    val pickup = if (picking) Modifier.onPlaced { editor.pickupTile = it } else Modifier
                    item.Icon(art.then(pickup))
                }
            }
        }
    }
}

/** A small catalogue fits on a ring. Larger catalogues wrap through a fixed, front-facing arc. */
private class IconRing(private val count: Int) {
    val windowed = count >= 8
    val step = if (windowed) (PI / 10).toFloat() else (2 * PI / count).toFloat()
    val radius = when {
        windowed -> 4.32f
        count == 1 -> 0f
        else -> 1.45f * (244f / 220f) / (2f * sin(PI / max(count, 3)).toFloat())
    }
    val perspective = if (windowed) 16f else 1500f / 220f
    private val tilt = ((if (windowed) 14.0 else 19.5) * PI / 180).toFloat()
    val lift = radius * sin(tilt)
    val center = if (windowed) -.79f * lift else -(lift + .5f) * (scaleAt(1f) - scaleAt(-1f)) / 2f
    val rise = if (windowed) 1.75f else (lift + .5f) * (scaleAt(1f) + scaleAt(-1f)) / .88f
    val stride = if (windowed) 1.4f else (step * radius).coerceIn(1f, 1.35f)

    fun scaleAt(depth: Float) = perspective / (perspective + radius * (1f - depth * cos(tilt)))
    fun distance(offset: Float) = offset - count * round(offset / count)

    // Show the middle five clearly, then fade out the two edge hints before the back of the ring.
    fun visibility(distance: Float): Float {
        if (!windowed) return 1f
        val t = ((distance - 2f) / 1.5f).coerceIn(0f, 1f)
        return 1f - t * t * (3f - 2f * t)
    }
}
