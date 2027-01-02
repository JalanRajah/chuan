package app.chuan

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun DockIcon.Icon(modifier: Modifier, selected: Boolean = false) {
    if (network != null) PlatformIcon(network, modifier, if (selected) Color(0xff1281fa) else null)
    else SampleIcon(requireNotNull(sample), modifier)
}

@Composable
internal fun PlatformDockEditor(controller: BrowserController, dark: Boolean, modifier: Modifier) {
    val samples by LocalCarouselSamples.current
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scroll = rememberScrollState()
    val editor = remember(controller, samples, density, rtl) { DockEditor(controller, samples, scroll, density, rtl) }
    val held = editor.drag
    val order = editor.order
    val slots = if (held?.slot != null) placeShortcut(order, held.id, held.slot) else order
    val selected = controller.page.network
    // No frame loop at rest. Re-evaluate the slot if the strip scrolls under a stationary finger.
    LaunchedEffect(editor, held?.slot != null) {
        if (held?.slot == null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (isActive) {
            val now = withFrameNanos { it }
            val dx = editor.edgeSpeed() * (now - last).coerceAtMost(50_000_000L) / 1e9f
            last = now
            if (dx != 0f && scroll.scrollBy(dx) != 0f) editor.move(held, editor.finger)
        }
    }
    val sheet = controller.panel as? Panel.Settings
    val searching = sheet?.platformSearchActive == true
    val catalog = rememberScrollState()
    val scope = rememberCoroutineScope()
    val accounts = sheet?.directory.orEmpty()
    val anchors = remember(editor) { mutableStateMapOf<Network, Rect>() }
    DisposableEffect(controller, sheet?.section, sheet?.revision) {
        val stop = controller.observePlatformAccounts()
        onDispose { stop() }
    }
    val accountMotion = rememberAccountSelectMotion(sheet?.expandedPlatform != null)
    val backdrop = if (searching || accountMotion.visible) rememberGlassBackdrop(14.dp) else null
    // Record an opaque sheet behind the icons so the sharp original cannot show through the blur.
    val surface = if (backdrop == null) Modifier else Modifier.glassBackdropSource(backdrop)
        .background(if (dark) Color(0xff191a1e) else Color(0xfffafafb))
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Keep the dock and ring together in the upper middle, above the account list.
        // On short screens the catalogue scrolls under the stationary search field.
        val controls = GlassBarHeight + (maxWidth - 16.dp) * .39f
        val gap = (maxHeight * .28f - controls / 2 - 62.dp).coerceIn(10.dp, 180.dp)
        val compact = maxHeight < 575.dp
        val inactive = if (searching) Modifier.clearAndSetSemantics {} else Modifier
        Column(
            inactive.fillMaxSize().onPlaced { editor.root = it }.editDock(editor, LocalHapticFeedback.current)
                .then(surface).padding(top = 62.dp)
                .verticalScroll(catalog, enabled = catalog.maxValue > 0 && held == null && !searching)
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(gap))
            val width = if (order.isEmpty()) 166.dp else tabWidth * slots.size + 6.dp
            Box(
                Modifier.width(minOf(width, this@BoxWithConstraints.maxWidth - 24.dp)).height(GlassBarHeight)
                    .onPlaced { editor.dock = it }
                    .semantics {
                        contentDescription = "底栏预览"
                        stateDescription = "当前平台 ${selected.title}"
                    }
                    .glassBarSurface(clear = true)
                    .then(if (held?.slot != null) Modifier.border(1.dp, Color(0x521281fa), CircleShape) else Modifier)
                    .clip(CircleShape).padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                if (slots.isEmpty()) {
                    Text("拖到这里添加", color = LocalContentColor.current.copy(.62f), fontSize = 13.sp)
                } else {
                    Box(Modifier.horizontalScroll(scroll).width(tabWidth * slots.size).fillMaxHeight()) {
                        slots.forEachIndexed { index, id ->
                            key(id) { Shortcut(editor, editor.icons.getValue(id), index, selected.id == id) }
                        }
                    }
                }
            }
            PlatformCarousel(editor)
            val hint = when {
                held == null -> "长按拖入或排序，拖出即可移除"
                held.removing -> "松手移除"
                held.slot == null -> "拖至上方底栏"
                held.id !in order && editor.icons[held.id]?.sample != null -> "松手添加示例，仅在此页显示"
                held.id !in order -> "松手添加"
                else -> "松手放置"
            }
            Text(
                hint, Modifier.heightIn(min = if (compact) 28.dp else 40.dp),
                fontSize = 13.sp, lineHeight = 19.sp,
                color = if (held?.removing == true) Color(0xffe34d46) else LocalContentColor.current.copy(.62f)
            )
            if (sheet != null) {
                PlatformAccountRows(controller.platforms, accounts, sheet, compact, dark) { site, coordinates ->
                    anchors[site] = editor.root.localBoundingBoxOf(coordinates, clipBounds = false)
                }
            }
        }
        if (sheet != null) {
            PlatformSearch(editor, sheet, dark, backdrop) { scope.launch { catalog.scrollTo(0) } }
            val site = sheet.expandedPlatform
            PlatformAccountOverlay(
                site, site?.let { accounts[it] }, site?.let { anchors[it] }, dark, backdrop, accountMotion,
                onSelect = controller::selectSavedAccount, dismiss = { sheet.expandedPlatform = null }
            )
        }
        if (held?.carrying == true) {
            Box(
                Modifier.size(48.dp).graphicsLayer {
                    val pickup = editor.handoff
                    val origin = pickup?.let { it.center - Offset(size.width / 2, size.height / 2) }
                        ?: editor.tileOrigin(size)
                    translationX = origin.x
                    translationY = origin.y
                    scaleX = pickup?.let { it.width / size.width } ?: 1f
                    scaleY = pickup?.let { it.height / size.height } ?: 1f
                }.shadow(10.dp, RoundedCornerShape(24), clip = false)
            ) {
                val lens = if (held.slot != null) Modifier.dockLens(editor) else Modifier
                editor.icons.getValue(held.id).Icon(Modifier.fillMaxSize().then(lens))
                if (held.removing) Minus(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp), removing = true)
            }
        }
    }
}

private fun DockEditor.tileOrigin(size: Size) = Offset(
    (finger.x - size.width / 2).coerceIn(0f, (root.size.width - size.width).coerceAtLeast(0f)),
    (finger.y - size.height * .875f).coerceIn(0f, (root.size.height - size.height).coerceAtLeast(0f))
)

internal expect fun createDockLens(): ((Rect, Size) -> RenderEffect)?

// The lens lives on the draggable tile only. The dock never records a copy of it.
@Composable
private fun Modifier.dockLens(editor: DockEditor): Modifier {
    val refract = remember { createDockLens() }
    // Leave room for the magnified edges outside the original 48 dp tile.
    val source = if (refract == null) this else requiredSize(60.dp).graphicsLayer {
        val pad = 6.dp.toPx()
        val tile = Size(size.width - 2 * pad, size.height - 2 * pad)
        val origin = editor.tileOrigin(tile) - Offset(pad, pad)
        renderEffect = refract(editor.root.localBoundingBoxOf(editor.dock, clipBounds = false).translate(-origin), size)
    }.padding(6.dp)
    return source.drawWithCache {
        val lens = Path()
        val glint = Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent))
        val edge = Stroke(1.25.dp.toPx())
        val glow = Stroke(6.dp.toPx())
        onDrawWithContent {
            if (refract != null && drawContext.canvas.canBlurLayers) {
                drawContent()
                return@onDrawWithContent
            }
            // On older or software renderers, magnify just the intersecting part.
            val bar = editor.root.localBoundingBoxOf(editor.dock, clipBounds = false)
                .translate(-editor.tileOrigin(size))
            val radius = CornerRadius(bar.height / 2)
            lens.rewind()
            lens.addRoundRect(RoundRect(bar, radius))
            clipPath(lens, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
            clipPath(lens) {
                scale(1.10f, 1.12f) { this@onDrawWithContent.drawContent() }
            }
            drawRoundRect(glint, bar.topLeft, bar.size, radius, alpha = .22f, style = glow)
            drawRoundRect(glint, bar.topLeft, bar.size, radius, style = edge)
        }
    }
}

@Composable
private fun Shortcut(editor: DockEditor, item: DockIcon, index: Int, selected: Boolean) {
    val held = editor.drag
    val lifting = held?.id == item.id && (held.fromDock || held.slot != null)
    val x by animateDpAsState(tabWidth * index, spring(.9f, 630f), label = "dock slot")
    val order = editor.order
    val towardsLeft = if (editor.rtl) 1 else -1
    val config = LocalViewConfiguration.current
    // Keep Compose's enlarged minus hit area off the middle of the draggable icon.
    val badgeConfig = remember(config) {
        object : ViewConfiguration by config { override val minimumTouchTargetSize = DpSize(22.dp, 22.dp) }
    }
    Box(
        Modifier.offset { IntOffset(x.roundToPx(), 0) }.width(tabWidth).fillMaxHeight()
            .semantics {
                contentDescription = "底栏中的 ${item.title}"
                customActions = buildList {
                    if (index + towardsLeft in order.indices) add(CustomAccessibilityAction("向左移动") {
                        editor.place(item.id, index + towardsLeft)
                    })
                    if (index - towardsLeft in order.indices) add(CustomAccessibilityAction("向右移动") {
                        editor.place(item.id, index - towardsLeft)
                    })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (selected || (lifting && held?.slot != null)) {
            Spacer(
                Modifier.fillMaxSize().padding(vertical = 4.dp)
                    .background(if (lifting) Color(0x151281fa) else Color(0x42b8d0f8), CircleShape)
                    .border(.8.dp, Color.White.copy(.13f), CircleShape)
            )
        }
        if (!lifting || held?.slot == null) {
            item.Icon(Modifier.size(if (selected) 23.dp else 20.dp).graphicsLayer { alpha = if (lifting) .22f else 1f }, selected)
        }
        if (held?.carrying != true) CompositionLocalProvider(LocalViewConfiguration provides badgeConfig) {
            Box(
                Modifier.align(Alignment.TopEnd).size(22.dp)
                    .semantics { contentDescription = "从底栏移除 ${item.title}" }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val delta = when (event.key) {
                            Key.DirectionLeft -> towardsLeft
                            Key.DirectionRight -> -towardsLeft
                            else -> return@onPreviewKeyEvent false
                        }
                        editor.place(item.id, index + delta)
                    }
                    .clickable(role = Role.Button, indication = null, interactionSource = null) { editor.remove(item.id) },
                contentAlignment = Alignment.Center
            ) { Minus() }
        }
    }
}

@Composable
private fun Minus(modifier: Modifier = Modifier, removing: Boolean = false) {
    val dark = isSystemInDarkTheme()
    val fill = if (removing) Color(0xffec403b) else if (dark) Color(0xff505158) else Color(0xffe1e2e6)
    val ink = if (dark || removing) Color.White else Color(0xff3e4047)
    Box(
        modifier.size(if (removing) 18.dp else 15.dp)
            .background(fill, CircleShape).border(.8.dp, Color.White.copy(if (dark) .2f else .92f), CircleShape),
        contentAlignment = Alignment.Center
    ) { Spacer(Modifier.size(8.dp, 1.6.dp).background(ink, CircleShape)) }
}
