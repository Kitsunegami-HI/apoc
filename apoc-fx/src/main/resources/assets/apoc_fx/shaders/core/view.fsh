#version 150

// How the player sees: in the dark with the bare eye, by a lamp, or through goggles. For the last two the world is drawn
// brighter than it is (BrightWorld); the rest is done here.

uniform sampler2D DiffuseSampler;
uniform sampler2D BlurSampler;  // goggles: what dazzles in the picture, blurred; otherwise: the picture, blurred
uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform sampler2D LitSampler;   // a lamp: how much other light there is in each block round the camera

uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;
uniform float Turn;     // another number for other grain
uniform vec3 Night;     // the dark: how hard it presses (0: not at all), below what brightness, what it leaves
uniform float Kind;     // 0: the bare eye, 1: a lamp, 2: goggles
uniform float Gloom;    // 0..1, what there is for a lamp to do
uniform float Circles;
uniform vec4 Shape;     // radius, spread, softness, vignette
uniform vec2 Outside;   // how dark, and how much of what is lit or bright is spared
uniform vec3 LitOrigin;
uniform vec3 LitSize;   // 0: no telling
uniform float Bulge;
uniform float Reach;    // blocks to where it ends; 0: nowhere
uniform vec4 Picture;   // gain, contrast, haze, phosphor
uniform vec3 Tint;
uniform float Soft;     // blur, as a share of the height
uniform float Lines;
uniform vec3 Grain;     // amount, size, specks
uniform float Glow;

in vec2 texCoord;

out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

// 0..1, by lot.
float lot(vec2 at, float which) {
    vec3 p = fract(vec3(at.xyx + which * vec3(0.37, 0.71, 0.53)) * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float brightness(vec3 c) {
    return 0.5 * dot(c, LUMA) + 0.5 * max(c.r, max(c.g, c.b));
}

// The darker it is, here and round here, the harder it is pressed.
vec3 inDark(vec3 c, float bright) {
    if (Night.x <= 0.0) return c;
    float left = pow(max(smoothstep(0.0, Night.y, bright), 1e-4), Night.x);
    return c * mix(left, 1.0, Night.z);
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

float specksAt(vec2 at) {
    vec2 p = at / (Grain.y * 1.6) + 89.0 * vec2(lot(vec2(Turn, 11.0), 3.0), lot(vec2(Turn, 13.0), 4.0)) + 900.0;
    if (lot(floor(p), Turn + 0.5) < 1.0 - 0.006 * Grain.z) return 0.0;
    return 1.0 - smoothstep(0.2, 0.5, length(fract(p) - 0.5));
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

// 1 in reach of the lamp, 0 beyond it.
float inReach(vec2 uv) {
    if (handAt(uv)) return 1.0;
    if (texture(DepthSampler, uv).r >= 1.0) return 0.0;
    return 1.0 - smoothstep(0.3 * Reach, Reach, length(placeAt(uv)));
}

// How lit something is by what shines in the world, 0..1.
float litAt(vec2 uv) {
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
    vec3 corner = floor(p), part = p - corner;
    float sum = 0.0;
    for (int n = 0; n < 8; n++) {
        vec3 side = vec3(float(n & 1), float((n >> 1) & 1), float((n >> 2) & 1));
        vec3 here = corner + side;
        if (any(lessThan(here, vec3(0.0))) || any(greaterThanEqual(here, LitSize))) continue;
        vec3 each = mix(1.0 - part, part, side);
        sum += each.x * each.y * each.z * texelFetch(LitSampler, ivec2(int(here.x), int(here.y * LitSize.z + here.z)), 0).r;
    }
    return smoothstep(0.1, 0.65, sum);
}

void main() {
    vec3 world = texture(DiffuseSampler, texCoord).rgb;
    // Less than one step of brightness, or the dark would show in bands.
    float dither = (lot(gl_FragCoord.xy, 5.0) - 0.5) / 255.0;
    if (Kind < 0.5) {
        float bright = max(brightness(world), brightness(texture(BlurSampler, texCoord).rgb));
        fragColor = vec4(inDark(world, bright) + dither, 1.0);
        return;
    }

    // In heights of the screen from its middle, so circles are round. How much this is in one, and how bright it is there.
    vec2 aspect = vec2(ScreenSize.x / ScreenSize.y, 1.0);
    vec2 at = (texCoord - 0.5) * aspect;
    float inside = 0.0, shade = 0.0;
    for (int i = 0; i < 4; i++) {
        if (float(i) >= Circles) break;
        vec2 middle = vec2((float(i) - (Circles - 1.0) * 0.5) * Shape.y, 0.0);
        float away = length(at - middle) / Shape.x;
        float here = 1.0 - smoothstep(1.0 - max(Shape.z, 0.004), 1.0, away);
        inside = max(inside, here);
        shade = max(shade, here * (1.0 - Shape.w * min(away * away, 1.0)));
    }

    vec2 from = at * (1.0 + Bulge * dot(at, at)) / (1.0 + Bulge * 0.25 * dot(aspect, aspect));
    if (Lines >= 1.0) from = (floor(from * Lines) + 0.5) / Lines;
    vec2 uv = from / aspect + 0.5;
    vec3 c = texture(DiffuseSampler, uv).rgb;
    if (Soft > 0.0) {
        for (int i = 0; i < 16; i++) {
            float angle = float(i) * 2.399963;
            c += texture(DiffuseSampler, uv + vec2(cos(angle), sin(angle)) * sqrt((float(i) + 0.5) / 16.0) * Soft / aspect).rgb;
        }
        c /= 17.0;
    }

    float lum = dot(c, LUMA);
    float y = (lum * Picture.x - 0.3) * Picture.y + 0.3 + Picture.z;
    vec2 dot1080 = at * 1080.0;
    if (Grain.x > 0.0) y += Grain.x * 0.6 * grainAt(dot1080) * (1.0 - 0.5 * clamp(y, 0.0, 1.0));
    if (Grain.z > 0.0) y += 0.7 * specksAt(dot1080);
    y = max(y, 0.0);
    if (Glow > 0.0) y += Glow * 2.5 * texture(BlurSampler, uv).r;
    float blaze = smoothstep(0.9, 1.6, y);
    y = y < 0.75 ? y : 1.0 - 0.25 * exp((0.75 - y) / 0.25);
    vec3 seen = mix(c * min(y / max(lum, 0.004), 8.0), vec3(y), Picture.w) * Tint;
    seen = mix(seen, vec3(1.0), 0.45 * blaze * Picture.w);

    float far = Reach > 0.0 ? inReach(uv) : 1.0;
    vec3 result;
    if (Kind > 1.5) {
        result = seen * shade * far + world * (1.0 - Outside.x) * (1.0 - inside);
    } else {
        float bright = max(brightness(world), brightness(texture(BlurSampler, texCoord).rgb));
        float spared = Outside.y * max(smoothstep(0.4, 0.9, dot(world, LUMA)), litAt(texCoord));
        vec3 dim = inDark(world, bright) * (1.0 - Outside.x * Gloom * (1.0 - spared));
        result = mix(dim, seen, shade * far * Gloom);
    }
    fragColor = vec4(result + dither, 1.0);
}
