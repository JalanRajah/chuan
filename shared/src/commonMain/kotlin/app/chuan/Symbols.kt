package app.chuan

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale

@Composable
internal fun PlatformIcon(network: Network, modifier: Modifier, selectedInk: Color? = null) {
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            when (network) {
                Network.INSTAGRAM -> if (selectedInk != null) {
                    val line = Stroke(2.15f)
                    drawRoundRect(selectedInk, Offset(2f, 2f), Size(20f, 20f), CornerRadius(5.9f), style = line)
                    drawCircle(selectedInk, 4.86f, Offset(12f, 12f), style = line)
                    drawCircle(selectedInk, 1.34f, Offset(17.9f, 6.1f))
                } else {
                    drawRoundRect(
                        Brush.radialGradient(
                            listOf(Color(0xFFFFCD42), Color(0xFFFD7131), Color(0xFFFC245D),
                                Color(0xFFB61CBD), Color(0xFF6048EE)),
                            center = Offset(4f, 25f), radius = 29f
                        ), size = Size(24f, 24f), cornerRadius = CornerRadius(6.5f)
                    )
                    drawRoundRect(Color.White, Offset(3.7f, 3.7f), Size(16.6f, 16.6f),
                        CornerRadius(5f), style = Stroke(1.9f))
                    drawCircle(Color.White, 4.05f, Offset(12f, 12f), style = Stroke(1.9f))
                    drawCircle(Color.White, 1.13f, Offset(17.25f, 6.75f))
                }
                Network.X -> {
                    if (selectedInk == null) {
                        drawRoundRect(Color.Black, size = Size(24f, 24f), cornerRadius = CornerRadius(5.8f))
                        drawRoundRect(Color.White.copy(.26f), Offset(.4f, .4f), Size(23.2f, 23.2f),
                            CornerRadius(5.4f), style = Stroke(.8f))
                    }
                    val mark = Path().apply {
                        fillType = PathFillType.EvenOdd
                        moveTo(18.9f, 2f); lineTo(22f, 2f); lineTo(14.2f, 10.9f)
                        lineTo(23f, 22f); lineTo(16.1f, 22f); lineTo(10.7f, 14.9f)
                        lineTo(4.5f, 22f); lineTo(1.3f, 22f); lineTo(9.3f, 12.8f)
                        lineTo(1f, 2f); lineTo(8.1f, 2f); lineTo(13f, 8.5f); close()
                        moveTo(17.1f, 20.3f); lineTo(19.1f, 20.3f); lineTo(7f, 3.9f)
                        lineTo(4.8f, 3.9f); close()
                    }
                    scale(if (selectedInk == null) .75f else 1f, pivot = Offset(12f, 12f)) {
                        drawPath(mark, selectedInk ?: Color.White)
                    }
                }
            }
        }
    }
}

internal enum class Symbol { BACK, FORWARD, RELOAD, BOOKMARK, SHELF, RESET, INFO, CLOSE, OPEN, ADD, LINK }

@Composable
internal fun Glyph(symbol: Symbol, modifier: Modifier, filled: Boolean = false) {
    val ink = LocalContentColor.current
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            val pen = Stroke(1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x: Float, y: Float, endX: Float, endY: Float) =
                drawLine(ink, Offset(x, y), Offset(endX, endY), pen.width, StrokeCap.Round)
            when (symbol) {
                Symbol.BACK, Symbol.FORWARD -> {
                    val start = if (symbol == Symbol.BACK) 15f else 9f
                    line(start, 5f, 24f - start, 12f)
                    line(start, 19f, 24f - start, 12f)
                }
                Symbol.RELOAD -> {
                    drawArc(ink, -44f, 295f, false, Offset(3.5f, 3.5f), Size(17f, 17f), style = pen)
                    line(19.2f, 1.9f, 19.2f, 6.9f)
                    line(19.2f, 6.9f, 14.2f, 6.9f)
                }
                Symbol.BOOKMARK -> {
                    val path = Path().apply {
                        moveTo(5f, 21f); lineTo(5f, 6f); quadraticTo(5f, 3f, 8f, 3f)
                        lineTo(16f, 3f); quadraticTo(19f, 3f, 19f, 6f); lineTo(19f, 21f)
                        lineTo(12f, 16.7f); close()
                    }
                    if (filled) drawPath(path, ink) else drawPath(path, ink, style = pen)
                }
                Symbol.SHELF -> {
                    drawPath(Path().apply {
                        moveTo(2f, 8f); lineTo(12f, 3f); lineTo(22f, 8f); lineTo(12f, 13f); close()
                    }, ink, style = pen)
                    for (y in listOf(12f, 16f)) {
                        line(2f, y, 12f, y + 5f)
                        line(12f, y + 5f, 22f, y)
                    }
                }
                Symbol.RESET -> {
                    drawPath(Path().apply {
                        moveTo(12f, 2.5f); lineTo(21f, 6f); lineTo(21f, 10f)
                        quadraticTo(21f, 17f, 12f, 22f); quadraticTo(3f, 17f, 3f, 10f)
                        lineTo(3f, 6f); close()
                    }, ink, style = pen)
                    line(12f, 10f, 12f, 14f)
                }
                Symbol.INFO -> {
                    drawCircle(ink, 9.4f, Offset(12f, 12f), style = pen)
                    drawCircle(ink, 1.2f, Offset(12f, 7.6f))
                    line(12f, 11.3f, 12f, 16f)
                }
                Symbol.CLOSE -> {
                    line(5f, 5f, 19f, 19f)
                    line(5f, 19f, 19f, 5f)
                }
                Symbol.OPEN -> {
                    line(5f, 19f, 19f, 5f)
                    line(6.5f, 5f, 19f, 5f)
                    line(19f, 5f, 19f, 17.5f)
                }
                Symbol.ADD -> {
                    line(12f, 4f, 12f, 20f)
                    line(4f, 12f, 20f, 12f)
                }
                Symbol.LINK -> {
                    drawArc(ink, 45f, 225f, false, Offset(2f, 11f), Size(11f, 11f), style = pen)
                    drawArc(ink, 225f, 225f, false, Offset(11f, 2f), Size(11f, 11f), style = pen)
                    line(8f, 16f, 16f, 8f)
                }
            }
        }
    }
}
