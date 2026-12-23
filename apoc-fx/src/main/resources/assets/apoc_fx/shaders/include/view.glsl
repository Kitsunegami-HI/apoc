// For the passes of what the player sees (apoc-fx): chance and grain, where in the world a pixel is, and how lit it is.

uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform sampler2D LitSampler;   // how much light of lamps there is in each block round the camera

uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;
uniform float Turn;     // another number for other grain
uniform vec3 Grain;     // amount, size, specks
uniform vec3 LitOrigin;
uniform vec3 LitSize;   // 0: no telling

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

// 0..1, by lot.
float lot(vec2 at, float which) {
    vec3 p = fract(vec3(at.xyx + which * vec3(0.37, 0.71, 0.53)) * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

// -1..1. The grid it is on is somewhere else every turn, so there is none to be seen.
float grainAt(vec2 at) {
    vec2 p = at / Grain.y + 97.0 * vec2(lot(vec2(Turn, 3.0), 1.0), lot(vec2(Turn, 7.0), 2.0)) + 600.0;
    vec2 corner = floor(p), part = fract(p);
    part = part * part * (3.0 - 2.0 * part);
    float low = mix(lot(corner, Turn), lot(corner + vec2(1.0, 0.0), Turn), part.x);
    float high = mix(lot(corner + vec2(0.0, 1.0), Turn), lot(corner + vec2(1.0, 1.0), Turn), part.x);
    return mix(low, high, part.y) * 2.0 - 1.0;
}

// Where that is, from the eye.
vec3 place(vec2 uv, float depth) {
    vec4 p = InvViewProjMat * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

vec3 placeAt(vec2 uv) {
    return place(uv, texture(DepthSampler, uv).r);
}

// The hand is in the copy of the depth that was taken last.
bool handAt(vec2 uv) {
    float depth = texture(NearSampler, uv).r;
    return depth < 1.0 && length(place(uv, depth)) < NearHand;
}

// How much light of lamps and the like falls on something, 0..1. Towards the end of what is known it fades out.
float lampsAt(vec2 uv) {
    if (LitSize.x < 1.0) return 0.0;
    vec3 p = vec3(0.0);
    if (!handAt(uv)) {
        if (texture(DepthSampler, uv).r >= 1.0) return 0.0;
        // Half a block out from the surface, to be in the block before it: that way round the neighbour that is nearer.
        p = placeAt(uv);
        vec2 px = 1.0 / ScreenSize;
        vec3 l = p - placeAt(uv - vec2(px.x, 0.0)), r = placeAt(uv + vec2(px.x, 0.0)) - p;
        vec3 d = p - placeAt(uv - vec2(0.0, px.y)), u = placeAt(uv + vec2(0.0, px.y)) - p;
        vec3 face = cross(dot(l, l) < dot(r, r) ? l : r, dot(d, d) < dot(u, u) ? d : u);
        float size = length(face);
        if (size > 1e-9) p += face * (dot(face, p) > 0.0 ? -0.5 : 0.5) / size;
    }
    p -= LitOrigin + 0.5;
    vec3 rim = min(p + 0.5, LitSize - 0.5 - p);
    float known = clamp(min(min(rim.x, rim.y), rim.z) / 8.0, 0.0, 1.0);
    vec3 corner = floor(p), part = p - corner;
    float sum = 0.0;
    for (int n = 0; n < 8; n++) {
        vec3 side = vec3(float(n & 1), float((n >> 1) & 1), float((n >> 2) & 1));
        vec3 here = corner + side;
        if (any(lessThan(here, vec3(0.0))) || any(greaterThanEqual(here, LitSize))) continue;
        vec3 each = mix(1.0 - part, part, side);
        sum += each.x * each.y * each.z * texelFetch(LitSampler, ivec2(int(here.x), int(here.y * LitSize.z + here.z)), 0).r;
    }
    return sum * known;
}
