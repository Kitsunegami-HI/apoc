#version 150

// Acoustic concussion / stun post-processing: orbiting double-vision ghosting with subtle chromatic edge separation,
// radial peripheral blur smear, washed dazed tone, and cold slate tunnel vignette. Reads only finished DiffuseSampler
// and half-res BlurSampler; zero screen-pinned static textures, identical under vanilla, Sodium and Iris.

uniform sampler2D DiffuseSampler;
uniform sampler2D BlurSampler;
uniform vec2 OutSize;
uniform vec4 StunParams; // x: visibleAmount (0..1), y: ghostScale (0..1, scaled by screenEffectScale), z: timeSec, w: phase

in vec2 texCoord;

out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float TAU = 6.28318531;

vec2 safeUv(vec2 uv) {
    return clamp(uv, vec2(0.002), vec2(0.998));
}

void main() {
    float amt = clamp(StunParams.x, 0.0, 1.0);
    float ghostAmt = clamp(StunParams.y, 0.0, 1.0);
    float timeSec = StunParams.z;
    float phaseVal = StunParams.w * TAU;

    vec2 aspect = vec2(OutSize.x / max(OutSize.y, 1.0), 1.0);
    vec2 centered = (texCoord - 0.5) * aspect;
    float rad = length(centered);
    vec2 radDir = rad > 1.0e-4 ? (centered / rad) / aspect : vec2(0.0);

    // Gentle concussive periphery warp (scaled by vanilla distortion option).
    float warpAmt = ghostAmt * 0.024 * rad * rad;
    vec2 baseUv = safeUv(texCoord - radDir * warpAmt);

    // Slow incommensurate drifting double-vision vector (under 1.2 Hz, never strobing).
    float angA = timeSec * 1.9 + phaseVal;
    float angB = timeSec * 2.6 - phaseVal * 0.7;
    vec2 driftDir = vec2(cos(angA), sin(angB) * 0.62) / aspect;
    float sep = ghostAmt * (0.015 + 0.006 * sin(timeSec * 2.2 + phaseVal));
    vec2 ghostVec = driftDir * sep;

    vec3 sharpCenter = texture(DiffuseSampler, baseUv).rgb;
    vec3 blurBase = texture(BlurSampler, baseUv).rgb;

    // Opposing double-vision echoes with subtle warm/cool chromatic split on high-contrast edges.
    vec2 uvPos = safeUv(baseUv + ghostVec);
    vec2 uvNeg = safeUv(baseUv - ghostVec * 0.85);
    vec3 ghostPos = vec3(
            texture(DiffuseSampler, safeUv(uvPos + ghostVec * 0.22)).r,
            texture(DiffuseSampler, uvPos).g,
            texture(DiffuseSampler, safeUv(uvPos - ghostVec * 0.14)).b);
    vec3 ghostNeg = vec3(
            texture(DiffuseSampler, safeUv(uvNeg - ghostVec * 0.14)).r,
            texture(DiffuseSampler, uvNeg).g,
            texture(DiffuseSampler, safeUv(uvNeg + ghostVec * 0.22)).b);
    vec3 doubled = sharpCenter * 0.50 + ghostPos * 0.28 + ghostNeg * 0.22;

    // 4-tap outward radial zoom-smear intensifying toward the periphery.
    float periph = smoothstep(0.14, 0.62, rad);
    float radialReach = (0.006 + 0.022 * periph) * amt;
    vec3 radialSum = blurBase * 0.36;
    radialSum += texture(BlurSampler, safeUv(baseUv - radDir * radialReach * 0.5)).rgb * 0.24;
    radialSum += texture(BlurSampler, safeUv(baseUv + radDir * radialReach * 0.5)).rgb * 0.20;
    radialSum += texture(BlurSampler, safeUv(baseUv - radDir * radialReach)).rgb * 0.12;
    radialSum += texture(BlurSampler, safeUv(baseUv + radDir * radialReach)).rgb * 0.08;

    float blurMix = clamp(amt * (0.34 + 0.54 * periph), 0.0, 0.90);
    vec3 col = mix(doubled, radialSum, blurMix);

    // Dazed desaturated contrast wash + subtle highlight haze + cold slate peripheral tunnel vignette.
    float lum = dot(col, LUMA);
    vec3 desat = mix(col, vec3(lum) * vec3(0.97, 0.99, 1.03), amt * 0.44);
    vec3 washed = mix(desat, desat * 0.86 + vec3(0.11, 0.115, 0.125), amt * 0.42);
    float tunnel = smoothstep(0.28, 0.84, rad) * amt * 0.36;
    vec3 finalCol = mix(washed, washed * vec3(0.56, 0.60, 0.66), tunnel);

    fragColor = vec4(clamp(finalCol, 0.0, 1.0), 1.0);
}
