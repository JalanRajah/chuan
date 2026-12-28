package app.chuan

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
    val motion = updateTransition(controller.panel == Panel.Sidebar, label = "sidebar")
    val reveal by motion.animateFloat(
        transitionSpec = { if (targetState) tween(300, easing = enter) else tween(210, easing = exit) },
        label = "glass offset"
    ) { if (it) 1f else 0f }
    val visible = motion.targetState || motion.currentState || motion.isRunning
    val glass = if (visible) rememberGlassBackdrop(7.dp) else null
    val blockReader = if (visible) Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false } else Modifier

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
        Surface(color = backdrop, modifier = Modifier.fillMaxSize().glassBackdropSource(glass).then(blockReader)) {
            content()
        }
        if (visible) {
            // This shield has no tint. Touching the exposed strip closes the drawer, never the post.
            Spacer(Modifier.matchParentSize().pointerInput(controller) {
                detectTapGestures { if (controller.panel == Panel.Sidebar) controller.dismiss() }
            })
            val width = minOf(maxWidth * .73f, 360.dp)
            SidebarContent(
                controller::dismiss,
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
                    if (dark) .08f else .035f
                } else .22f
                drawRect(tint.copy(opacity))
                drawRect(sheen)
                drawRect(sidebarFade, blendMode = BlendMode.DstIn)
            }
        }
    }

@Composable
private fun SidebarContent(close: () -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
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
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
