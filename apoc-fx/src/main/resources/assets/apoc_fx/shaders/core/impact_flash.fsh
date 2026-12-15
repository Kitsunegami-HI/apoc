#version 150

// Flashbang impact frame sequence -> pitch black recovery.
// Reads only finished DiffuseSampler + DepthSampler + NearSampler (hand depth), matching vanilla, Sodium and Iris.
// Avoids every GLSL built-in/reserved identifier in declarations (checked by ShaderNamesTest).

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform vec4 LightScreen;   // xy: source UV, z: source clip depth 0..1, w: 1 if projected in front
uniform vec4 FlashParams;   // x: stage (0 recover/black, 1 silhouette, 2 engulf, 3 invert->black), y: blackness, z: collapse, w: seed
uniform float NearHand;

in vec2 texCoord;
out vec4 fragColor;

const float PI = 3.14159265;
const float TAU = 6.28318531;
const float SPOKES = 1500.0;
const int RING_TAPS = 12;
const int RAY_STEPS = 8;

float lumaOf(vec3 col) {
    return dot(col, vec3(0.2126, 0.7152, 0.0722));
}

float hashVal(float v) {
    return fract(sin(v * 91.17 + FlashParams.w * 37.73) * 43758.5453);
}

vec3 posAt(vec2 uv, float zVal) {
    vec4 ndc = InvViewProjMat * vec4(uv * 2.0 - 1.0, zVal * 2.0 - 1.0, 1.0);
    return ndc.xyz / ndc.w;
}

float depthVal(vec2 uv) {
    float nearZ = texture(NearSampler, uv).r;
    if (nearZ < 1.0 && length(posAt(uv, nearZ)) < NearHand) return 0.0;
    return texture(DepthSampler, uv).r;
}

float sceneMeanLuma() {
    float sum = lumaOf(texture(DiffuseSampler, vec2(0.5, 0.5)).rgb);
    sum += lumaOf(texture(DiffuseSampler, vec2(0.25, 0.25)).rgb);
    sum += lumaOf(texture(DiffuseSampler, vec2(0.75, 0.25)).rgb);
    sum += lumaOf(texture(DiffuseSampler, vec2(0.25, 0.75)).rgb);
    sum += lumaOf(texture(DiffuseSampler, vec2(0.75, 0.75)).rgb);
    return sum * 0.2;
}

vec3 ringSample(vec2 uv, vec2 texelOff) {
    float lumSum = lumaOf(texture(DiffuseSampler, uv).rgb);
    vec2 grad = vec2(0.0);
    for (int idx = 0; idx < RING_TAPS; idx++) {
        float ang = float(idx) * TAU / float(RING_TAPS);
        vec2 offsetDir = vec2(cos(ang), sin(ang));
        float lum = lumaOf(texture(DiffuseSampler, uv + offsetDir * texelOff).rgb);
        lumSum += lum;
        grad += offsetDir * lum;
    }
    return vec3(lumSum / float(RING_TAPS + 1), grad / float(RING_TAPS) * 2.0);
}

bool surfaceBacklit(vec2 uv, vec2 pxSize, vec3 lightRelPos) {
    float dVal = depthVal(uv);
    if (dVal >= 1.0) return false;
    if (dVal <= 0.0) return true;
    if (LightScreen.w > 0.5 && dVal >= LightScreen.z) return false;

    vec3 surfP = posAt(uv, dVal);
    vec3 rVec = posAt(uv + vec2(pxSize.x, 0.0), depthVal(uv + vec2(pxSize.x, 0.0))) - surfP;
    vec3 lVec = surfP - posAt(uv - vec2(pxSize.x, 0.0), depthVal(uv - vec2(pxSize.x, 0.0)));
    vec3 uVec = posAt(uv + vec2(0.0, pxSize.y), depthVal(uv + vec2(0.0, pxSize.y))) - surfP;
    vec3 dVec = surfP - posAt(uv - vec2(0.0, pxSize.y), depthVal(uv - vec2(0.0, pxSize.y)));
    vec3 dxBest = dot(rVec, rVec) < dot(lVec, lVec) ? rVec : lVec;
    vec3 dyBest = dot(uVec, uVec) < dot(dVec, dVec) ? uVec : dVec;
    vec3 surfNorm = cross(dxBest, dyBest);
    if (dot(surfNorm, surfP) > 0.0) surfNorm = -surfNorm;

    vec3 toSrc = lightRelPos - surfP;
    return dot(surfNorm, toSrc) < -0.15 * length(surfNorm) * length(toSrc);
}

bool edgeContour(vec2 uv, vec2 pxSize) {
    float dCenter = depthVal(uv);
    float dRight = depthVal(uv + vec2(pxSize.x * 2.0, 0.0));
    float dUp = depthVal(uv + vec2(0.0, pxSize.y * 2.0));
    if (abs(dCenter - dRight) > 0.015 || abs(dCenter - dUp) > 0.015) return true;
    float lumC = lumaOf(texture(DiffuseSampler, uv).rgb);
    float lumR = lumaOf(texture(DiffuseSampler, uv + vec2(pxSize.x * 2.0, 0.0)).rgb);
    return abs(lumC - lumR) > 0.14;
}

bool insideCore(float rad, float angNorm, float coreRad, float abstractAmt) {
    float spokesAng = angNorm * 72.0;
    float taper = 1.0 - abs(fract(spokesAng) * 2.0 - 1.0);
    float spikes = (0.04 + 0.22 * abstractAmt) * pow(hashVal(floor(spokesAng) * 3.1), 6.0) * taper * taper;
    float starAxis = pow(abs(cos(2.0 * angNorm * TAU)), 420.0) * (0.3 + 0.35 * abstractAmt);
    return rad < coreRad + spikes + starAxis;
}

float impactInk(vec2 uv, vec2 pxSize, float coreRad, float abstractAmt, vec3 lightRelPos, float meanLum) {
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 centerUv = LightScreen.xy;
    vec2 delta = (uv - centerUv) * vec2(aspect, 1.0);
    float rad = max(length(delta), 1.0e-4);
    float angNorm = (atan(delta.y, delta.x) + PI) / TAU;
    float spokeId = floor(angNorm * SPOKES);
    float hA = hashVal(spokeId);
    float hB = hashVal(spokeId * 1.37 + 3.1);
    vec2 toCenter = -delta / rad / vec2(aspect, 1.0);

    if (insideCore(rad, angNorm, coreRad, abstractAmt)) return 0.0;

    vec2 baseUv = uv + toCenter * (hA - 0.5) * (0.008 + abstractAmt * 0.045);
    bool isBacklit = surfaceBacklit(baseUv, pxSize, lightRelPos);
    float inkAmt = isBacklit ? 1.0 : 0.0;

    if (isBacklit) {
        if (!surfaceBacklit(baseUv + toCenter * pxSize.y * (3.0 + abstractAmt * 10.0), pxSize, lightRelPos)) inkAmt = 0.0;
        if (hashVal(spokeId * 5.1 + floor(rad * 6.0 + hA * 3.0)) > 0.985 - abstractAmt * 0.04) inkAmt = 0.0;
    } else {
        float reach = (0.015 + 0.2 * hB * hB) * (0.4 + abstractAmt * 1.35);
        for (int idx = 1; idx <= RAY_STEPS; idx++) {
            vec2 probeUv = baseUv + toCenter * reach * float(idx) / float(RAY_STEPS);
            if (surfaceBacklit(probeUv, pxSize, lightRelPos) || edgeContour(probeUv, pxSize)) {
                inkAmt = 1.0;
                break;
            }
        }
        inkAmt *= step(0.22 - abstractAmt * 0.12, hashVal(spokeId * 2.3 + floor(rad * 18.0 + hA * 7.0)));
        if (edgeContour(baseUv, pxSize)) inkAmt = 1.0;

        vec3 ringInfo = ringSample(baseUv, vec2(ScreenSize.y / 720.0 * 7.0) / ScreenSize);
        float thresh = clamp(meanLum * 0.55, 0.04, 0.45);
        float darkAmt = 1.0 - smoothstep(thresh * 0.5, thresh, ringInfo.x);
        if (hashVal(spokeId * 1.37 + floor(rad * 7.0 + hA * 11.0) * 13.1) < darkAmt) inkAmt = 1.0;

        float speedLines = step(0.986 - abstractAmt * 0.025, hashVal(floor(angNorm * SPOKES * 0.5) * 0.37));
        inkAmt = max(inkAmt, speedLines * smoothstep(coreRad, coreRad + 0.12, rad));
    }
    return inkAmt;
}

void main() {
    float stg = FlashParams.x;
    float blackness = FlashParams.y;
    float collapse = FlashParams.z;
    vec3 src = texture(DiffuseSampler, texCoord).rgb;

    if (stg < 0.5) {
        float lum = lumaOf(src);
        vec3 stunned = mix(src, vec3(lum), clamp(blackness * 0.45, 0.0, 0.45));
        fragColor = vec4(mix(stunned, vec3(0.0), blackness), 1.0);
        return;
    }

    vec2 pxSize = 1.0 / ScreenSize;
    float meanLum = sceneMeanLuma();
    vec3 lightRelPos = LightScreen.w > 0.5
            ? posAt(clamp(LightScreen.xy, vec2(0.0), vec2(1.0)), clamp(LightScreen.z, 0.01, 0.999))
            : posAt(vec2(0.5, 0.5), 0.99);

    if (stg < 1.5) {
        float ink = impactInk(texCoord, pxSize, 0.08, 0.28, lightRelPos, meanLum);
        fragColor = vec4(vec3(1.0 - ink), 1.0);
        return;
    }

    if (stg < 2.5) {
        float ink = impactInk(texCoord, pxSize, 0.22, 0.78, lightRelPos, meanLum);
        fragColor = vec4(vec3(1.0 - ink), 1.0);
        return;
    }

    // Stage 3: single inversion to black-paper white-ink, then smoothly collapses to sustained blackout.
    float invInk = impactInk(texCoord, pxSize, 0.28, 0.92, lightRelPos, meanLum);
    vec2 aspectDelta = (texCoord - LightScreen.xy) * vec2(ScreenSize.x / max(ScreenSize.y, 1.0), 1.0);
    float distRad = length(aspectDelta);
    float angDeg = (atan(aspectDelta.y, aspectDelta.x) + PI) / TAU * 260.0;
    float lineW = 0.5 * step(0.93, hashVal(floor(angDeg) * 2.71)) * smoothstep(0.06, 0.3, distRad);
    float whiteSpeed = step(abs(fract(angDeg) - 0.5), lineW * (1.0 - smoothstep(0.3, 1.1, distRad)));
    vec3 negCol = vec3(max(invInk, whiteSpeed)) * (1.0 - collapse);
    vec3 stunned = mix(src, vec3(lumaOf(src)), clamp(blackness * 0.45, 0.0, 0.45));
    vec3 settle = mix(stunned, vec3(0.0), blackness);
    fragColor = vec4(mix(negCol, settle, smoothstep(0.55, 1.0, collapse)), 1.0);
}
