package com.lumera.app.launcher

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * Liquid glass, as Apple makes it: what lies under the glass is blurred and its colours deepen, and
 * near the rim the glass bends like the edge of a thick lens. Each pixel there shows a little of
 * what lies past the rim, with a split of colour where the bend is strongest. Light from the top
 * left catches the rim and, faintly, the far side.
 *
 * The bend needs Android 13 (a shader on the graphics chip). On Android 12 the glass blurs and
 * deepens its colours without the bend; the drawn rim of [glassPane] gives it its edge.
 */
internal object LiquidLens {
    /** How far in from the rim the glass bends, in dp. */
    const val BEVEL_DP = 18f
    /** How far the rim reaches for what lies past it, in dp. */
    const val BEND_DP = 11f

    private const val SRC = """
uniform shader content;
uniform float2 origin;
uniform float2 size;
uniform float2 bounds;
uniform float corner;
uniform float bevel;
uniform float bend;
uniform float split;
uniform float sheen;

float box(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

half4 tap(float2 p) {
    return content.eval(clamp(p, float2(0.5), bounds - float2(0.5)));
}

half4 main(float2 coord) {
    float2 h = size * 0.5;
    float2 p = coord - origin - h;
    float r = min(corner, min(h.x, h.y));
    float d = box(p, h, r);
    if (d > 0.0) { return tap(coord); }
    float e = 0.75;
    float2 n = float2(box(p + float2(e, 0.0), h, r) - box(p - float2(e, 0.0), h, r),
                      box(p + float2(0.0, e), h, r) - box(p - float2(0.0, e), h, r));
    float len = length(n);
    n = len > 0.0001 ? n / len : float2(0.0);
    float depth = clamp(-d / bevel, 0.0, 1.0);
    float k = (1.0 - depth) * (1.0 - depth);
    float2 shift = n * (bend * k);
    half4 mid = tap(coord + shift);
    half4 c = mid;
    c.r = tap(coord + shift * (1.0 + split)).r;
    c.b = tap(coord + shift * (1.0 - split)).b;
    float2 light = normalize(float2(-0.55, -0.84));
    float facing = dot(n, light);
    float rim = 1.0 - smoothstep(0.0, 2.4, -d);
    float band = 1.0 - smoothstep(0.0, bevel, -d);
    float lit = rim * (0.22 + 0.78 * max(facing, 0.0)) + rim * 0.38 * max(-facing, 0.0);
    lit += band * band * 0.09 * (0.4 + 0.6 * max(facing, 0.0));
    c.rgb = c.rgb + half3(lit * sheen);
    return c;
}
"""

    /** The bending shader, or null before Android 13. One per pane: its numbers are its own. */
    fun shader(): Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        try {
            RuntimeShader(SRC)
        } catch (e: Exception) {
            Log.w("LiquidLens", "The glass can't bend here: ${e.message}")
            null
        }
    } else null

    /**
     * The glass's effect for a layer [boundsW] by [boundsH] holding what lies under it, the glass
     * itself [w] by [h] at ([x], [y]) in it with corners of [corner]. All in pixels. [tone] darkens
     * (below 1) or lightens what shows through; [saturation] deepens its colours.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    fun effect(
        blur: Float,
        saturation: Float,
        tone: Float,
        lens: Any?,
        x: Float, y: Float, w: Float, h: Float,
        boundsW: Float, boundsH: Float,
        corner: Float, bevel: Float, bend: Float,
        sheen: Float = 1f
    ): RenderEffect {
        val soft = android.graphics.RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        val matrix = ColorMatrix().apply {
            setSaturation(saturation)
            postConcat(ColorMatrix().apply { setScale(tone, tone, tone, 1f) })
        }
        val deep = android.graphics.RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix), soft)
        if (lens == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return deep.asComposeRenderEffect()
        return bent(deep, lens as RuntimeShader, x, y, w, h, boundsW, boundsH, corner, bevel, bend, sheen).asComposeRenderEffect()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun bent(
        deep: android.graphics.RenderEffect,
        shader: RuntimeShader,
        x: Float, y: Float, w: Float, h: Float,
        boundsW: Float, boundsH: Float,
        corner: Float, bevel: Float, bend: Float, sheen: Float
    ): android.graphics.RenderEffect {
        shader.setFloatUniform("origin", x, y)
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("bounds", boundsW, boundsH)
        shader.setFloatUniform("corner", corner)
        shader.setFloatUniform("bevel", bevel)
        shader.setFloatUniform("bend", bend)
        shader.setFloatUniform("split", 0.22f)
        shader.setFloatUniform("sheen", sheen)
        val lensed = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
        return android.graphics.RenderEffect.createChainEffect(lensed, deep)
    }
}
