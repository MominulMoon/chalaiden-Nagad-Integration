/*
 * Ported from border-beam's React Native port, rotateShader.ts (https://github.com/Jakubantalik/Libraries.dev,
 * packages/border-beam), Copyright (c) 2026 Jakub Antalik, MIT License. The full licence ships in
 * assets/licenses/border-beam.txt.
 */
package com.chalaiden.app.ui.beam

/**
 * One layer of the rotate beam (Android 13+): soft elliptical blobs, first on top, then a conic gradient
 * of one colour turning with the beam, then the inner layer's inset shadow, all inside the layer's shape
 * and the conic window that carries the beam round, then the colour matrix and the layer's opacity.
 *
 * A blob is 8 floats: radii and centre in px, colour 0-1, alpha at the centre (it falls linearly to 0 at
 * the ellipse's edge, CSS's `radial-gradient(ellipse, colour, transparent)`). A stop is 2 floats: its
 * place round the turn (0-1) and its alpha.
 */
internal object RotateShader {
    const val BLOB_FLOATS = 8
    const val MAX_BLOBS = 12
    const val MAX_STOPS = 16

    /** The edge's thin ring: the web's `::after`. */
    const val STROKE = 0f

    /** The whole rounded rect, faded out [uEdgeMaskPx] in from the edge: the web's `::before`. */
    const val INNER = 1f

    /** The whole rounded rect, unmasked; [RING] cuts it to the ring after its blur, as CSS masks after `filter`. */
    const val BLOOM = 2f

    private val SDF = """
        float roundedRectSDF(float2 p, float2 halfSize, float radius) {
            float2 q = abs(p) - halfSize + radius;
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
        }

        float ring(float2 rel, float2 box, float radius, float width) {
            float outer = 1.0 - smoothstep(-1.0, 0.0, roundedRectSDF(rel, box, radius));
            float inner = 1.0 - smoothstep(-1.0, 0.0, roundedRectSDF(rel, box - width, max(radius - width, 0.0)));
            return outer - inner;
        }
    """.trimIndent()

    val LAYER = """
        const float PI = 3.14159265358979;
        uniform float2 uSize;
        uniform float uRadius;
        uniform float uBorderWidth;
        uniform float uKind;
        uniform float uAngle;
        uniform float uEdgeMaskPx;
        uniform float uBlobs[${MAX_BLOBS * BLOB_FLOATS}];
        uniform float uBlobCount;
        uniform float uBg[${MAX_STOPS * 2}];
        uniform float uBgCount;
        uniform float3 uBgColor;
        uniform float uMask[${MAX_STOPS * 2}];
        uniform float uMaskCount;
        uniform float4 uShadow;
        uniform float uShadowSigma;
        uniform float uShadowSpread;
        uniform float uCM[9];
        uniform float uOpacity;

        $SDF

        // A CSS gradient's stops, linear between them and held past the ends. Uniform arrays can only be
        // indexed by an unrollable loop's own variable, so the two stop lists each get their own copy.
        float bgAlpha(float t) {
            int n = int(uBgCount);
            float a = uBg[1];
            for (int i = 1; i < $MAX_STOPS; i++) {
                if (i < n && t > uBg[2 * i - 2]) {
                    float p0 = uBg[2 * i - 2];
                    a = mix(uBg[2 * i - 1], uBg[2 * i + 1], clamp((t - p0) / max(uBg[2 * i] - p0, 0.0001), 0.0, 1.0));
                }
            }
            return a;
        }

        float maskAlpha(float t) {
            int n = int(uMaskCount);
            float a = uMask[1];
            for (int i = 1; i < $MAX_STOPS; i++) {
                if (i < n && t > uMask[2 * i - 2]) {
                    float p0 = uMask[2 * i - 2];
                    a = mix(uMask[2 * i - 1], uMask[2 * i + 1], clamp((t - p0) / max(uMask[2 * i] - p0, 0.0001), 0.0, 1.0));
                }
            }
            return a;
        }

        half4 main(float2 position) {
            float2 box = uSize * 0.5;
            float2 rel = position - box;
            float outerSDF = roundedRectSDF(rel, box, uRadius);
            float geom = uKind < 0.5 ? ring(rel, box, uRadius, uBorderWidth) : 1.0 - smoothstep(-1.0, 0.0, outerSDF);
            if (geom <= 0.0) { return half4(0.0); }

            float mask = 1.0;
            if (uEdgeMaskPx > 0.0) {
                // Solid at the edges, clear uEdgeMaskPx in; the two gradients join source-over (`add`).
                float ev = max(max(1.0 - position.y / uEdgeMaskPx, 1.0 - (uSize.y - position.y) / uEdgeMaskPx), 0.0);
                float eh = max(max(1.0 - position.x / uEdgeMaskPx, 1.0 - (uSize.x - position.x) / uEdgeMaskPx), 0.0);
                mask = ev + eh * (1.0 - ev);
                if (mask <= 0.001) { return half4(0.0); }
            }

            // Where this pixel falls round the turn, 0 straight up from the centre, clockwise, from the beam.
            float2 d = abs(rel.x) + abs(rel.y) < 0.001 ? float2(0.0, -1.0) : rel;
            float turn = fract(atan(d.x, -d.y) / (2.0 * PI) + 1.0 - uAngle);
            if (uMaskCount > 0.5) { mask *= maskAlpha(turn); }
            if (mask <= 0.001) { return half4(0.0); }

            // Premultiplied source-over, first blob on top.
            float4 acc = float4(0.0);
            int n = int(uBlobCount);
            for (int i = ${MAX_BLOBS - 1}; i >= 0; i--) {
                if (i < n) {
                    float2 r = float2(max(uBlobs[i * $BLOB_FLOATS + 0], 0.001), max(uBlobs[i * $BLOB_FLOATS + 1], 0.001));
                    float2 c = float2(uBlobs[i * $BLOB_FLOATS + 2], uBlobs[i * $BLOB_FLOATS + 3]);
                    float alpha = uBlobs[i * $BLOB_FLOATS + 7] * clamp(1.0 - length((position - c) / r), 0.0, 1.0);
                    if (alpha > 0.0) {
                        float3 rgb = float3(uBlobs[i * $BLOB_FLOATS + 4], uBlobs[i * $BLOB_FLOATS + 5], uBlobs[i * $BLOB_FLOATS + 6]);
                        acc = float4(rgb * alpha, alpha) + acc * (1.0 - alpha);
                    }
                }
            }

            // The beam's highlight (or the bloom's pattern), the first background layer, so on top.
            if (uBgCount > 0.5) {
                float a = bgAlpha(turn);
                acc = float4(uBgColor * a, a) + acc * (1.0 - a);
            }

            // `box-shadow: inset 0 0 blur spread`: what lies outside the box shrunk by the spread, blurred
            // with a Gaussian of sigma blur / 2 (the logistic stands in for its CDF), over the background.
            if (uShadow.a > 0.0) {
                float a = uShadow.a / (1.0 + exp(1.702 * (-outerSDF - uShadowSpread) / uShadowSigma));
                acc = float4(uShadow.rgb * a, a) + acc * (1.0 - a);
            }
            if (acc.a <= 0.0001) { return half4(0.0); }

            // The CSS filter chain as a 3x3 matrix on unpremultiplied colour. CSS clamps opacity to 1.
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

    /** The edge's thin ring as an alpha mask, drawn DstIn over the blurred bloom. */
    val RING = """
        uniform float2 uSize;
        uniform float uRadius;
        uniform float uBorderWidth;

        $SDF

        half4 main(float2 position) {
            float2 box = uSize * 0.5;
            return half4(half(ring(position - box, box, uRadius, uBorderWidth)));
        }
    """.trimIndent()
}
