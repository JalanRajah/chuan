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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser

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
                Network.XIAOHONGSHU -> {
                    if (selectedInk == null) {
                        drawRoundRect(Color(0xFFFF2442), size = Size(24f, 24f), cornerRadius = CornerRadius(5.8f))
                    }
                    // Fixed strokes keep the wordmark readable even without a Chinese system font.
                    val mark = Path().apply {
                        // 小
                        moveTo(2.5f, 10.1f); lineTo(1.6f, 13.9f)
                        moveTo(4.45f, 8.5f); lineTo(4.45f, 14.6f)
                        quadraticTo(4.45f, 15.5f, 3.45f, 15.5f)
                        moveTo(6.4f, 10.1f); lineTo(7.2f, 13.9f)
                        // 红
                        moveTo(10f, 8.5f); lineTo(8.4f, 11f); lineTo(10.6f, 10.8f)
                        lineTo(8.6f, 13.3f); lineTo(10.45f, 13.1f)
                        moveTo(8.5f, 15.5f); lineTo(10.4f, 15.2f)
                        moveTo(11.95f, 9.3f); lineTo(14.8f, 9.3f)
                        moveTo(13.4f, 9.4f); lineTo(13.4f, 15.1f)
                        moveTo(11.55f, 15.25f); lineTo(15.15f, 15.25f)
                        // 书
                        moveTo(16.8f, 9.8f); lineTo(19.75f, 9.8f)
                        quadraticTo(20.6f, 9.8f, 20.6f, 10.6f); lineTo(20.6f, 12.2f)
                        moveTo(16.35f, 12.25f); lineTo(21.5f, 12.25f)
                        quadraticTo(22.35f, 12.25f, 22.35f, 13.1f); lineTo(22.35f, 14.5f)
                        quadraticTo(22.35f, 15.3f, 21.35f, 15.3f); lineTo(20.9f, 15.3f)
                        moveTo(18.35f, 8.5f); lineTo(18.35f, 15.6f)
                    }
                    val ink = selectedInk ?: Color.White
                    drawPath(mark, ink, style = Stroke(1.28f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(ink, .72f, Offset(22.2f, 9.35f))
                }
                Network.DOUYIN -> {
                    val note = Path().apply {
                        moveTo(12.6f, 2f); lineTo(16.2f, 2f)
                        cubicTo(16.4f, 5.1f, 18.6f, 7.3f, 21.6f, 7.5f)
                        lineTo(21.6f, 11.1f)
                        quadraticTo(18.6f, 11f, 16.2f, 9.3f)
                        lineTo(16.2f, 15.8f)
                        cubicTo(16.2f, 19.5f, 13.4f, 22.2f, 9.7f, 22.2f)
                        cubicTo(6.1f, 22.2f, 3.2f, 19.4f, 3.2f, 15.8f)
                        cubicTo(3.2f, 11.7f, 6.8f, 8.7f, 10.8f, 9.4f)
                        lineTo(10.8f, 13.1f)
                        cubicTo(8.8f, 12.4f, 6.8f, 13.7f, 6.8f, 15.8f)
                        cubicTo(6.8f, 19.6f, 12.6f, 19.6f, 12.6f, 15.8f)
                        close()
                    }
                    if (selectedInk != null) drawPath(note, selectedInk)
                    else {
                        drawRoundRect(Color(0xFF161823), size = Size(24f, 24f), cornerRadius = CornerRadius(5.8f))
                        scale(.78f, pivot = Offset(12f, 12f)) {
                            translate(-1.2f, -.9f) { drawPath(note, Color(0xFF25F4EE)) }
                            translate(1.2f, .9f) { drawPath(note, Color(0xFFFE2C55)) }
                            drawPath(note, Color.White)
                        }
                    }
                }
            }
        }
    }
}

private val settingsOutline by lazy {
    PathParser().parsePathString(
        "M10.5 2.3h3l.7 2.2 1.6.7 2.1-1.1 2 2-1.1 2.1.7 1.6 2.2.7v3l-2.2.7-.7 1.6 1.1 2.1-2 2-2.1-1.1-1.6.7" +
            "-.7 2.2h-3l-.7-2.2-1.6-.7-2.1 1.1-2-2 1.1-2.1-.7-1.6-2.2-.7v-3l2.2-.7.7-1.6-1.1-2.1 2-2 2.1 1.1 1.6-.7Z"
    ).toPath()
}

internal enum class Symbol {
    BACK, FORWARD, RELOAD, BOOKMARK, SHELF, RESET, INFO, CLOSE, OPEN, ADD, LINK, PERSON, SETTINGS, HOME, CHOICES, CHECK,
    PLAY, FOLLOWING, HEART
}

@Composable
internal fun Glyph(symbol: Symbol, modifier: Modifier, filled: Boolean = false) {
    val ink = LocalContentColor.current
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            val pen = Stroke(1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x: Float, y: Float, endX: Float, endY: Float) =
                drawLine(ink, Offset(x, y), Offset(endX, endY), pen.width, StrokeCap.Round)
            when (symbol) {
                Symbol.PLAY -> {
                    drawRoundRect(ink, Offset(2.5f, 2.5f), Size(19f, 19f), CornerRadius(5.5f), style = pen)
                    drawPath(Path().apply {
                        moveTo(10f, 8f)
                        lineTo(16f, 12f)
                        lineTo(10f, 16f)
                        close()
                    }, ink, style = pen)
                }
                Symbol.FOLLOWING -> {
                    drawCircle(ink, 3.75f, Offset(9f, 7.5f), style = pen)
                    drawArc(ink, 180f, 180f, false, Offset(2f, 14f), Size(14f, 12f), style = pen)
                    drawArc(ink, -77f, 154f, false, Offset(12f, 4.5f), Size(7f, 7f), style = pen)
                    drawArc(ink, -76f, 76f, false, Offset(11f, 14.5f), Size(11f, 10f), style = pen)
                }
                Symbol.HEART -> drawPath(Path().apply {
                    moveTo(12f, 20.5f)
                    cubicTo(9f, 18.5f, 2.5f, 14.5f, 2.5f, 9f)
                    cubicTo(2.5f, 3.5f, 9f, 1.5f, 12f, 6.5f)
                    cubicTo(15f, 1.5f, 21.5f, 3.5f, 21.5f, 9f)
                    cubicTo(21.5f, 14.5f, 15f, 18.5f, 12f, 20.5f)
                    close()
                }, ink, style = pen)
                Symbol.HOME -> drawPath(Path().apply {
                    moveTo(3f, 10.5f)
                    quadraticTo(3f, 9.5f, 4f, 8.7f)
                    lineTo(10.6f, 3.4f)
                    quadraticTo(12f, 2.2f, 13.4f, 3.4f)
                    lineTo(20f, 8.7f)
                    quadraticTo(21f, 9.5f, 21f, 10.5f)
                    lineTo(21f, 18.8f)
                    quadraticTo(21f, 21f, 18.8f, 21f)
                    lineTo(15f, 21f)
                    lineTo(15f, 15f)
                    quadraticTo(15f, 14f, 14f, 14f)
                    lineTo(10f, 14f)
                    quadraticTo(9f, 14f, 9f, 15f)
                    lineTo(9f, 21f)
                    lineTo(5.2f, 21f)
                    quadraticTo(3f, 21f, 3f, 18.8f)
                    close()
                }, ink, style = pen)
                Symbol.CHOICES -> {
                    line(7f, 9f, 12f, 4f)
                    line(12f, 4f, 17f, 9f)
                    line(7f, 15f, 12f, 20f)
                    line(12f, 20f, 17f, 15f)
                }
                Symbol.CHECK -> {
                    line(4f, 12f, 10f, 18f)
                    line(10f, 18f, 20f, 6f)
                }
                Symbol.PERSON -> {
                    drawCircle(ink, 4f, Offset(12f, 7f), style = pen)
                    drawPath(Path().apply {
                        moveTo(5f, 21f)
                        cubicTo(5f, 13f, 19f, 13f, 19f, 21f)
                    }, ink, style = pen)
                }
                Symbol.SETTINGS -> {
                    // Preserve the outline over both bright and dark patches of a video.
                    val edge = if (ink.luminance() > .5f) Color.Black.copy(.4f) else Color.White.copy(.8f)
                    val halo = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawPath(settingsOutline, edge, style = halo)
                    drawCircle(edge, 3.3f, Offset(12f, 12f), style = halo)
                    drawPath(settingsOutline, ink, style = pen)
                    drawCircle(ink, 3.3f, Offset(12f, 12f), style = pen)
                }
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
