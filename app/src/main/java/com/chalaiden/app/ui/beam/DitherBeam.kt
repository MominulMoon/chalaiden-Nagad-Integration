/*
 * Ported from border-beam's dither look, src/dither/engine.ts, presets.ts and index.ts
 * (https://github.com/Jakubantalik/Libraries.dev, packages/border-beam), Copyright (c) 2026 Jakub Antalik,
 * MIT License. The full licence ships in assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer

/**
 * border-beam's `look="dither"`: the beam's light as small square pixels round the inside of the
 * screen's edge, each on or off by a 4×4 ordered (Bayer) dither, its colour cut to a few levels and
 * pushed toward white where the light is strongest, over a blurred halo of the same pixels, with dust
 * left where the light has been. Each type has its own tuned look ([DitherPresets]): md's edge lenses
 * for [BeamType.Rotate], the bottom sweep for [BeamType.Line], the inward exhale for [BeamType.PulseInner].
 *
 * The calm mood only: no magnet (no pointer), no done moment. The fade dims the light itself, as the
 * engine's own fade-in does, so fewer pixels light rather than all of them going see-through.
 */
@Composable
internal fun DitherBeam(type: BeamType, frame: BeamFrame, modifier: Modifier) {
    val beam = remember(type, frame) { DitherEngine(DitherPresets.of(type), frame) }
    // The web's layer is the element's rounded box, overflow hidden: so is this, the screen's.
    Box(modifier.clip(RoundedCornerShape(frame.cornerPx))) {
        Spacer(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    alpha = beam.haloAlpha
                    renderEffect = beam.haloEffect(density)
                }
                .drawBehind { beam.draw(this, halo = true) },
        )
        Spacer(Modifier.fillMaxSize().drawBehind { beam.draw(this, halo = false) })
    }
}
