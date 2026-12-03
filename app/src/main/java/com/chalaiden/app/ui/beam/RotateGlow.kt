/*
 * Ported from border-beam's React Native port, RotateBeam.tsx, colorMatrix.ts and beam-spec.json, checked
 * against the web's styles.ts (https://github.com/Jakubantalik/Libraries.dev, packages/border-beam),
 * Copyright (c) 2026 Jakub Antalik, MIT License. The full licence ships in assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

import android.graphics.RuntimeShader
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/**
 * border-beam's rotate family at size `md` ("Large"): a beam that travels round the screen's edge once
 * every 1.96 s, lighting the colours parked round the border as it passes. Colorful sways its hue ±30°
 * every 12 s; mono stays grey.
 */
@Composable
internal fun RotateGlow(frame: BeamFrame, modifier: Modifier) {
    val beam = remember(frame) { RotateBeam(if (frame.dark) Rotate.Dark else Rotate.Light, frame) }
    Box(modifier) {
        Spacer(Modifier.fillMaxSize().drawBehind { beam.draw(this, RotateLayer.Inner) })
        Spacer(Modifier.fillMaxSize().drawBehind { beam.draw(this, RotateLayer.Stroke) })
        // CSS blurs the bloom and then masks it to the ring, so the blur softens the pattern without
        // spilling off the edge. The child blurs; this layer cuts the result to the ring.
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent { drawContent(); beam.cutToRing(this) },
        ) {
            Spacer(
                Modifier.fillMaxSize()
                    .graphicsLayer { cssBlur(Rotate.BLOOM_BLUR.toPx()).let { renderEffect = BlurEffect(it, it, TileMode.Decal) } }
                    .drawBehind { beam.draw(this, RotateLayer.Bloom) },
            )
        }
    }
}

/**
 * Android's blur takes a radius and turns it into a Gaussian sigma of 0.57735 × radius + 0.5; CSS's
 * `blur(n)` is a sigma of n. This is the radius that gives [sigmaPx].
 */
private fun cssBlur(sigmaPx: Float) = ((sigmaPx - 0.5f) / 0.57735f).coerceAtLeast(0.01f)

private enum class RotateLayer { Inner, Stroke, Bloom }

/** One theme's numbers from beam-spec.json (`sizeThemePresets.md`, `rotate.*Stops`). */
private class Rotate(
    val strokeOpacity: Float, val innerOpacity: Float, val bloomOpacity: Float, val saturation: Float,
    /** The inset shadow's grey (0 black, 1 white) and alpha. */
    val shadowGrey: Float, val shadowAlpha: Float,
    /** The highlight and bloom are white on dark and black on light. */
    val highlight: Float,
    val white: List<Pair<Float, Float>>, val bloom: List<Pair<Float, Float>>,
    /** Mono's light greys vanish on a white screen, so light mode draws them as the same dark greys. Colorful keeps its colours. */
    val invertGreys: Boolean,
) {
    companion object {
        /** The web's 1px; 1.5 dp as the pulse draws it. */
        val BORDER_WIDTH = 1.5.dp

        /** The web's 28px on a 140px card is a fifth of it; the pulse found that a thin line on a phone. */
        val EDGE_MASK = 56.dp

        /** `rotate.bloomBlurPx`, a CSS blur, so a sigma. */
        val BLOOM_BLUR = 8.dp

        /** `box-shadow: inset 0 0 9px 1px`, `rotate.innerShadowBlur.md`. */
        val SHADOW_BLUR = 9.dp
        val SHADOW_SPREAD = 1.dp

        const val MONO_OPACITY = 0.5f
        const val BRIGHTNESS = 1.3f // `defaults.brightnessFallback`: md's themes don't set one

        /**
         * On top of the web's layer opacities, as for the pulse: at the web's own strength a beam round a
         * whole screen is a faint thread (its stroke is 0.26 of a 1.5 dp line, its inner glow blobs top
         * out at 0.45 alpha). Tripled, the stroke's highlight reads clearly and the inner glow gets the
         * pulse's inner gain (dark's clamps at 1, as CSS opacity does). The bloom loses about half its
         * light to the blur at the screen's edge, so below 3x it barely shows beside the highlight.
         */
        const val STROKE_GAIN = 3f
        const val INNER_GAIN = 3f
        const val BLOOM_GAIN = 3f

        /** `defaults.duration.rotate`: one lap in this many seconds, linear. */
        const val LAP = 1.96f

        /** `defaults.rotateHueShiftPeriod` and `hueRange`: colorful's hue goes -30° → +30° → -30°. */
        const val HUE_PERIOD = 12f
        const val HUE_RANGE = 30f

        /** The keyframes' `ease-in-out`, which CSS applies between each pair. */
        val HueEase = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

        /** The card the web tuned every blob on; its geometry is stretched to the screen. */
        const val CARD_W = 350f
        const val CARD_H = 140f

        /** `rotate.innerGradientDerivation`: the inner glow is the border's blobs at 0.9 size and this alpha. */
        const val INNER_SCALE = 0.9f
        const val INNER_ALPHA = 0.45f
        const val INNER_MONO_ALPHA = 0.225f

        val Dark = Rotate(
            strokeOpacity = 0.26f, innerOpacity = 0.42f, bloomOpacity = 0.24f, saturation = 1.2f,
            shadowGrey = 1f, shadowAlpha = 0.27f, highlight = 1f,
            white = stops(0f to 0f, 54f to 0f, 57f to 0.1f, 60f to 0.3f, 63f to 0.6f, 66f to 0.75f, 69f to 0.6f, 72f to 0.3f, 75f to 0.1f, 78f to 0f, 100f to 0f),
            bloom = stops(0f to 0f, 58f to 0f, 62f to 0.03f, 65f to 0.08f, 67f to 0.2f, 69f to 0.45f, 70f to 0.85f, 70.5f to 0.85f, 71.5f to 0.45f, 73f to 0.2f, 75f to 0.08f, 78f to 0.03f, 82f to 0f),
            invertGreys = false,
        )

        val Light = Rotate(
            strokeOpacity = 0.12f, innerOpacity = 0.26f, bloomOpacity = 0.34f, saturation = 1.5f,
            shadowGrey = 0f, shadowAlpha = 0.14f, highlight = 0f,
            white = stops(0f to 0f, 54f to 0f, 57f to 0.08f, 60f to 0.2f, 63f to 0.4f, 66f to 0.55f, 69f to 0.4f, 72f to 0.2f, 75f to 0.08f, 78f to 0f, 100f to 0f),
            bloom = stops(0f to 0f, 58f to 0f, 62f to 0.02f, 65f to 0.08f, 67f to 0.2f, 69f to 0.4f, 70f to 0.6f, 70.5f to 0.6f, 71.5f to 0.4f, 73f to 0.2f, 75f to 0.08f, 78f to 0.02f, 82f to 0f),
            invertGreys = true,
        )

        /** `rotate.beamMaskStops`: the window the beam lights, with soft ends. */
        val Window = stops(0f to 0f, 30f to 0f, 36f to 0.1f, 44f to 0.35f, 52f to 1f, 80f to 1f, 86f to 0.35f, 92f to 0.1f, 95f to 0f, 100f to 0f)

        private fun stops(vararg s: Pair<Float, Float>) = s.map { (at, a) -> at / 100f to a }
    }
}

/** A border blob: colour, centre (fractions of the box) and radii on the card. */
private class RotateBlob(val r: Float, val g: Float, val b: Float, val x: Float, val y: Float, val w: Float, val h: Float)

private fun rgb(r: Float, g: Float, b: Float, x: Float, y: Float, w: Float, h: Float) = RotateBlob(r, g, b, x / 100f, y / 100f, w, h)

private fun grey(v: Float, x: Float, y: Float, w: Float, h: Float) = rgb(v, v, v, x, y, w, h)

/** `palettes.border.colorful.border`. */
private val colorfulBorder = listOf(
    rgb(255f, 50f, 100f, 33f, -7.4f, 70f, 40f), rgb(40f, 140f, 255f, 12f, -5f, 60f, 35f),
    rgb(50f, 200f, 80f, 2.1f, 68.3f, 40f, 70f), rgb(30f, 185f, 170f, 2.1f, 68.3f, 20f, 35f),
    rgb(100f, 70f, 255f, 74.4f, 100f, 180f, 32f), rgb(40f, 140f, 255f, 55f, 100f, 85f, 26f),
    rgb(255f, 120f, 40f, 93.9f, 0f, 74f, 32f), rgb(240f, 50f, 180f, 100f, 27.1f, 26f, 42f),
    rgb(180f, 40f, 240f, 100f, 27.1f, 52f, 48f),
)

/** `palettes.border.mono.border`: the same places and sizes, in grey. */
private val monoBorder = listOf(
    grey(180f, 33f, -7.4f, 70f, 40f), grey(140f, 12f, -5f, 60f, 35f),
    grey(160f, 2.1f, 68.3f, 40f, 70f), grey(130f, 2.1f, 68.3f, 20f, 35f),
    grey(170f, 74.4f, 100f, 180f, 32f), grey(150f, 55f, 100f, 85f, 26f),
    grey(190f, 93.9f, 0f, 74f, 32f), grey(145f, 100f, 27.1f, 26f, 42f),
    grey(165f, 100f, 27.1f, 52f, 48f),
)

private class RotateBeam(private val rotate: Rotate, private val frame: BeamFrame) {
    private val border = if (frame.mono) monoBorder else colorfulBorder
    private val shaders = RotateLayer.entries.associateWith { RuntimeShader(RotateShader.LAYER) }
    private val ring = RuntimeShader(RotateShader.RING)
    private val blobs = FloatArray(RotateShader.MAX_BLOBS * RotateShader.BLOB_FLOATS)
    private val noBlobs = FloatArray(RotateShader.MAX_BLOBS * RotateShader.BLOB_FLOATS)
    private val white = stopFloats(rotate.white)
    private val bloom = stopFloats(rotate.bloom)
    private val window = stopFloats(Rotate.Window)
    private val noStops = FloatArray(RotateShader.MAX_STOPS * 2)
    private val matrix = FloatArray(9)
    private val bloomMatrix = FloatArray(9).also { filterMatrix(0f, Rotate.BRIGHTNESS, rotate.saturation, it) }

    /** The web's own sizes on the 350x140 card; scaled ones round to whole px as its derivation does. */
    private fun innerRadius(v: Float) = floor(v * Rotate.INNER_SCALE + 0.5f)

    fun draw(scope: DrawScope, layer: RotateLayer) = with(scope) {
        val t = if (frame.still) 0f else frame.seconds()
        val shader = shaders.getValue(layer)
        // The web parks its blobs round a 350x140 card; at that size on a whole screen they'd light only
        // patches of the edge. Stretched to the screen instead, they sit round it as they do on the card.
        val sx = size.width / Rotate.CARD_W
        val sy = size.height / Rotate.CARD_H
        if (layer != RotateLayer.Bloom) {
            val inner = layer == RotateLayer.Inner
            border.forEachIndexed { n, d ->
                val o = n * RotateShader.BLOB_FLOATS
                blobs[o] = (if (inner) innerRadius(d.w) else d.w) * sx
                blobs[o + 1] = (if (inner) innerRadius(d.h) else d.h) * sy
                blobs[o + 2] = d.x * size.width
                blobs[o + 3] = d.y * size.height
                val invert = frame.mono && rotate.invertGreys
                blobs[o + 4] = (if (invert) 255f - d.r else d.r) / 255f
                blobs[o + 5] = (if (invert) 255f - d.g else d.g) / 255f
                blobs[o + 6] = (if (invert) 255f - d.b else d.b) / 255f
                blobs[o + 7] = when {
                    !inner -> 1f
                    frame.mono -> Rotate.INNER_MONO_ALPHA
                    else -> Rotate.INNER_ALPHA
                }
            }
        }
        val (base, gain) = when (layer) {
            RotateLayer.Inner -> rotate.innerOpacity to Rotate.INNER_GAIN
            RotateLayer.Stroke -> rotate.strokeOpacity to Rotate.STROKE_GAIN
            RotateLayer.Bloom -> rotate.bloomOpacity to Rotate.BLOOM_GAIN
        }
        shader.setFloatUniform("uSize", size.width, size.height)
        shader.setFloatUniform("uRadius", frame.cornerPx)
        shader.setFloatUniform("uBorderWidth", Rotate.BORDER_WIDTH.toPx())
        shader.setFloatUniform(
            "uKind",
            when (layer) {
                RotateLayer.Inner -> RotateShader.INNER
                RotateLayer.Stroke -> RotateShader.STROKE
                RotateLayer.Bloom -> RotateShader.BLOOM
            },
        )
        shader.setFloatUniform("uAngle", t / Rotate.LAP % 1f)
        shader.setFloatUniform("uEdgeMaskPx", if (layer == RotateLayer.Inner) Rotate.EDGE_MASK.toPx() else 0f)
        shader.setFloatUniform("uBlobs", if (layer == RotateLayer.Bloom) noBlobs else blobs)
        shader.setFloatUniform("uBlobCount", if (layer == RotateLayer.Bloom) 0f else border.size.toFloat())
        val (bg, bgCount) = when (layer) {
            RotateLayer.Stroke -> white to rotate.white.size
            RotateLayer.Bloom -> bloom to rotate.bloom.size
            RotateLayer.Inner -> noStops to 0
        }
        shader.setFloatUniform("uBg", bg)
        shader.setFloatUniform("uBgCount", bgCount.toFloat())
        shader.setFloatUniform("uBgColor", rotate.highlight, rotate.highlight, rotate.highlight)
        // The bloom's pattern turns with the beam by itself; only the stroke and inner glow are windowed.
        shader.setFloatUniform("uMask", if (layer == RotateLayer.Bloom) noStops else window)
        shader.setFloatUniform("uMaskCount", if (layer == RotateLayer.Bloom) 0f else Rotate.Window.size.toFloat())
        val shadow = if (layer == RotateLayer.Inner) rotate.shadowAlpha else 0f
        shader.setFloatUniform("uShadow", rotate.shadowGrey, rotate.shadowGrey, rotate.shadowGrey, shadow)
        shader.setFloatUniform("uShadowSigma", Rotate.SHADOW_BLUR.toPx() / 2)
        shader.setFloatUniform("uShadowSpread", Rotate.SHADOW_SPREAD.toPx())
        when {
            // The bloom never sways hue: it keeps a static brightness and saturation.
            layer == RotateLayer.Bloom -> shader.setFloatUniform("uCM", bloomMatrix)
            // Mono forces static colours, and then the web's stroke and inner glow carry no filter at all.
            frame.mono -> shader.setFloatUniform("uCM", IDENTITY)
            else -> {
                val phase = t / Rotate.HUE_PERIOD % 1f
                val rising = phase < 0.5f
                val eased = Rotate.HueEase.transform(if (rising) phase * 2 else phase * 2 - 1)
                val hue = Rotate.HUE_RANGE * (if (rising) -1 + 2 * eased else 1 - 2 * eased)
                filterMatrix(hue, Rotate.BRIGHTNESS, rotate.saturation, matrix)
                shader.setFloatUniform("uCM", matrix)
            }
        }
        val mono = if (frame.mono) Rotate.MONO_OPACITY else 1f
        shader.setFloatUniform("uOpacity", frame.fade() * mono * base * gain)
        drawRect(ShaderBrush(shader))
    }

    /** Keeps only the edge's ring of what's already drawn. */
    fun cutToRing(scope: DrawScope) = with(scope) {
        ring.setFloatUniform("uSize", size.width, size.height)
        ring.setFloatUniform("uRadius", frame.cornerPx)
        ring.setFloatUniform("uBorderWidth", Rotate.BORDER_WIDTH.toPx())
        drawRect(ShaderBrush(ring), blendMode = BlendMode.DstIn)
    }

    private companion object {
        val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

        fun stopFloats(stops: List<Pair<Float, Float>>) = FloatArray(RotateShader.MAX_STOPS * 2).also { out ->
            stops.forEachIndexed { i, (at, a) -> out[2 * i] = at; out[2 * i + 1] = a }
        }
    }
}
