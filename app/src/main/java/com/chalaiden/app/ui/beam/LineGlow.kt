/*
 * Ported from border-beam's React Native port, LineBeam.tsx, lineDriver.ts and beam-spec.json, and the web
 * original's line CSS, styles.ts (https://github.com/Jakubantalik/Libraries.dev, packages/border-beam),
 * Copyright (c) 2026 Jakub Antalik, MIT License. The full licence ships in assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

import android.graphics.RuntimeShader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * border-beam's `line`: a glow that sweeps along the bottom edge of the screen, left to right, fading in
 * and out at the ends, its height breathing and its bloom's spikes flickering. Colorful sways its hue a
 * little; mono stays grey.
 *
 * Geometry: the web tunes the line on a search bar, every size in CSS px from the bottom edge, and only
 * the beam's position as a fraction of the width. Here 1 px is 1 dp and that split is kept: the beam
 * travels the whole screen width (it runs 6 % to 94 % across, the bloom's spikes stand at fixed
 * fractions of it), while every blob, window, offset and the inner edge mask keep their dp size. A
 * phone is about as wide in dp as the web's bar is in px, so the beam reads at the same proportions; only
 * the height around it is new, and the glow stays a band along the bottom, as on the bar.
 */
@Composable
internal fun LineGlow(frame: BeamFrame, modifier: Modifier) {
    val beam = remember(frame) { Line.Beam(frame) }
    Box(modifier) {
        Spacer(Modifier.fillMaxSize().drawBehind { beam.draw(this, LineLayer.Inner) })
        Spacer(Modifier.fillMaxSize().drawBehind { beam.draw(this, LineLayer.Stroke) })
        Spacer(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    // CSS blur(n) is a Gaussian of sigma n; Android's blur radius r has sigma 0.57735 r + 0.5.
                    val r = ((beam.bloomBlur.toPx() - 0.5f) / 0.57735f).coerceAtLeast(0.5f)
                    // The web blurs before clipping, so the blobs hanging below the edge still light it.
                    // Clamp stands in for them; Decal would halve the glow right at the edge.
                    renderEffect = BlurEffect(r, r, TileMode.Clamp)
                }
                .drawBehind { beam.draw(this, LineLayer.Bloom) },
        )
    }
}

/** In the web's z-order, bottom first. */
private enum class LineLayer { Inner, Stroke, Bloom }

/** border-beam's line: its numbers, palettes and drawing. */
private object Line {
    /** `defaults.duration.line`: one sweep, left to right. */
    const val DURATION = 3.1f

    /** The web's own periods: the duration times 1.3, 1.33 and 1.7, rounded to a tenth as its CSS writes them. */
    const val BREATHE_PERIOD = 4.0f
    const val SPIKE_PERIOD = 4.1f
    const val SPIKE2_PERIOD = 5.3f

    /**
     * With animations off, the frame held: halfway through the sweep, the beam centred and at full
     * strength. The web never stops the line; its first frame (t = 0) is faded out to nothing.
     */
    const val STILL_SECONDS = DURATION / 2

    /** `sizePresets.line.borderWidth` is 1 px; 1.5 dp as the pulse's ring, so the two share an edge weight. */
    val BORDER_WIDTH = 1.5.dp

    /** `rotate.innerEdgeMaskPx`: the inner glow fades out this far in from each edge. */
    val EDGE_MASK = 28.dp
    val SHADOW_BLUR = 9.dp
    val SHADOW_SPREAD = 1.dp

    /** `line.bloomBlurPx`, and `monoBloomExtraBlurPx` for mono, which has no animated filter to carry the 8. */
    val BLOOM_BLUR = 8.dp
    val MONO_BLOOM_BLUR = 6.dp

    /** `line.beamMaskEllipse` and `line.bloomMaskEllipse`: radii (dp), then the soft stop (position, alpha). */
    val BEAM_WINDOW = floatArrayOf(78f, 60f, 0.45f, 0.5f)
    val BLOOM_WINDOW = floatArrayOf(84f, 110f, 0.35f, 0.5f)

    /**
     * On top of the web's layer opacities, which the shader still clamps at 1 as CSS does. The web tunes
     * the line for a search bar, where it lights most of the element; on a whole screen the same band is a
     * small part of it. Dark already runs near full (stroke 1.14, inner 0.7, bloom 0.8), so it only gains
     * the last step to 1; light, which the web keeps faint (0.16, 0.32, 0.3), doubles.
     */
    const val GAIN = 2f

    /** `defaults.lineHueRangeCap`, `rotateHueShiftPeriod`, `lineBloomHueRangeBonus`, `lineBloomHueShiftPeriod`. */
    const val HUE_RANGE = 13f
    const val HUE_PERIOD = 12f
    const val BLOOM_HUE_RANGE = HUE_RANGE + 10f
    const val BLOOM_HUE_PERIOD = 8f

    /** `defaults.brightnessFallback`: the line's themes set no brightness of their own. */
    const val BRIGHTNESS = 1.3f

    // `line.keyframes`, as (percent, value) pairs. Travel and edge fade run linear, the rest ease-in-out.
    val TRAVEL_X = floatArrayOf(0f, 0.06f, 10f, 0.15f, 20f, 0.25f, 30f, 0.35f, 40f, 0.44f, 50f, 0.5f, 60f, 0.56f, 70f, 0.65f, 80f, 0.75f, 90f, 0.85f, 100f, 0.94f)
    val TRAVEL_W = floatArrayOf(0f, 0.5f, 10f, 0.8f, 20f, 1.1f, 30f, 1.3f, 40f, 1.45f, 50f, 1.5f, 60f, 1.45f, 70f, 1.3f, 80f, 1.1f, 90f, 0.8f, 100f, 0.5f)
    val EDGE_FADE = floatArrayOf(0f, 0f, 12.5f, 0f, 32.5f, 1f, 67.5f, 1f, 87.5f, 0f, 100f, 0f)
    val BREATHE = floatArrayOf(0f, 0.8f, 25f, 1.25f, 55f, 0.85f, 80f, 1.3f, 100f, 0.8f)
    val SPIKE = floatArrayOf(0f, 0.8f, 25f, 1.3f, 50f, 0.9f, 75f, 1.4f, 100f, 0.8f)
    val SPIKE2 = floatArrayOf(0f, 1.2f, 25f, 0.7f, 50f, 1.4f, 75f, 0.8f, 100f, 1.2f)

    /** The animated value a bloom blob's width or height is scaled by. */
    private enum class By { Spike, Spike2, InvSpike, InvSpike2, H, W }

    /**
     * A palette blob: radii, offset from the beam's spot on the bottom edge (dp), colour (0-255) and alpha,
     * falling linearly to nothing at its rim (`colour → transparent`).
     */
    private class Dot(val w: Float, val h: Float, val dx: Float, val dy: Float, val r: Float, val g: Float, val b: Float, val a: Float)

    /**
     * A blob with its own stops. [x] is a fraction of the width, or [RIDES] to sit on the beam; [dy] is below
     * the bottom edge (dp); [w] and [h] are radii scaled by [wBy] and [hBy]. [falloff] is its alpha over the
     * normalised distance in the shader's form: a0, p1, a1, p2, a2, p3.
     */
    private class Glow(val x: Float, val dy: Float, val w: Float, val wBy: By, val h: Float, val hBy: By, val r: Float, val g: Float, val b: Float, val falloff: FloatArray)

    private const val RIDES = -1f

    private fun dot(w: Float, h: Float, dx: Float, dy: Float, r: Float, g: Float, b: Float, a: Float) = Dot(w, h, dx, dy, r, g, b, a)

    private infix fun Float.at(pos: Float) = this to pos

    /** Colour stops (alpha at position), first at 0 and last at alpha 0, into the shader's three segments. */
    private fun glow(x: Float, dy: Float, w: Float, wBy: By, h: Float, hBy: By, r: Float, g: Float, b: Float, vararg stops: Pair<Float, Float>): Glow {
        val a0 = stops[0].first
        val falloff = when (stops.size) {
            // a0 → a1 at p1 → 0 at p2: the last stretch split at its middle.
            3 -> floatArrayOf(a0, stops[1].second, stops[1].first, (stops[1].second + stops[2].second) / 2, stops[1].first / 2, stops[2].second)
            4 -> floatArrayOf(a0, stops[1].second, stops[1].first, stops[2].second, stops[2].first, stops[3].second)
            else -> error("glow takes 3 or 4 stops")
        }
        return Glow(x, dy, w, wBy, h, hBy, r, g, b, falloff)
    }

    /** One theme's numbers: `sizeThemePresets.line`, `line.whiteHighlight`, `palettes.line`, `line.bloomGradients`. */
    private class Theme(
        val strokeOpacity: Float, val innerOpacity: Float, val bloomOpacity: Float,
        val saturation: Float,
        /** `innerShadow`: the inner layer's `box-shadow: inset 0 0 9px 1px`, as 0-1 RGB and alpha. */
        val shadow: FloatArray,
        /** The stroke's travelling highlight, on top of its colours: white in dark, black in light. */
        val highlight: Glow,
        val colorfulStroke: List<Dot>, val monoStroke: List<Dot>,
        val colorfulBloom: List<Glow>, val monoBloom: List<Glow>,
    ) {
        companion object {
            val Dark = Theme(
                strokeOpacity = 1.14f, innerOpacity = 0.7f, bloomOpacity = 0.8f, saturation = 1.2f,
                shadow = floatArrayOf(1f, 1f, 1f, 0.1f),
                highlight = glow(RIDES, 2f, 24f, By.W, 28f, By.H, 255f, 255f, 255f, 0.38f at 0f, 0.12f at 0.3f, 0f at 0.65f),
                colorfulStroke = listOf(
                    dot(36f, 36f, 0f, 2f, 255f, 50f, 100f, 1f),
                    dot(30f, 32f, 39f, 0f, 40f, 180f, 220f, 1f),
                    dot(33f, 28f, -36f, 2f, 50f, 200f, 80f, 1f),
                    dot(29f, 34f, -54f, 0f, 180f, 40f, 240f, 1f),
                    dot(27f, 30f, 51f, -1f, 255f, 160f, 30f, 1f),
                    dot(36f, 24f, 21f, 1f, 100f, 70f, 255f, 1f),
                    dot(30f, 22f, -21f, 0f, 40f, 140f, 255f, 1f),
                    dot(25f, 28f, 66f, 1f, 240f, 50f, 180f, 1f),
                    dot(23f, 30f, -66f, -1f, 30f, 185f, 170f, 1f),
                ),
                monoStroke = listOf(
                    dot(36f, 36f, 0f, 2f, 200f, 200f, 200f, 1f),
                    dot(30f, 32f, 39f, 0f, 170f, 170f, 170f, 1f),
                    dot(33f, 28f, -36f, 2f, 155f, 155f, 155f, 1f),
                    dot(29f, 34f, -54f, 0f, 185f, 185f, 185f, 1f),
                    dot(27f, 30f, 51f, -1f, 165f, 165f, 165f, 1f),
                    dot(36f, 24f, 21f, 1f, 180f, 180f, 180f, 1f),
                    dot(30f, 22f, -21f, 0f, 160f, 160f, 160f, 1f),
                    dot(25f, 28f, 66f, 1f, 175f, 175f, 175f, 1f),
                    dot(23f, 30f, -66f, -1f, 190f, 190f, 190f, 1f),
                ),
                colorfulBloom = listOf(
                    glow(0.08f, -2f, 0.8f, By.Spike, 92f, By.H, 255f, 60f, 80f, 1f at 0f, 1f at 0.3f, 0f at 0.88f),
                    glow(0.22f, -4f, 10f, By.Spike2, 35f, By.H, 40f, 190f, 180f, 0.98f at 0f, 0.49f at 0.5f, 0f at 0.95f),
                    glow(0.36f, -3f, 2f, By.InvSpike, 72f, By.H, 100f, 70f, 255f, 1f at 0f, 1f at 0.4f, 0f at 0.9f),
                    glow(0.5f, -2f, 14f, By.Spike2, 28f, By.H, 255f, 170f, 40f, 0.59f at 0f, 0.29f at 0.55f, 0f at 0.96f),
                    glow(0.64f, -4f, 1.2f, By.InvSpike2, 85f, By.H, 50f, 200f, 100f, 1f at 0f, 1f at 0.35f, 0f at 0.89f),
                    glow(0.78f, -2f, 7f, By.Spike, 45f, By.H, 200f, 50f, 240f, 0.91f at 0f, 0.45f at 0.48f, 0f at 0.94f),
                    glow(0.92f, -3f, 0.6f, By.InvSpike, 60f, By.H, 40f, 140f, 255f, 1f at 0f, 1f at 0.42f, 0f at 0.91f),
                    glow(RIDES, 1f, 21f, By.Spike, 15f, By.Spike2, 255f, 255f, 255f, 1f at 0f, 0.9f at 0.2f, 0.5f at 0.5f, 0f at 1f),
                    glow(RIDES, 0f, 42f, By.W, 40f, By.H, 255f, 255f, 255f, 0.3f at 0f, 0.12f at 0.25f, 0.03f at 0.55f, 0f at 0.8f),
                ),
                monoBloom = listOf(
                    glow(0.08f, -2f, 12f, By.Spike, 42f, By.H, 200f, 200f, 200f, 0.14f at 0f, 0.09f at 0.3f, 0f at 0.88f),
                    glow(0.22f, -4f, 10f, By.Spike2, 35f, By.H, 170f, 170f, 170f, 0.12f at 0f, 0.06f at 0.5f, 0f at 0.95f),
                    glow(0.36f, -3f, 14f, By.InvSpike, 38f, By.H, 200f, 200f, 200f, 0.14f at 0f, 0.098f at 0.4f, 0f at 0.9f),
                    glow(0.5f, -2f, 14f, By.Spike2, 28f, By.H, 180f, 180f, 180f, 0.0826f at 0f, 0.0284f at 0.55f, 0f at 0.96f),
                    glow(0.64f, -4f, 12f, By.InvSpike2, 40f, By.H, 190f, 190f, 190f, 0.14f at 0f, 0.098f at 0.35f, 0f at 0.89f),
                    glow(0.78f, -2f, 7f, By.Spike, 45f, By.H, 170f, 170f, 170f, 0.1274f at 0f, 0.0441f at 0.48f, 0f at 0.94f),
                    glow(0.92f, -3f, 10f, By.InvSpike, 32f, By.H, 185f, 185f, 185f, 0.14f at 0f, 0.098f at 0.42f, 0f at 0.91f),
                    glow(RIDES, 1f, 21f, By.Spike, 15f, By.Spike2, 255f, 255f, 255f, 0.5f at 0f, 0.45f at 0.2f, 0.25f at 0.5f, 0f at 1f),
                    glow(RIDES, 0f, 42f, By.W, 40f, By.H, 255f, 255f, 255f, 0.15f at 0f, 0.06f at 0.25f, 0.015f at 0.55f, 0f at 0.8f),
                ),
            )

            val Light = Theme(
                strokeOpacity = 0.16f, innerOpacity = 0.32f, bloomOpacity = 0.3f, saturation = 1.95f,
                shadow = floatArrayOf(0f, 0f, 0f, 0.14f),
                highlight = glow(RIDES, 2f, 35f, By.W, 28f, By.H, 0f, 0f, 0f, 0.6f at 0f, 0.25f at 0.35f, 0f at 0.7f),
                colorfulStroke = listOf(
                    dot(45f, 36f, 0f, 2f, 255f, 50f, 100f, 1f),
                    dot(35f, 32f, 65f, 0f, 40f, 140f, 255f, 1f),
                    dot(40f, 28f, -60f, 2f, 50f, 200f, 80f, 1f),
                    dot(35f, 34f, -90f, 0f, 180f, 40f, 240f, 1f),
                    dot(38f, 30f, 85f, -1f, 30f, 185f, 170f, 1f),
                    dot(50f, 24f, 35f, 1f, 100f, 70f, 255f, 1f),
                    dot(40f, 22f, -35f, 0f, 40f, 140f, 255f, 1f),
                    dot(35f, 28f, 110f, 1f, 255f, 120f, 40f, 1f),
                    dot(30f, 30f, -110f, -1f, 240f, 50f, 180f, 1f),
                ),
                monoStroke = listOf(
                    dot(45f, 36f, 0f, 2f, 100f, 100f, 100f, 1f),
                    dot(35f, 32f, 65f, 0f, 80f, 80f, 80f, 1f),
                    dot(40f, 28f, -60f, 2f, 90f, 90f, 90f, 1f),
                    dot(35f, 34f, -90f, 0f, 70f, 70f, 70f, 1f),
                    dot(38f, 30f, 85f, -1f, 85f, 85f, 85f, 1f),
                    dot(50f, 24f, 35f, 1f, 95f, 95f, 95f, 1f),
                    dot(40f, 22f, -35f, 0f, 75f, 75f, 75f, 1f),
                    dot(35f, 28f, 110f, 1f, 105f, 105f, 105f, 1f),
                    dot(30f, 30f, -110f, -1f, 65f, 65f, 65f, 1f),
                ),
                colorfulBloom = listOf(
                    glow(0.08f, -2f, 0.8f, By.Spike, 92f, By.H, 200f, 30f, 60f, 1f at 0f, 0.85f at 0.3f, 0f at 0.88f),
                    glow(0.22f, -4f, 10f, By.Spike2, 35f, By.H, 20f, 150f, 140f, 1f at 0f, 0.7f at 0.5f, 0f at 0.95f),
                    glow(0.36f, -3f, 2f, By.InvSpike, 72f, By.H, 80f, 50f, 200f, 1f at 0f, 0.8f at 0.4f, 0f at 0.9f),
                    glow(0.5f, -2f, 14f, By.Spike2, 28f, By.H, 210f, 130f, 0f, 0.7f at 0f, 0.46f at 0.55f, 0f at 0.96f),
                    glow(0.64f, -4f, 1.2f, By.InvSpike2, 85f, By.H, 30f, 160f, 70f, 1f at 0f, 0.82f at 0.35f, 0f at 0.89f),
                    glow(0.78f, -2f, 7f, By.Spike, 45f, By.H, 160f, 30f, 190f, 1f at 0f, 0.7f at 0.48f, 0f at 0.94f),
                    glow(0.92f, -3f, 1f, By.InvSpike, 60f, By.H, 30f, 100f, 200f, 1f at 0f, 0.78f at 0.42f, 0f at 0.91f),
                    glow(RIDES, 0f, 50f, By.W, 32f, By.H, 0f, 0f, 0f, 0.5f at 0f, 0.18f at 0.3f, 0.03f at 0.6f, 0f at 0.85f),
                ),
                monoBloom = listOf(
                    glow(0.08f, -2f, 12f, By.Spike, 42f, By.H, 80f, 80f, 80f, 0.14f at 0f, 0.11f at 0.3f, 0f at 0.88f),
                    glow(0.22f, -4f, 10f, By.Spike2, 35f, By.H, 120f, 120f, 120f, 0.12f at 0f, 0.09f at 0.5f, 0f at 0.95f),
                    glow(0.36f, -3f, 14f, By.InvSpike, 38f, By.H, 80f, 80f, 80f, 0.14f at 0f, 0.0784f at 0.4f, 0f at 0.9f),
                    glow(0.5f, -2f, 14f, By.Spike2, 28f, By.H, 100f, 100f, 100f, 0.098f at 0f, 0.0451f at 0.55f, 0f at 0.96f),
                    glow(0.64f, -4f, 12f, By.InvSpike2, 40f, By.H, 70f, 70f, 70f, 0.14f at 0f, 0.0804f at 0.35f, 0f at 0.89f),
                    glow(0.78f, -2f, 7f, By.Spike, 45f, By.H, 90f, 90f, 90f, 0.14f at 0f, 0.0686f at 0.48f, 0f at 0.94f),
                    glow(0.92f, -3f, 12f, By.InvSpike, 32f, By.H, 85f, 85f, 85f, 0.14f at 0f, 0.0764f at 0.42f, 0f at 0.91f),
                    glow(RIDES, 0f, 50f, By.W, 32f, By.H, 0f, 0f, 0f, 0.5f at 0f, 0.18f at 0.3f, 0.03f at 0.6f, 0f at 0.85f),
                ),
            )
        }
    }

    /** `palettes.lineInner`: the stroke's blobs again, softer, for the glow just inside the edge. One set for both themes. */
    private val colorfulInner = listOf(
        dot(33f, 30f, 0f, 0f, 255f, 50f, 100f, 0.48f),
        dot(24f, 26f, 39f, -3f, 40f, 180f, 220f, 0.42f),
        dot(27f, 24f, -36f, 0f, 50f, 200f, 80f, 0.48f),
        dot(23f, 28f, -54f, -2f, 180f, 40f, 240f, 0.42f),
        dot(24f, 24f, 51f, -1f, 255f, 160f, 30f, 0.5f),
        dot(30f, 20f, 21f, 0f, 100f, 70f, 255f, 0.45f),
        dot(25f, 18f, -21f, -2f, 40f, 140f, 255f, 0.4f),
        dot(21f, 24f, 66f, 0f, 240f, 50f, 180f, 0.45f),
        dot(18f, 26f, -66f, -1f, 30f, 185f, 170f, 0.52f),
    )

    private val monoInner = listOf(
        dot(33f, 30f, 0f, 0f, 200f, 200f, 200f, 0.48f),
        dot(24f, 26f, 39f, -3f, 170f, 170f, 170f, 0.42f),
        dot(27f, 24f, -36f, 0f, 155f, 155f, 155f, 0.48f),
        dot(23f, 28f, -54f, -2f, 185f, 185f, 185f, 0.42f),
        dot(24f, 24f, 51f, -1f, 165f, 165f, 165f, 0.5f),
        dot(30f, 20f, 21f, 0f, 180f, 180f, 180f, 0.45f),
        dot(25f, 18f, -21f, -2f, 160f, 160f, 160f, 0.4f),
        dot(21f, 24f, 66f, 0f, 175f, 175f, 175f, 0.45f),
        dot(18f, 26f, -66f, -1f, 190f, 190f, 190f, 0.52f),
    )

    /** CSS `ease-in-out`, cubic-bezier(0.42, 0, 0.58, 1): the curve's y at progress [x]. */
    private fun easeInOut(x: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        var lo = 0f
        var hi = 1f
        var t = x
        repeat(12) {
            val mt = 1 - t
            if (3 * mt * mt * t * 0.42f + 3 * mt * t * t * 0.58f + t * t * t < x) lo = t else hi = t
            t = (lo + hi) / 2
        }
        return 3 * (1 - t) * t * t + t * t * t
    }

    /** A CSS keyframe table at [t] seconds into a [period]-second loop, each segment linear or eased. */
    private fun keyframes(table: FloatArray, t: Float, period: Float, eased: Boolean): Float {
        val pct = (t / period % 1f) * 100
        for (i in 2 until table.size step 2) {
            if (pct <= table[i]) {
                val f = (pct - table[i - 2]) / (table[i] - table[i - 2])
                return table[i - 1] + (table[i + 1] - table[i - 1]) * if (eased) easeInOut(f) else f
            }
        }
        return table[table.size - 1]
    }

    /** The web's hue sway: -range at 0 %, +range at 50 %, back at 100 %, ease-in-out each way. */
    private fun hueSway(t: Float, range: Float, period: Float): Float {
        val p = t / period % 1f
        val f = if (p < 0.5f) easeInOut(p * 2) else 1 - easeInOut(p * 2 - 1)
        return -range + 2 * range * f
    }

    class Beam(private val frame: BeamFrame) {
        private val theme = if (frame.dark) Theme.Dark else Theme.Light
        private val stroke = if (frame.mono) theme.monoStroke else theme.colorfulStroke
        private val inner = if (frame.mono) monoInner else colorfulInner
        private val bloom = if (frame.mono) theme.monoBloom else theme.colorfulBloom
        val bloomBlur = if (frame.mono) MONO_BLOOM_BLUR else BLOOM_BLUR

        /**
         * Mono's inner greys (155-200) are the same in both themes and vanish on a white screen, so light mode
         * draws them as the matching dark greys, as the pulse does. Its stroke and bloom greys are dark in
         * light mode already. Colorful keeps its colours.
         */
        private val invertInner = frame.mono && !frame.dark

        private val shaders = LineLayer.entries.associateWith { RuntimeShader(LineShader.LAYER) }
        private val blobs = FloatArray(BeamShader.MAX_BLOBS * BeamShader.BLOB_FLOATS)
        private val window = FloatArray(6)
        private val matrix = FloatArray(9)

        // The animated values, refreshed for each draw.
        private var x = 0f
        private var w = 1f
        private var h = 1f
        private var spike = 1f
        private var spike2 = 1f
        private var edge = 0f

        private fun by(m: By) = when (m) {
            By.Spike -> spike
            By.Spike2 -> spike2
            By.InvSpike -> 2 - spike
            By.InvSpike2 -> 2 - spike2
            By.H -> h
            By.W -> w
        }

        fun draw(scope: DrawScope, layer: LineLayer) = with(scope) {
            val t = if (frame.still) STILL_SECONDS else frame.seconds()
            x = keyframes(TRAVEL_X, t, DURATION, eased = false)
            w = keyframes(TRAVEL_W, t, DURATION, eased = false)
            edge = keyframes(EDGE_FADE, t, DURATION, eased = false)
            h = keyframes(BREATHE, t, BREATHE_PERIOD, eased = true)
            spike = keyframes(SPIKE, t, SPIKE_PERIOD, eased = true)
            spike2 = keyframes(SPIKE2, t, SPIKE2_PERIOD, eased = true)
            val opacity = frame.fade() * edge * GAIN * when (layer) {
                LineLayer.Inner -> theme.innerOpacity
                LineLayer.Stroke -> theme.strokeOpacity
                LineLayer.Bloom -> theme.bloomOpacity
            }
            if (opacity <= 0f) return@with

            val d = density
            val bx = x * size.width
            val bottom = size.height
            var n = 0
            when (layer) {
                LineLayer.Stroke -> {
                    put(n++, theme.highlight, bx, size.width, bottom, d)
                    stroke.forEach { put(n++, it, bx, bottom + it.dy * d, invert = false, d) }
                }
                // The inner blobs all sit on or just above the edge, whichever way the palette signs them.
                LineLayer.Inner -> inner.forEach { put(n++, it, bx, bottom - abs(it.dy) * d, invertInner, d) }
                LineLayer.Bloom -> bloom.forEach { put(n++, it, bx, size.width, bottom, d) }
            }

            val win = if (layer == LineLayer.Bloom) BLOOM_WINDOW else BEAM_WINDOW
            window[0] = bx; window[1] = bottom
            window[2] = win[0] * w * d; window[3] = win[1] * h * d
            window[4] = win[2]; window[5] = win[3]

            val shader = shaders.getValue(layer)
            shader.setFloatUniform("uSize", size.width, size.height)
            shader.setFloatUniform("uRadius", frame.cornerPx)
            shader.setFloatUniform("uBorderWidth", BORDER_WIDTH.toPx())
            shader.setFloatUniform("uGeomKind", if (layer == LineLayer.Stroke) BeamShader.RING else BeamShader.FILL)
            shader.setFloatUniform("uEdgeMaskPx", if (layer == LineLayer.Inner) EDGE_MASK.toPx() else 0f)
            shader.setFloatUniform("uWindow", window)
            val s = theme.shadow
            shader.setFloatUniform("uShadow", s[0], s[1], s[2], if (layer == LineLayer.Inner) s[3] else 0f)
            shader.setFloatUniform("uShadowSpread", SHADOW_SPREAD.toPx())
            shader.setFloatUniform("uShadowSigma", SHADOW_BLUR.toPx() / 2) // a CSS shadow's blur is twice its sigma
            shader.setFloatUniform("uBlobs", blobs)
            shader.setFloatUniform("uBlobCount", n.toFloat())
            if (frame.mono) {
                // Mono forces static colours, and the web then drops the line's filter altogether:
                // no hue sway, brightness or saturation.
                matrix.fill(0f); matrix[0] = 1f; matrix[4] = 1f; matrix[8] = 1f
            } else if (layer == LineLayer.Bloom) {
                filterMatrix(hueSway(t, BLOOM_HUE_RANGE, BLOOM_HUE_PERIOD), BRIGHTNESS, theme.saturation, matrix)
            } else {
                filterMatrix(hueSway(t, HUE_RANGE, HUE_PERIOD), BRIGHTNESS, theme.saturation, matrix)
            }
            shader.setFloatUniform("uCM", matrix)
            shader.setFloatUniform("uOpacity", opacity)
            drawRect(ShaderBrush(shader))
        }

        /** A palette blob, scaled by the travel's width and the breathing height, centred at ([bx] + its offset, [cy]). */
        private fun put(n: Int, dot: Dot, bx: Float, cy: Float, invert: Boolean, d: Float) {
            val o = n * BeamShader.BLOB_FLOATS
            blobs[o] = dot.w * w * d
            blobs[o + 1] = dot.h * h * d
            blobs[o + 2] = bx + dot.dx * d
            blobs[o + 3] = cy
            blobs[o + 4] = (if (invert) 255f - dot.r else dot.r) / 255f
            blobs[o + 5] = (if (invert) 255f - dot.g else dot.g) / 255f
            blobs[o + 6] = (if (invert) 255f - dot.b else dot.b) / 255f
            // A plain `colour → transparent` gradient, split in thirds.
            blobs[o + 7] = dot.a
            blobs[o + 8] = 1f / 3; blobs[o + 9] = dot.a * 2 / 3
            blobs[o + 10] = 2f / 3; blobs[o + 11] = dot.a / 3
            blobs[o + 12] = 1f; blobs[o + 13] = 0f
        }

        /** A blob with stops: on the beam or at its own fraction of the width, [Glow.dy] below the [bottom] edge. */
        private fun put(n: Int, glow: Glow, bx: Float, width: Float, bottom: Float, d: Float) {
            val o = n * BeamShader.BLOB_FLOATS
            blobs[o] = glow.w * by(glow.wBy) * d
            blobs[o + 1] = glow.h * by(glow.hBy) * d
            blobs[o + 2] = if (glow.x == RIDES) bx else glow.x * width
            blobs[o + 3] = bottom + glow.dy * d
            blobs[o + 4] = glow.r / 255f
            blobs[o + 5] = glow.g / 255f
            blobs[o + 6] = glow.b / 255f
            glow.falloff.copyInto(blobs, o + 7)
            blobs[o + 13] = 0f
        }
    }
}
