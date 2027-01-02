package app.chuan

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal val SettingsSection.title: String
    get() = when (this) {
        SettingsSection.ROOT -> "Chuan 设置"
        SettingsSection.START_PAGE -> "设置起始页"
        SettingsSection.PLATFORMS -> "平台管理"
    }

private val sheetEnter = CubicBezierEasing(.2f, .86f, .24f, 1f)
private val sheetExit = CubicBezierEasing(.38f, 0f, .64f, .36f)

/** Keep the reader mounted while Settings slides in and out over the current page. */
@Composable
internal fun AppSettingsPane(controller: BrowserController) {
    val sheet = controller.panel as? Panel.Settings
    val open = sheet != null
    val motion = updateTransition(open, label = "settings")
    val progress by motion.animateFloat(
        transitionSpec = { if (targetState) tween(340, easing = sheetEnter) else tween(240, easing = sheetExit) },
        label = "sheet progress"
    ) { if (it) 1f else 0f }
    if (!open && !motion.currentState && !motion.isRunning) return
    // Keep the outgoing subpage visible until the sheet slides off screen.
    var lastPage by remember { mutableStateOf(SettingsSection.ROOT) }
    val page = sheet?.section ?: lastPage
    SideEffect { lastPage = page }
    val dark = isSystemInDarkTheme()
    val density = LocalDensity.current
    val safeArea = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val picking = sheet?.section == SettingsSection.START_PAGE
    val accountsOpen = sheet?.expandedPlatform != null
    val overlay = sheet?.platformSearchActive == true || accountsOpen
    val focus = remember { FocusRequester() }
    val back = { if (open) controller.dismiss() }
    val onDismiss = controller::dismissSettings
    val dismiss by rememberUpdatedState(if (picking || overlay) back else onDismiss)
    val hidden = Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
    LaunchedEffect(sheet, page) { if (open) focus.requestFocus() }
    BoxWithConstraints(
        Modifier.fillMaxSize().then(if (open) Modifier.semantics {
            paneTitle = page.title
            dismiss { back(); true }
        } else hidden).onPreviewKeyEvent {
            if (open && it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                back()
                true
            } else false
        }.focusRequester(focus).focusable(enabled = open)
    ) {
        val compact = maxHeight <= 425.dp
        val topInset = with(density) { safeArea.getTop(this).toDp() }
        val gap = maxOf(topInset + 8.dp, (maxHeight * .0656f).coerceIn(36.dp, 72.dp))
        val height = (maxHeight - gap).coerceAtLeast(1.dp)
        val heightPx = with(density) { height.toPx() }
        var pull by remember(heightPx) { mutableFloatStateOf(0f) }
        LaunchedEffect(open) { if (open) pull = 0f }
        fun reveal() = progress * (1f - pull / heightPx)

        Spacer(
            Modifier.matchParentSize().graphicsLayer { alpha = reveal() }
                .background(Color.Black.copy(alpha = if (dark) .42f else .2f))
                .pointerInput(open) { detectTapGestures { if (open) dismiss() } }
        )
        val corner = if (compact) 26.dp else 34.dp
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height)
                .graphicsLayer { translationY = size.height * (1f - reveal()) }
                .clip(RoundedCornerShape(topStart = corner, topEnd = corner))
                .background(if (dark) Color(0xff191a1e) else Color(0xfffafafb))
                .then(if (open) Modifier else hidden)
                .pointerInput(open, heightPx, picking, overlay) {
                    if (!open || picking || overlay) return@pointerInput
                    val threshold = minOf(128.dp.toPx(), heightPx * .22f)
                    val velocity = VelocityTracker()
                    coroutineScope {
                        var bounce: Job? = null
                        fun restore() {
                            bounce = launch {
                                animate(pull, 0f, animationSpec = tween(225, easing = sheetEnter)) { value, _ ->
                                    pull = value
                                }
                            }
                        }
                        detectVerticalDragGestures(
                            onDragStart = {
                                bounce?.cancel()
                                velocity.resetTracking()
                            },
                            onVerticalDrag = { change, delta ->
                                pull = (pull + delta).coerceIn(0f, heightPx)
                                // Pointer coordinates move with the sheet. Measure travel in window space.
                                velocity.addPosition(change.uptimeMillis, Offset(0f, pull))
                            },
                            onDragEnd = {
                                val flick = pull >= 36.dp.toPx() && velocity.calculateVelocity().y >= 650.dp.toPx()
                                if (pull >= threshold || flick) dismiss() else restore()
                            },
                            onDragCancel = { restore() }
                        )
                    }
                }
                // A tap in the empty area belongs to the sheet, never to the dimmer or the website.
                .pointerInput(sheet) {
                    // The account list can be narrower than the sheet in landscape.
                    detectTapGestures { sheet?.expandedPlatform = null }
                }
                .windowInsetsPadding(safeArea.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
            contentAlignment = Alignment.TopCenter
        ) {
            val platforms = page == SettingsSection.PLATFORMS
            val anchor = remember { StartPageAnchor() }
            SettingsContent(platforms, dark, compact, if (platforms) back else onDismiss, controller, picking, anchor)
            if (picking) {
                Spacer(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { back() } })
                StartPagePicker(
                    controller.platforms, controller.startPage, dark, compact, anchor, controller::selectStartPage
                )
            }
        }
    }
}

@Composable
private fun SettingsContent(
    platforms: Boolean, dark: Boolean, compact: Boolean, navigate: () -> Unit,
    controller: BrowserController, picking: Boolean, anchor: StartPageAnchor
) {
    val item = if (dark) Color(0xff25262b) else Color.White
    val border = if (dark) Color(0xff36373c) else Color(0xffe5e5e8)
    val ink = if (dark) Color(0xfff7f7f8) else Color(0xff141416)
    val muted = if (dark) Color(0xff95969d) else Color(0xffbcbcc1)
    val scroll = rememberScrollState()
    val scrolling = if (platforms) Modifier else Modifier.verticalScroll(scroll, enabled = scroll.maxValue > 0)
    val inactive = if (picking) Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false } else Modifier
    CompositionLocalProvider(LocalContentColor provides ink) {
        Column(
            inactive.widthIn(max = 560.dp).fillMaxWidth().then(scrolling)
        ) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = if (compact) 58.dp else 74.dp).padding(horizontal = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                IconButton(
                    onClick = navigate,
                    modifier = Modifier.align(Alignment.CenterStart).size(48.dp).semantics {
                        contentDescription = if (platforms) "返回 Chuan 设置" else "关闭设置"
                    }
                ) {
                    Box(
                        Modifier.size(40.dp).background(item, CircleShape).border(.7.dp, border, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Glyph(if (platforms) Symbol.BACK else Symbol.CLOSE, Modifier.size(23.dp))
                    }
                }
                Text(
                    if (platforms) SettingsSection.PLATFORMS.title else "设置",
                    Modifier.padding(horizontal = 48.dp).semantics { heading() },
                    fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold
                )
            }
            if (platforms) {
                PlatformDockEditor(controller, dark, Modifier.weight(1f))
            } else {
                Spacer(Modifier.height(if (compact) 4.dp else 13.dp))
                Column(
                    Modifier.padding(horizontal = 18.dp).fillMaxWidth()
                        .onSizeChanged { anchor.groupHeight = it.height }
                ) {
                    StartPageRow(controller.startPage, dark, anchor, controller::openStartPagePicker)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 50.dp)
                            .clickable(role = Role.Button, onClick = controller::openPlatformManagement)
                            .padding(start = 15.dp, end = 13.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Glyph(Symbol.SHELF, Modifier.size(20.dp))
                        Text(SettingsSection.PLATFORMS.title, Modifier.weight(1f),
                            fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal)
                        CompositionLocalProvider(LocalContentColor provides muted) {
                            Glyph(Symbol.FORWARD, Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
