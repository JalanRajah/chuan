package app.chuan

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal expect val Canvas.canBlurLayers: Boolean

/** Shared by the account card and platform search results. Only the covered rectangle is blurred. */
internal class GlassBackdrop(val page: GraphicsLayer, val frost: GraphicsLayer) {
    var pageOrigin by mutableStateOf(Offset.Zero)
    var cardOrigin by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberAccountBackdrop(panel: Panel?): GlassBackdrop? {
    if (panel !is Panel.Accounts || panel.naming || panel.choices == null) return null
    return rememberGlassBackdrop(14.dp)
}

@Composable
internal fun rememberGlassBackdrop(blurRadius: Dp): GlassBackdrop? {
    val radius = with(LocalDensity.current) { blurRadius.toPx() }
    val blur = remember(radius) { BlurEffect(radius, radius, TileMode.Clamp) }
    if (!blur.isSupported()) return null

    // The two display lists live only while the glass is visible. No page pixels are
    // copied to a bitmap, persisted, or read back on the CPU.
    val page = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    return remember(page, frost, blur) {
        frost.renderEffect = blur
        frost.clip = true
        GlassBackdrop(page, frost)
    }
}

internal fun Modifier.glassBackdropSource(backdrop: GlassBackdrop?): Modifier {
    if (backdrop == null) return this
    return onGloballyPositioned { backdrop.pageOrigin = it.positionInRoot() }
        .drawWithContent {
            if (drawContext.canvas.canBlurLayers) {
                backdrop.page.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop.page)
            } else drawContent()
        }
}

internal fun Modifier.glassPosition(backdrop: GlassBackdrop?): Modifier =
    if (backdrop == null) this else onGloballyPositioned { backdrop.cardOrigin = it.positionInRoot() }

internal fun DrawScope.drawFrost(backdrop: GlassBackdrop) {
    val delta = backdrop.pageOrigin - backdrop.cardOrigin
    backdrop.frost.record {
        translate(delta.x, delta.y) { drawLayer(backdrop.page) }
    }
    drawLayer(backdrop.frost)
}

internal fun Modifier.accountGlass(backdrop: GlassBackdrop?, dark: Boolean): Modifier =
    glassPosition(backdrop).drawWithCache {
        val base = if (dark) Color(0xFF111927) else Color(0xFFF9FBFF)
        val tint = if (dark) .73f else .61f
        val sheen = Brush.verticalGradient(
            0f to Color.White.copy(if (dark) .09f else .26f),
            .38f to Color.White.copy(.015f),
            1f to Color.White.copy(if (dark) .03f else .10f)
        )
        onDrawBehind {
            val opacity = if (backdrop != null && drawContext.canvas.canBlurLayers) {
                drawFrost(backdrop)
                tint
            } else .88f // Denser glass keeps handles readable on software canvases.
            drawRect(base.copy(opacity))
            drawRect(sheen)
        }
    }
