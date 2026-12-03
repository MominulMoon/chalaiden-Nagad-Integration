/*
 * Ported from border-beam's dither look, src/dither/engine.ts (https://github.com/Jakubantalik/Libraries.dev,
 * packages/border-beam), Copyright (c) 2026 Jakub Antalik, MIT License. The full licence ships in
 * assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.chalaiden.app.ui.beam.DitherGeometry.BAYER
import com.chalaiden.app.ui.beam.DitherGeometry.CELL
import com.chalaiden.app.ui.beam.DitherGeometry.HEAD
import com.chalaiden.app.ui.beam.DitherGeometry.INNER_SIZES
import com.chalaiden.app.ui.beam.DitherGeometry.LENS_DEPTH
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_AMB
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_BLOBS
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_BLOOM_MASK
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_DOT
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_EDGE
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_H
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_HI
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_MASK
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_RAYS
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_SPIKE
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_SPIKE2
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_W
import com.chalaiden.app.ui.beam.DitherGeometry.LINE_X
import com.chalaiden.app.ui.beam.DitherGeometry.RING
import com.chalaiden.app.ui.beam.DitherGeometry.RING_MAP
import com.chalaiden.app.ui.beam.DitherGeometry.hash
import com.chalaiden.app.ui.beam.DitherGeometry.ramp
import com.chalaiden.app.ui.beam.DitherGeometry.stops
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAU = (PI * 2).toFloat()

/** Dust specks' alpha, cut to this many steps so specks batch by colour. */
private const val DUST_STEPS = 16

private fun clamp01(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v

/** One colour's squares for a frame, as drawPoints takes them: x, y, x, y, … in px. */
private class Points {
    var xy = FloatArray(256)
    var n = 0

    fun add(x: Float, y: Float) {
        if (n + 2 > xy.size) xy = xy.copyOf(xy.size * 2)
        xy[n++] = x
        xy[n++] = y
    }
}

/**
 * The dither engine for one type, theme and colour variant: the grid round the screen's edge, each cell's
 * light per frame, and its dust. A frame is worked out once (on whichever layer draws first) and drawn by
 * both: the pixels, and the halo under them.
 *
 * Every cell is drawn as an axis-aligned square with drawPoints, batched by its colour, which is cut to
 * [DitherOptions.levels] per channel, so a frame is a few dozen draw calls. Only cells within the light's
 * reach of the edge are visited: on a phone that is a band a few thousand cells strong.
 *
 * Units: the web's CSS px are dp. The pitch is rounded to whole device pixels (not the library's: its
 * 3.2 × pixel size dp is 7.84 px on a 3.5 density screen, rounded to 8) so every square is the same
 * size and the grid stays crisp, without anti-aliasing.
 */
internal class DitherEngine(private val o: DitherOptions, private val frame: BeamFrame) {
    private val dark = frame.dark
    private val rotate = o.kind == DitherKind.Rotate
    private val line = o.kind == DitherKind.Line
    private val pulse = o.kind == DitherKind.Pulse
    private val strength = o.strength * o.strengthGain

    /**
     * Mono's light greys vanish on a white screen, so light mode draws them as the same dark greys
     * (255 − v), as the glow pulse does. Colorful keeps its colours.
     */
    private val pal: Array<FloatArray> = (if (frame.mono) DitherGeometry.MONO else DitherGeometry.COLORFUL)
        .map { c -> FloatArray(3) { k -> if (frame.mono && !dark) 255f - c[k] else c[k] } }.toTypedArray()
    private val window = DitherGeometry.leanWindow(o.lean)
    private val lv = max(2, o.levels)
    private val q = lv - 1
    private val lv3 = lv * lv * lv

    /** Each colour key's 0xRRGGBB. */
    private val keyRgb = IntArray(lv3) { key ->
        fun k(u: Int) = (u.toFloat() / q * 255f).roundToInt()
        (k(key / (lv * lv)) shl 16) or (k((key / lv) % lv) shl 8) or k(key % lv)
    }
    private val litPts = arrayOfNulls<Points>(lv3)
    private val ghostPts = arrayOfNulls<Points>(lv3)
    private val dustPts = arrayOfNulls<Points>(lv3 * DUST_STEPS)
    private val paint by lazy(LazyThreadSafetyMode.NONE) {
        Paint().apply {
            isAntiAlias = false
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
        }
    }

    /** The halo's strength (the web's `halo`), past 1 drawn again additively. */
    private val haloK = o.halo * o.haloGain

    /** The halo layer's opacity, as the web sets it on the halo canvas. */
    val haloAlpha = min(1f, haloK) * min(1f, strength) * clamp01(o.opacity) * (if (dark) 1f else 0.55f)

    // ── Layout ──────────────────────────────────────────────────────────

    private var wPx = 0
    private var hPx = 0
    private var density = 0f
    private var cellPx = 1
    private var cell = 1f
    private var x0Px = 0
    private var y0Px = 0
    private var w = 0f
    private var h = 0f
    private var radius = 0f
    private var count = 0

    /** Square sizes, px, and the offset from a cell's left edge to a square's centre. */
    private var litPx = 1
    private var ghostPx = 1
    private var dustPx = 1
    private var trackNow = 0f

    // Per visited cell: its grid place, centre (dp), signed distance from the border, distance from the
    // border line, outward normal, conic angle, base colour, the ring's presence and lens bumps.
    private var col = IntArray(0)
    private var row = IntArray(0)
    private var cx = FloatArray(0)
    private var cy = FloatArray(0)
    private var sd = FloatArray(0)
    private var ed = FloatArray(0)
    private var nx = FloatArray(0)
    private var ny = FloatArray(0)
    private var ang = FloatArray(0)
    private var base = FloatArray(0)
    private var hasIn = FloatArray(0)
    private var hasE = FloatArray(0)
    private var bump = FloatArray(0)
    private var bumpB = FloatArray(0)

    // Dust: each cell's charge and colour key, and its own fixed draws (threshold, drift and scatter).
    private var dust = FloatArray(0)
    private var dustKey = IntArray(0)
    private var dustTh = FloatArray(0)
    private var dustJit = FloatArray(0)
    private var dustSx = FloatArray(0)
    private var dustSy = FloatArray(0)
    private var dustAny = false

    /** Lays the grid out over the screen, with each cell's fixed facts (engine.ts layout(), inner region). */
    private fun layout(widthPx: Int, heightPx: Int, dens: Float) {
        wPx = widthPx
        hPx = heightPx
        density = dens
        cellPx = max(1, (CELL * o.pixelSize * dens).roundToInt())
        cell = cellPx / dens
        w = widthPx / dens
        h = heightPx / dens
        radius = min(frame.cornerPx / dens, min(w, h) / 2)
        val cols = ceil(widthPx.toFloat() / cellPx).toInt()
        val rows = ceil(heightPx.toFloat() / cellPx).toInt()
        x0Px = (widthPx - cols * cellPx) / 2
        y0Px = (heightPx - rows * cellPx) / 2

        val size = max(1f, cell * o.fill)
        litPx = max(1, (size * dens).roundToInt())
        ghostPx = max(1, (size * o.ghostSize * dens).roundToInt())
        dustPx = max(1, (max(0.8f, size * o.dustSize) * dens).roundToInt())

        // The cells worth visiting: within the light's reach of the border.
        val track = if (o.track > 0) max(o.track, o.edgeWidth + 0.75f) * cell else 0f
        val lens = if (rotate) cell * max(max(0.2f, o.edgeWidth), if (track > 0) o.track - 0.75f else 0f) * LENS_DEPTH else 0f
        val reach = max(max(o.depth, o.edgeWidth * cell), max(track, lens)) + cell * 2
        trackNow = track
        // With a track, cells past it and past the lenses never draw (the web lays them out and skips them
        // every frame); the line lights nothing above its reach from the bottom edge. Neither is laid out.
        val band = if (track > 0) max(track, lens) else Float.MAX_VALUE
        val lineTop = if (line) h - DitherGeometry.LINE_REACH * max(o.glowHeight, o.rayHeight) - cell * 2 else -Float.MAX_VALUE

        val ccx = w / 2
        val ccy = h / 2
        val hx = w / 2 - radius
        val hy = h / 2 - radius
        fun centreX(c: Int) = (x0Px + (c + 0.5f) * cellPx) / dens
        fun centreY(r: Int) = (y0Px + (r + 0.5f) * cellPx) / dens
        fun sdf(ex: Float, ey: Float): Float {
            val qx = abs(ex - ccx) - hx
            val qy = abs(ey - ccy) - hy
            val ox = max(qx, 0f)
            val oy = max(qy, 0f)
            return sqrt(ox * ox + oy * oy) + min(max(qx, qy), 0f) - radius
        }
        fun keep(ex: Float, ey: Float): Boolean {
            if (ey < lineTop) return false
            val s = sdf(ex, ey)
            return -s < reach && -s <= band && s < cell * 0.4f
        }

        var n = 0
        for (r in 0 until rows) for (c in 0 until cols) if (keep(centreX(c), centreY(r))) n++
        count = n
        col = IntArray(n); row = IntArray(n); cx = FloatArray(n); cy = FloatArray(n)
        sd = FloatArray(n); ed = FloatArray(n); nx = FloatArray(n); ny = FloatArray(n); ang = FloatArray(n)
        base = FloatArray(n * 3); hasIn = FloatArray(n); hasE = FloatArray(n); bump = FloatArray(n); bumpB = FloatArray(n)
        dust = FloatArray(n); dustKey = IntArray(n); dustTh = FloatArray(n); dustJit = FloatArray(n)
        dustSx = FloatArray(n); dustSy = FloatArray(n)
        dustAny = false

        // Blob radii stretched to the screen, as the library scales them to its element (vw / 350,
        // vh / 140), but without its cap of 4: a phone is 5.7 cards tall, and capped the side lenses lit
        // only part of the sides. Not the library's: its `has` radii are unscaled (they match on its card).
        val sx = max(0.35f, w / 350f)
        val sy = max(0.35f, h / 140f)
        var deepV = 1f
        var deepH = 1f
        for (b in RING) {
            if (b[1] <= 0.05f || b[1] >= 0.95f) deepV = max(deepV, b[3] * sy) else deepH = max(deepH, b[2] * sx)
        }
        val amount = max(0.2f, o.dustAmount)
        var j = 0
        for (r in 0 until rows) for (c in 0 until cols) {
            val ex = centreX(c)
            val ey = centreY(r)
            if (!keep(ex, ey)) continue
            val dx = ex - ccx
            val dy = ey - ccy
            val qx = abs(dx) - hx
            val qy = abs(dy) - hy
            val ox = max(qx, 0f)
            val oy = max(qy, 0f)
            val len = sqrt(ox * ox + oy * oy)
            val s = len + min(max(qx, qy), 0f) - radius
            col[j] = c; row[j] = r; cx[j] = ex; cy[j] = ey
            sd[j] = s
            ed[j] = abs(s)
            if (len > 0f) {
                nx[j] = ox / len * sign(dx)
                ny[j] = oy / len * sign(dy)
            } else if (qx > qy) nx[j] = sign(dx) else ny[j] = sign(dy)
            // CSS conic angle: clockwise from the top, as a fraction of a turn.
            ang[j] = ((atan2(dx, -dy) / TAU) + 1f) % 1f
            // The cell's colour: every blob pulls on it, nearest hardest; its presence is how far inside a
            // blob it sits; its lens bump how deep the blob over its border point reaches in.
            var wr = 0f; var wg = 0f; var wb = 0f; var ws = 0f
            var keepIn = 1f; var keepE = 1f; var bp = 0f; var bpB = 0f
            val ebx = ex - nx[j] * s
            val eby = ey - ny[j] * s
            for (i in RING.indices) {
                val (px, py, bw, bh) = RING[i]
                val bx = ex - px * w
                val by = ey - py * h
                val u = bx / (bw * sx * 1.4f)
                val v = by / (bh * sy * 1.4f)
                val wt = exp(-2.2f * (u * u + v * v))
                wr += pal[i][0] * wt; wg += pal[i][1] * wt; wb += pal[i][2] * wt; ws += wt
                val iu = bx / (bw * sx * 0.9f)
                val iv = by / (bh * sy * 0.9f)
                keepIn *= 1 - clamp01(1 - sqrt(iu * iu + iv * iv))
                val eu = (ebx - px * w) / (bw * sx)
                val ev = (eby - py * h) / (bh * sy)
                keepE *= 1 - clamp01(1 - sqrt(eu * eu + ev * ev))
                val tb = py <= 0.05f || py >= 0.95f
                val gb = exp(-3.2f * (eu * eu + ev * ev))
                val g = gb * (if (tb) bh * sy / deepV else bw * sx / deepH)
                if (g > bp) bp = g
                if (gb > bpB) bpB = gb
            }
            ws = max(1e-6f, ws)
            base[j * 3] = wr / ws / 255f
            base[j * 3 + 1] = wg / ws / 255f
            base[j * 3 + 2] = wb / ws / 255f
            hasIn[j] = 1 - keepIn
            hasE[j] = 1 - keepE
            bump[j] = bp
            bumpB[j] = bpB
            dustTh[j] = (0.22f + 0.78f * hash(c + 17, r + 31)) / (0.6f + 0.4f * amount)
            dustJit[j] = 0.6f + 0.8f * hash(c + 5, r + 9)
            dustSx[j] = hash(c, r + 3) - 0.5f
            dustSy[j] = hash(c + 3, r) - 0.5f
            j++
        }
        stepped = false
    }

    // ── A frame ─────────────────────────────────────────────────────────

    /** The engine's clock, s: starts anywhere in its first 20 s, as the web's does. */
    private var t = (Math.random() * 20).toFloat()
    private var stepped = false
    private var lastSeconds = 0f
    private var lastFade = 0f
    private val matrix = FloatArray(9)
    private val blobs = FloatArray(RING.size * 6)

    /** The pulse's swings this frame: each region's (1-3) width, height and drift, and each quadrant's opacity. */
    private val breathW = FloatArray(4)
    private val breathH = FloatArray(4)
    private val breathX = FloatArray(4)
    private val breathY = FloatArray(4)
    private val breathOp = FloatArray(4)
    private val rgb = FloatArray(3)

    /** Works the frame out, once per clock and fade (both layers draw it). */
    private fun step(seconds: Float, fade: Float) {
        if (stepped && seconds == lastSeconds && fade == lastFade) return
        val dt = if (stepped) (seconds - lastSeconds).coerceIn(0f, 0.05f) else 0f
        stepped = true
        lastSeconds = seconds
        lastFade = fade
        t += dt * o.speed
        val t = t

        // The filter chain: the hue drift, brightness, saturation.
        var hue = 0f
        if (o.hueRange != 0f) {
            // The line keeps its hue close, as border-beam caps it (13°); the pulse sways a little either side.
            val hr = if (line) min(o.hueRange, 13f) else o.hueRange
            hue = if (pulse) DitherGeometry.PULSE_HUE_SWAY * sin(TAU * t / o.hueRange) else -hr + 2 * hr * ((1 - cos(TAU * t / 12)) / 2)
        }
        filterMatrix(hue, o.brightness * (if (dark) 1f else 0.82f), o.saturation * (if (dark) 1f else 1.15f), matrix)
        val m = matrix

        for (p in litPts) p?.n = 0
        for (p in ghostPts) p?.n = 0
        for (p in dustPts) p?.n = 0

        // Dust: every charge falls toward nothing.
        if (dustAny && dt > 0f) {
            val k = if (o.dust > 0f) exp(-(dt * o.speed) / o.dust) else 0f
            var any = false
            for (i in 0 until count) {
                if (dust[i] <= 0f) continue
                dust[i] *= k
                if (dust[i] < 0.02f) dust[i] = 0f else any = true
            }
            dustAny = any
        }

        val turn = (t / o.duration) % 1f
        // The line: where its glow is, how wide and tall, how much it shows, and the rays' clocks.
        var lX = 0f; var lW = 1f; var lH = 1f; var lR = 1f; var lE = 0f; var lS1 = 1f; var lS2 = 1f
        if (line) {
            lX = stops(LINE_X, turn) * w
            lW = stops(LINE_W, turn) * max(0.1f, o.arc)
            lE = stops(LINE_EDGE, turn)
            val breath = stops(LINE_H, ((t / (o.duration * 1.3f)) % 1f + 1f) % 1f)
            lH = breath * max(0.1f, o.glowHeight)
            lR = breath * max(0.1f, o.rayHeight)
            lS1 = stops(LINE_SPIKE, ((t / (o.duration * 1.33f)) % 1f + 1f) % 1f)
            lS2 = stops(LINE_SPIKE2, ((t / (o.duration * 1.7f)) % 1f + 1f) % 1f)
        }
        if (pulse) breath(t)

        val edgeW = cell * max(max(0.2f, o.edgeWidth), if (o.track > 0) o.track - 0.75f else 0f)
        val falloff = max(0.1f, o.falloff)
        val arc = max(0.1f, o.arc)
        val headLen = max(0.1f, o.headSize)
        val blobK = 2.3f / max(0.2f, o.blobSoftness)
        val blobLim = 1.6f * sqrt(max(0.2f, o.blobSoftness))
        val blobLim2 = blobLim * blobLim
        // Pulse: two highlights glide round through the glow in opposite directions, each on its own clock.
        val hl = pulse && o.head > 0f
        val hp1 = (((t / (o.duration * 3.1f)) % 1f) + 1f) % 1f
        val hp2 = (((0.42f - t / (o.duration * 4.7f)) % 1f) + 1f) % 1f
        val hlW = 0.075f * headLen
        val hlK = 1 / (2 * hlW * hlW)
        val hb1 = 0.8f + 0.2f * sin(t * 1.3f)
        val hb2 = 0.5f + 0.2f * sin(t * 0.9f + 2)
        val blobTint = 0.35f
        val u = clamp01(o.unequal)
        val patchDim = u * 0.8f * (if (pulse) 0.6f + 0.4f * clamp01(o.hide) else 1f)
        val dustA = max(0.2f, o.dustAmount)
        val dustMinV = max(0.08f, DitherGeometry.DUST_MIN_V / dustA)
        val dustGain = 0.75f + 0.25f * dustA
        val ghostAll = o.ghost == DitherGhost.All
        val ghostOn = o.ghostAlpha > 0f && o.ghost != DitherGhost.Off
        val hs = max(0.1f, o.headSize)

        for (j in 0 until count) {
            val outM = trackNow > 0f && -sd[j] > trackNow
            val c = col[j]
            val r = row[j]
            val x = cx[j]
            val y = cy[j]
            val s = sd[j]
            val depthIn = -s
            // Uneven: slow patches travel round the border; where one is the light is brighter and reaches further.
            var pn = 1f
            var reachHere = o.depth
            if (u > 0f) {
                val a = ang[j] * TAU
                pn = 0.5f + 0.5f * sin(a * 3 + t * 0.9f) * sin(a * 2 - t * 0.55f + 1.7f)
                reachHere = o.depth * (1 - 0.5f * u + u * pn)
            }
            // The stroke (the edge row) and the wash (falling off over `depth`).
            val edge = clamp01(1 - ed[j] / edgeW)
            val wash1 = clamp01(1 - depthIn / reachHere)
            val wash0 = if (falloff == 1f) wash1 else wash1.pow(falloff)
            val washV = wash0 * wash0 * (wash0 * 0.6f + 0.4f)

            var v: Float
            var headV = 0f
            var deposit = 1f
            if (line) {
                // Measured from the glow's foot on the bottom edge.
                val lx = x - lX
                val ly = y - h
                val m1 = ramp(LINE_MASK, len(lx / (78 * lW), ly / (60 * lH)))
                val m2 = ramp(LINE_BLOOM_MASK, len(lx / (84 * lW), ly / (110 * lH)))
                val mr = ramp(LINE_BLOOM_MASK, len(lx / (84 * lW), ly / (110 * lR)))
                if (m1 <= 0.001f && m2 <= 0.001f && mr <= 0.001f && !ghostAll) {
                    dustDraw(j, 0f)
                    continue
                }
                var keep = 1f; var wr = 0f; var wg = 0f; var wb = 0f; var ws = 0f
                for (b in LINE_BLOBS) {
                    val d = len((lx - b[3]) / (b[1] * lW), (ly - b[4]) / (b[2] * lH))
                    if (d >= 1f) continue
                    val a = 1 - d
                    keep *= 1 - a
                    val pc = pal[b[0].toInt()]
                    wr += pc[0] * a; wg += pc[1] * a; wb += pc[2] * a; ws += a
                }
                val cover = 1 - keep
                // The bloom's rays, fixed across the screen, lit where it passes.
                var rays = 0f
                if (mr > 0.001f) {
                    for (ray in LINE_RAYS) {
                        val k = when (ray[4].toInt()) { 1 -> lS1; 2 -> lS2; -1 -> 2 - lS1; else -> 2 - lS2 }
                        val hw = max(cell * 0.6f, ray[1] * k)
                        val d = len((x - ray[0] * w) / hw, (ly + 3) / (ray[2] * lR))
                        if (d >= 0.9f) continue
                        val a = 1 - d / 0.9f
                        rays = 1 - (1 - rays) * (1 - a)
                        val pc = pal[ray[3].toInt()]
                        wr += pc[0] * a; wg += pc[1] * a; wb += pc[2] * a; ws += a
                    }
                }
                // The white dot at its foot and the highlight over it: the head.
                val dot = ramp(LINE_DOT, len(lx / (21 * lS1 * hs), (ly - 1) / (15 * lS2 * hs)))
                val hi = ramp(LINE_HI, len(lx / (24 * lW * hs), (ly - 2) / (28 * lH * hs))) * 0.38f
                val amb = ramp(LINE_AMB, len(lx / (42 * lW), ly / (40 * lH)))
                headV = max(dot, hi) * o.head * lE
                v = lE * (m1 * cover * (o.stroke * 1.2f * edge + o.wash * washV) + mr * o.bloom * 0.8f * rays + m2 * amb) +
                    headV * max(edge, 0.6f)
                if (ws > 0f) {
                    rgb[0] = wr / ws / 255f; rgb[1] = wg / ws / 255f; rgb[2] = wb / ws / 255f
                } else {
                    rgb[0] = base[j * 3]; rgb[1] = base[j * 3 + 1]; rgb[2] = base[j * 3 + 2]
                }
            } else if (rotate) {
                // The travelling beam: md's conic window and its white head, stretched about the head (0.66).
                val f0 = ((ang[j] - turn) % 1f + 1f) % 1f
                val f = if (arc == 1f) f0 else 0.66f + (f0 - 0.66f) / arc
                val fh = if (headLen == 1f) f0 else 0.66f + (f0 - 0.66f) / headLen
                val mask = if (f < 0f || f > 1f) 0f else stops(window, f)
                headV = if (fh < 0f || fh > 1f) 0f else stops(HEAD, fh) * o.head
                if (mask <= 0.001f && headV <= 0.001f && !ghostAll) {
                    dustDraw(j, 0f)
                    continue
                }
                // Each blob a lens: as deep as it reaches in, brightest at its core, dark between lenses.
                val bB = bumpB[j]
                val eT = max(cell * 0.9f, edgeW * (0.05f + (LENS_DEPTH - 0.05f) * bump[j]))
                val eu = clamp01(1 - ed[j] / eT)
                val eShape = eu * eu * (3 - 2 * eu)
                val core = 0.12f * hasE[j] + bB * bB * 1.9f
                val lr = reachHere * (0.15f + 0.85f * bump[j])
                val lw1 = clamp01(1 - depthIn / lr)
                val lw0 = if (falloff == 1f) lw1 else lw1.pow(falloff)
                val lensWash = lw0 * lw0 * (lw0 * 0.6f + 0.4f)
                val glow = 0.12f * hasIn[j] + bB * 1.9f
                v = mask * (o.stroke * eShape * core + o.wash * lensWash * glow) + headV * max(edge, lensWash * 0.85f)
                rgb[0] = base[j * 3]; rgb[1] = base[j * 3 + 1]; rgb[2] = base[j * 3 + 2]
                // Dust is left by the bright front, not the fading tail.
                deposit = clamp01((f - 0.5f) / 0.2f)
            } else {
                // The breathing pulse: its blobs where they have drifted, as big as they have grown. Cells
                // just past the border read the light where their normal meets it.
                var ex = x
                var ey = y
                if (s > 0f) {
                    ex -= nx[j] * s
                    ey -= ny[j] * s
                }
                var keep = 1f; var wr = 0f; var wg = 0f; var wb = 0f; var ws = 0f
                var i = 0
                while (i < blobs.size) {
                    val bu = (ex - blobs[i]) / blobs[i + 2]
                    if (bu > blobLim || bu < -blobLim) { i += 6; continue }
                    val bv = (ey - blobs[i + 1]) / blobs[i + 3]
                    if (bv > blobLim || bv < -blobLim) { i += 6; continue }
                    val dd = bu * bu + bv * bv
                    if (dd >= blobLim2) { i += 6; continue }
                    val a = exp(-blobK * dd) * blobs[i + 4]
                    keep *= 1 - a
                    val pc = pal[blobs[i + 5].toInt()]
                    wr += pc[0] * a; wg += pc[1] * a; wb += pc[2] * a; ws += a
                    i += 6
                }
                val lit = (1 - keep) * wash0.pow(1.3f)
                v = max(lit * o.wash, edge * lit * o.stroke * 1.6f)
                if (hl && lit > 0.02f) {
                    var d1 = abs(ang[j] - hp1)
                    var d2 = abs(ang[j] - hp2)
                    d1 = min(d1, 1 - d1)
                    d2 = min(d2, 1 - d2)
                    val g = exp(-hlK * d1 * d1) * hb1 + exp(-hlK * d2 * d2) * hb2
                    headV = g * o.head * min(1f, lit * 1.8f)
                    v += headV * max(edge, 0.7f) * 0.8f
                }
                // The colour: the comet's smooth field, tinted by the blobs nearby.
                val tb = if (ws > 0f) blobTint * min(1f, ws * 2) else 0f
                val tw = tb / max(1e-6f, ws) / 255f
                rgb[0] = base[j * 3] * (1 - tb) + wr * tw
                rgb[1] = base[j * 3 + 1] * (1 - tb) + wg * tw
                rgb[2] = base[j * 3 + 2] * (1 - tb) + wb * tw
            }
            if (u > 0f) {
                // Uneven: dim between the patches, and more contrast throughout.
                v *= 1 - patchDim * (1 - pn) * (1 - pn)
                v = min(1f, v.pow(1 + 0.6f * u) * (1 + 0.5f * u))
            }
            v = clamp01(v * fade * strength)

            // Lifted, so the soft edges still read as scattered pixels (voice's curve).
            val vv = if (v <= 0.004f) 0f else min(1f, v.pow(0.65f) * 1.15f)
            val th = BAYER[(r and 3) * 4 + (c and 3)]
            val on = vv * o.density >= th * 0.92f + 0.03f
            // Every cell the light is on leaves dust, lit pixel or not.
            val leave = o.dust > 0f && vv >= dustMinV && deposit > 0f
            var ghost = false
            if (!on) {
                // Dust shows where the light has gone, in place of the faint grid.
                val dusted = dustDraw(j, vv)
                ghost = ghostOn && !dusted && !outM && !(o.ghost == DitherGhost.Near && vv < 0.06f)
                if (!ghost && !leave) continue
            }
            // The colour through the filter chain, whitened at the head and where the light is strongest,
            // each channel cut to a few levels on the same threshold so the steps dither instead of banding.
            val r0 = rgb[0]; val g0 = rgb[1]; val b0 = rgb[2]
            val cr = clamp01(m[0] * r0 + m[1] * g0 + m[2] * b0)
            val cg = clamp01(m[3] * r0 + m[4] * g0 + m[5] * b0)
            val cb = clamp01(m[6] * r0 + m[7] * g0 + m[8] * b0)
            val lift = min(1.6f, o.whiten * max(max(max(0f, vv - 0.7f) / 0.3f, min(1f, headV * 1.1f) * edge * 0.9f), headV * 0.55f))
            val key = (level(cr, lift, th) * lv + level(cg, lift, th)) * lv + level(cb, lift, th)
            if (on) pointsOf(litPts, key).add(centre(x0Px, c, litPx), centre(y0Px, r, litPx))
            else if (ghost) pointsOf(ghostPts, key).add(centre(x0Px, c, ghostPx), centre(y0Px, r, ghostPx))
            if (leave) {
                val dv = min(1f, vv * deposit * dustGain)
                if (dv > dust[j]) {
                    dust[j] = dv
                    dustKey[j] = key
                    dustAny = true
                }
            }
        }
    }

    /** One channel cut to a level: toward white at the head in the dark, a little deeper in the light. */
    private fun level(c: Float, lift: Float, th: Float): Int =
        if (dark) min(q, floor((c + (1 - c) * lift * 0.6f) * q + th).toInt())
        else min(q, floor(c * (1 - lift * 0.45f) * q + th).toInt())

    private fun len(a: Float, b: Float) = sqrt(a * a + b * b)

    /** A square's centre, px, for cell [i] on an axis starting at [origin]: its edges on whole pixels. */
    private fun centre(origin: Int, i: Int, sizePx: Int): Float = origin + i * cellPx + (cellPx - sizePx) / 2 + sizePx / 2f

    private fun pointsOf(into: Array<Points?>, key: Int): Points = into[key] ?: Points().also { into[key] = it }

    /**
     * The cell's speck, if its charge is over its threshold and the light there has fallen away from it
     * ([vv], the light now); true if drawn. A drifting speck hops a cell at a time along the border's
     * normal as it fades, and stays inside the screen.
     */
    private fun dustDraw(j: Int, vv: Float): Boolean {
        val d = dust[j]
        if (!(d > 0f)) return false
        if (vv > d * 0.75f) return false
        val th = dustTh[j]
        if (d < th) return false
        val a = min(1f, min(1f, (d - th) * 5) * min(1f, 0.85f + 0.07f * max(0.2f, o.dustAmount)))
        var c = col[j]
        var r = row[j]
        val drift = o.dustDrift
        if (drift != 0f) {
            val k = drift * (1 - d) * dustJit[j]
            val tx = nx[j] * k + dustSx[j] * abs(k) * o.dustScatter
            val ty = ny[j] * k + dustSy[j] * abs(k) * o.dustScatter
            val hc = (tx / cell).roundToInt()
            val hr = (ty / cell).roundToInt()
            val px = cx[j] + hc * cell
            val py = cy[j] + hr * cell
            val qx = abs(px - w / 2) - (w / 2 - radius)
            val qy = abs(py - h / 2) - (h / 2 - radius)
            val esd = len(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - radius
            if (esd > 0f) return false
            c += hc
            r += hr
        }
        val step = max(1, (a * DUST_STEPS).roundToInt())
        pointsOf(dustPts, dustKey[j] * DUST_STEPS + step - 1).add(centre(x0Px, c, dustPx), centre(y0Px, r, dustPx))
        return true
    }

    /** The pulse's blobs this frame (engine.ts breath(), inner): x, y, rx, ry, alpha, colour. */
    private fun breath(t: Float) {
        val dur = o.duration / 2.3f
        val u = clamp01(o.unequal)
        val sp = min(0.9f, (if (dark) 0.28f else 0.36f) * (1 + 0.7f * u) * o.swing)
        val dr = (if (dark) 14f else 19f) * (1 + 0.5f * u) * o.wander
        val op0 = if (dark) 0.46f else 0.3f
        val hide = clamp01(o.hide)
        val op = (op0 + (0.92f - op0) * u) * hide
        val gh = if (dark) 0.16f else 0.58f
        val bs = (if (dark) 2.3f else 3.7f) * dur
        val ss = (if (dark) 6.4f else 4.6f) * dur
        val ghs = (if (dark) 2.4f else 3.8f) * dur
        fun pp(period: Float, delay: Float = 0f) = (1 - cos(TAU * (t - delay) / period)) / 2
        fun osc(a: Float, b: Float, period: Float, delay: Float = 0f) = a + (b - a) * pp(period, delay)
        val floor = 1 - 0.9f * hide // hiding less, the blobs still grow but never shrink away to a line
        val bw = breathW; val bh = breathH; val bx = breathX; val by = breathY; val qop = breathOp
        bw[1] = osc(1 - sp, 1 + sp * 1.1f, ss * 0.9f); bw[2] = osc(1 + sp, 1 - sp * 0.85f, ss * 1.1f); bw[3] = osc(1 - sp * 0.6f, 1 + sp * 1.15f, ss * 0.98f)
        bh[1] = osc(1 + sp * 0.9f, 1 - sp * 0.85f, ss * 1.26f); bh[2] = osc(1 - sp * 0.8f, 1 + sp * 1.05f, ss * 0.81f); bh[3] = osc(1 + sp * 0.75f, 1 - sp, ss * 1.4f)
        bx[1] = osc(-dr, dr * 0.9f, bs * 1.6f); bx[2] = osc(dr * 0.8f, -dr * 0.9f, bs * 1.88f); bx[3] = osc(-dr * 0.6f, dr, bs * 1.45f)
        by[1] = osc(dr * 0.55f, -dr * 0.7f, bs * 1.6f); by[2] = osc(-dr, dr * 0.65f, bs * 1.88f); by[3] = osc(-dr * 0.85f, dr * 0.45f, bs * 1.45f)
        for (g in 1..3) {
            bw[g] = max(floor, bw[g])
            bh[g] = max(floor, bh[g])
        }
        val bgh = osc(1 - gh, 1 + gh, ghs)
        qop[0] = osc(1 - op, 1f, bs); qop[1] = osc(1 - op, 1f, bs * 1.32f, bs * 0.28f)
        qop[2] = osc(1 - op, 1f, bs * 0.84f, bs * 0.55f); qop[3] = osc(1 - op, 1f, bs * 1.58f, bs * 0.83f)
        // Sizes stretched to the screen as the library does to its element (without its cap of 4, as in
        // layout). Not the library's: the drift is stretched too, so the blobs wander their share of the
        // screen as they do of the card, rather than a few dp along a 800 dp side.
        val fx = max(0.35f, w / 350f)
        val fy = max(0.35f, h / 140f)
        val sx = fx * o.spread
        val sy = fy * o.spread
        for (k in RING.indices) {
            val (g, qd) = RING_MAP[k]
            // Uneven: each blob also fades in and out on a clock of its own; the lit ones burn hotter.
            var amp = 1f
            if (u > 0f) {
                val f1 = (k * 0.618034f) % 1f
                val f2 = (k * 0.381966f + 0.27f) % 1f
                amp = (1 - u * 0.92f * hide * pp(bs * (1.2f + 1.1f * f1), bs * 3 * f2)) * (1 + 0.35f * u * hide)
            }
            val i = k * 6
            blobs[i] = RING[k][0] * w + bx[g] * fx
            blobs[i + 1] = RING[k][1] * h + by[g] * fy
            blobs[i + 2] = max(1f, INNER_SIZES[k][0] * bw[g] * sx)
            blobs[i + 3] = max(1f, INNER_SIZES[k][1] * bh[g] * bgh * sy)
            blobs[i + 4] = 0.9f * qop[qd] * amp
            blobs[i + 5] = k.toFloat()
        }
    }

    // ── Drawing ─────────────────────────────────────────────────────────

    /** Lays out if the screen changed, works the frame out if the clock or fade moved, and draws it. */
    fun draw(scope: DrawScope, halo: Boolean) = with(scope) {
        val widthPx = size.width.roundToInt()
        val heightPx = size.height.roundToInt()
        if (widthPx <= 0 || heightPx <= 0) return@with
        if (widthPx != wPx || heightPx != hPx || density != this@DitherEngine.density) layout(widthPx, heightPx, density)
        step(if (frame.still) 0f else frame.seconds(), frame.fade())
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (!halo) {
                // The pixels at the beam's opacity (the web sets it on their canvas).
                drawAll(native, clamp01(o.opacity))
            } else {
                // The halo is drawn from the pixels at full strength; past 1 it is drawn again, added on.
                drawAll(native, 1f)
                if (haloK > 1f) {
                    paint.blendMode = BlendMode.PLUS
                    drawAll(native, min(1f, haloK - 1f))
                    paint.blendMode = null
                }
            }
        }
    }

    /** Dust first (the web draws it as it goes, under the rest), then the ghost grid, then the lit pixels. */
    private fun drawAll(canvas: Canvas, alpha: Float) {
        paint.strokeWidth = dustPx.toFloat()
        for (i in dustPts.indices) {
            val p = dustPts[i] ?: continue
            if (p.n == 0) continue
            draw(canvas, p, keyRgb[i / DUST_STEPS], alpha * (i % DUST_STEPS + 1) / DUST_STEPS)
        }
        val ghostAlpha = min(1f, (if (dark) o.ghostAlpha else o.ghostAlpha * 0.8f) * (if (o.ghost == DitherGhost.All) 1.25f else 1f))
        paint.strokeWidth = ghostPx.toFloat()
        for (i in ghostPts.indices) {
            val p = ghostPts[i] ?: continue
            if (p.n > 0) draw(canvas, p, keyRgb[i], alpha * ghostAlpha)
        }
        paint.strokeWidth = litPx.toFloat()
        for (i in litPts.indices) {
            val p = litPts[i] ?: continue
            if (p.n > 0) draw(canvas, p, keyRgb[i], alpha)
        }
    }

    private fun draw(canvas: Canvas, p: Points, rgb: Int, alpha: Float) {
        paint.color = ((alpha * 255f).roundToInt().coerceIn(0, 255) shl 24) or rgb
        canvas.drawPoints(p.xy, 0, p.n, paint)
    }

    /**
     * The halo's look: the web's `blur(7 px × √pixel size) saturate(1.3)` on its canvas. CSS blur takes a
     * standard deviation; Android's blur a radius it turns into 0.57735 × radius + 0.5, so it is converted.
     * Not the library's: the web blurs a quarter-size copy, this the full-size pixels (the same blur, a
     * hair sharper), and in the dark it adds the halo onto the page (plus-lighter) where this layer is
     * drawn over it as usual: Compose's layers have no blend mode, and the run screen is its own window,
     * so there is nothing under it to add onto.
     */
    fun haloEffect(density: Float): RenderEffect {
        val sigma = 7f * sqrt(o.pixelSize) * o.haloBlur * density
        val radius = max(0.5f, (sigma - 0.5f) / 0.57735f)
        val blur = android.graphics.RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
        val s = o.haloSaturate
        val saturate = floatArrayOf(
            0.213f + 0.787f * s, 0.715f - 0.715f * s, 0.072f - 0.072f * s, 0f, 0f,
            0.213f - 0.213f * s, 0.715f + 0.285f * s, 0.072f - 0.072f * s, 0f, 0f,
            0.213f - 0.213f * s, 0.715f - 0.715f * s, 0.072f + 0.928f * s, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
        return android.graphics.RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(saturate), blur).asComposeRenderEffect()
    }
}
