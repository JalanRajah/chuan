package app.chuan

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal class DockIcon(val network: Network? = null, val sample: CarouselSample? = null) {
    val id = network?.id ?: "sample-${requireNotNull(sample).label}"
    val title = network?.title ?: "${requireNotNull(sample).label}（示例）"
}

internal data class HeldIcon(val id: String, val fromDock: Boolean, val slot: Int? = null, val carrying: Boolean = fromDock) {
    val removing get() = fromDock && slot == null
}

/** All coordinates are in the sheet's editor space, including translated carousel tiles. */
internal class DockEditor(
    private val browser: BrowserController,
    samples: List<CarouselSample>,
    val scroll: ScrollState,
    density: Density,
    val rtl: Boolean
) {
    val items = browser.platforms.map { DockIcon(network = it) } + samples.map { DockIcon(sample = it) }
    val icons = items.associateBy { it.id }
    var revealId by mutableStateOf<String?>(null)
    val order get() = browser.dockOrder.filter(icons::containsKey)

    lateinit var root: LayoutCoordinates
    lateinit var dock: LayoutCoordinates
    val tiles = mutableMapOf<String, LayoutCoordinates>()
    var drag by mutableStateOf<HeldIcon?>(null)
        private set
    var finger by mutableStateOf(Offset.Zero)
        private set
    var pickupTile: LayoutCoordinates? = null
    var handoff by mutableStateOf<Rect?>(null)
        private set
    private var grip = Offset.Zero
    private var source: Rect? = null
    private var travel = 0f
    private val slop = with(density) { 4.dp.toPx() }
    private val dragSize = with(density) { 48.dp.toPx() }

    private val pitch = with(density) { tabWidth.roundToPx().toFloat() }
    private val pad = with(density) { 3.dp.roundToPx() }
    private val tolerance = with(density) { 12.dp.toPx() }
    private val badge = with(density) { 22.dp.toPx() }

    fun place(id: String, slot: Int): Boolean {
        val before = order
        val after = placeShortcut(before, id, slot)
        if (before != after) browser.settings.updateDockOrder(after)
        return true
    }

    fun remove(id: String) = browser.settings.updateDockOrder(order - id)

    private fun distanceFromStart(x: Float, width: Float) = if (rtl) width - x else x

    fun hit(point: Offset): HeldIcon? {
        val bar = root.localBoundingBoxOf(dock)
        if (bar.contains(point)) {
            val x = distanceFromStart(point.x - bar.left, bar.width) - pad + scroll.value
            if (x < 0 || (x % pitch >= pitch - badge && point.y - bar.top < badge)) return null
            val index = (x / pitch).toInt()
            return order.getOrNull(index)?.let { HeldIcon(it, fromDock = true, slot = index) }
        }
        return tiles.filterValues { it.isAttached && root.localBoundingBoxOf(it).contains(point) }
            .minByOrNull { (root.localBoundingBoxOf(it.value).center - point).getDistanceSquared() }
            ?.let { HeldIcon(it.key, fromDock = false) }
    }

    fun begin(held: HeldIcon, point: Offset) {
        grip = point
        travel = 0f
        source = null
        // A first move can arrive before the lifted artwork gets its first layout pass.
        pickupTile = if (held.fromDock) null else tiles[held.id]
        handoff = null
        move(held, point)
    }

    fun move(held: HeldIcon, point: Offset) {
        finger = point
        if (!held.fromDock) {
            travel = maxOf(travel, (point - grip).getDistance())
            if (travel <= slop) {
                drag = held
                return
            }
        }
        val bar = root.localBoundingBoxOf(dock)
        // Use the final centred row to calculate the gap even before the capsule grows.
        val count = order.size + if (held.id in order) 0 else 1
        val width = minOf(pitch * count + 2 * pad, root.size.width - 2 * tolerance)
        val dx = point.x - bar.center.x
        val inside = abs(dx) <= maxOf(bar.width, width) / 2 + tolerance &&
            abs(point.y - bar.center.y) <= bar.height / 2 + tolerance
        val x = distanceFromStart(dx + width / 2, width) - pad + scroll.value
        handoff = if (!held.fromDock && !inside && travel < slop + dragSize) carryBounds(point) else null
        drag = held.copy(slot = if (inside) (x / pitch).toInt().coerceIn(0, count - 1) else null, carrying = true)
    }

    // Match the actual on-screen artwork at pickup, including its tilt and current zoom.
    // Travel never decreases, so crossing the start point again won't reattach the tile.
    private fun carryBounds(point: Offset): Rect? {
        val tile = source ?: pickupTile?.takeIf { it.isAttached }?.let {
            root.localBoundingBoxOf(it, clipBounds = false).also { rect -> source = rect }
        } ?: return null
        val delta = point - grip
        val follow = 1f - slop / delta.getDistance().coerceAtLeast(slop)
        val t = (travel - slop) / dragSize
        val target = Rect(point - Offset(dragSize / 2, dragSize * .875f), Size(dragSize, dragSize))
        return lerp(tile.translate(delta * follow), target, t * t * (3 - 2 * t))
    }

    /** Hold at either end to reach slots beyond the viewport. */
    fun edgeSpeed(): Float {
        if (drag?.slot == null || scroll.maxValue == 0) return 0f
        val bar = root.localBoundingBoxOf(dock)
        val x = distanceFromStart(finger.x - bar.left, bar.width)
        val edge = .55f * pitch
        return ((x - (bar.width - edge)).coerceAtLeast(0f) + (x - edge).coerceAtMost(0f))
            .coerceIn(-edge, edge) * 12f
    }

    fun release() {
        val held = drag ?: return
        drag = null
        if (held.slot != null) place(held.id, held.slot)
        else if (held.fromDock) remove(held.id)
    }

    fun cancel() {
        drag = null
        pickupTile = null
        handoff = null
    }
}

/**
 * Leave taps, ring swipes, horizontal scrolling and sheet pulls untouched until a hold wins.
 * The stable parent owns the pointer, so moving a slot cannot interrupt the gesture.
 */
internal fun Modifier.editDock(editor: DockEditor, haptics: HapticFeedback) = pointerInput(editor) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val held = editor.hit(down.position) ?: return@awaitEachGesture
        var grip = down.position
        val interrupted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            do {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
                if (change == null || change.id != down.id || !change.pressed || change.isConsumed ||
                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                grip = change.position
            } while (true)
            true
        }
        if (interrupted == true) return@awaitEachGesture
        try {
            editor.begin(held, grip)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val next = event.changes.singleOrNull()
                if (next == null || next.id != down.id || next.isConsumed) {
                    event.changes.forEach { it.consume() }
                    break
                }
                val released = next.changedToUp()
                next.consume()
                editor.move(held, next.position)
                if (!next.pressed) {
                    if (released) editor.release()
                    break
                }
            }
        } finally {
            editor.cancel()
        }
    }
}
