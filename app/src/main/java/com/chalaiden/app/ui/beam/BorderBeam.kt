/*
 * Ported from border-beam (https://github.com/Jakubantalik/Libraries.dev, packages/border-beam),
 * Copyright (c) 2026 Jakub Antalik, MIT License. The full licence ships in assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

import android.os.Build
import android.provider.Settings
import android.view.RoundedCorner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.chalaiden.app.ui.theme.tokens

/** border-beam's types, as its demo names them. The element is always the whole screen. */
enum class BeamType(val label: String) {
    /** The web's `md`: a beam travelling round the whole border. */
    Rotate("Large"),

    /** The web's `line`: a glow sweeping the bottom edge. */
    Line("Line"),

    /** The web's `pulse-inner`: a glow breathing inside the border, no rotation. */
    PulseInner("Pulse"),
}

/** Soft gradients, or the light as small square pixels in each type's own tuned dither. */
enum class BeamLook { Glow, Dither }

enum class BeamColors { Colorful, Mono }

data class BeamStyle(
    val type: BeamType = BeamType.PulseInner,
    val look: BeamLook = BeamLook.Glow,
    val colors: BeamColors = BeamColors.Mono,
)

/**
 * What every beam draws from. Read [seconds] and [fade] only while drawing, so a frame redraws the beam
 * without recomposing it.
 */
internal class BeamFrame(
    val seconds: () -> Float,
    val fade: () -> Float,
    val dark: Boolean,
    /** The screen's own corner radius in px, 0 where the phone doesn't say. */
    val cornerPx: Float,
    val colors: BeamColors,
    /** Animations are off: hold the first frame. */
    val still: Boolean,
) {
    val mono get() = colors == BeamColors.Mono
}

/**
 * A border-beam effect round the inside of the screen's edge. Fills its parent; draw it over the content.
 * Fades in (0.6 s) while [active] and out (0.5 s) after, follows the screen's rounded corners where the
 * phone reports them, holds still with animations off, and draws nothing before Android 13 (no runtime
 * shaders).
 */
@Composable
fun BorderBeam(active: Boolean, style: BeamStyle, modifier: Modifier = Modifier) {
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
    val frame = remember(dark, style.colors, still) {
        // The run cover is an accessibility overlay that is told of no insets, so the display is asked first.
        val corner = view.display?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius
            ?: view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
        BeamFrame({ seconds }, { fade.value }, dark, corner.toFloat(), style.colors, still)
    }
    when (style.look) {
        BeamLook.Glow -> when (style.type) {
            BeamType.Rotate -> RotateGlow(frame, modifier)
            BeamType.Line -> LineGlow(frame, modifier)
            BeamType.PulseInner -> PulseGlow(frame, modifier)
        }
        BeamLook.Dither -> DitherBeam(style.type, frame, modifier)
    }
}

/** The CSS `ease` curve the web fades with. */
private val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

/**
 * CSS `hue-rotate(hue) brightness(b) saturate(s)` as a 3x3 matrix on RGB, the W3C feColorMatrix maths
 * browsers use (not a true HSL rotation), into [out].
 */
internal fun filterMatrix(hueDegrees: Float, brightness: Float, saturation: Float, out: FloatArray) {
    val rad = Math.toRadians(hueDegrees.toDouble())
    val c = kotlin.math.cos(rad).toFloat()
    val s = kotlin.math.sin(rad).toFloat()
    val b = brightness
    val hue = floatArrayOf(
        (0.213f + c * 0.787f - s * 0.213f) * b, (0.715f - c * 0.715f - s * 0.715f) * b, (0.072f - c * 0.072f + s * 0.928f) * b,
        (0.213f - c * 0.213f + s * 0.143f) * b, (0.715f + c * 0.285f + s * 0.140f) * b, (0.072f - c * 0.072f - s * 0.283f) * b,
        (0.213f - c * 0.213f - s * 0.787f) * b, (0.715f - c * 0.715f + s * 0.715f) * b, (0.072f + c * 0.928f + s * 0.072f) * b,
    )
    val v = saturation
    val sat = floatArrayOf(
        0.213f + 0.787f * v, 0.715f - 0.715f * v, 0.072f - 0.072f * v,
        0.213f - 0.213f * v, 0.715f + 0.285f * v, 0.072f - 0.072f * v,
        0.213f - 0.213f * v, 0.715f - 0.715f * v, 0.072f + 0.928f * v,
    )
    for (row in 0 until 3) for (col in 0 until 3) {
        var sum = 0f
        for (k in 0 until 3) sum += sat[row * 3 + k] * hue[k * 3 + col]
        out[row * 3 + col] = sum
    }
}
