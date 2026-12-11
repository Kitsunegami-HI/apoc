#version 150

// Screen-space local dynamic point & spot lights over the finished image.
// Reconstructs surface position and normal from DepthSampler, masks out walls using VoxelSampler,
// and blends desaturated linear-space recoloring + colored diffuse + soft air scatter.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform sampler2D LightDataSampler;
uniform sampler2D VoxelSampler;

uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;
uniform float LightCount;
uniform vec3 VoxelOrigin;
uniform vec3 VoxelSize;
uniform float UseVoxelShadow;

in vec2 texCoord;

out vec4 fragColor;

const int MAX_LIGHTS = 24;
const int SHADOW_STEPS = 10;

vec3 unproject(vec2 uvCoord, float rawDepth) {
    vec4 clipPos = InvViewProjMat * vec4(uvCoord * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    return clipPos.xyz / clipPos.w;
}

vec3 reconstructNormal(vec2 uvCoord, vec3 centerPos) {
    vec2 pxStep = vec2(1.0 / max(ScreenSize.x, 1.0), 1.0 / max(ScreenSize.y, 1.0));
    vec2 uvL = clamp(uvCoord - vec2(pxStep.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uvR = clamp(uvCoord + vec2(pxStep.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uvD = clamp(uvCoord - vec2(0.0, pxStep.y), vec2(0.001), vec2(0.999));
    vec2 uvU = clamp(uvCoord + vec2(0.0, pxStep.y), vec2(0.001), vec2(0.999));

    float dL = texture(DepthSampler, uvL).r;
    float dR = texture(DepthSampler, uvR).r;
    float dD = texture(DepthSampler, uvD).r;
    float dU = texture(DepthSampler, uvU).r;

    vec3 pL = dL < 1.0 ? unproject(uvL, dL) : centerPos;
    vec3 pR = dR < 1.0 ? unproject(uvR, dR) : centerPos;
    vec3 pD = dD < 1.0 ? unproject(uvD, dD) : centerPos;
    vec3 pU = dU < 1.0 ? unproject(uvU, dU) : centerPos;

    vec3 dxL = centerPos - pL;
    vec3 dxR = pR - centerPos;
    vec3 dyD = centerPos - pD;
    vec3 dyU = pU - centerPos;

    vec3 bestDx = (dL < 1.0 && (dR >= 1.0 || dot(dxL, dxL) < dot(dxR, dxR))) ? dxL : dxR;
    vec3 bestDy = (dD < 1.0 && (dU >= 1.0 || dot(dyD, dyD) < dot(dyU, dyU))) ? dyD : dyU;

    vec3 nRaw = cross(bestDx, bestDy);
    float nLenSq = dot(nRaw, nRaw);
    vec3 viewBack = normalize(-centerPos);
    if (nLenSq < 1e-10) return viewBack;
    vec3 nUnit = nRaw * inversesqrt(nLenSq);
    if (dot(nUnit, viewBack) < 0.0) nUnit = -nUnit;
    return nUnit;
}

float isSolidVoxel(vec3 relPos) {
    vec3 gridF = floor(relPos - VoxelOrigin);
    if (gridF.x < 0.0 || gridF.y < 0.0 || gridF.z < 0.0
            || gridF.x >= VoxelSize.x || gridF.y >= VoxelSize.y || gridF.z >= VoxelSize.z) {
        return 0.0;
    }
    int gx = int(gridF.x);
    int gy = int(gridF.y);
    int gz = int(gridF.z);
    int texRow = gy * int(VoxelSize.z) + gz;
    return texelFetch(VoxelSampler, ivec2(gx, texRow), 0).r;
}

float voxelOcclusion(vec3 fromPos, vec3 toPos) {
    if (UseVoxelShadow < 0.5) return 1.0;
    for (int s = 1; s <= SHADOW_STEPS; s++) {
        float frac = mix(0.08, 0.92, float(s - 1) / float(SHADOW_STEPS - 1));
        vec3 probePos = mix(fromPos, toPos, frac);
        if (isSolidVoxel(probePos) > 0.5) return 0.0;
    }
    return 1.0;
}

float coneFactor(vec3 fromLightDir, vec3 spotDir, float innerCos, float outerCos) {
    if (innerCos < -1.5) return 1.0;
    float cosVal = dot(fromLightDir, spotDir);
    return smoothstep(outerCos, innerCos, cosVal);
}

void main() {
    vec3 baseSrgb = texture(DiffuseSampler, texCoord).rgb;
    if (LightCount < 0.5) {
        fragColor = vec4(baseSrgb, 1.0);
        return;
    }

    float nearDepth = texture(NearSampler, texCoord).r;
    bool isHand = false;
    vec3 handPos = vec3(0.0);
    if (nearDepth < 1.0) {
        handPos = unproject(texCoord, nearDepth);
        if (length(handPos) < NearHand) isHand = true;
    }

    float sceneDepth = texture(DepthSampler, texCoord).r;
    bool isSky = !isHand && sceneDepth >= 1.0;

    vec3 fragPos = isHand ? handPos : (isSky ? unproject(texCoord, 0.999) : unproject(texCoord, sceneDepth));
    float viewDist = isSky ? 64.0 : length(fragPos);
    vec3 viewRay = fragPos / max(length(fragPos), 1e-4);
    vec3 surfNorm = (isHand || isSky) ? normalize(-fragPos) : reconstructNormal(texCoord, fragPos);

    vec3 tintAccum = vec3(0.0);
    float tintWeight = 0.0;
    vec3 directLight = vec3(0.0);
    vec3 bounceGlow = vec3(0.0);
    vec3 airScatter = vec3(0.0);

    for (int i = 0; i < MAX_LIGHTS; i++) {
        if (float(i) >= LightCount) break;
        vec4 d0 = texelFetch(LightDataSampler, ivec2(0, i), 0);
        vec4 d1 = texelFetch(LightDataSampler, ivec2(1, i), 0);
        vec4 d2 = texelFetch(LightDataSampler, ivec2(2, i), 0);
        vec4 d3 = texelFetch(LightDataSampler, ivec2(3, i), 0);

        vec3 lightPos = d0.xyz;
        float rad = d0.w;
        vec3 lightCol = d1.rgb;
        float strengthVal = d1.w;
        vec3 spotDir = d2.xyz;
        float innerCos = d2.w;
        float outerCos = d3.x;
        float tintDom = d3.y;
        float scatterAmt = d3.z;

        // 1. Surface illumination
        if (!isSky) {
            vec3 evalPos = isHand ? vec3(0.0) : fragPos;
            vec3 toLight = lightPos - evalPos;
            float distSq = dot(toLight, toLight);
            if (distSq < rad * rad) {
                float distVal = sqrt(max(distSq, 1e-6));
                vec3 lightDir = toLight / distVal;
                float falloff = pow(clamp(1.0 - distVal / rad, 0.0, 1.0), 1.65);
                float spotMask = coneFactor(-lightDir, spotDir, innerCos, outerCos);
                float vis = isHand ? 1.0 : voxelOcclusion(fragPos + surfNorm * 0.08, lightPos);
                if (falloff * spotMask * vis > 0.001) {
                    float ndotl = isHand ? 0.65 : clamp((dot(surfNorm, lightDir) + 0.35) / 1.35, 0.0, 1.0);
                    float eff = falloff * spotMask * vis * strengthVal;
                    float domFactor = eff * tintDom * (isHand ? 0.55 : 1.0);
                    tintAccum += lightCol * domFactor;
                    tintWeight += domFactor;
                    directLight += lightCol * (eff * ndotl);
                    bounceGlow += lightCol * (eff * 0.025);
                }
            }
        }

        // 2. Volumetric air scatter halo along the view ray
        if (!isHand && scatterAmt > 0.001) {
            float tClosest = clamp(dot(lightPos, viewRay), 0.0, viewDist);
            vec3 closestPt = viewRay * tClosest;
            float perpDist = length(closestPt - lightPos);
            float haloReach = rad * 0.65;
            if (perpDist < haloReach) {
                vec3 fromLight = closestPt - lightPos;
                float fromLen = length(fromLight);
                vec3 haloDir = fromLen > 1e-4 ? (fromLight / fromLen) : spotDir;
                float spotHalo = coneFactor(haloDir, spotDir, innerCos, outerCos);
                float haloVis = voxelOcclusion(closestPt, lightPos);
                float haloFalloff = exp(-perpDist / max(rad * 0.20, 0.25)) * (1.0 - clamp(perpDist / haloReach, 0.0, 1.0));
                float distFade = 1.0 - smoothstep(rad * 1.4, rad * 2.5, tClosest);
                airScatter += lightCol * (haloFalloff * spotHalo * haloVis * scatterAmt * strengthVal * 0.24 * (0.4 + 0.6 * distFade));
            }
        }
    }

    vec3 baseLin = pow(max(baseSrgb, vec3(0.0)), vec3(2.2));
    float lumaVal = dot(baseLin, vec3(0.2126, 0.7152, 0.0722));
    vec3 safeAlbedo = max(baseLin, vec3(0.014));

    vec3 avgTint = tintWeight > 1e-4 ? (tintAccum / tintWeight) : vec3(1.0);
    float domBlend = clamp(tintWeight, 0.0, 1.0) * 0.78;
    vec3 recolored = mix(safeAlbedo, vec3(max(lumaVal, 0.014)) * avgTint, domBlend);

    vec3 litLin = recolored * (vec3(1.0) + directLight * 2.2) + bounceGlow + airScatter;
    // Gentle highlight roll-off to preserve color saturation without hard white clipping.
    litLin = litLin / (vec3(1.0) + litLin * 0.22);

    vec3 outSrgb = pow(clamp(litLin, 0.0, 1.0), vec3(1.0 / 2.2));
    fragColor = vec4(outSrgb, 1.0);
}
