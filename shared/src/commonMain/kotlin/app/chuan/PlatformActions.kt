package app.chuan

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class ContentAction(val label: String, val destination: Navigation, val icon: Symbol? = null)

private val douyinActions = listOf(
    ContentAction("推荐", Navigation.HOME, Symbol.PLAY),
    ContentAction("关注", Navigation.DOUYIN_FOLLOWING, Symbol.FOLLOWING),
    ContentAction("喜欢", Navigation.DOUYIN_LIKED, Symbol.HEART),
    ContentAction("收藏", Navigation.DOUYIN_FAVORITES, Symbol.BOOKMARK)
)

private fun Network.contentActions() = when (this) {
    Network.INSTAGRAM -> listOf(ContentAction("Reels", Navigation.HOME))
    Network.X -> listOf(ContentAction("首页", Navigation.HOME, Symbol.HOME))
    Network.XIAOHONGSHU -> listOf(ContentAction("发现", Navigation.HOME, Symbol.HOME))
    Network.DOUYIN -> douyinActions
}

@Composable
internal fun PlatformActions(controller: BrowserController, accountMotion: AccountSelectMotion) {
    val open = controller.panel as? Panel.Actions
    var closing by remember(controller) { mutableStateOf<Panel.Actions?>(null) }
    val motion = updateTransition(open != null, label = "platform actions")
    val shade by motion.animateFloat(transitionSpec = { tween(180) }, label = "action backdrop") { if (it) 1f else 0f }
    if (open == null && !motion.currentState && !motion.isRunning) {
        if (closing != null) SideEffect { closing = null }
        return
    }
    val menu = open ?: closing ?: return
    SideEffect { closing = menu }
    val editing = open?.picker
    if (editing != null) DisposableEffect(controller, editing) {
        val stop = controller.observePlatformAccounts()
        onDispose { stop() }
    }
    val network = menu.network
    val actions = remember(network) { network.contentActions() }
    var trigger by remember(network) { mutableStateOf<Rect?>(null) }
    var stack by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        Modifier.fillMaxSize().imePadding().onPreviewKeyEvent {
            if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                controller.dismiss()
                true
            } else false
        }.graphicsLayer { alpha = shade }
    ) {
        Spacer(Modifier.matchParentSize().background(Color(0x9e03060c)).semantics {
            contentDescription = "收起平台功能"
            onClick { controller.dismiss(); true }
        }.pointerInput(menu) { detectTapGestures { controller.dismiss() } })
        BoxWithConstraints(Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
            val inset = if (maxHeight < compactSwitcherHeight) 8.dp else minOf(72.dp, maxHeight * .09f)
            val titleTop = with(LocalDensity.current) { inset.toPx() }
            val travel = titleTop - (trigger?.top ?: titleTop)
            // Measure in the stack's coordinates so the animation never feeds back into the layout.
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = travel * accountMotion.lift }
                .onPlaced { stack = it }, contentAlignment = Alignment.Center) {
                Column(
                    Modifier.verticalScroll(rememberScrollState(), enabled = !accountMotion.visible)
                        .padding(vertical = 8.dp).semantics { paneTitle = network.title + " 功能"; isTraversalGroup = true },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    actions.forEachIndexed { index, action ->
                        ActionButton(action.label, index, {
                            if (controller.panel === menu && menu.picker == null) controller.navigate(action.destination)
                        }, Modifier.graphicsLayer {
                            alpha = (1f - accountMotion.lift * 1.45f).coerceAtLeast(0f)
                        }.then(if (accountMotion.visible) Modifier.clearAndSetSemantics {} else Modifier)) {
                            if (action.icon == null) ReelsIcon() else Glyph(action.icon, Modifier.size(22.dp))
                        }
                    }
                    ActionButton("切换账号", actions.size, {
                        if (editing == null) controller.openActionAccounts() else controller.dismiss()
                    }, Modifier.onGloballyPositioned {
                        trigger = stack?.localBoundingBoxOf(it, clipBounds = false)
                    }.semantics { stateDescription = if (editing != null) "已展开" else "已收起" }) {
                        SwitchAccountIcon()
                    }
                }
            }
            PlatformAccountOverlay(
                editing?.network, editing?.choices, trigger?.translate(Offset(0f, travel)),
                dark = false, backdrop = null,
                motion = accountMotion, fromActions = true, onSelect = controller::selectSavedAccount, dismiss = { menu.picker = null }
            )
        }
    }
}

@Composable
private fun ActionButton(label: String, order: Int, onClick: () -> Unit, modifier: Modifier = Modifier,
                         icon: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(270, delayMillis = order * 42, easing = CubicBezierEasing(.17f, 1.1f, .3f, 1.16f)))
    }
    val ink = Color(0xff19191d)
    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(modifier.width(148.dp).graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = -14.dp.toPx() * (1f - progress.value)
            scaleX = .91f + .09f * progress.value
            scaleY = scaleX
        }.heightIn(min = 48.dp).shadow(6.dp, CircleShape).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0xfaffffff), Color(0xf1f5f5f8), Color(0xf8fcfcff))))
            .border(1.dp, Color.White.copy(.76f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 9.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Text(label, color = ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
        }
    }
}

@Composable
private fun ReelsIcon() {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24
        val pen = Stroke(1.65f * u, cap = StrokeCap.Round)
        drawRoundRect(ink, Offset(u * 2, u * 3), Size(u * 20, u * 18),
            androidx.compose.ui.geometry.CornerRadius(u * 5), style = pen)
        drawLine(ink, Offset(u * 2, u * 9), Offset(u * 22, u * 9), pen.width)
        for (x in listOf(8, 15)) drawLine(ink, Offset(u * x, u * 3), Offset(u * (x + 1), u * 9), pen.width)
        drawLine(ink, Offset(u * 12, u * 9), Offset(u * 12, u * 21), pen.width)
    }
}

@Composable
private fun SwitchAccountIcon() {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24
        val pen = Stroke(1.7f * u, cap = StrokeCap.Round)
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        drawCircle(ink, 4f * u, p(10f, 6f), style = pen)
        drawArc(ink, 180f, 90f, false, p(2.5f, 13f), Size(15f * u, 15f * u), style = pen)
        for (degrees in listOf(0f, 180f)) {
            drawArc(ink, degrees + 20, 122f, false, p(13f, 12.5f), Size(8.5f * u, 8.5f * u), style = pen)
        }
        drawLine(ink, p(20.5f, 14.2f), p(20.5f, 11.5f), pen.width, StrokeCap.Round)
        drawLine(ink, p(20.5f, 14.2f), p(18f, 14.3f), pen.width, StrokeCap.Round)
        drawLine(ink, p(14f, 19.3f), p(14f, 22f), pen.width, StrokeCap.Round)
        drawLine(ink, p(14f, 19.3f), p(16.5f, 19.3f), pen.width, StrokeCap.Round)
    }
}
