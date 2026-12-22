#version 150

#moj_import <apoc_fx:haze.glsl>

// A tall column of smoke (dev.apoc.fx.client.smoke.SmokeColumn): a cone standing on its narrow end, sheared by the wind,
// its smoke rising through it. Adds up what is along the line of sight, front to back, as far as what the depth copied
// before translucent terrain holds, or the hand. Heights and places are relative to its foot; the billows are fixed to
// the world and rise with the smoke, never to the screen.

uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform mat4 InvViewProjMat;
uniform float NearHand;
uniform vec3 Eye;
uniform vec3 ColumnBase;   // relative to the camera
uniform vec4 ColumnShape;  // its height, its radius at the foot and at the top, its seed
uniform vec4 ColumnSpan;   // from what height to what height there is any, how thick it is (0-1), its age in seconds
uniform vec2 ColumnLean;   // blocks sideways for each block up
uniform vec4 ColumnColor;  // lit; a: how strongly it is seen
uniform vec3 ColumnGlow;   // light from its foot
uniform vec3 SunSide;      // to the sun or the moon, shorter as that nears the horizon

in vec2 texCoord;
out vec4 fragColor;

const int FEWEST = 16;     // steps through it across...
const int MOST = 56;       // ...and along it, looking up from its foot, where fewer would show as rings
const float RISE = 2.6;   // SmokeColumn.RISE
const float SWAY = 0.03;  // ColumnRenderer.SWAY

vec3 unproject(vec2 at, float depth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

float hash3(vec3 p) {
    vec3 q = fract(p * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yxz + 33.33);
    return fract((q.x + q.y) * q.z);
}

float valueNoise(vec3 p) {
    vec3 cell = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float x00 = mix(hash3(cell), hash3(cell + vec3(1.0, 0.0, 0.0)), f.x);
    float x10 = mix(hash3(cell + vec3(0.0, 1.0, 0.0)), hash3(cell + vec3(1.0, 1.0, 0.0)), f.x);
    float x01 = mix(hash3(cell + vec3(0.0, 0.0, 1.0)), hash3(cell + vec3(1.0, 0.0, 1.0)), f.x);
    float x11 = mix(hash3(cell + vec3(0.0, 1.0, 1.0)), hash3(cell + vec3(1.0, 1.0, 1.0)), f.x);
    return mix(mix(x00, x10, f.y), mix(x01, x11, f.y), f.z);
}

void main() {
    vec3 dir = normalize(unproject(texCoord, 0.5) - Eye);
    float depth = texture(DepthSampler, texCoord).r;
    float until = depth < 1.0 ? length(unproject(texCoord, depth) - Eye) : 1.0e6;
    float nearDepth = texture(NearSampler, texCoord).r;
    if (nearDepth < 1.0) {
        float hand = length(unproject(texCoord, nearDepth) - Eye);
        if (hand < NearHand) until = min(until, hand);
    }

    float tall = ColumnShape.x;
    float foot = ColumnShape.y;
    float lower = ColumnSpan.x;
    float upper = ColumnSpan.y;
    vec3 from = Eye - ColumnBase;

    // Between its lower and its upper end...
    float start = 0.0;
    float stop = until;
    if (abs(dir.y) > 1.0e-5) {
        float t0 = (lower - from.y) / dir.y;
        float t1 = (upper - from.y) / dir.y;
        start = max(start, min(t0, t1));
        stop = min(stop, max(t0, t1));
    } else if (from.y < lower || from.y > upper) {
        discard;
    }
    // ...and inside its hull: with the lean taken out of the line of sight, an upright cone.
    vec2 across = dir.xz - ColumnLean * dir.y;
    vec2 away = from.xz - ColumnLean * from.y;
    float widening = (ColumnShape.z - foot) / tall * 1.15 + SWAY;
    float edge = foot * 1.25 + widening * from.y;
    float opening = widening * dir.y;
    float a = dot(across, across) - opening * opening;
    float b = dot(away, across) - edge * opening;
    float crossing = b * b - a * (dot(away, away) - edge * edge);
    if (a > 1.0e-7) {
        if (crossing <= 0.0) discard;
        float reach = sqrt(crossing);
        start = max(start, (-b - reach) / a);
        stop = min(stop, (-b + reach) / a);
    } else if (a < -1.0e-7 && crossing > 0.0) {
        // So steep that it widens faster than it is left: in, and not out again, or the other way round.
        if (opening > 0.0) start = max(start, (-b - sqrt(crossing)) / a);
        else stop = min(stop, (-b + sqrt(crossing)) / a);
    }
    if (stop <= start) discard;

    int steps = int(clamp(ceil((stop - start) / 1.3), float(FEWEST), float(MOST)));
    float stride = (stop - start) / float(steps);
    float seconds = ColumnSpan.w;
    float seed = ColumnShape.w;
    vec3 lit = vec3(0.0);
    float through = 1.0;
    float thickTop = max(upper * 0.68, upper - 26.0);
    for (int i = 0; i < steps; i++) {
        vec3 at = from + dir * (start + (float(i) + 0.5) * stride);
        float share = clamp(at.y / tall, 0.0, 1.0);
        float radius = mix(foot, ColumnShape.z, share);
        vec2 off = at.xz - ColumnLean * at.y;
        off += at.y * SWAY * vec2(sin(at.y * 0.085 - seconds * 0.22 + seed), cos(at.y * 0.067 - seconds * 0.17 + seed * 1.7));
        float q = length(off) / radius;
        if (q >= 1.4) continue;
        vec3 risen = vec3(at.x, at.y - seconds * RISE, at.z) + seed;
        float fine = valueNoise(risen * 0.58);
        float broad = valueNoise(risen * 0.19 + 7.1);
        float billow = mix(0.62 * fine + 0.38 * broad, 0.36 * fine + 0.64 * broad, share);
        // Lobes with hard-ish edges, not a tube: where the billows are thin, it is eaten away nearly to its middle.
        float body = 1.0 - smoothstep(0.5, 0.92, q + (0.5 - billow) * 1.5);
        // Wider, it is thinner; it frays at its upper end, and at its lower end once it is off the ground.
        body *= mix(7.0, 3.4, share) / (2.0 * radius);
        body *= 1.0 - smoothstep(thickTop, upper, at.y);
        if (lower > 0.0) body *= smoothstep(lower, lower + 8.0, at.y);
        if (body <= 0.0) continue;

        vec3 outward = normalize(vec3(off.x, 0.45 * radius, off.y));
        float facing = 0.5 + 0.5 * dot(outward, SunSide);
        float shade = mix(0.55, 1.05, facing) * mix(0.6, 1.18, smoothstep(0.2, 0.8, billow));
        // It pales as it mixes with the air.
        vec3 tone = mix(ColumnColor.rgb, vec3(dot(ColumnColor.rgb, vec3(0.299, 0.587, 0.114)) * 1.25), 0.34 * share);
        tone = tone * shade + ColumnGlow * exp(-at.y / 5.0);
        float stopped = 1.0 - exp(-body * ColumnSpan.z * stride);
        lit += through * stopped * tone;
        through *= 1.0 - stopped;
        if (through < 0.02) break;
    }
    float covered = 1.0 - through;
    if (covered < 0.004) discard;
    float dist = 0.5 * (start + stop);
    float air = 1.0 - 0.3 * smoothstep(150.0, 700.0, dist);
    fragColor = vec4(min(lit / covered, vec3(1.0)), covered * air * ColumnColor.a * (1.0 - hazeCover(dir, dist, false)));
}
