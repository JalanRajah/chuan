package app.chuan

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.nativeCanvas

// Android's RenderEffect is ignored by a software Canvas, even on Android 12+.
internal actual val Canvas.canBlurLayers: Boolean
    get() = nativeCanvas.isHardwareAccelerated
