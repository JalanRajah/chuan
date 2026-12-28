package app.chuan

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

internal actual fun createAccountLens(): ((AccountWaveFrame) -> RenderEffect)? {
    if (Build.VERSION.SDK_INT < 33) return null
    val shader = try {
        RuntimeShader(centerSweep)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return { wave ->
        shader.setFloatUniform("origin", wave.center.x, wave.center.y)
        shader.setFloatUniform("viewport", wave.size.width, wave.size.height)
        shader.setFloatUniform("unit", wave.unit)
        shader.setFloatUniform("radius", wave.radius)
        shader.setFloatUniform("time", wave.time)
        shader.setFloatUniform("energy", wave.energy)
        shader.setFloatUniform("pull", wave.gravity)
        shader.setFloatUniform("glow", wave.glow)
        shader.setFloatUniform("dark", if (wave.dark) 1f else 0f)
        android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "page").asComposeRenderEffect()
    }
}

// AGSL adaptation of the center lens and blue crest. Sample the live layer only, never read
// a WebView bitmap or keep a copy of the previous account. See assets/AccountWave-MIT.txt.
private const val centerSweep = """
uniform shader page;
uniform float2 origin, viewport;
uniform float unit, radius, time, energy, pull, glow, dark;

half4 main(float2 p) {
    float2 delta = p - origin;
    float len = max(length(delta), 0.01);
    float2 normal = delta / len;
    float angle = atan(delta.y, delta.x);
    float bend = 0.62 * sin(2.0 * angle + time * 1.1) + 0.38 * sin(3.0 * angle - time * 1.5 + 1.7);
    float d = (len - radius) / unit + 13.2 * energy * bend;
    float2 edges = min(p, viewport - p) / unit;
    float inset = min(edges.x, edges.y);
    if (pull == 0.0 && abs(d) > 330.0 && inset > 48.0) return page.eval(p);

    float hold = smoothstep(21.6, 43.2, len / unit);
    float u = d / (d > 0.0 ? 76.5 : 135.0);
    float swell = 20.4 * exp(-u * u) * energy;
    float2 sampleAt = p + normal * unit * hold * (pull * exp(-len / (900.0 * unit)) - swell);
    half4 pixel = page.eval(clamp(sampleAt, float2(0.5), viewport - 0.5));
    float blur = swell * unit * (0.09 + 0.14 * dark) * hold;
    if (blur > 0.5) {
        float2 dx = normal * blur;
        float2 dy = float2(dx.y, -dx.x);
        pixel = pixel * 0.4 + 0.15 * (
            page.eval(clamp(sampleAt + dx, float2(0.5), viewport - 0.5)) +
            page.eval(clamp(sampleAt - dx, float2(0.5), viewport - 0.5)) +
            page.eval(clamp(sampleAt + dy, float2(0.5), viewport - 0.5)) +
            page.eval(clamp(sampleAt - dy, float2(0.5), viewport - 0.5)));
    }

    float band = d > 0.0 ? 1.0 - smoothstep(0.0, 78.0, d)
                         : pow(max(0.0, 1.0 + d / (175.0 + 45.0 * bend)), 2.3);
    float alpha = band * hold * glow * (0.6 + 0.4 * exp(-inset / 140.0));
    float rim = 0.36 * exp(-inset / 12.0) * (1.0 - smoothstep(-52.0, 36.0, d))
                * smoothstep(0.25, 0.55, time) * (1.0 - smoothstep(0.85, 2.15, time));
    float3 blue = mix(float3(0.043, 0.247, 0.722), float3(0.039, 0.424, 1.0), smoothstep(-100.0, -22.0, d));
    blue = mix(blue, float3(0.353, 0.663, 1.0), 0.5 + 0.5 * bend);
    float highlight = (d + 8.0) / 32.0;
    blue = mix(blue, float3(0.84, 0.914, 1.0), (0.32 + 0.55 * dark) * exp(-highlight * highlight));
    return mix(pixel, half4(blue, 1.0), alpha + (1.0 - alpha) * rim);
}
"""
