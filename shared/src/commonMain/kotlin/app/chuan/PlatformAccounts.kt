package app.chuan

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

/** Show only the real platform catalogue. Editing shortcuts never hides an account row. */
@Composable
internal fun PlatformAccountRows(
    platforms: List<Network>, accounts: Map<Network, AccountList>, sheet: Panel.Settings,
    compact: Boolean, dark: Boolean, onAnchor: (Network, LayoutCoordinates) -> Unit
) {
    val ink = LocalContentColor.current
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val narrow = maxWidth < 355.dp
        val width = minOf(380.dp, maxWidth - if (narrow) 32.dp else 44.dp)
        val faces = if (width < 270.dp) 2 else if (width < 310.dp) 3 else 5
        Column(Modifier.width(width).semantics { contentDescription = "平台账号" }) {
            platforms.forEachIndexed { index, site ->
                if (index > 0) {
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(
                        if (dark) Color(0xff36373c) else Color(0xffe5e5e8)))
                }
                val group = accounts[site]
                val members = group?.saved.orEmpty()
                val active = members.firstOrNull { it.id == group?.active }
                val ordered = if (active == null) members else listOf(active) + members.filterNot { it.id == active.id }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = if (compact) 6.dp else 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (narrow) 9.dp else 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlatformIcon(site, Modifier.size(if (narrow) 32.dp else 38.dp))
                    Text(site.title, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val open = sheet.expandedPlatform == site
                    val angle by animateFloatAsState(if (open) 90f else -90f, tween(180), label = "account arrow")
                    Row(
                        Modifier.heightIn(min = 48.dp).onGloballyPositioned { onAnchor(site, it) }
                            .clip(CircleShape).clickable(role = Role.Button) {
                                sheet.expandedPlatform = if (open) null else site
                            }.semantics {
                                contentDescription = site.title + " 账号"
                                stateDescription = "共 ${members.size} 个，" + if (open) "已展开" else "已收起"
                            }.padding(start = 8.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (ordered.isEmpty()) {
                            Text("暂无账号", color = ink.copy(.62f), fontSize = 14.sp, maxLines = 1)
                        } else {
                            AccountStack(ordered, faces, dark)
                        }
                        CompositionLocalProvider(LocalContentColor provides ink.copy(.65f)) {
                            Glyph(Symbol.BACK, Modifier.size(16.dp).graphicsLayer { rotationZ = angle })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountStack(accounts: List<LocalAccount>, capacity: Int, dark: Boolean) {
    val shown = if (accounts.size > capacity) capacity - 1 else accounts.size
    val base = if (dark) Color(0xff191a1e) else Color(0xfffafafb)
    Box(Modifier.width(28.dp + 18.dp * (shown - 1)).height(28.dp)) {
        // Draw the active face last so that it always remains whole.
        for (i in shown - 1 downTo 0) {
            DirectoryAvatar(accounts[i], Modifier.offset(x = 18.dp * i).size(28.dp).border(1.dp, base, CircleShape))
        }
    }
    if (shown < accounts.size) Text("+" + (accounts.size - shown), fontSize = 13.sp)
}

@Composable
private fun DirectoryAvatar(account: LocalAccount, modifier: Modifier) {
    val avatar = modifier.clip(CircleShape)
    if (account.avatar != null) {
        Image(account.avatar, null, avatar, contentScale = ContentScale.Crop)
    } else {
        val colors = avatarTints[account.id.hashCode().mod(avatarTints.size)]
        Box(avatar.background(Brush.radialGradient(colors)), contentAlignment = Alignment.Center) {
            Glyph(Symbol.PERSON, Modifier.fillMaxSize(.64f))
        }
    }
}

private data class AccountPopup(val site: Network, val accounts: AccountList?, val anchor: Rect)
private val stretchEase = CubicBezierEasing(.18f, .82f, .25f, 1f)

// Keep the same background layer until the last frame of the reverse stretch.
internal class AccountSelectMotion(
    private val motion: Transition<Boolean>, fraction: State<Float>, private val raiseTitle: Boolean
) {
    private val elapsed by fraction
    val visible get() = motion.currentState || motion.targetState || motion.isRunning
    // The title moves first. Reveal only the measured rows, in reverse on Back.
    val lift get() = if (raiseTitle) stretchEase.transform((elapsed * 2f).coerceIn(0f, 1f)) else 0f
    val progress get() = if (raiseTitle) (elapsed * 2f - 1f).coerceIn(0f, 1f) else elapsed
}

@Composable
internal fun rememberAccountSelectMotion(expanded: Boolean, raiseTitle: Boolean = false): AccountSelectMotion {
    val motion = updateTransition(expanded, label = "account select")
    val progress = motion.animateFloat(transitionSpec = {
        val duration = when {
            raiseTitle -> if (targetState) 420 else 240
            targetState -> 380
            else -> 190
        }
        tween(duration, easing = LinearEasing)
    }, label = "stretch") { if (it) 1f else 0f }
    return remember(motion, progress, raiseTitle) { AccountSelectMotion(motion, progress, raiseTitle) }
}

internal val compactSwitcherHeight = 440.dp

// Draw outside the scrolling content. No thumb for a short list.
private fun Modifier.accountScrollHint(scroll: ScrollState, color: Color) = drawWithContent {
    drawContent()
    val limit = scroll.maxValue
    val inset = 16.dp.toPx()
    val track = size.height - 2 * inset
    if (limit <= 0 || limit == Int.MAX_VALUE || track < 18.dp.toPx()) return@drawWithContent
    val height = maxOf(18.dp.toPx(), track * size.height / (size.height + limit))
    val top = inset + (track - height) * scroll.value / limit
    drawRoundRect(color.copy(alpha = .29f), Offset(size.width - 8.dp.toPx(), top),
        Size(3.dp.toPx(), height), CornerRadius(2.dp.toPx()))
}

/** One overlay for the reselected platform and the account directory, outside both scrollers. */
@Composable
internal fun BoxScope.PlatformAccountOverlay(
    site: Network?, accounts: AccountList?, anchor: Rect?, dark: Boolean, backdrop: GlassBackdrop?,
    motion: AccountSelectMotion, fromActions: Boolean = false, onSelect: (Network, String) -> Unit, dismiss: () -> Unit
) {
    val open = if (site != null && anchor != null) AccountPopup(site, accounts, anchor) else null
    var retained by remember { mutableStateOf<AccountPopup?>(null) }
    if (open == null && !motion.visible) {
        if (retained != null) SideEffect { retained = null }
        return
    }
    val popup = open ?: retained ?: return
    SideEffect { retained = popup }
    val density = LocalDensity.current
    val members = popup.accounts?.saved.orEmpty()
    val key = popup.anchor
    val surface = if (dark) Color(0xff303136) else Color.White
    val shape = RoundedCornerShape(24.dp)
    BoxWithConstraints(Modifier.matchParentSize().onPreviewKeyEvent {
        if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
            dismiss()
            true
        } else false
    }) {
        Spacer(Modifier.matchParentSize().semantics {
            contentDescription = "收起账号列表"
            onClick { dismiss(); true }
        }.pointerInput(popup.site) { detectTapGestures { dismiss() } })
        val row = with(density) { maxOf(54.dp, 36.sp.toDp() + 12.dp) }
        val gap = if (fromActions && maxHeight < 200.dp) 6.dp else 12.dp
        val top = with(density) { key.top.toDp() }
        val bottom = with(density) { key.bottom.toDp() }
        val above = top - gap - 8.dp
        val clearance = if (fromActions && maxHeight >= compactSwitcherHeight) readerClearance else 8.dp
        val below = maxHeight - bottom - gap - clearance
        // The directory may flip above an avatar. The quick switcher always opens downward.
        val short = !fromActions && maxOf(above, below) < 72.dp
        val up = !fromActions && !short && below < row * maxOf(1, members.size) + 12.dp && above > below
        val available = when {
            short -> maxHeight - 16.dp
            up -> above
            else -> below
        }
        val width = minOf(264.dp, (maxWidth - 32.dp).coerceAtLeast(1.dp))
        val center = with(density) { key.center.x.toDp() }
        val x = (if (fromActions) center - width / 2 else with(density) { key.right.toDp() } - width)
            .coerceIn(12.dp, (maxWidth - width - 12.dp).coerceAtLeast(12.dp))
        val pivot = ((center - x) / width).coerceIn(0f, 1f)
        val scroll = rememberScrollState()
        val current = members.indexOfFirst { it.id == popup.accounts?.active }
        val focus = remember { FocusRequester() }
        LaunchedEffect(open?.site, current) {
            if (open == null) return@LaunchedEffect
            if (current > 0) {
                val target = if (fromActions) row * (current + .5f) + 6.dp - available / 2 else row * current
                scroll.scrollTo(with(density) { target.roundToPx().coerceAtLeast(0) })
            }
            focus.requestFocus()
        }

        // The bridge narrows at its middle and breaks before the rows come into focus.
        if (!fromActions && !short) Canvas(Modifier.matchParentSize()) {
            val t = (motion.progress / .49f).coerceIn(0f, 1f)
            if (t <= 0f || t >= 1f) return@Canvas
            val sign = if (up) -1f else 1f
            val y = if (up) key.top else key.bottom
            val end = y + sign * gap.toPx() * stretchEase.transform(t) * 1.24f
            val half = key.width * (.37f - .18f * t)
            val neck = half * (1f - t)
            val mid = (y + end) / 2f
            val cx = key.center.x
            drawPath(Path().apply {
                moveTo(cx - half, y - sign * 3.dp.toPx())
                cubicTo(cx - neck, mid, cx - neck, mid, cx - half, end)
                lineTo(cx + half, end)
                cubicTo(cx + neck, mid, cx + neck, mid, cx + half, y - sign * 3.dp.toPx())
                close()
            }, surface.copy(alpha = .8f * (1f - t)))
        }
        val panel = if (fromActions) {
            // Keep the rows at their natural size. The available height is only a cap.
            Modifier.shadow(10.dp, shape, clip = false, spotColor = Color(0x54152238))
                .clip(shape).background(Color.White)
                .layout { measurable, constraints ->
                    val content = measurable.measure(constraints)
                    val visible = (content.height * stretchEase.transform(motion.progress)).roundToInt()
                    layout(content.width, visible) { content.place(0, 0) }
                }
        } else {
            Modifier
                .graphicsLayer {
                    val t = stretchEase.transform((motion.progress / .86f).coerceIn(0f, 1f))
                    val start = (key.width / size.width).coerceIn(.1f, 1f)
                    transformOrigin = TransformOrigin(pivot, if (up) 1f else 0f)
                    translationY = gap.toPx() * (if (up) 1 else -1) * (1f - t)
                    scaleX = start + (1f - start) * t
                    scaleY = .12f + .88f * t
                    alpha = (motion.progress * 6).coerceIn(0f, 1f)
                }.shadow(16.dp, shape, clip = false, spotColor = Color(0x64152238))
                .clip(shape).accountGlass(backdrop, dark).background(surface.copy(.23f))
                .border(1.dp, Color.White.copy(if (dark) .14f else .48f), shape)
        }
        Column(
            Modifier.align(if (up) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.TopLeft)
                .absoluteOffset(x = x, y = when {
                    short -> 8.dp
                    up -> top - gap - maxHeight
                    else -> bottom + gap
                })
                .width(width).heightIn(max = available.coerceAtLeast(1.dp))
                .then(panel)
                .pointerInput(popup.site) { detectTapGestures {} }
                .semantics { paneTitle = popup.site.title + " 的账号"; isTraversalGroup = true }
                .then(if (fromActions) Modifier.accountScrollHint(scroll, LocalContentColor.current) else Modifier)
                .verticalScroll(scroll).padding(6.dp)
        ) {
            if (members.isEmpty()) {
                Box(Modifier.fillMaxWidth().heightIn(min = row).focusRequester(focus).focusable(),
                    contentAlignment = Alignment.Center) {
                    Text(if (fromActions && popup.accounts == null) "正在读取账号" else "暂无可显示的账号",
                        color = LocalContentColor.current.copy(.68f), fontSize = 14.sp)
                }
            }
            members.forEachIndexed { index, account ->
                val selected = index == current
                val target = if (index == current.coerceAtLeast(0)) Modifier.focusRequester(focus) else Modifier
                Row(
                    Modifier.fillMaxWidth().heightIn(min = row)
                        .then(if (fromActions) Modifier else Modifier.graphicsLayer {
                            val t = ((motion.progress - .23f - minOf(7, index) * .065f) / .31f).coerceIn(0f, 1f)
                            alpha = t
                            translationY = (if (up) 5.dp else (-5).dp).toPx() * (1f - t)
                        })
                        .clip(RoundedCornerShape(18.dp)).then(target)
                        .selectable(selected, enabled = open != null, role = Role.RadioButton) {
                            onSelect(popup.site, account.id)
                        }.semantics { if (selected) stateDescription = "当前账号" }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        DirectoryAvatar(account, Modifier.size(34.dp))
                        if (selected) {
                            Box(
                                Modifier.align(Alignment.BottomEnd).offset(3.dp, 2.dp).size(18.dp)
                                    .background(surface, CircleShape).padding(1.5.dp).background(Color(0xff1672ec), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                CompositionLocalProvider(LocalContentColor provides Color.White) {
                                    Glyph(Symbol.CHECK, Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(account.nickname.ifBlank { account.handle }, fontSize = 14.sp, lineHeight = 19.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            overflow = TextOverflow.Ellipsis, maxLines = 1)
                        if (account.handle.isNotBlank() && account.handle != account.nickname) {
                            Text(account.handle, fontSize = 12.sp, lineHeight = 17.sp, color = LocalContentColor.current.copy(.65f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
