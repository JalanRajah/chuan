package app.chuan

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

internal actual fun createDockLens(): ((Rect, Size) -> RenderEffect)? {
    if (Build.VERSION.SDK_INT < 33) return null
    val shader = try {
        RuntimeShader(dockRefraction)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return { bar, size ->
        shader.setFloatUniform("capsule", bar.center.x, bar.center.y, (bar.width - bar.height) / 2, bar.height / 2)
        shader.setFloatUniform("center", size.width / 2, size.height / 2)
        android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "tile").asComposeRenderEffect()
    }
}

// The signed distance to the capsule bends only pixels passing through the glass.
// The highlight follows the contact point and fades before the edge of the tile layer.
private const val dockRefraction = """
uniform shader tile;
uniform float4 capsule;
uniform float2 center;

half4 main(float2 p) {
    float2 q = p - capsule.xy;
    q.x -= clamp(q.x, -capsule.z, capsule.z);
    float depth = 1.0 - length(q) / capsule.w;
    float2 local = p - center;
    float bend = smoothstep(0.0, 0.36, depth);
    float2 uv = p - local * float2(0.112, 0.130) * bend;
    half4 color = tile.eval(uv);
    float rim = 1.0 - smoothstep(0.0, 0.045, abs(depth));
    float glow = 1.0 - smoothstep(0.0, 0.25, abs(depth));
    float focus = 1.0 - smoothstep(0.05, 1.0, length(local / center));
    return mix(color, half4(1.0), focus * (0.68 * rim + 0.26 * glow));
}
"""
