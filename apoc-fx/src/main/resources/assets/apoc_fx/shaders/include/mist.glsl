// The atmosphere's mist (apoc-fx): on the ground in patches that drift, and in pools where the land is low. After
// haze.glsl and clouds.glsl. The line of sight is cut in pieces; in each the land's height is taken to run straight from
// one end to the other, so what lies along it has a closed form and no steps show. Positions are relative to the camera.

uniform sampler2D GroundSampler;  // GroundMap: r the ground's height, g how deep a pool is over it, b how much is known
uniform vec3 MistColor;           // already darkened for the time of day
uniform vec4 MistShape;           // x: density at the ground; y: how fast it thins upwards, per block; z: share of the ground under it; w: blocks at which it is gone
uniform vec4 MistPlace;           // xy: the camera in the pattern of patches, in textures; z: textures a block; w: how much of the pools there is
uniform vec4 GroundPlace;         // xy: the camera in the map, in textures; z: textures a block; w: the camera's height
uniform float MistPieces;

const float MIST_CLEAR = 30.0;     // MistMath.CLEAR
const float MIST_GROUND = 0.67;    // MistMath.GROUND
const float MIST_FURTHER = 0.09;   // MistMath.FURTHER
const float MIST_STANDS = 0.44;    // MistMath.STANDS
const float MIST_UNDER = -1.0;     // the map is coarse: the ground may lie so much lower than in it
const float POOL_DENSITY = 0.055;  // MistMath.POOL_DENSITY
const float POOL_FAR = 224.0;
const float POOL_SOFT = 2.5;       // blocks from the top of a pool to where it is whole

vec4 mistGround(vec3 at) {
    return texture(GroundSampler, GroundPlace.xy + at.xz * GroundPlace.z);
}

// The integral of how whole a pool is, from its top down.
float poolBelow(float depth) {
    float d = max(depth, 0.0);
    return d < POOL_SOFT ? d * d / (2.0 * POOL_SOFT) : d - 0.5 * POOL_SOFT;
}

// How thick mist lies along a line of sight (x, an optical depth), and how far off the most of it is (y).
vec2 mistAlong(vec3 dir, float dist) {
    bool pools = MistPlace.w > 0.0;
    float end = min(dist, pools ? POOL_FAR : MistShape.w);
    float start = HazeClear;
    if (end <= start || MistShape.x <= 0.0 && !pools) return vec2(0.0);
    float edge = 1.0 - MistShape.z, sum = 0.0, way = 0.0;
    float t0 = start;
    vec4 g0 = mistGround(dir * t0);
    float h0 = GroundPlace.w + dir.y * t0 - g0.r;
    for (float i = 1.0; i <= MistPieces; i += 1.0) {
        float s = i / MistPieces;
        float t1 = start + (end - start) * s * mix(s, 1.0, 0.35);
        vec4 g1 = mistGround(dir * t1);
        float h1 = GroundPlace.w + dir.y * t1 - g1.r;
        // Nothing under the ground, in a cellar, a tunnel or a large house, nor under water: only so much of the piece as is over it.
        float bottom = min(h0, h1), top = max(h0, h1);
        float part = top <= MIST_UNDER ? 0.0 : bottom >= MIST_UNDER ? 1.0 : (top - MIST_UNDER) / (top - bottom);
        float len = part * (t1 - t0), mid = h0 >= h1 ? t0 + 0.5 * len : t1 - 0.5 * len;
        // The longer the piece the coarser the pattern: 128 is a quarter of the texture's texels.
        vec4 air = textureLod(AirSampler, MistPlace.xy + dir.xz * mid * MistPlace.z, clamp(log2((t1 - t0) * MistPlace.z * 128.0), 0.0, 3.0));
        // Thicker in the middle of a patch, and here and there a bank that stands higher.
        float patches = smoothstep(edge - 0.18, edge + 0.22, air.b + 0.4 * (air.g - 0.5));
        float a = max(h0, 0.0), b = max(h1, 0.0), k = MistShape.y / (0.5 + 0.7 * patches + smoothstep(0.6, 0.95, air.a));
        float low = abs(b - a) < 0.02 ? exp(-k * a) : (exp(-k * a) - exp(-k * b)) / (k * (b - a));
        float add = MistShape.x * patches * low * (1.0 - smoothstep(0.6 * MistShape.w, MistShape.w, mid));
        if (pools) {
            // Its top is not quite even, and goes with the drift.
            float uneven = (air.b + air.g - 1.0) * 2.0;
            float d0 = g0.g + uneven - a, d1 = g1.g + uneven - b;
            float whole = abs(d1 - d0) < 0.02 ? clamp(0.5 * (d0 + d1) / POOL_SOFT, 0.0, 1.0) : (poolBelow(d1) - poolBelow(d0)) / (d1 - d0);
            add += POOL_DENSITY * MistPlace.w * whole * (1.0 - smoothstep(0.7 * POOL_FAR, POOL_FAR, mid));
        }
        add *= 0.5 * (g0.b + g1.b) * len;
        sum += add;
        way += add * mid;
        t0 = t1;
        g0 = g1;
        h0 = h1;
    }
    if (sum <= 0.0) return vec2(0.0);
    // Nothing within MIST_CLEAR blocks is more than half covered, by the haze and the mist together (MistMath).
    float ground = MIST_GROUND + MIST_FURTHER * max(dist - MIST_CLEAR, 0.0), stands = MIST_STANDS * max(dist, MIST_CLEAR) / MIST_CLEAR;
    float room = max(mix(ground, stands, clamp(h0 - 0.5, 0.0, 1.0)) - hazeOptical(dir.y, min(HazeClear, dist), dist), 0.0);
    return vec2(room > 0.0 ? room * (1.0 - exp(-sum / room)) : 0.0, way / sum);
}
