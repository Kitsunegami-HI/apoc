#version 150

// Space bent round some points: a line of sight that passes one closer than its radius is turned aside, more the closer
// it passes, and what is seen is what lies that way instead. In world space, by the depth: what stands before a point is
// not bent, nor taken for what is behind it.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;

uniform mat4 ViewProjMat;
uniform mat4 InvViewProjMat;
uniform vec3 Eye;        // where the eye is: as the player walks, the view bobs it a tenth of a block off the camera
uniform float NearHand;
uniform float Time;
uniform float WarpCount;
// Of each: where it is from the camera, its radius, pull, twist, ripple and dimness.
uniform float Warps[64];

in vec2 texCoord;

out vec4 fragColor;

const float FAR = 1000.0;

vec3 unproject(vec2 at, float rawDepth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

vec2 onScreen(vec3 way) {
    vec4 clip = ViewProjMat * vec4(Eye + way * 64.0, 1.0);
    return clip.w <= 0.0 ? texCoord : clip.xy / clip.w * 0.5 + 0.5;
}

// Off the edge of the screen there is no picture: back in, as in a mirror.
vec2 within(vec2 at) {
    vec2 m = abs(mod(at + 1.0, 2.0) - 1.0);
    return clamp(m, 0.001, 0.999);
}

float distanceAt(vec2 at) {
    float raw = texture(DepthSampler, at).r;
    return raw >= 1.0 ? FAR : length(unproject(at, raw) - Eye);
}

bool hand(vec2 at) {
    float raw = texture(NearSampler, at).r;
    return raw < 1.0 && length(unproject(at, raw) - Eye) < NearHand;
}

void main() {
    vec3 here = texture(DiffuseSampler, texCoord).rgb;
    fragColor = vec4(here, 1.0);
    if (hand(texCoord)) return;

    float seen = distanceAt(texCoord);
    vec3 ray = normalize(unproject(texCoord, 0.5) - Eye);
    vec3 bent = ray;
    float front = 0.0;
    float light = 1.0;
    float moved = 0.0;
    for (int i = 0; i < 8; i++) {
        if (float(i) >= WarpCount) break;
        int at = i * 8;
        vec3 centre = vec3(Warps[at], Warps[at + 1], Warps[at + 2]) - Eye;
        float radius = Warps[at + 3];
        float along = dot(centre, ray);
        float away = length(centre);
        if (along <= 0.0) continue;
        vec3 aside = ray * along - centre;
        float miss = length(aside);
        if (miss >= radius) continue;
        // Not what is before it; and less of it the deeper the eye is inside.
        float how = smoothstep(along - radius, along - radius * 0.3, seen) * smoothstep(radius * 0.15, radius * 1.05, away);
        if (how <= 0.0) continue;
        float t = miss / radius;
        float fall = (1.0 - t * t) * (1.0 - t * t) * how;
        float rings = 1.0 + Warps[at + 6] * 0.45 * sin(t * 24.0 + Time * 5.0);
        float turn = Warps[at + 5] * fall;
        vec3 axis = centre / away;
        vec3 outwards = aside / max(miss, 1e-4);
        vec3 side = cross(axis, outwards);
        vec3 there = (outwards * cos(turn) + side * sin(turn)) * (miss + Warps[at + 4] * fall * rings * radius);
        bent += normalize(centre + there) - normalize(centre + aside);
        front = max(front, along - radius);
        light *= 1.0 - Warps[at + 7] * (1.0 - smoothstep(0.0, 0.6, t)) * how;
        moved = max(moved, fall);
    }
    if (moved <= 0.0) return;

    vec2 to = onScreen(normalize(bent));
    vec2 shift = to - texCoord;
    // The colours part a little, as in cheap glass.
    vec2 red = within(texCoord + shift * 1.07), green = within(texCoord + shift), blue = within(texCoord + shift * 0.93);
    // Each its own look for the hand: something bright in it would leave a red and a blue outline of itself beside it.
    vec3 mid = texture(DiffuseSampler, green).rgb;
    vec3 got = distanceAt(green) < front || hand(green) ? here
            : vec3(hand(red) ? mid.r : texture(DiffuseSampler, red).r, mid.g, hand(blue) ? mid.b : texture(DiffuseSampler, blue).b);
    fragColor = vec4(got * light, 1.0);
}
