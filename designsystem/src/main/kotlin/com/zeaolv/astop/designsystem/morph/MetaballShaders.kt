/*
 * AStop 融球 AGSL 着色器，基于 Kyant0/AndroidLiquidGlass（Copyright 2025 Kyant，Apache-2.0）：
 * 两个圆角矩形用平滑最小值融合成带"脖子"的液态轮廓。
 * - [MetaballGlassRefractionShaderString]：液态玻璃，对取样纹理做折射 / 色散 / 高光 / 描边 / 柔影；
 * - [MetaballSurfaceShaderString]：非液态风格，直接画纯色融球与柔影，不取样。
 * 需要 API 33（`RuntimeShader`）；API 31 / 32 在 [MetaballBackdrop] 里回退为普通圆角矩形。
 */
package com.zeaolv.astop.designsystem.morph

private const val MetaballSDFHelpers =
    """
float2 safeNormalize(float2 v) {
    float len = length(v);
    return len > 1e-4 ? (v / len) : float2(0.0, -1.0);
}

float sdRoundedRectScalar(float2 p, float2 halfSize, float radius) {
    float r = min(radius, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - (halfSize - float2(r));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float2 gradSdRoundedRectScalar(float2 p, float2 halfSize, float radius) {
    float r = min(radius, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - (halfSize - float2(r));
    if (q.x > 0.0 || q.y > 0.0) {
        return sign(p) * safeNormalize(max(q, 0.0));
    } else {
        float gx = step(q.y, q.x);
        return safeNormalize(sign(p) * float2(gx, 1.0 - gx));
    }
}

void evalMetaball(
    float2 coord,
    float2 centerA, float2 halfSizeA, float radiusA, float enableA,
    float2 centerB, float2 halfSizeB, float radiusB, float angleB, float stretchB, float dropDirection,
    float smoothK,
    out float sd,
    out float2 grad
) {
    float2 relB = coord - centerB;
    float2 pB = relB;
    bool hasStretch = abs(stretchB - 1.0) > 0.002;
    if (hasStretch) {
        float cB = cos(angleB);
        float sB = sin(angleB);
        // 旋转至速度方向坐标系 -> 沿速度方向轻微拉长、垂直方向微压 -> 旋转回轴对齐坐标系（绝不旋转矩形本体）
        float2 rot = float2(cB * relB.x + sB * relB.y, -sB * relB.x + cB * relB.y);
        float invStretch = 1.0 / stretchB;
        float invSquash = sqrt(stretchB);
        float2 stretched = float2(rot.x * invStretch, rot.y * invSquash);
        pB = float2(cB * stretched.x - sB * stretched.y, sB * stretched.x + cB * stretched.y);
    }
    float dB = sdRoundedRectScalar(pB, halfSizeB, radiusB);
    float gradRadB = min(radiusB * 1.4, min(halfSizeB.x, halfSizeB.y));
    float2 gB = gradSdRoundedRectScalar(pB, halfSizeB, gradRadB);

    // 滴尖与底部圆的两条公切线。高度收至直径时，切点在圆顶合拢。
    if (dropDirection != 0.0) {
        float r = halfSizeB.x;
        float span = 2.0 * halfSizeB.y - r;
        float k = min(r / span, 1.0);
        float c = sqrt(max(0.0, 1.0 - k * k));
        float2 q = float2(abs(pB.x), pB.y * dropDirection + halfSizeB.y);
        float along = dot(q, float2(k, c));
        if (along < 0.0) {
            dB = length(q);
            gB = safeNormalize(q);
        } else if (along < span * c) {
            gB = float2(c, -k);
            dB = dot(q, gB);
        } else {
            q.y -= span;
            dB = length(q) - r;
            gB = safeNormalize(q);
        }
        gB *= float2(sign(pB.x), dropDirection);
    }

    if (enableA > 0.5) {
        float2 relA = coord - centerA;
        float dA = sdRoundedRectScalar(relA, halfSizeA, radiusA);
        float gradRadA = min(radiusA * 1.4, min(halfSizeA.x, halfSizeA.y));
        float2 gA = gradSdRoundedRectScalar(relA, halfSizeA, gradRadA);
        if (smoothK > 0.5) {
            float h = clamp(0.5 + 0.5 * (dB - dA) / smoothK, 0.0, 1.0);
            sd = mix(dB, dA, h) - smoothK * h * (1.0 - h);
            grad = safeNormalize(gA * h + gB * (1.0 - h));
        } else if (dA < dB) {
            sd = dA;
            grad = gA;
        } else {
            sd = dB;
            grad = gB;
        }
    } else {
        sd = dB;
        grad = gB;
    }
}"""

internal val MetaballGlassRefractionShaderString =
    """
uniform shader content;

uniform float2 centerA;
uniform float2 halfSizeA;
uniform float radiusA;
uniform float enableA;

uniform float2 centerB;
uniform float2 halfSizeB;
uniform float radiusB;
uniform float angleB;
uniform float stretchB;
uniform float dropDirection;

uniform float smoothK;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float edgeWidth;
uniform float chromaticAberration;
uniform float highlightAngle;
uniform float highlightAlpha;
uniform float borderWidth;
uniform float shadowRadius;
uniform float shadowOffsetY;

layout(color) uniform half4 surfaceTint;
layout(color) uniform half4 borderColor;
layout(color) uniform half4 shadowColor;

$MetaballSDFHelpers

float circleMap(float x) {
    return 1.0 - sqrt(max(0.0, 1.0 - x * x));
}

half4 main(float2 coord) {
    float sd;
    float2 grad;
    evalMetaball(
        coord,
        centerA, halfSizeA, radiusA, enableA,
        centerB, halfSizeB, radiusB, angleB, stretchB, dropDirection,
        smoothK,
        sd, grad
    );

    float shadowCutoff = max(shadowRadius * 2.2 + abs(shadowOffsetY), 2.0);
    if (sd > shadowCutoff) {
        return half4(0.0);
    }

    float mask = 1.0 - smoothstep(-0.75, 0.75, sd);

    float shadowAlpha = 0.0;
    if (mask < 0.999 && shadowRadius > 0.5 && shadowColor.a > 0.001) {
        float shadowSd;
        float2 unusedGrad;
        if (abs(shadowOffsetY) > 0.25) {
            evalMetaball(
                coord - float2(0.0, shadowOffsetY),
                centerA, halfSizeA, radiusA, enableA,
                centerB, halfSizeB, radiusB, angleB, stretchB, dropDirection,
                smoothK,
                shadowSd, unusedGrad
            );
        } else {
            shadowSd = sd;
        }
        float sDist = max(shadowSd, 0.0);
        float normDist = sDist / max(shadowRadius, 1.0);
        shadowAlpha = exp(-normDist * normDist * 2.4) * float(shadowColor.a);
    }

    if (mask <= 0.001) {
        return half4(shadowColor.rgb * half(shadowAlpha), half(shadowAlpha));
    }

    float clampedSd = min(sd, 0.0);
    float refrT = refractionHeight > 0.5
        ? clamp(1.0 - (-clampedSd / refractionHeight), 0.0, 1.0)
        : 0.0;
    float refrDist = circleMap(refrT) * (-refractionAmount);
    float2 refractedCoord = coord + refrDist * grad;

    float distToEdge = abs(sd);
    float dispFalloff = edgeWidth > 0.5 ? (1.0 - smoothstep(0.0, edgeWidth, distToEdge)) : 0.0;
    float2 dispOffset = grad * (refrDist * chromaticAberration * dispFalloff * 0.25);

    half4 bgSample;
    if (dot(dispOffset, dispOffset) < 0.25) {
        bgSample = content.eval(refractedCoord);
    } else {
        half4 rS = content.eval(refractedCoord + dispOffset);
        half4 gS = content.eval(refractedCoord);
        half4 bS = content.eval(refractedCoord - dispOffset);
        bgSample = half4(rS.r, gS.g, bS.b, (rS.a + gS.a + bS.a) / 3.0);
    }

    // bgSample 为预乘 alpha：严禁除以极小 alpha（会放大模糊透明区成刺眼白块），改用安全预乘叠底
    half bgA = clamp(bgSample.a, half(0.0), half(1.0));
    half3 safeBg = bgSample.rgb + surfaceTint.rgb * (half(1.0) - bgA);
    half3 rgb = mix(safeBg, surfaceTint.rgb, surfaceTint.a);

    // Subtle specular rim highlight driven by sensor angle across the continuous metaball contour
    float rimBand = 1.0 - smoothstep(0.0, 2.2, distToEdge);
    float2 lightDir = float2(cos(highlightAngle), sin(highlightAngle));
    float spec = pow(abs(dot(grad, lightDir)), 2.2) * highlightAlpha;
    rgb = clamp(rgb + half3(1.0) * half(rimBand * spec), half3(0.0), half3(1.0));

    // Inner subtle edge sheen
    float innerSheen = (1.0 - smoothstep(0.0, 4.0, distToEdge)) * step(sd, 0.5) * 0.05;
    rgb = clamp(rgb + half3(1.0) * half(innerSheen), half3(0.0), half3(1.0));

    // Hairline border wrapping smoothly around both capsules and the liquid neck
    float borderBand = 1.0 - smoothstep(0.0, max(borderWidth, 0.75), distToEdge);
    rgb = mix(rgb, borderColor.rgb, half(borderBand * float(borderColor.a)));

    half4 glassPremul = half4(rgb * half(mask), half(mask));
    half4 shadowPremul = half4(shadowColor.rgb * half(shadowAlpha), half(shadowAlpha));
    return glassPremul + shadowPremul * half(1.0 - mask);
}"""

internal val MetaballSurfaceShaderString =
    """
uniform float2 centerA;
uniform float2 halfSizeA;
uniform float radiusA;
uniform float enableA;

uniform float2 centerB;
uniform float2 halfSizeB;
uniform float radiusB;
uniform float angleB;
uniform float stretchB;
uniform float dropDirection;

uniform float smoothK;
uniform float borderWidth;
uniform float shadowRadius;
uniform float shadowOffsetY;

layout(color) uniform half4 surfaceColor;
layout(color) uniform half4 borderColor;
layout(color) uniform half4 shadowColor;

$MetaballSDFHelpers

half4 main(float2 coord) {
    float sd;
    float2 grad;
    evalMetaball(
        coord,
        centerA, halfSizeA, radiusA, enableA,
        centerB, halfSizeB, radiusB, angleB, stretchB, dropDirection,
        smoothK,
        sd, grad
    );

    float shadowCutoff = max(shadowRadius * 2.2 + abs(shadowOffsetY), 2.0);
    if (sd > shadowCutoff) {
        return half4(0.0);
    }

    float mask = 1.0 - smoothstep(-0.75, 0.75, sd);

    float shadowAlpha = 0.0;
    if (mask < 0.999 && shadowRadius > 0.5 && shadowColor.a > 0.001) {
        float shadowSd;
        float2 unusedGrad;
        if (abs(shadowOffsetY) > 0.25) {
            evalMetaball(
                coord - float2(0.0, shadowOffsetY),
                centerA, halfSizeA, radiusA, enableA,
                centerB, halfSizeB, radiusB, angleB, stretchB, dropDirection,
                smoothK,
                shadowSd, unusedGrad
            );
        } else {
            shadowSd = sd;
        }
        float sDist = max(shadowSd, 0.0);
        float normDist = sDist / max(shadowRadius, 1.0);
        shadowAlpha = exp(-normDist * normDist * 2.4) * float(shadowColor.a);
    }

    if (mask <= 0.001) {
        return half4(shadowColor.rgb * half(shadowAlpha), half(shadowAlpha));
    }

    float distToEdge = abs(sd);
    float borderBand = 1.0 - smoothstep(0.0, max(borderWidth, 0.75), distToEdge);
    half3 rgb = mix(surfaceColor.rgb, borderColor.rgb, half(borderBand * float(borderColor.a)));
    float outAlpha = mask * float(surfaceColor.a);

    half4 surfPremul = half4(rgb * half(outAlpha), half(outAlpha));
    half4 shadowPremul = half4(shadowColor.rgb * half(shadowAlpha), half(shadowAlpha));
    return surfPremul + shadowPremul * half(1.0 - outAlpha);
}"""
