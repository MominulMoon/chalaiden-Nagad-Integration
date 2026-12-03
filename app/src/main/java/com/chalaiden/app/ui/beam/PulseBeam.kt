/*
 * Ported from border-beam's React Native port, PulseBeam.tsx, pulseDriver.ts, colorMatrix.ts and beam-spec.json
 * (https://github.com/Jakubantalik/Libraries.dev, packages/border-beam), Copyright (c) 2026 Jakub Antalik,
 * MIT License. The full licence ships in assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import android.view.RoundedCorner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.chalaiden.app.ui.theme.tokens
import kotlin.math.PI
import kotlin.math.cos

/**
 * border-beam's `pulse-inner` in its `mono` colours: a soft grey glow that breathes round the inside of
 * the screen's edge, no rotation. Fills its parent; draw it over the content. Fades in (0.6 s) while
 * [active] and out (0.5 s) after, and follows the screen's own rounded corners where the phone reports
 * them. Holds still with animations off, and draws nothing before Android 13 (no runtime shaders).
 */
@Composable
fun PulseBeam(active: Boolean, modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val fade = remember { Animatable(0f) }
    LaunchedEffect(active) {
        fade.animateTo(if (active) 1f else 0f, tween(if (active) 600 else 500, easing = CssEase))
    }
    val showing by remember { derivedStateOf { fade.value > 0f } }
    if (!showing) return

    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val seconds by produceState(0f, still) {
        if (still) return@produceState
        val start = withFrameNanos { it }
        while (true) withFrameNanos { value = (it - start) / 1e9f }
    }
    val dark = tokens.isDark
    val view = LocalView.current
    val beam = remember(dark) {
        // The run cover is an accessibility overlay that is told of no insets, so the display is asked first.
        val corner = view.display?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius
            ?: view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
        PulseInner(if (dark) Pulse.Dark else Pulse.Light, corner.toFloat())
    }
    Box(modifier) {
        Spacer(Modifier.fillMaxSize().drawBehind { beam.draw(this, Layer.Inner, seconds, fade.value) })
        Spacer(Modifier.fillMaxSize().drawBehind { beam.draw(this, Layer.Stroke, seconds, fade.value) })
        Spacer(
            Modifier.fillMaxSize()
                .graphicsLayer { renderEffect = BlurEffect(Pulse.BLOOM_BLUR.toPx(), Pulse.BLOOM_BLUR.toPx(), TileMode.Decal) }
                .drawBehind { beam.draw(this, Layer.Bloom, seconds, fade.value) },
        )
    }
}

/** The CSS `ease` curve the web fades with. */
private val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

private enum class Layer { Inner, Stroke, Bloom }

/** A cosine ping-pong between [a] and [b]: the web drives every pulse property with one of these. */
private class Swing(val a: Float, val b: Float, val period: Float, val delay: Float = 0f) {
    fun at(t: Float): Float = a + (b - a) * (1 - cos(2 * PI.toFloat() * (t - delay) / period)) / 2
}

/** Which corner's opacity swing a blob follows. */
private enum class Quad { TL, TR, BL, BR }

/**
 * One blob. [region] 1-3 picks its size and drift swings; 0 is a still corner accent. Sizes are radii
 * and drifts on the web's 350x140 card, in dp; positions are fractions of the box.
 */
private class Blob(
    val region: Int, val quad: Quad, val w: Float, val h: Float, val x: Float, val y: Float,
    val grey: Float, val alpha: Float = 1f, val fadeEnd: Float = 1f,
)

/** One theme's numbers from beam-spec.json (`pulse.inner`, `sizeThemePresets["pulse-inner"]`). */
private class Pulse(
    val swings: Map<String, Swing>,
    val strokeOpacity: Float, val innerOpacity: Float, val bloomOpacity: Float,
    val brightness: Float, val saturation: Float,
    val frozenBloomAlpha: Float, val cornerGrey: Float, val cornerAlpha: Float,
    /** Mono's light greys vanish on a white screen, so light mode draws them as the same dark greys. */
    val invertGreys: Boolean,
) {
    companion object {
        val BORDER_WIDTH = 1.5.dp

        /** The web's 28px on a 140px card is a fifth of it; on a phone that read as a thin line. */
        val EDGE_MASK = 56.dp
        val BLOOM_BLUR = 8.dp
        const val MONO_OPACITY = 0.5f

        /**
         * On top of the web's layer opacities: at its own strength, a whole screen's edge was barely
         * noticeable (OnePlus CPH2767, 2026-12-03). The inner glow gets the most.
         */
        const val STROKE_GAIN = 2f
        const val INNER_GAIN = 3f
        const val BLOOM_GAIN = 2f

        /** The card the web tuned every blob on; its geometry is stretched to the screen. */
        const val CARD_W = 350f
        const val CARD_H = 140f
        const val CORNER_SIZE = 60f
        const val CORNER_FADE = 0.7f

        /**
         * [periods] are region 1's width, height and drift, then region 2's, then region 3's; [drift]
         * scales the drifts, which are dark's at 33 and wider in light.
         */
        private fun swings(periods: List<Float>, drift: Float, gh: Swing, opLow: Float, opPeriods: List<Float>, opDelays: List<Float>) =
            buildMap {
                val d = drift / 33f
                val (w1, h1, m1, w2, h2) = periods
                val (m2, w3, h3, m3) = periods.drop(5)
                put("bw1", Swing(0.72f, 1.308f, w1)); put("bh1", Swing(1.252f, 0.762f, h1))
                put("bx1", Swing(-33f * d, 29.7f * d, m1)); put("by1", Swing(18.15f * d, -23.1f * d, m1))
                put("bw2", Swing(1.28f, 0.762f, w2)); put("bh2", Swing(0.776f, 1.294f, h2))
                put("bx2", Swing(26.4f * d, -29.7f * d, m2)); put("by2", Swing(-33f * d, 21.45f * d, m2))
                put("bw3", Swing(0.832f, 1.322f, w3)); put("bh3", Swing(1.21f, 0.72f, h3))
                put("bx3", Swing(-19.8f * d, 33f * d, m3)); put("by3", Swing(-28.05f * d, 14.85f * d, m3))
                put("bgh", gh)
                Quad.entries.forEachIndexed { i, q -> put("bop-${q.name.lowercase()}", Swing(opLow, 1f, opPeriods[i], opDelays[i])) }
            }

        val Dark = Pulse(
            swings(listOf(2.34f, 3.276f, 3.04f, 2.86f, 2.106f, 3.572f, 2.548f, 3.64f, 2.755f), 33f, Swing(0.66f, 1.34f, 2.4f), 0.52f,
                opPeriods = listOf(1.9f, 2.508f, 1.596f, 3.002f), opDelays = listOf(0f, 0.532f, 1.045f, 1.577f)),
            strokeOpacity = 1.54f, innerOpacity = 0.44f, bloomOpacity = 0.66f, brightness = 0.75f, saturation = 1.2f,
            frozenBloomAlpha = 0.76f, cornerGrey = 1f, cornerAlpha = 0.18f, invertGreys = false,
        )

        val Light = Pulse(
            swings(listOf(4.14f, 5.796f, 4.16f, 5.06f, 3.726f, 4.888f, 4.508f, 6.44f, 3.77f), 40f, Swing(0.78f, 1.22f, 5.5f), 0.55f,
                opPeriods = listOf(2.6f, 3.432f, 2.184f, 4.108f), opDelays = listOf(0f, 0.728f, 1.43f, 2.158f)),
            strokeOpacity = 0.32f, innerOpacity = 0.4f, bloomOpacity = 0.8f, brightness = 1.3f, saturation = 0.75f,
            frozenBloomAlpha = 0.775f, cornerGrey = 0f, cornerAlpha = 0.08f, invertGreys = true,
        )
    }
}

/** The mono palette's nine ring blobs: grey, position (fractions), radii, region and quad. */
private val ring = listOf(
    Blob(1, Quad.TL, 70f, 40f, 0.33f, -0.074f, 180f), Blob(2, Quad.TL, 60f, 35f, 0.12f, -0.05f, 140f),
    Blob(3, Quad.BL, 40f, 70f, 0.021f, 0.683f, 160f), Blob(1, Quad.BL, 20f, 35f, 0.021f, 0.683f, 130f),
    Blob(2, Quad.BR, 180f, 32f, 0.744f, 1f, 170f), Blob(3, Quad.BR, 85f, 26f, 0.55f, 1f, 150f),
    Blob(1, Quad.TR, 74f, 32f, 0.939f, 0f, 190f), Blob(2, Quad.TR, 26f, 42f, 1f, 0.271f, 145f),
    Blob(3, Quad.TR, 52f, 48f, 1f, 0.271f, 165f),
)

private fun Blob.sized(w: Float, h: Float) = Blob(region, quad, w, h, x, y, grey, alpha, fadeEnd)

/** `pulse.innerSizes`: the ring blobs again, smaller, for the glow inside the edge. */
private val innerSizes = listOf(65f to 35f, 55f to 30f, 35f to 65f, 15f to 30f, 173f to 28f, 80f to 22f, 69f to 28f, 22f to 38f, 47f to 44f)

/** `pulse.innerBloom`: which ring blobs the blurred bloom reuses, and at what size. */
private val bloom = listOf(0 to (84f to 48f), 1 to (72f to 42f), 2 to (48f to 84f), 4 to (216f to 38f), 5 to (102f to 31f), 6 to (89f to 38f), 8 to (62f to 58f))

private class PulseInner(private val pulse: Pulse, private val cornerPx: Float) {
    private val defs: Map<Layer, List<Blob>> = mapOf(
        Layer.Stroke to ring,
        Layer.Inner to ring.mapIndexed { i, b -> b.sized(innerSizes[i].first, innerSizes[i].second) } +
            listOf(Quad.TL to (0f to 0f), Quad.TR to (1f to 0f), Quad.BL to (0f to 1f), Quad.BR to (1f to 1f)).map { (q, at) ->
                val g = pulse.cornerGrey * 255f
                Blob(0, q, Pulse.CORNER_SIZE, Pulse.CORNER_SIZE, at.first, at.second, g, pulse.cornerAlpha, Pulse.CORNER_FADE)
            },
        Layer.Bloom to bloom.map { (i, size) -> ring[i].sized(size.first, size.second) },
    )
    private val shaders = Layer.entries.associateWith { RuntimeShader(BeamShader.LAYER) }
    private val blobs = FloatArray(BeamShader.MAX_BLOBS * BeamShader.BLOB_FLOATS)

    /** `hue-rotate(0) brightness(b) saturate(s)`: mono never shifts hue. */
    private val matrix = FloatArray(9).also { m ->
        val s = pulse.saturation
        val sat = floatArrayOf(
            0.213f + 0.787f * s, 0.715f - 0.715f * s, 0.072f - 0.072f * s,
            0.213f - 0.213f * s, 0.715f + 0.285f * s, 0.072f - 0.072f * s,
            0.213f - 0.213f * s, 0.715f - 0.715f * s, 0.072f + 0.928f * s,
        )
        for (i in 0 until 9) m[i] = sat[i] * pulse.brightness
    }

    fun draw(scope: DrawScope, layer: Layer, t: Float, fade: Float) = with(scope) {
        val shader = shaders.getValue(layer)
        val list = defs.getValue(layer)
        val frozen = layer == Layer.Bloom // the web blurs the bloom once, at its time-averaged alpha
        // The web's blobs are tuned on a 350x140 card; at that size on a whole screen they lit only patches
        // of the edge. Stretched to the screen instead, they go all the way round as they do on the card.
        val sx = size.width / Pulse.CARD_W // pixels per card unit
        val sy = size.height / Pulse.CARD_H
        val sw = pulse.swings
        fun v(key: String, default: Float) = sw[key]?.at(t) ?: default
        list.forEachIndexed { n, d ->
            val o = n * BeamShader.BLOB_FLOATS
            var rx = d.w; var ry = d.h; var dx = 0f; var dy = 0f
            val alpha = when {
                frozen -> pulse.frozenBloomAlpha
                else -> {
                    if (d.region > 0) {
                        rx *= v("bw${d.region}", 1f)
                        ry *= v("bh${d.region}", 1f) * v("bgh", 1f)
                        dx = v("bx${d.region}", 0f)
                        dy = v("by${d.region}", 0f)
                    }
                    val op = v("bop-${d.quad.name.lowercase()}", 1f)
                    if (d.region == 0) d.alpha * op else op
                }
            }
            blobs[o] = rx * sx
            blobs[o + 1] = ry * sy
            blobs[o + 2] = d.x * size.width + dx * sx
            blobs[o + 3] = d.y * size.height + dy * sy
            val grey = (if (pulse.invertGreys && d.region > 0) 255f - d.grey else d.grey) / 255f
            blobs[o + 4] = grey; blobs[o + 5] = grey; blobs[o + 6] = grey
            // A plain `colour → transparent` gradient, split in thirds.
            blobs[o + 7] = alpha
            blobs[o + 8] = d.fadeEnd / 3; blobs[o + 9] = alpha * 2 / 3
            blobs[o + 10] = d.fadeEnd * 2 / 3; blobs[o + 11] = alpha / 3
            blobs[o + 12] = d.fadeEnd; blobs[o + 13] = 0f
        }
        val opacity = when (layer) {
            Layer.Stroke -> pulse.strokeOpacity * Pulse.STROKE_GAIN
            Layer.Inner -> pulse.innerOpacity * Pulse.INNER_GAIN
            Layer.Bloom -> pulse.bloomOpacity * Pulse.BLOOM_GAIN
        }
        shader.setFloatUniform("uSize", size.width, size.height)
        shader.setFloatUniform("uRadius", cornerPx)
        shader.setFloatUniform("uBorderWidth", Pulse.BORDER_WIDTH.toPx())
        shader.setFloatUniform("uGeomKind", if (layer == Layer.Inner) BeamShader.FILL else BeamShader.RING)
        shader.setFloatUniform("uEdgeMaskPx", if (layer == Layer.Inner) Pulse.EDGE_MASK.toPx() else 0f)
        shader.setFloatUniform("uBlobs", blobs)
        shader.setFloatUniform("uBlobCount", list.size.toFloat())
        shader.setFloatUniform("uCM", matrix)
        shader.setFloatUniform("uOpacity", fade * Pulse.MONO_OPACITY * opacity)
        drawRect(ShaderBrush(shader))
    }
}
