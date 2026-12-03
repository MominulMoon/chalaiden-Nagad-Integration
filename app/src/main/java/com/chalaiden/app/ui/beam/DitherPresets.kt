/*
 * Ported from border-beam's dither look, src/dither/presets.ts and src/dither/engine.ts
 * (https://github.com/Jakubantalik/Libraries.dev, packages/border-beam), Copyright (c) 2026 Jakub Antalik,
 * MIT License. The full licence ships in assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

/** Which light the dither samples: md's travelling beam, the line's sweep, or the breathing pulse. */
internal enum class DitherKind { Rotate, Line, Pulse }

/** The faint grid of small pixels where the light is not on: none, only near the light, or the whole band. */
internal enum class DitherGhost { Off, Near, All }

/**
 * A type's dither look: the engine's `DEFAULTS` with the type's calm preset over them, the same names
 * and units (px are dp here). Only what the inner region, the calm mood and no pointer read is kept.
 */
internal data class DitherOptions(
    val kind: DitherKind,
    val strength: Float = 1f,
    val opacity: Float = 1f,
    /** Pixel pitch, × [DitherGeometry.CELL]. */
    val pixelSize: Float = 0.8f,
    val fill: Float = 0.77f,
    val density: Float = 1f,
    val levels: Int = 6,
    val whiten: Float = 1f,
    val duration: Float = 1.96f,
    val speed: Float = 1f,
    val depth: Float = 28f,
    val stroke: Float = 0.85f,
    val wash: Float = 0.7f,
    val edgeWidth: Float = 1.25f,
    val falloff: Float = 1f,
    val head: Float = 0.9f,
    val lean: Float = 0f,
    val arc: Float = 1f,
    val headSize: Float = 1f,
    val glowHeight: Float = 1f,
    val rayHeight: Float = 1f,
    val spread: Float = 1.5f,
    val blobSoftness: Float = 1f,
    val swing: Float = 1f,
    val wander: Float = 1f,
    val bloom: Float = 1f,
    val hide: Float = 1f,
    val unequal: Float = 0f,
    val track: Float = 0f,
    val ghost: DitherGhost = DitherGhost.Near,
    val ghostAlpha: Float = 0.16f,
    val ghostSize: Float = 0.42f,
    val halo: Float = 0.6f,
    val haloBlur: Float = 1f,
    val haloSaturate: Float = 1.3f,
    val dust: Float = 0f,
    val dustDrift: Float = 0f,
    val dustAmount: Float = 1f,
    val dustScatter: Float = 0.6f,
    val dustSize: Float = 0.8f,
    val hueRange: Float = 30f,
    val brightness: Float = 1.3f,
    val saturation: Float = 1.2f,
    /**
     * Not the library's: × [strength], so more of the dither lights. Each preset was tuned on a small
     * element; round a whole screen the same light reads as a thin rim. Unchecked on a phone yet: tune here.
     */
    val strengthGain: Float = 1f,
    /** Not the library's: × [halo]. Past 1 the halo is drawn again on top, additively, as the web does for halo > 1. */
    val haloGain: Float = 1f,
)

internal object DitherPresets {
    /** md, the edge lenses: inner rotate along the border, each colour its own lens. */
    private val Md = DitherOptions(
        DitherKind.Rotate, pixelSize = 0.7f, whiten = 1.3f, duration = 2.8f, depth = 71f, stroke = 1.15f, wash = 0.35f,
        edgeWidth = 1.8f, lean = 0.51f, arc = 0.58f, unequal = 1f, track = 1f, ghost = DitherGhost.All, ghostAlpha = 0f,
        halo = 0.8f, dust = 1.45f, brightness = 1.45f,
        // The lenses keep to a track a few cells deep by design; the halo carries them into the screen.
        strengthGain = 1.25f, haloGain = 1.5f,
    )

    /** The line: a glow sweeping the bottom edge, rays rising, a white dot at its foot. */
    private val Line = DitherOptions(
        DitherKind.Line, strength = 1.5f, opacity = 0.86f, pixelSize = 0.9f, fill = 0.53f, duration = 3.1f, depth = 69f,
        stroke = 0.9f, wash = 0.65f, edgeWidth = 1.3f, arc = 0.46f, headSize = 0.65f, glowHeight = 0.3f, rayHeight = 0.6f,
        bloom = 1.05f, halo = 1f, dust = 0.85f, dustSize = 0.7f, brightness = 1.35f,
        strengthGain = 1.2f, haloGain = 1.5f,
    )

    /** pulse-inner: the exhale (pulse-outside's calm look) breathing inside the border, its dust drifting inward. */
    private val PulseInner = DitherOptions(
        DitherKind.Pulse, strength = 1f, pixelSize = 1f, fill = 0.5f, whiten = 0.45f, duration = 2.6f, speed = 0.9f,
        depth = 20f, stroke = 0.9f, wash = 0.8f, edgeWidth = 0.75f, falloff = 2.6f, head = 1.05f, headSize = 1.6f,
        spread = 2f, blobSoftness = 1.05f, swing = 1.2f, wander = 1.3f, hide = 0.2f, unequal = 1f, ghostSize = 0.23f,
        halo = 0.95f, dust = 2f, dustDrift = -10f, dustAmount = 2f, dustScatter = 1.4f, hueRange = 4f,
        brightness = 1.65f, saturation = 1.1f,
        // Its light falls off hard (falloff 2.6) within 20 dp: lit more, it reaches a few cells further in.
        strengthGain = 1.5f, haloGain = 1.5f,
    )

    fun of(type: BeamType): DitherOptions = when (type) {
        BeamType.Rotate -> Md
        BeamType.Line -> Line
        BeamType.PulseInner -> PulseInner
    }
}

/** border-beam's geometry as the dither engine reads it (engine.ts, from ../styles.ts). */
internal object DitherGeometry {
    /** Cell pitch at pixel size 1, dp (voice's DITHER_CELL). */
    const val CELL = 3.2f

    /** How bright a cell must be lit to leave dust. */
    const val DUST_MIN_V = 0.3f

    /** Rotate: the deepest lens, × the edge's width. */
    const val LENS_DEPTH = 1.7f

    /** Pulse: how far its hue sways either side, degrees. */
    const val PULSE_HUE_SWAY = 22f

    /** The 4×4 ordered dither's thresholds. */
    val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5).map { (it + 0.5f) / 16f }.toFloatArray()

    /** The nine palette blobs: centre (fraction of the box) and radii, dp. */
    val RING = arrayOf(
        floatArrayOf(0.33f, -0.074f, 70f, 40f), floatArrayOf(0.12f, -0.05f, 60f, 35f),
        floatArrayOf(0.021f, 0.683f, 40f, 70f), floatArrayOf(0.021f, 0.683f, 20f, 35f),
        floatArrayOf(0.744f, 1f, 180f, 32f), floatArrayOf(0.55f, 1f, 85f, 26f),
        floatArrayOf(0.939f, 0f, 74f, 32f), floatArrayOf(1f, 0.271f, 26f, 42f),
        floatArrayOf(1f, 0.271f, 52f, 48f),
    )

    val COLORFUL = arrayOf(
        floatArrayOf(255f, 50f, 100f), floatArrayOf(40f, 140f, 255f), floatArrayOf(50f, 200f, 80f),
        floatArrayOf(30f, 185f, 170f), floatArrayOf(100f, 70f, 255f), floatArrayOf(40f, 140f, 255f),
        floatArrayOf(255f, 120f, 40f), floatArrayOf(240f, 50f, 180f), floatArrayOf(180f, 40f, 240f),
    )

    val MONO = floatArrayOf(180f, 140f, 160f, 130f, 170f, 150f, 190f, 145f, 165f).map { floatArrayOf(it, it, it) }.toTypedArray()

    /** Quadrants of the pulse's opacity oscillators. */
    const val TL = 0
    const val TR = 1
    const val BL = 2
    const val BR = 3

    /** Each ring blob's breathing region (1-3) and quadrant (PULSE_RING_MAP). */
    val RING_MAP = arrayOf(
        intArrayOf(1, TL), intArrayOf(2, TL), intArrayOf(3, BL), intArrayOf(1, BL), intArrayOf(2, BR),
        intArrayOf(3, BR), intArrayOf(1, TR), intArrayOf(2, TR), intArrayOf(3, TR),
    )

    /** pulse-inner's ring sizes (PULSE_INNER_SIZES). */
    val INNER_SIZES = arrayOf(
        floatArrayOf(65f, 35f), floatArrayOf(55f, 30f), floatArrayOf(35f, 65f), floatArrayOf(15f, 30f), floatArrayOf(173f, 28f),
        floatArrayOf(80f, 22f), floatArrayOf(69f, 28f), floatArrayOf(22f, 38f), floatArrayOf(47f, 44f),
    )

    // Stop tables below are flattened (stop, value) pairs.

    /** md's conic stops: the window that lets the beam through, and its white head. */
    val WINDOW = floatArrayOf(0f, 0f, 0.3f, 0f, 0.36f, 0.1f, 0.44f, 0.35f, 0.52f, 1f, 0.8f, 1f, 0.86f, 0.35f, 0.92f, 0.1f, 0.95f, 0f, 1f, 0f)
    val HEAD = floatArrayOf(
        0f, 0f, 0.54f, 0f, 0.57f, 0.1f, 0.6f, 0.3f, 0.63f, 0.6f, 0.66f, 0.75f, 0.69f, 0.6f, 0.72f, 0.3f, 0.75f, 0.1f,
        0.78f, 0f, 1f, 0f,
    )

    /** The line's colour blobs round the glow's centre: palette colour, w, h, x offset, y offset (lineColorPalettes). */
    val LINE_BLOBS = arrayOf(
        floatArrayOf(0f, 36f, 36f, 0f, 2f), floatArrayOf(5f, 30f, 32f, 39f, 0f), floatArrayOf(2f, 33f, 28f, -36f, 2f),
        floatArrayOf(8f, 29f, 34f, -54f, 0f), floatArrayOf(6f, 27f, 30f, 51f, -1f), floatArrayOf(4f, 36f, 24f, 21f, 1f),
        floatArrayOf(1f, 30f, 22f, -21f, 0f), floatArrayOf(7f, 25f, 28f, 66f, 1f), floatArrayOf(3f, 23f, 30f, -66f, -1f),
    )

    /** The bloom's rays: x (share of the width), half-width, height, palette colour, clock (1, 2, or −: 2 − it). */
    val LINE_RAYS = arrayOf(
        floatArrayOf(0.08f, 0.8f, 92f, 0f, 1f), floatArrayOf(0.22f, 10f, 35f, 3f, 2f), floatArrayOf(0.36f, 2f, 72f, 4f, -1f),
        floatArrayOf(0.5f, 14f, 28f, 6f, 2f), floatArrayOf(0.64f, 1.2f, 85f, 2f, -2f), floatArrayOf(0.78f, 7f, 45f, 8f, 1f),
        floatArrayOf(0.92f, 0.6f, 60f, 1f, -1f),
    )

    val LINE_X = floatArrayOf(0f, 0.06f, 0.1f, 0.15f, 0.2f, 0.25f, 0.3f, 0.35f, 0.4f, 0.44f, 0.5f, 0.5f, 0.6f, 0.56f, 0.7f, 0.65f, 0.8f, 0.75f, 0.9f, 0.85f, 1f, 0.94f)
    val LINE_W = floatArrayOf(0f, 0.5f, 0.1f, 0.8f, 0.2f, 1.1f, 0.3f, 1.3f, 0.4f, 1.45f, 0.5f, 1.5f, 0.6f, 1.45f, 0.7f, 1.3f, 0.8f, 1.1f, 0.9f, 0.8f, 1f, 0.5f)
    val LINE_EDGE = floatArrayOf(0f, 0f, 0.125f, 0f, 0.325f, 1f, 0.675f, 1f, 0.875f, 0f, 1f, 0f)
    val LINE_H = floatArrayOf(0f, 0.8f, 0.25f, 1.25f, 0.55f, 0.85f, 0.8f, 1.3f, 1f, 0.8f)
    val LINE_SPIKE = floatArrayOf(0f, 0.8f, 0.25f, 1.3f, 0.5f, 0.9f, 0.75f, 1.4f, 1f, 0.8f)
    val LINE_SPIKE2 = floatArrayOf(0f, 1.2f, 0.25f, 0.7f, 0.5f, 1.4f, 0.75f, 0.8f, 1f, 1.2f)
    val LINE_MASK = floatArrayOf(0f, 1f, 0.45f, 0.5f, 1f, 0f)
    val LINE_BLOOM_MASK = floatArrayOf(0f, 1f, 0.35f, 0.5f, 1f, 0f)
    val LINE_DOT = floatArrayOf(0f, 1f, 0.2f, 0.9f, 0.5f, 0.5f, 1f, 0f)
    val LINE_AMB = floatArrayOf(0f, 0.3f, 0.25f, 0.12f, 0.55f, 0.03f, 0.8f, 0f)
    val LINE_HI = floatArrayOf(0f, 1f, 0.3f, 0.32f, 0.65f, 0f)

    /** The line's highest reach above the bottom edge at height 1, dp: the bloom mask's 110 × LINE_H's peak 1.3. */
    const val LINE_REACH = 110f * 1.3f

    /** Linear between a table's stops. */
    fun stops(table: FloatArray, f: Float): Float {
        var i = 2
        while (i < table.size) {
            if (f <= table[i]) {
                val f0 = table[i - 2]
                val v0 = table[i - 1]
                return v0 + (table[i + 1] - v0) * (f - f0) / maxOf(1e-6f, table[i] - f0)
            }
            i += 2
        }
        return 0f
    }

    /** A radial gradient's stops as a function of its normalised distance. */
    fun ramp(table: FloatArray, d: Float): Float = if (d >= table[table.size - 2]) 0f else stops(table, d)

    /** The window with its tail pulled in toward the head (`lean`, 0-1). */
    fun leanWindow(lean: Float): FloatArray {
        if (lean <= 0f) return WINDOW
        val out = WINDOW.copyOf()
        for (i in out.indices step 2) {
            val f = out[i]
            if (f > 0f && f < 0.6f) out[i] = f + (0.6f - f) * 0.72f * lean
            else if (f > 0.8f && f < 1f) out[i] = 0.8f + (f - 0.8f) * (1 - 0.45f * lean) // the front sharpens a little too
        }
        return out
    }

    /** A fixed 0-1 value per cell, so a cell's choices hold from frame to frame. */
    fun hash(c: Int, r: Int): Float {
        var h = (c * 0x27d4eb2d) xor (r * 0x165667b1)
        h = (h xor (h ushr 15)) * 0x85ebca6b.toInt()
        h = h xor (h ushr 13)
        return ((h.toLong() and 0xffffffffL).toDouble() / 4294967296.0).toFloat()
    }
}
