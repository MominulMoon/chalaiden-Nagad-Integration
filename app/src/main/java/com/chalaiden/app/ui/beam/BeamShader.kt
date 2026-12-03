/*
 * Ported from border-beam's React Native port, blobShader.ts (https://github.com/Jakubantalik/Libraries.dev,
 * packages/border-beam), Copyright (c) 2026 Jakub Antalik, MIT License. The full licence ships in
 * assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

/**
 * One layer of the beam (Android 13+): a stack of soft elliptical blobs, first on top, inside a mask
 * that is either the edge's thin ring or the whole rounded rect faded to nothing [uEdgeMaskPx] in from
 * the edge, then the colour matrix and the layer's opacity. The line family's travelling window is left
 * out; only the pulse family is ported.
 *
 * A blob is 14 floats: radii, centre, colour, then its alpha falling piecewise linearly over the
 * normalised distance t, (0, a0) → (p1, a1) → (p2, a2) → (p3, 0), and a spare.
 */
internal object BeamShader {
    const val BLOB_FLOATS = 14
    const val MAX_BLOBS = 16

    /** Edge ring, as wide as [uBorderWidth]. */
    const val RING = 0f

    /** The whole rounded rect, faded out [uEdgeMaskPx] in from the edge. */
    const val FILL = 1f

    val LAYER = """
        uniform float2 uSize;
        uniform float uRadius;
        uniform float uBorderWidth;
        uniform float uGeomKind;
        uniform float uEdgeMaskPx;
        uniform float uBlobs[${MAX_BLOBS * BLOB_FLOATS}];
        uniform float uBlobCount;
        uniform float uCM[9];
        uniform float uOpacity;

        float roundedRectSDF(float2 p, float2 halfSize, float radius) {
            float2 q = abs(p) - halfSize + radius;
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
        }

        half4 main(float2 position) {
            float2 rel = position - uSize * 0.5;
            float outerCov = 1.0 - smoothstep(-1.0, 0.0, roundedRectSDF(rel, uSize * 0.5, uRadius));
            float geom = outerCov;
            float mask = 1.0;
            if (uGeomKind < 0.5) {
                float innerSDF = roundedRectSDF(rel, uSize * 0.5 - uBorderWidth, max(uRadius - uBorderWidth, 0.0));
                geom = outerCov - (1.0 - smoothstep(-1.0, 0.0, innerSDF));
            } else if (uEdgeMaskPx > 0.0) {
                // Solid at the edges, clear uEdgeMaskPx in.
                float ev = max(1.0 - position.y / uEdgeMaskPx, 1.0 - (uSize.y - position.y) / uEdgeMaskPx);
                float eh = max(1.0 - position.x / uEdgeMaskPx, 1.0 - (uSize.x - position.x) / uEdgeMaskPx);
                mask = clamp(max(ev, 0.0) + max(eh, 0.0), 0.0, 1.0);
            }
            if (geom <= 0.0 || mask <= 0.001) { return half4(0.0); }

            // Premultiplied source-over, first blob on top. Uniform arrays can only be indexed by an
            // unrollable loop's own variable, so the falloff is written out here.
            float4 acc = float4(0.0);
            int n = int(uBlobCount);
            for (int i = ${MAX_BLOBS - 1}; i >= 0; i--) {
                if (i < n) {
                    float2 r = float2(max(uBlobs[i * $BLOB_FLOATS + 0], 0.001), max(uBlobs[i * $BLOB_FLOATS + 1], 0.001));
                    float2 c = float2(uBlobs[i * $BLOB_FLOATS + 2], uBlobs[i * $BLOB_FLOATS + 3]);
                    float t = length((position - c) / r);
                    float a0 = uBlobs[i * $BLOB_FLOATS + 7];
                    float p1 = uBlobs[i * $BLOB_FLOATS + 8];
                    float a1 = uBlobs[i * $BLOB_FLOATS + 9];
                    float p2 = uBlobs[i * $BLOB_FLOATS + 10];
                    float a2 = uBlobs[i * $BLOB_FLOATS + 11];
                    float p3 = uBlobs[i * $BLOB_FLOATS + 12];
                    float alpha = 0.0;
                    if (t < p3) {
                        if (t <= 0.0) { alpha = a0; }
                        else if (t < p1) { alpha = mix(a0, a1, t / max(p1, 0.0001)); }
                        else if (t < p2) { alpha = mix(a1, a2, (t - p1) / max(p2 - p1, 0.0001)); }
                        else { alpha = mix(a2, 0.0, (t - p2) / max(p3 - p2, 0.0001)); }
                    }
                    if (alpha > 0.0) {
                        float3 rgb = float3(uBlobs[i * $BLOB_FLOATS + 4], uBlobs[i * $BLOB_FLOATS + 5], uBlobs[i * $BLOB_FLOATS + 6]);
                        acc = float4(rgb * alpha, alpha) + acc * (1.0 - alpha);
                    }
                }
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
