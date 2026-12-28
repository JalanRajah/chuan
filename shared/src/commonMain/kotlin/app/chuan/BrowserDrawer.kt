package app.chuan

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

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

/** Move the whole reader as a single layer so the WebView keeps its size and scroll position. */
@Composable
internal fun BrowserDrawer(controller: BrowserController, backdrop: Color, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = updateTransition(controller.panel == Panel.Sidebar, label = "sidebar")
    val reveal by motion.animateFloat(
        transitionSpec = { tween(if (targetState) 280 else 210) }, label = "page offset"
    ) { if (it) 1f else 0f }
    val sidebar = motion.targetState || motion.currentState
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.surface), contentAlignment = AbsoluteAlignment.TopLeft) {
        val width = minOf(maxWidth * .73f, 360.dp)
        if (sidebar) {
            SidebarContent(controller::dismiss,
                Modifier.width(width).fillMaxHeight().graphicsLayer {
                    translationX = -.18f * size.width * (1f - reveal)
                    alpha = reveal
                })
        }
        val slide = if (!sidebar) Modifier else Modifier.graphicsLayer {
            translationX = width.toPx() * reveal
            val corner = 44.dp * reveal
            shape = RoundedCornerShape(corner)
            clip = true
            shadowElevation = 16.dp.toPx() * reveal
        }.clearAndSetSemantics {}.focusProperties { canFocus = false }
        Surface(color = backdrop, modifier = Modifier.fillMaxSize().then(slide)) {
            Box {
                content()
                if (sidebar) {
                    Spacer(Modifier.matchParentSize()
                        .drawBehind { drawRect(colors.surface.copy(.54f * reveal)) }
                        .pointerInput(controller) { detectTapGestures { controller.dismiss() } })
                }
            }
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
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
