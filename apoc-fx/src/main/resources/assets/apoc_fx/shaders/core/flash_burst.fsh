#version 150

// Transient world-space whitish flash illumination bursts (flashbang detonations).
// Uses a per-burst 32x32x32 block-light BFS grid packed into RGBA channels of BurstGridSampler so light fills open
// rooms and spills through doorways without bleeding through sealed walls, illuminating dark areas and bleaching
// surfaces toward stark flash-white over 0.2-0.3 seconds.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform sampler2D BurstGridSampler;

uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;

uniform vec4 BurstCenter0; // xyz: camera-relative blast pos, w: radius
uniform vec4 BurstCenter1;
uniform vec4 BurstCenter2;
uniform vec4 BurstCenter3;
uniform vec4 BurstOrigin0; // xyz: camera-relative grid corner, w: current power
uniform vec4 BurstOrigin1;
uniform vec4 BurstOrigin2;
uniform vec4 BurstOrigin3;

in vec2 texCoord;

out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const vec3 FLASH_WHITE = vec3(0.96, 0.98, 1.00);
const float GRID_SPAN = 32.0;

vec3 unprojectPos(vec2 at, float rawZ) {
    vec4 ndc = InvViewProjMat * vec4(at * 2.0 - 1.0, rawZ * 2.0 - 1.0, 1.0);
    return ndc.xyz / ndc.w;
}

vec3 surfaceNormal(vec3 pos) {
    vec2 px = 1.0 / ScreenSize;
    vec3 leftP = unprojectPos(texCoord - vec2(px.x, 0.0), texture(DepthSampler, texCoord - vec2(px.x, 0.0)).r);
    vec3 rightP = unprojectPos(texCoord + vec2(px.x, 0.0), texture(DepthSampler, texCoord + vec2(px.x, 0.0)).r);
    vec3 downP = unprojectPos(texCoord - vec2(0.0, px.y), texture(DepthSampler, texCoord - vec2(0.0, px.y)).r);
    vec3 upP = unprojectPos(texCoord + vec2(0.0, px.y), texture(DepthSampler, texCoord + vec2(0.0, px.y)).r);
    vec3 across = dot(pos - leftP, pos - leftP) < dot(rightP - pos, rightP - pos) ? pos - leftP : rightP - pos;
    vec3 vert = dot(pos - downP, pos - downP) < dot(upP - pos, upP - pos) ? pos - downP : upP - pos;
    vec3 norm = cross(across, vert);
    float mag = length(norm);
    if (mag < 1.0e-9) return -normalize(pos);
    norm /= mag;
    return dot(norm, pos) > 0.0 ? -norm : norm;
}

float channelOf(vec4 texVal, int slotIdx) {
    if (slotIdx == 0) return texVal.r;
    if (slotIdx == 1) return texVal.g;
    if (slotIdx == 2) return texVal.b;
    return texVal.a;
}

// Trilinearly reads the 32x32x32 wall-occluded flood visibility at camera-relative position relPos.
float floodAt(int slotIdx, vec3 relPos, vec3 gridCorner) {
    vec3 localP = relPos - gridCorner - vec3(0.5);
    vec3 baseCell = floor(localP);
    vec3 fracPart = localP - baseCell;
    float total = 0.0;
    for (int idx = 0; idx < 8; idx++) {
        vec3 side = vec3(float(idx & 1), float((idx >> 1) & 1), float((idx >> 2) & 1));
        vec3 cell = baseCell + side;
        if (any(lessThan(cell, vec3(0.0))) || any(greaterThanEqual(cell, vec3(GRID_SPAN)))) continue;
        vec3 w3 = mix(1.0 - fracPart, fracPart, side);
        float weight = w3.x * w3.y * w3.z;
        if (weight < 0.001) continue;
        vec4 fetched = texelFetch(BurstGridSampler, ivec2(int(cell.x), int(cell.y * GRID_SPAN + cell.z)), 0);
        total += channelOf(fetched, slotIdx) * weight;
    }
    return total;
}

void accumulateBurst(
        int slotIdx, vec4 centerData, vec4 originData,
        bool isHand, float worldDepth, vec3 worldPos, vec3 norm, vec3 viewRay, float seenDist,
        inout float surfLit, inout float airGlow) {
    float power = originData.w;
    if (power <= 0.0001 || centerData.w <= 0.01) return;

    vec3 blastRel = centerData.xyz;
    float reach = centerData.w;
    vec3 gridCorner = originData.xyz;

    // 1. Area surface illumination + whitish wash (respects walls via the 32x32x32 flood grid).
    if (isHand || worldDepth < 1.0) {
        vec3 surfSample = isHand ? vec3(0.0) : (worldPos + norm * 0.45);
        vec3 delta = blastRel - surfSample;
        float dist = length(delta);
        if (dist < reach) {
            float flood = floodAt(slotIdx, surfSample, gridCorner);
            if (flood > 0.002) {
                float radFall = pow(clamp(1.0 - dist / reach, 0.0, 1.0), 1.05);
                float vis = smoothstep(0.0, 0.18, flood);
                float spatial = mix(radFall * vis, flood, 0.22);
                float incidence = isHand ? 0.60 : (0.48 + 0.52 * max(dot(norm, delta / max(dist, 1.0e-4)), 0.0));
                surfLit += power * spatial * incidence * 1.18;
            }
        }
    }

    // 2. Occluded flash core & doorway-spill volumetric glare (replaces vanilla ParticleTypes.FLASH from afar).
    if (!isHand) {
        float along = clamp(dot(blastRel, viewRay), 0.0, seenDist);
        vec3 closest = viewRay * along;
        float off = length(blastRel - closest);
        if (off < reach * 0.85) {
            float airFlood = floodAt(slotIdx, closest, gridCorner);
            if (airFlood > 0.01) {
                float core = exp(-off * off * 3.8) * 1.15;
                float halo = exp(-off * off * 0.24) * 0.48;
                float airVis = smoothstep(0.01, 0.25, airFlood);
                airGlow += power * (core + halo) * airVis;
            }
        }
    }
}

void main() {
    vec3 col = texture(DiffuseSampler, texCoord).rgb;
    float worldDepth = texture(DepthSampler, texCoord).r;
    float nearZ = texture(NearSampler, texCoord).r;
    bool isHand = nearZ < 1.0 && length(unprojectPos(texCoord, nearZ)) < NearHand;

    vec3 worldPos = unprojectPos(texCoord, worldDepth);
    float seenDist = worldDepth < 1.0 ? length(worldPos) : 512.0;
    vec3 viewRay = worldPos / max(length(worldPos), 1.0e-4);
    vec3 norm = (!isHand && worldDepth < 1.0) ? surfaceNormal(worldPos) : -viewRay;

    float surfLit = 0.0;
    float airGlow = 0.0;

    accumulateBurst(0, BurstCenter0, BurstOrigin0, isHand, worldDepth, worldPos, norm, viewRay, seenDist, surfLit, airGlow);
    accumulateBurst(1, BurstCenter1, BurstOrigin1, isHand, worldDepth, worldPos, norm, viewRay, seenDist, surfLit, airGlow);
    accumulateBurst(2, BurstCenter2, BurstOrigin2, isHand, worldDepth, worldPos, norm, viewRay, seenDist, surfLit, airGlow);
    accumulateBurst(3, BurstCenter3, BurstOrigin3, isHand, worldDepth, worldPos, norm, viewRay, seenDist, surfLit, airGlow);

    if (surfLit > 0.0005) {
        float w = clamp(surfLit, 0.0, 2.0);
        // Lift dark night surfaces so bricks/entities illuminate clearly, then bleach/whiten toward stark flash-white.
        vec3 lifted = col * (1.0 + 9.5 * w) + vec3(0.28, 0.29, 0.31) * w;
        float lum = dot(lifted, LUMA);
        vec3 bleached = mix(lifted, vec3(lum), clamp(w * 0.78, 0.0, 0.90));
        float wash = 1.0 - exp(-1.55 * w);
        vec3 screened = 1.0 - (1.0 - clamp(bleached, 0.0, 1.0)) * (1.0 - FLASH_WHITE * wash * 0.88);
        col = mix(col, screened, clamp(w * 1.30, 0.0, 1.0));
    }

    if (airGlow > 0.0005) {
        float g = 1.0 - exp(-airGlow * 1.15);
        col = 1.0 - (1.0 - col) * (1.0 - FLASH_WHITE * g);
    }

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
