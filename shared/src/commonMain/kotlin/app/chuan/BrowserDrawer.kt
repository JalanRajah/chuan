package app.chuan

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSupported
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun BoxScope.SidebarButton(video: Boolean, open: () -> Unit) {
    IconButton(
        onClick = open,
        modifier = Modifier.align(AbsoluteAlignment.TopLeft).absolutePadding(left = 12.dp, top = 12.dp)
            .size(48.dp).semantics { contentDescription = "打开侧边栏" },
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = if (video) Color.White else MaterialTheme.colorScheme.onSurface
        )
    ) {
        Glyph(Symbol.MENU, Modifier.size(26.dp))
    }
}

private val enter = CubicBezierEasing(.2f, .88f, .25f, 1f)
private val exit = CubicBezierEasing(.4f, 0f, .7f, .4f)

/** Only the glass moves. The reader and its AndroidView keep their original bounds. */
@Composable
internal fun BrowserDrawer(controller: BrowserController, backdrop: Color, content: @Composable () -> Unit) {
    val motion = updateTransition(controller.panel as? Panel.Sidebar, label = "sidebar")
    val reveal by motion.animateFloat(
        transitionSpec = { if (targetState != null) tween(300, easing = enter) else tween(210, easing = exit) },
        label = "glass offset"
    ) { if (it != null) 1f else 0f }
    val drawer = motion.targetState ?: motion.currentState
    val visible = drawer != null || motion.isRunning
    val glass = if (visible) rememberGlassBackdrop(7.dp) else null
    val blockReader = if (motion.targetState != null) {
        Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
    } else Modifier

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
        Surface(color = backdrop, modifier = Modifier.fillMaxSize().glassBackdropSource(glass).then(blockReader)) {
            content()
        }
        if (visible) {
            // This shield has no tint. Touching the exposed strip closes the drawer, never the post.
            Spacer(Modifier.matchParentSize().pointerInput(controller) {
                detectTapGestures { if (controller.panel is Panel.Sidebar) controller.dismiss() }
            })
            val width = minOf(maxWidth * .73f, 360.dp)
            SidebarContent(
                controller, drawer, glass,
                Modifier.width(width).fillMaxHeight()
                    .absoluteOffset { IntOffset((-width.toPx() * (1f - reveal)).roundToInt(), 0) }
                    .sidebarGlass(glass, isSystemInDarkTheme())
                    .pointerInput(Unit) { detectTapGestures { /* Keep touches inside the pane. */ } }
            )
        }
    }
}

// Fade both frost and tint to clear, with a gentle slope at either end of the transition.
private val sidebarFade = Brush.horizontalGradient(
    0f to Color.Black.copy(.90f), .52f to Color.Black.copy(.90f),
    .60f to Color.Black.copy(.86f), .67f to Color.Black.copy(.72f),
    .76f to Color.Black.copy(.45f), .85f to Color.Black.copy(.18f),
    .92f to Color.Black.copy(.04f), 1f to Color.Transparent
)

private fun Modifier.sidebarGlass(backdrop: GlassBackdrop?, dark: Boolean) =
    glassPosition(backdrop).drawWithCache {
        val bounds = size.toRect()
        val paint = Paint()
        val tint = if (dark) Color(0xFF112236) else Color(0xFFD9ECFA)
        val sheen = Brush.linearGradient(
            0f to Color(0x12FFFFFF), .32f to Color(0x01FFFFFF),
            .70f to Color(0x0794C9F4), 1f to Color(0x0EC1E9FF)
        )
        onDrawBehind {
            // Isolate the mask so it never erases the underlying reader or fades menu content.
            drawContext.canvas.withSaveLayer(bounds, paint) {
                val opacity = if (backdrop != null && drawContext.canvas.canBlurLayers) {
                    drawFrost(backdrop)
                    if (dark) .10f else .075f
                } else .22f
                drawRect(tint.copy(opacity))
                drawRect(sheen)
                drawRect(sidebarFade, blendMode = BlendMode.DstIn)
            }
        }
    }

@Composable
private fun SidebarContent(
    controller: BrowserController, drawer: Panel.Sidebar?, glass: GlassBackdrop?, modifier: Modifier
) {
    val focus = remember { FocusRequester() }
    val open = drawer != null && controller.panel === drawer
    fun close() { if (open) controller.dismiss() }
    Box(
        modifier.semantics {
            paneTitle = "侧边栏"
            dismiss { close(); true }
        }.onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                close()
                true
            } else false
        }.focusRequester(focus).focusable()
            // Inset controls only. The glass runs behind the status and navigation bars.
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
        contentAlignment = AbsoluteAlignment.TopLeft
    ) {
        if (drawer?.accountNetwork == Network.X) {
            SidebarAccounts(drawer.profile, glass, open, controller::openAccounts)
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SidebarAccounts(profile: SidebarProfile, glass: GlassBackdrop?, enabled: Boolean, manage: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.verticalScroll(rememberScrollState()).absolutePadding(left = 16.dp, top = 20.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = AbsoluteAlignment.Left
    ) {
        Box(
            Modifier.absolutePadding(left = 8.dp).size(48.dp).clip(CircleShape)
                .background(colors.surfaceContainer).border(1.dp, Color.White.copy(.75f), CircleShape)
                .semantics { contentDescription = "当前 X 账号头像" },
            contentAlignment = Alignment.Center
        ) {
            if (profile.avatar != null) {
                Image(profile.avatar, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                    Glyph(Symbol.PERSON, Modifier.size(26.dp))
                }
            }
        }
        // Wrap whole number/label pairs on narrow screens and at large font scales.
        FlowRow(
            modifier = Modifier.absolutePadding(left = 8.dp, right = 16.dp).sidebarInk(glass),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FollowCount(profile.following, "正在关注")
            FollowCount(profile.followers, "关注者")
        }
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val focused by interaction.collectIsFocusedAsState()
        Row(
            Modifier.heightIn(min = 48.dp)
                .clickable(interactionSource = interaction, indication = null,
                    enabled = enabled, role = Role.Button, onClick = manage)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .sidebarInk(glass, darken = true),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val alpha = if (pressed) .8f else 1f
            val iconInk = if (adaptiveInk) Color.White else colors.onSurface
            val labelInk = when {
                adaptiveInk -> Color.White
                isSystemInDarkTheme() -> Color(0xFFE6E8EC)
                else -> Color(0xFF060A12)
            }
            CompositionLocalProvider(LocalContentColor provides iconInk.copy(alpha)) {
                Glyph(Symbol.ACCOUNTS, Modifier.size(22.dp))
            }
            Text("账号管理", color = labelInk.copy(alpha),
                fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium,
                textDecoration = if (focused) TextDecoration.Underline else null)
        }
    }
}

@Composable
private fun FollowCount(count: String?, label: String) {
    val colors = MaterialTheme.colorScheme
    val numberInk = if (adaptiveInk) Color.White else colors.onSurface
    val labelInk = if (adaptiveInk) Color.White.copy(.82f) else colors.onSurfaceVariant
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = numberInk, fontWeight = FontWeight.Bold)) { append(count ?: "—") }
            append(" $label")
        },
        modifier = Modifier.semantics { if (count == null) contentDescription = "$label 暂不可用" },
        color = labelInk, fontSize = 15.sp, lineHeight = 22.sp
    )
}

private val adaptiveInk = BlendMode.Difference.isSupported()

// Map the blurred background's luminance to near-white or near-black. Inverting every
// channel separately would leave grey text over midtones and coloured text over photos.
private val inkContrast = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToSaturation(0f)
    for (row in 0..2) {
        for (channel in 0..2) this[row, channel] *= -8f
        this[row, 4] = 128f + 8f * 138f
    }
})

@Composable
private fun Modifier.sidebarInk(glass: GlassBackdrop?, darken: Boolean = false): Modifier {
    if (!adaptiveInk) return this
    var origin by remember(glass) { mutableStateOf(Offset.Zero) }
    val positioned = if (glass == null) this else onGloballyPositioned {
        origin = it.positionInRoot() - glass.cardOrigin
    }
    return positioned.drawWithCache {
        val bounds = size.toRect()
        val invert = Paint().apply { blendMode = BlendMode.Difference }
        val mask = Paint()
        val ink = Paint().apply {
            blendMode = BlendMode.SrcIn
            colorFilter = inkContrast
        }
        val shade = if (darken) Paint().apply {
            colorFilter = ColorFilter.tint(Color.Black.copy(.08f))
        } else null
        onDrawWithContent {
            val canvas = drawContext.canvas
            if (glass != null && canvas.canBlurLayers) {
                // Sample one central pixel of the existing frost for the entire row so
                // highlights cannot split a word. No pixel readback or second blur.
                canvas.withSaveLayer(bounds, mask) {
                    this@onDrawWithContent.drawContent()
                    canvas.withSaveLayer(bounds, ink) {
                        scale(size.maxDimension.coerceAtLeast(1f)) {
                            translate(-origin.x, -origin.y) { drawLayer(glass.frost) }
                        }
                    }
                }
            } else canvas.withSaveLayer(bounds, invert) { this@onDrawWithContent.drawContent() }
            if (shade != null) {
                canvas.withSaveLayer(bounds, shade) { this@onDrawWithContent.drawContent() }
            }
        }
    }
}
