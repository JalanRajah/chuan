package app.chuan

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import kotlin.math.*

// Center sweep adapted from Liquid Glass / Distortion Waves. See assets/AccountWave-MIT.txt.
internal expect fun createAccountLens(): ((AccountWaveFrame) -> RenderEffect)?

private val travel = CubicBezierEasing(.22f, 1f, .36f, 1f)
private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

internal class AccountWaveFrame(
    val center: Offset, val size: Size, val time: Float, val dark: Boolean
) {
    val unit = sqrt(size.width * size.height / (393f * 852f))
    val flying = time - .25f
    private val reach = hypot(max(center.x, size.width - center.x), max(center.y, size.height - center.y))
    private val progress = (flying / 3.43f).coerceIn(0f, 1f)
    val radius = 24 * unit + (reach + 149.2f * unit) * travel.transform(progress)
    val gravity = 14.4f * smooth(time / .25f) * (1 - smooth(flying / .22f))
    private val settling = 1 - smooth((progress - .2f) / .35f)
    val energy = smooth(progress / .05f) * settling
    val glow = smooth(progress / .07f) * settling * (if (dark) .6f else .36f)
}

// Only the web layer bends. The dock, picker and screen controls keep their position and input.
@Composable
internal fun Modifier.accountWave(origin: Offset?, interrupted: Boolean, finish: () -> Unit): Modifier {
    if (origin == null) return this
    val clock = remember(origin) { Animatable(0f) }
    LaunchedEffect(origin, interrupted) {
        if (!interrupted) clock.animateTo(2.308f, tween(2308, easing = LinearEasing))
        finish()
    }
    if (interrupted) return this
    val dark = isSystemInDarkTheme()
    val lens = remember { createAccountLens() }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val frame by remember(origin, dark) {
        derivedStateOf {
            if (bounds.isEmpty || clock.value == 0f) null
            else AccountWaveFrame(origin - bounds.topLeft, bounds.size, clock.value, dark)
        }
    }
    val glass = if (lens == null) Modifier else Modifier.graphicsLayer {
        renderEffect = frame?.let(lens)
    }
    return onGloballyPositioned { bounds = Rect(it.positionInRoot(), it.size.toSize()) }
        .drawWithContent {
            drawContent()
            val wave = frame ?: return@drawWithContent
            if (wave.flying <= 0f) return@drawWithContent
            if (lens == null || !drawContext.canvas.canBlurLayers) simpleRing(wave)
            val ink = if (dark) Color.White else Color(0xFF102753)
            for (i in 0 until 72) {
                val life = .76f + (i * 37 % 100) * .01f
                val a = smooth(wave.flying / .08f) * smooth((life - wave.flying) / .6f)
                if (a <= 0f) continue
                val angle = i * 2.39996f
                val distance = wave.radius * (.11f + (i * 67 % 100) * .0053f)
                val point = wave.center + Offset(cos(angle), sin(angle)) * distance
                drawCircle(ink, wave.unit * (.5f + i % 3 * .22f), point, alpha = a * .48f)
            }
        }.then(glass)
}

private fun DrawScope.simpleRing(wave: AccountWaveFrame) {
    if (wave.glow <= 0f) return
    val edge = wave.radius + 78f * wave.unit
    fun stop(offset: Float) = ((wave.radius + offset * wave.unit) / edge).coerceAtLeast(0f)
    val ring = Brush.radialGradient(
        stop(-150f) to Color.Transparent, stop(-64f) to Color(0x550B3FB8),
        stop(-22f) to Color(0xC40A6CFF), stop(0f) to Color(0xFFD6E9FF),
        stop(26f) to Color(0x995AA9FF), 1f to Color.Transparent,
        center = wave.center, radius = edge
    )
    drawCircle(ring, edge, wave.center, wave.glow)
}
