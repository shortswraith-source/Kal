package com.example.engine

import android.opengl.GLES30
import android.util.Log

object Shaders {
    private const val TAG = "IronVeilShaders"

    const val PBR_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;

uniform mat4 uModel;
uniform mat4 uViewProj;
uniform mat4 uLightVP;
uniform vec2 uUvScale;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vUv;
out vec4 vLightSpacePos;

void main() {
    vec4 worldPos = uModel * vec4(aPos, 1.0);
    vWorldPos = worldPos.xyz;
    mat3 normalMat = mat3(uModel);
    vNormal = normalize(normalMat * aNormal);
    vUv = aUv * uUvScale;
    vLightSpacePos = uLightVP * worldPos;
    gl_Position = uViewProj * worldPos;
}
"""

    const val PBR_FRAG = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUv;
in vec4 vLightSpacePos;

uniform sampler2D uAlbedoMap;
uniform sampler2D uNormalMap;
uniform sampler2D uRoughAoMap; // R = roughness, G = ao, B = metallic
uniform sampler2D uShadowMap;

uniform vec3 uBaseColor;
uniform vec3 uEmissive;
uniform float uMetallicMult;
uniform float uRoughnessMult;
uniform float uNormalStrength;
uniform float uWetness;
uniform float uAlpha;

uniform vec3 uCamPos;
uniform vec3 uSunDir; // normalized direction TO sun
uniform vec3 uSunColor;
uniform float uSunIntensity;
uniform vec3 uAmbientColor;
uniform float uAmbientStrength;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform vec3 uSkyTop;
uniform vec3 uSkyHorizon;
uniform int uShadowsEnabled;

uniform int uNumPointLights;
uniform vec4 uPointLightPosRange[6];
uniform vec4 uPointLightColorInt[6];

out vec4 fragColor;

const float PI = 3.14159265;

vec3 perturbNormal(vec3 N, vec3 worldPos, vec2 uv, vec3 mapN, float strength) {
    vec3 dp1 = dFdx(worldPos);
    vec3 dp2 = dFdy(worldPos);
    vec2 duv1 = dFdx(uv);
    vec2 duv2 = dFdy(uv);
    vec3 dp2perp = cross(dp2, N);
    vec3 dp1perp = cross(N, dp1);
    vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
    vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
    float maxLen = max(dot(T, T), dot(B, B));
    if (maxLen < 1e-8) return N;
    float invmax = inversesqrt(maxLen);
    mat3 TBN = mat3(T * invmax, B * invmax, N);
    vec3 nm = mapN * 2.0 - 1.0;
    nm.xy *= strength;
    return normalize(TBN * nm);
}

float distributionGGX(float NdotH, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float denom = NdotH * NdotH * (a2 - 1.0) + 1.0;
    return a2 / max(PI * denom * denom, 0.0001);
}

float geometrySmith(float NdotV, float NdotL, float roughness) {
    float r = roughness + 1.0;
    float k = (r * r) * 0.125;
    float ggxV = NdotV / (NdotV * (1.0 - k) + k);
    float ggxL = NdotL / (NdotL * (1.0 - k) + k);
    return ggxV * ggxL;
}

vec3 fresnelSchlick(float cosTheta, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}

float computeShadow(vec4 lightSpacePos, vec3 N, vec3 L) {
    if (uShadowsEnabled == 0) return 0.0;
    vec3 proj = lightSpacePos.xyz / max(lightSpacePos.w, 0.0001);
    proj = proj * 0.5 + 0.5;
    if (proj.z > 1.0 || proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0) {
        return 0.0;
    }
    float bias = max(0.0032 * (1.0 - dot(N, L)), 0.0012);
    vec2 texelSize = 1.0 / vec2(textureSize(uShadowMap, 0));
    float shadow = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            float pcfDepth = texture(uShadowMap, proj.xy + vec2(float(x), float(y)) * texelSize).r;
            shadow += (proj.z - bias > pcfDepth) ? 1.0 : 0.0;
        }
    }
    return shadow * 0.111111;
}

void main() {
    vec4 albSample = texture(uAlbedoMap, vUv);
    vec3 albedo = albSample.rgb * uBaseColor;
    vec3 roughAo = texture(uRoughAoMap, vUv).rgb;
    float roughness = clamp(roughAo.r * uRoughnessMult, 0.06, 0.98);
    float ao = clamp(roughAo.g, 0.25, 1.0);
    float metallic = clamp(roughAo.b * uMetallicMult, 0.0, 1.0);

    vec3 geomN = normalize(vNormal);
    if (!gl_FrontFacing) geomN = -geomN;
    vec3 mapN = texture(uNormalMap, vUv).rgb;
    vec3 N = perturbNormal(geomN, vWorldPos, vUv, mapN, uNormalStrength);
    vec3 V = normalize(uCamPos - vWorldPos);

    // Rain wetness darkens porous albedo and lowers roughness for glossy sheen
    float wet = uWetness * clamp(geomN.y * 0.8 + 0.25, 0.0, 1.0);
    albedo *= mix(1.0, 0.56, wet);
    roughness = mix(roughness, 0.12, wet * 0.85);

    vec3 F0 = mix(vec3(0.04), albedo, metallic);
    vec3 Lo = vec3(0.0);

    // Directional Sun/Moon Light
    {
        vec3 L = normalize(uSunDir);
        vec3 H = normalize(V + L);
        float NdotL = max(dot(N, L), 0.0);
        float NdotV = max(dot(N, V), 0.001);
        float NdotH = max(dot(N, H), 0.0);
        float HdotV = max(dot(H, V), 0.0);

        float D = distributionGGX(NdotH, roughness);
        float G = geometrySmith(NdotV, NdotL, roughness);
        vec3 F = fresnelSchlick(HdotV, F0);
        vec3 spec = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
        vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
        float shadow = computeShadow(vLightSpacePos, geomN, L);
        Lo += (kD * albedo / PI + spec) * uSunColor * uSunIntensity * NdotL * (1.0 - shadow * 0.82);
    }

    // Dynamic Point Lights (muzzle flash, explosions, bunker lights, beacons)
    for (int i = 0; i < 6; i++) {
        if (i >= uNumPointLights) break;
        vec3 lPos = uPointLightPosRange[i].xyz;
        float range = max(uPointLightPosRange[i].w, 0.1);
        vec3 toLight = lPos - vWorldPos;
        float dist = length(toLight);
        if (dist > range) continue;
        vec3 L = toLight / max(dist, 0.0001);
        vec3 H = normalize(V + L);
        float att = clamp(1.0 - dist / range, 0.0, 1.0);
        att = att * att / (1.0 + 0.08 * dist * dist);

        float NdotL = max(dot(N, L), 0.0);
        float NdotV = max(dot(N, V), 0.001);
        float NdotH = max(dot(N, H), 0.0);
        float D = distributionGGX(NdotH, roughness);
        float G = geometrySmith(NdotV, NdotL, roughness);
        vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);
        vec3 spec = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
        vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
        Lo += (kD * albedo / PI + spec) * uPointLightColorInt[i].rgb * uPointLightColorInt[i].w * NdotL * att;
    }

    // Hemisphere Image-Based Lighting approximation (Lumen-style sky/ground bounce)
    float hemi = N.y * 0.5 + 0.5;
    vec3 skyBounce = mix(uAmbientColor * 0.42, mix(uSkyHorizon, uSkyTop, 0.45), hemi);
    vec3 R = reflect(-V, N);
    float reflFactor = (1.0 - roughness) * (1.0 - roughness);
    vec3 envSpec = mix(uAmbientColor * 0.3, mix(uSkyHorizon, uSkyTop, clamp(R.y * 0.8 + 0.2, 0.0, 1.0)), clamp(R.y * 0.5 + 0.5, 0.0, 1.0));
    vec3 fresnelEnv = fresnelSchlick(max(dot(N, V), 0.0), F0);
    vec3 ambient = (skyBounce * albedo * (1.0 - metallic * 0.65) + envSpec * fresnelEnv * (0.45 + reflFactor * 0.85)) * uAmbientStrength * ao;

    // Subtle AAA rim backlight for crisp silhouette separation in fog/night
    float rim = pow(clamp(1.0 - max(dot(N, V), 0.0), 0.0, 1.0), 3.6);
    vec3 rimCol = mix(uSkyHorizon, uSunColor, 0.45) * rim * (0.14 + metallic * 0.24);

    vec3 color = ambient + Lo + rimCol + uEmissive;

    // Volumetric exponential height fog
    float distToCam = length(vWorldPos - uCamPos);
    float heightFactor = exp(-max(vWorldPos.y, 0.0) * 0.065);
    float fogAmount = 1.0 - exp(-distToCam * uFogDensity * (0.65 + 0.55 * heightFactor));
    fogAmount = clamp(fogAmount, 0.0, 0.94);
    float sunGlow = pow(max(dot(normalize(vWorldPos - uCamPos), normalize(uSunDir)), 0.0), 8.0);
    vec3 finalFog = uFogColor + uSunColor * sunGlow * 0.28;
    color = mix(color, finalFog, fogAmount);

    fragColor = vec4(clamp(color, 0.0, 4.0), uAlpha * albSample.a);
}
"""

    const val SHADOW_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
uniform mat4 uLightMVP;
void main() {
    gl_Position = uLightMVP * vec4(aPos, 1.0);
}
"""

    const val SHADOW_FRAG = """#version 300 es
precision mediump float;
void main() {
    // depth written automatically
}
"""

    const val WATER_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;

uniform mat4 uModel;
uniform mat4 uViewProj;

out vec3 vWorldPos;
out vec4 vClipPos;
out vec2 vUv;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vUv = aUv;
    vClipPos = uViewProj * wp;
    gl_Position = vClipPos;
}
"""

    const val WATER_FRAG = """#version 300 es
precision highp float;
in vec3 vWorldPos;
in vec4 vClipPos;
in vec2 vUv;

uniform sampler2D uReflectTex;
uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uTime;
uniform float uRain;
uniform int uHasReflection;
uniform vec3 uSkyHorizon;
uniform vec3 uSkyTop;

out vec4 fragColor;

void main() {
    vec2 p = vWorldPos.xz;
    // Layered ripple perturbation (+ rain ring drops!)
    float w1 = sin(p.x * 3.1 + uTime * 2.2) * cos(p.y * 2.7 - uTime * 1.9);
    float w2 = sin(p.x * 6.8 - uTime * 3.4 + p.y * 5.2);
    float rainWave = sin(length(fract(p * 0.85) - 0.5) * 32.0 - uTime * 11.0) * uRain * 0.65;
    vec2 distort = vec2(w1 + w2 * 0.45 + rainWave, w2 - w1 * 0.5 + rainWave) * (0.012 + 0.012 * uRain);

    vec3 N = normalize(vec3(distort.x * 8.0, 1.0, distort.y * 8.0));
    vec3 V = normalize(uCamPos - vWorldPos);
    float NdotV = max(dot(N, V), 0.0);
    float fresnel = clamp(0.18 + 0.82 * pow(1.0 - NdotV, 4.0), 0.0, 1.0);

    vec3 reflCol;
    if (uHasReflection == 1) {
        vec2 ndc = (vClipPos.xy / max(vClipPos.w, 0.0001)) * 0.5 + 0.5;
        vec2 uv = vec2(ndc.x, 1.0 - ndc.y) + distort;
        uv = clamp(uv, 0.005, 0.995);
        reflCol = texture(uReflectTex, uv).rgb;
    } else {
        vec3 R = reflect(-V, N);
        reflCol = mix(uSkyHorizon, uSkyTop, clamp(R.y * 1.4, 0.0, 1.0));
    }

    vec3 puddleTint = vec3(0.06, 0.08, 0.10);
    vec3 col = mix(puddleTint, reflCol, fresnel * 0.92 + 0.08);

    // Sun specular glint
    vec3 H = normalize(normalize(uSunDir) + V);
    float spec = pow(max(dot(N, H), 0.0), 140.0);
    col += uSunColor * spec * 2.2;

    // Soft feathered organic puddle edge mask using UV
    vec2 c = vUv * 2.0 - 1.0;
    float edgeNoise = sin(c.x * 4.2 + 0.5) * cos(c.y * 3.8 - 0.3) * 0.14;
    float alpha = 1.0 - smoothstep(0.62, 0.98, length(c) + edgeNoise);

    float dist = length(vWorldPos - uCamPos);
    float fog = clamp(1.0 - exp(-dist * uFogDensity * 0.9), 0.0, 0.92);
    col = mix(col, uFogColor, fog);

    fragColor = vec4(col, alpha * 0.88);
}
"""

    const val SKY_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
uniform mat4 uViewProjNoTrans;
out vec3 vDir;
void main() {
    vDir = aPos;
    vec4 pos = uViewProjNoTrans * vec4(aPos, 1.0);
    gl_Position = pos.xyww;
}
"""

    const val SKY_FRAG = """#version 300 es
precision highp float;
in vec3 vDir;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyTop;
uniform vec3 uSkyHorizon;
uniform float uTime;
uniform float uIsNight;
out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p *= 2.03;
        a *= 0.5;
    }
    return v;
}

void main() {
    vec3 dir = normalize(vDir);
    float h = clamp(dir.y, 0.0, 1.0);
    vec3 col = mix(uSkyHorizon, uSkyTop, pow(h, 0.52));

    // Mie sun scattering glow
    vec3 sDir = normalize(uSunDir);
    float mu = max(dot(dir, sDir), 0.0);
    col += uSunColor * pow(mu, 10.0) * 0.42;
    col += uSunColor * smoothstep(0.9965, 0.9994, mu) * 2.4;

    // Volumetric-looking drifting cloud deck
    if (dir.y > 0.03) {
        vec2 cuv = dir.xz / (dir.y + 0.16) * 1.45 + vec2(uTime * 0.014, uTime * 0.008);
        float c = fbm(cuv);
        float cloudMask = smoothstep(0.46, 0.80, c) * smoothstep(0.03, 0.22, dir.y);
        vec3 cloudBase = mix(uSkyTop * 0.7, uSkyHorizon * 1.08, 0.55);
        vec3 cloudLit = cloudBase + uSunColor * pow(mu, 4.0) * 0.48;
        col = mix(col, cloudLit, cloudMask * 0.72);
    }

    // Subtle twinkling starfield at night
    if (uIsNight > 0.5 && dir.y > 0.05) {
        vec2 suv = floor(dir.xz / (dir.y + 0.35) * 110.0);
        float st = hash21(suv);
        if (st > 0.994) {
            float twinkle = 0.65 + 0.35 * sin(uTime * 3.0 + st * 90.0);
            col += vec3(0.85, 0.92, 1.0) * twinkle * 0.9;
        }
    }

    fragColor = vec4(col, 1.0);
}
"""

    const val PARTICLE_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aQuad;
uniform vec3 uWorldPos;
uniform vec3 uCamRight;
uniform vec3 uCamUp;
uniform vec2 uSize;
uniform mat4 uViewProj;
out vec2 vUv;
void main() {
    vec3 wp = uWorldPos + uCamRight * (aQuad.x * uSize.x) + uCamUp * (aQuad.y * uSize.y);
    vUv = aQuad + 0.5;
    gl_Position = uViewProj * vec4(wp, 1.0);
}
"""

    const val PARTICLE_FRAG = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform vec4 uColor;
uniform int uMode; // 0=soft puff, 1=streak/spark, 2=blood mist, 3=godray beam
out vec4 fragColor;
void main() {
    vec2 c = vUv * 2.0 - 1.0;
    float a = 0.0;
    if (uMode == 0) {
        float d = length(c);
        a = smoothstep(1.0, 0.05, d);
        a *= a;
    } else if (uMode == 1) {
        a = smoothstep(1.0, 0.0, abs(c.x)) * smoothstep(1.0, 0.0, abs(c.y) * 1.15);
    } else if (uMode == 2) {
        float d = length(c);
        a = smoothstep(1.0, 0.12, d);
    } else {
        float edge = 1.0 - abs(c.x);
        float tip = smoothstep(-1.0, 0.2, c.y) * smoothstep(1.0, -0.35, c.y);
        a = edge * edge * tip;
    }
    fragColor = vec4(uColor.rgb, uColor.a * a);
}
"""

    const val DECAL_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
uniform mat4 uModel;
uniform mat4 uViewProj;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = uViewProj * uModel * vec4(aPos, 1.0);
}
"""

    const val DECAL_FRAG = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTex;
uniform vec4 uTint;
out vec4 fragColor;
void main() {
    vec4 t = texture(uTex, vUv);
    fragColor = vec4(t.rgb * uTint.rgb, t.a * uTint.a);
}
"""

    const val QUAD_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val BRIGHT_FRAG = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uSceneTex;
out vec4 fragColor;
void main() {
    vec3 col = texture(uSceneTex, vUv).rgb;
    float lum = dot(col, vec3(0.2126, 0.7152, 0.0722));
    float mask = smoothstep(0.76, 1.05, lum);
    fragColor = vec4(col * mask * 1.35, 1.0);
}
"""

    const val BLUR_FRAG = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTex;
uniform vec2 uDir;
out vec4 fragColor;
void main() {
    vec3 sum = texture(uTex, vUv).rgb * 0.227027;
    sum += texture(uTex, vUv + uDir * 1.384615).rgb * 0.316216;
    sum += texture(uTex, vUv - uDir * 1.384615).rgb * 0.316216;
    sum += texture(uTex, vUv + uDir * 3.230769).rgb * 0.070270;
    sum += texture(uTex, vUv - uDir * 3.230769).rgb * 0.070270;
    fragColor = vec4(sum, 1.0);
}
"""

    const val POST_FRAG = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uSceneTex;
uniform sampler2D uBloomTex;
uniform float uExposure;
uniform vec3 uGradeTint;
uniform float uBloomStrength;
uniform float uMotionBlur;
uniform float uDamagePulse;
uniform float uHitAberration;
uniform float uSniperScope;
uniform float uTime;
out vec4 fragColor;

vec3 acesToneMap(vec3 x) {
    const float a = 2.51;
    const float b = 0.03;
    const float c = 2.43;
    const float d = 0.59;
    const float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

void main() {
    vec2 center = vUv - 0.5;
    float dist = length(center);

    // Subtle radial motion blur proportional to camera swipe/sprint/blast
    vec3 sceneCol;
    if (uMotionBlur > 0.01) {
        vec2 blurDir = center * uMotionBlur * 0.022;
        sceneCol = texture(uSceneTex, vUv).rgb * 0.42;
        sceneCol += texture(uSceneTex, clamp(vUv - blurDir, 0.0, 1.0)).rgb * 0.24;
        sceneCol += texture(uSceneTex, clamp(vUv - blurDir * 2.0, 0.0, 1.0)).rgb * 0.18;
        sceneCol += texture(uSceneTex, clamp(vUv + blurDir, 0.0, 1.0)).rgb * 0.16;
    } else if (uHitAberration > 0.01) {
        vec2 ca = center * uHitAberration * 0.014;
        sceneCol = vec3(
            texture(uSceneTex, clamp(vUv + ca, 0.0, 1.0)).r,
            texture(uSceneTex, vUv).g,
            texture(uSceneTex, clamp(vUv - ca, 0.0, 1.0)).b
        );
    } else {
        sceneCol = texture(uSceneTex, vUv).rgb;
    }

    vec3 bloomCol = texture(uBloomTex, vUv).rgb * uBloomStrength;
    // Subtle anamorphic horizontal flare streak across bright lights/muzzle flashes
    vec3 flareL = texture(uBloomTex, clamp(vUv + vec2(0.055, 0.0), 0.0, 1.0)).rgb;
    vec3 flareR = texture(uBloomTex, clamp(vUv - vec2(0.055, 0.0), 0.0, 1.0)).rgb;
    vec3 anamorphic = (flareL + flareR) * vec3(0.45, 0.72, 1.0) * uBloomStrength * 0.28;
    vec3 col = (sceneCol + bloomCol + anamorphic) * uExposure;

    // ACES Filmic Tone Mapping + Cinematic Color Grading
    col = acesToneMap(col);
    col *= uGradeTint;
    float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
    col = mix(vec3(luma), col, 1.12); // rich tactical contrast
    col = pow(max(col, vec3(0.0)), vec3(0.95));

    // Subtle film vignette + low-health crimson edge pulse
    float vig = smoothstep(0.95, 0.32, dist);
    col *= mix(0.68, 1.0, vig);
    if (uDamagePulse > 0.01) {
        float redEdge = smoothstep(0.22, 0.78, dist) * uDamagePulse;
        col = mix(col, vec3(0.75, 0.05, 0.04), clamp(redEdge * 0.78, 0.0, 0.72));
    }

    // Precision sniper scope vignette overlay when scoped
    if (uSniperScope > 0.5) {
        float aspect = 1.77;
        float sd = length(vec2(center.x * aspect, center.y));
        float mask = 1.0 - smoothstep(0.39, 0.44, sd);
        col *= mask;
    }

    // Subtle cinematic micro grain
    float grain = (fract(sin(dot(vUv * 512.0 + uTime * 3.1, vec2(12.9898, 78.233))) * 43758.5453) - 0.5) * 0.016;
    col = clamp(col + grain, 0.0, 1.0);

    fragColor = vec4(col, 1.0);
}
"""

    fun compileProgram(vertSrc: String, fragSrc: String, name: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc, "$name.vert")
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc, "$name.frag")
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link error ($name): ${GLES30.glGetProgramInfoLog(program)}")
            GLES30.glDeleteProgram(program)
            return 0
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, src: String, label: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile error ($label): ${GLES30.glGetShaderInfoLog(shader)}")
        }
        return shader
    }
}
