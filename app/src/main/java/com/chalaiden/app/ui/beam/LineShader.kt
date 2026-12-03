/*
 * Ported from border-beam's React Native port, blobShader.ts, and the web original's line CSS, styles.ts
 * (https://github.com/Jakubantalik/Libraries.dev, packages/border-beam), Copyright (c) 2026 Jakub Antalik,
 * MIT License. The full licence ships in assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

/**
 * One layer of the line beam (Android 13+): [BeamShader]'s blob layer with the line family's travelling
 * window, an elliptical mask round the beam's spot on the bottom edge, and the inner layer's inset shadow.
 * Blobs are packed as in [BeamShader] ([BeamShader.BLOB_FLOATS] floats each, up to [BeamShader.MAX_BLOBS]),
 * and the geometry is [BeamShader.RING] or [BeamShader.FILL].
 *
 * The window is 6 floats: centre, radii, then where its alpha has fallen from 1 to the middle alpha,
 * (0, 1) → (midPos, midAlpha) → (1, 0).
 */
internal object LineShader {
    private const val F = BeamShader.BLOB_FLOATS

    val LAYER = """
        uniform float2 uSize;
        uniform float uRadius;
        uniform float uBorderWidth;
        uniform float uGeomKind;
        uniform float uEdgeMaskPx;
        uniform float uWindow[6];
        uniform float4 uShadow;
        uniform float uShadowSpread;
        uniform float uShadowSigma;
        uniform float uBlobs[${BeamShader.MAX_BLOBS * F}];
        uniform float uBlobCount;
        uniform float uCM[9];
        uniform float uOpacity;

        float roundedRectSDF(float2 p, float2 halfSize, float radius) {
            float2 q = abs(p) - halfSize + radius;
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
        }

        half4 main(float2 position) {
            float2 rel = position - uSize * 0.5;
            float outerSDF = roundedRectSDF(rel, uSize * 0.5, uRadius);
            float geom = 1.0 - smoothstep(-1.0, 0.0, outerSDF);
            float mask = 1.0;
            if (uGeomKind < 0.5) {
                float innerSDF = roundedRectSDF(rel, uSize * 0.5 - uBorderWidth, max(uRadius - uBorderWidth, 0.0));
                geom -= 1.0 - smoothstep(-1.0, 0.0, innerSDF);
            } else if (uEdgeMaskPx > 0.0) {
                // Two linear gradients, solid at the edges and clear uEdgeMaskPx in, added as CSS
                // mask-composite: add does (source-over).
                float ev = max(max(1.0 - position.y / uEdgeMaskPx, 1.0 - (uSize.y - position.y) / uEdgeMaskPx), 0.0);
                float eh = max(max(1.0 - position.x / uEdgeMaskPx, 1.0 - (uSize.x - position.x) / uEdgeMaskPx), 0.0);
                mask = ev + eh * (1.0 - ev);
            }
            if (geom <= 0.0 || mask <= 0.001) { return half4(0.0); }

            // The travelling window: 1 at its centre, midAlpha at midPos, nothing at its rim.
            float w = length((position - float2(uWindow[0], uWindow[1])) / float2(max(uWindow[2], 0.001), max(uWindow[3], 0.001)));
            if (w >= 1.0) { return half4(0.0); }
            float midPos = uWindow[4];
            float midAlpha = uWindow[5];
            mask *= w < midPos ? mix(1.0, midAlpha, w / max(midPos, 0.0001)) : mix(midAlpha, 0.0, (w - midPos) / max(1.0 - midPos, 0.0001));
            if (mask <= 0.001) { return half4(0.0); }

            // Premultiplied source-over, first blob on top. Uniform arrays can only be indexed by an
            // unrollable loop's own variable, so the falloff is written out here.
            float4 acc = float4(0.0);
            int n = int(uBlobCount);
            for (int i = ${BeamShader.MAX_BLOBS - 1}; i >= 0; i--) {
                if (i < n) {
                    float2 r = float2(max(uBlobs[i * $F + 0], 0.001), max(uBlobs[i * $F + 1], 0.001));
                    float2 c = float2(uBlobs[i * $F + 2], uBlobs[i * $F + 3]);
                    float t = length((position - c) / r);
                    float a0 = uBlobs[i * $F + 7];
                    float p1 = uBlobs[i * $F + 8];
                    float a1 = uBlobs[i * $F + 9];
                    float p2 = uBlobs[i * $F + 10];
                    float a2 = uBlobs[i * $F + 11];
                    float p3 = uBlobs[i * $F + 12];
                    float alpha = 0.0;
                    if (t < p3) {
                        if (t <= 0.0) { alpha = a0; }
                        else if (t < p1) { alpha = mix(a0, a1, t / max(p1, 0.0001)); }
                        else if (t < p2) { alpha = mix(a1, a2, (t - p1) / max(p2 - p1, 0.0001)); }
                        else { alpha = mix(a2, 0.0, (t - p2) / max(p3 - p2, 0.0001)); }
                    }
                    if (alpha > 0.0) {
                        float3 rgb = float3(uBlobs[i * $F + 4], uBlobs[i * $F + 5], uBlobs[i * $F + 6]);
                        acc = float4(rgb * alpha, alpha) + acc * (1.0 - alpha);
                    }
                }
            }

            // `box-shadow: inset 0 0 blur spread`, painted over the gradients as CSS paints it over the
            // background: solid outside the edge pulled in by the spread, then a Gaussian fall-off
            // (1 - its CDF, in the logistic approximation) with the blur's sigma.
            if (uShadow.a > 0.0) {
                float s = uShadow.a / (1.0 + exp(1.702 * (-outerSDF - uShadowSpread) / max(uShadowSigma, 0.001)));
                acc = float4(uShadow.rgb * s, s) + acc * (1.0 - s);
            }
            if (acc.a <= 0.0001) { return half4(0.0); }

            // The CSS filter chain as a 3x3 matrix on unpremultiplied colour.
            float3 rgb = acc.rgb / acc.a;
            rgb = clamp(float3(
                dot(float3(uCM[0], uCM[1], uCM[2]), rgb),
                dot(float3(uCM[3], uCM[4], uCM[5]), rgb),
                dot(float3(uCM[6], uCM[7], uCM[8]), rgb)
            ), 0.0, 1.0);
            float a = acc.a * geom * mask * clamp(uOpacity, 0.0, 1.0);
            return half4(half3(rgb * a), half(a));
        }
    """.trimIndent()
}
