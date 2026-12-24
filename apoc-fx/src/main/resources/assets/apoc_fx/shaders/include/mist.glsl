// The atmosphere's mist (apoc-fx): on the ground in patches that drift, and in pools where the land is low. After
// haze.glsl and clouds.glsl. The line of sight is cut in pieces; in each the land's height is taken to run straight from
// one end to the other, so what lies along it has a closed form and no steps show. Positions are relative to the camera.

uniform sampler2D GroundSampler;  // GroundMap: r the ground's height, g how deep a pool is over it, b how much is known, a how high a house stands on it
uniform vec3 MistColor;           // already darkened for the time of day
uniform vec4 MistShape;           // x: density at the ground; y: how fast it thins upwards, per block; z: share of the ground under it; w: blocks at which it is gone
uniform vec4 MistPlace;           // xy: the camera in the pattern of patches, in textures; z: textures a block; w: how much of the pools there is
uniform vec4 GroundPlace;         // xy: the camera in the map, in textures; z: textures a block; w: the camera's height
uniform float MistPieces;

const float MIST_CLEAR = 30.0;     // MistMath.CLEAR
const float MIST_GROUND = 0.67;    // MistMath.GROUND
const float MIST_FURTHER = 0.09;   // MistMath.FURTHER
const float MIST_RISING = 0.03;    // MistMath.RISING
const float MIST_RISES = 0.2;      // MistMath.RISES
const float MIST_STANDS = 0.44;    // MistMath.STANDS
const float MIST_MAN = 2.5;        // MistMath.MAN
const float MIST_OVER = 4.5;       // MistMath.OVER
const float MIST_UNDER = -1.0;     // the map is coarse: the ground may lie so much lower than in it
const float POOL_DENSITY = 0.055;  // MistMath.POOL_DENSITY
const float POOL_FAR = 224.0;
const float HANGING = 0.05;        // the density of what hangs on a far hill, over the pools
const float POOL_SOFT = 2.5;       // blocks from the top of a pool to where it is whole

vec4 mistGround(vec3 at) {
    return texture(GroundSampler, GroundPlace.xy + at.xz * GroundPlace.z);
}

// The integral of how whole a pool is, from its top down.
float poolBelow(float depth) {
    float d = max(depth, 0.0);
    return d < POOL_SOFT ? d * d / (2.0 * POOL_SOFT) : d - 0.5 * POOL_SOFT;
}

// How much of what is known of the ground counts at a height over it: nothing within a house. Its walls stand between two
// cells of the map, where only half its height is left.
float mistKnown(vec4 ground, float height) {
    return ground.b * (1.0 - clamp(2.0 * ground.a - max(height, 0.0), 0.0, 1.0));
}

// How far a place is in the open: not in a house, a cellar or a tunnel. Beyond the map all of it is.
float mistOpen(vec3 at) {
    vec4 ground = mistGround(at);
    float height = GroundPlace.w + at.y - ground.r;
    return mix(clamp(height + 3.0, 0.0, 1.0) * mistKnown(ground, height), 1.0, smoothstep(200.0, 240.0, max(abs(at.x), abs(at.z))));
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
    float h0 = GroundPlace.w + dir.y * t0 - g0.r, known0 = mistKnown(g0, h0);
    for (float i = 1.0; i <= MistPieces; i += 1.0) {
        float s = i / MistPieces;
        float t1 = start + (end - start) * s * mix(s, 1.0, 0.35);
        vec4 g1 = mistGround(dir * t1);
        float h1 = GroundPlace.w + dir.y * t1 - g1.r, known1 = mistKnown(g1, h1);
        // Nothing under the ground, in a cellar, a tunnel or a large house, nor under water: only so much of the piece as is over it.
        float bottom = min(h0, h1), top = max(h0, h1);
        float part = top <= MIST_UNDER ? 0.0 : bottom >= MIST_UNDER ? 1.0 : (top - MIST_UNDER) / (top - bottom);
        float len = part * (t1 - t0), a = max(h0, 0.0), b = max(h1, 0.0);
        // Most of it lies near the lower end of the piece, and there the pattern is taken: seen from above it is torn as it
        // is at the ground, and not as in the air before it. The longer that is, the coarser: 128 is a quarter of the texture's texels.
        float reach = len * min(0.5, 1.0 / max(MistShape.y * abs(b - a), 0.001)), mid = h0 >= h1 ? t0 + len - reach : t1 - len + reach;
        vec2 place = MistPlace.xy + dir.xz * mid * MistPlace.z;
        float coarse = clamp(log2(2.0 * reach * MistPlace.z * 128.0), 0.0, 3.0);
        vec4 air = textureLod(AirSampler, place, coarse);
        // And finer, for torn edges.
        float torn = textureLod(AirSampler, 4.0 * place, coarse + 2.0).g;
        // Thicker in the middle of a patch, and here and there a bank that stands higher.
        float patches = smoothstep(edge - 0.14, edge + 0.18, air.b + 0.5 * (air.g - 0.5) + 0.45 * (torn - 0.5));
        float k = MistShape.y / (0.5 + 0.7 * patches + smoothstep(0.6, 0.95, air.a));
        float low = abs(b - a) < 0.02 ? exp(-k * a) : (exp(-k * a) - exp(-k * b)) / (k * (b - a));
        float add = MistShape.x * patches * low * (1.0 - smoothstep(0.6 * MistShape.w, MistShape.w, mid));
        if (pools) {
            // Its top is not quite even, and goes with the drift.
            float uneven = (air.b + air.g - 1.0) * 2.0;
            float d0 = g0.g + uneven - a, d1 = g1.g + uneven - b;
            float whole = abs(d1 - d0) < 0.02 ? clamp(0.5 * (d0 + d1) / POOL_SOFT, 0.0, 1.0) : (poolBelow(d1) - poolBelow(d0)) / (d1 - d0);
            // And torn, before the side of a hill far off, higher than the pools and lower than its top.
            float hill = -0.5 * (g0.g + g1.g), high = 0.5 * (h0 + h1);
            float hangs = smoothstep(2.0, 7.0, hill) * (1.0 - smoothstep(22.0, 40.0, hill)) * smoothstep(-1.0, 4.0, high) * (1.0 - smoothstep(12.0, 26.0, high));
            hangs *= smoothstep(60.0, 100.0, mid) * smoothstep(0.55, 0.9, air.b);
            add += MistPlace.w * (POOL_DENSITY * whole + HANGING * hangs) * (1.0 - smoothstep(0.7 * POOL_FAR, POOL_FAR, mid));
        }
        // Not at one's feet: what is near keeps its dark tones, and the mist lies behind it.
        add *= 0.5 * (known0 + known1) * len * smoothstep(5.0, 16.0, mid);
        sum += add;
        way += add * mid;
        t0 = t1;
        g0 = g1;
        h0 = h1;
        known0 = known1;
    }
    if (sum <= 0.0) return vec2(0.0);
    // Nothing within MIST_CLEAR blocks is more than half covered, by the haze and the mist together (MistMath).
    float rises = smoothstep(0.0, MIST_RISES, dir.y), further = mix(MIST_FURTHER, MIST_RISING, rises);
    float ground = MIST_GROUND + further * max(dist - MIST_CLEAR, 0.0), stands = MIST_STANDS * max(dist, MIST_CLEAR) / MIST_CLEAR;
    float man = clamp(h0 - 0.5, 0.0, 1.0) * (1.0 - smoothstep(MIST_MAN, MIST_OVER, h0)) * (1.0 - rises);
    float room = max(mix(ground, stands, man) - hazeOptical(dir.y, min(HazeClear, dist), dist), 0.0);
    return vec2(room > 0.0 ? room * (1.0 - exp(-sum / room)) : 0.0, way / sum);
}
