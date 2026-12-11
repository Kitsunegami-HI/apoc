#version 150

// Lamps of a colour, and lamps that flicker: vanilla's light is in the picture already, white and steady. Where a lamp's
// light falls (FieldSampler: of each block round the camera, the two lamps that light it most) the picture is tinted
// with the lamp's colour and darkened by how far it is down.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform sampler2D LampSampler;
uniform sampler2D FieldSampler;

uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;
uniform float LampCount;
uniform vec3 FieldOrigin;
uniform vec3 FieldSize;

in vec2 texCoord;

out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const int GLOWING = 16;

// What falls on this pixel: how much light, how much of it is tinted, with what, and how bright it is.
float lightSum = 0.0;
float tintSum = 0.0;
float brightSum = 0.0;
vec3 colourSum = vec3(0.0);

vec3 unproject(vec2 at, float rawDepth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

void fallOn(float which, float lit) {
    if (lit <= 0.0) return;
    vec4 hue = texelFetch(LampSampler, ivec2(0, int(which + 0.5)), 0);
    lightSum += lit;
    brightSum += lit * texelFetch(LampSampler, ivec2(1, int(which + 0.5)), 0).r;
    tintSum += lit * hue.a;
    colourSum += lit * hue.a * hue.rgb;
}

// Takes what the field holds at p, in blocks from its corner, between the middles of the eight blocks about it.
void gather(vec3 p) {
    vec3 corner = floor(p - 0.5);
    vec3 part = p - 0.5 - corner;
    for (int n = 0; n < 8; n++) {
        vec3 side = vec3(float(n & 1), float((n >> 1) & 1), float((n >> 2) & 1));
        vec3 here = corner + side;
        vec3 each = mix(1.0 - part, part, side);
        float share = each.x * each.y * each.z;
        if (share < 0.001 || any(lessThan(here, vec3(0.0))) || any(greaterThanEqual(here, FieldSize))) continue;
        vec4 two = texelFetch(FieldSampler, ivec2(int(here.x), int(here.y * FieldSize.z + here.z)), 0) * 255.0;
        fallOn(two.r, two.g * share);
        fallOn(two.b, two.a * share);
    }
}

// Which way the surface at p faces, from its neighbours on the side where the depth does not jump.
vec3 facing(vec3 p) {
    vec2 px = 1.0 / ScreenSize;
    vec3 l = unproject(texCoord - vec2(px.x, 0.0), texture(DepthSampler, texCoord - vec2(px.x, 0.0)).r);
    vec3 r = unproject(texCoord + vec2(px.x, 0.0), texture(DepthSampler, texCoord + vec2(px.x, 0.0)).r);
    vec3 d = unproject(texCoord - vec2(0.0, px.y), texture(DepthSampler, texCoord - vec2(0.0, px.y)).r);
    vec3 u = unproject(texCoord + vec2(0.0, px.y), texture(DepthSampler, texCoord + vec2(0.0, px.y)).r);
    vec3 across = dot(p - l, p - l) < dot(r - p, r - p) ? p - l : r - p;
    vec3 up = dot(p - d, p - d) < dot(u - p, u - p) ? p - d : u - p;
    vec3 n = cross(across, up);
    float size = length(n);
    if (size < 1e-9) return -normalize(p);
    n /= size;
    return dot(n, p) > 0.0 ? -n : n;
}

void main() {
    vec3 colour = texture(DiffuseSampler, texCoord).rgb;
    float depth = texture(DepthSampler, texCoord).r;
    float nearDepth = texture(NearSampler, texCoord).r;
    bool hand = nearDepth < 1.0 && length(unproject(texCoord, nearDepth)) < NearHand;
    vec3 p = unproject(texCoord, depth);
    float seen = length(p);

    if (hand || depth < 1.0) {
        vec3 at = (hand ? vec3(0.0) : p + facing(p) * 0.5) - FieldOrigin;
        gather(at);
        vec3 inside = min(at, FieldSize - at);
        float here = clamp(lightSum / 3.0, 0.0, 1.0) * smoothstep(0.0, 8.0, min(inside.x, min(inside.y, inside.z)));
        if (here > 0.0) {
            vec3 hue = pow(colourSum / max(tintSum, 1e-4), vec3(2.2));
            vec3 linear = pow(colour, vec3(2.2));
            // As bright as it was, or it would go dark: red is hardly any of what the eye takes for brightness.
            vec3 tinted = dot(linear, LUMA) * hue / mix(1.0, max(dot(hue, LUMA), 0.2), 0.8);
            linear = mix(linear, tinted, here * tintSum / lightSum);
            colour = pow(clamp(linear, 0.0, 1.0), vec3(1.0 / 2.2)) * mix(1.0, brightSum / lightSum, here);
        }
    }

    // A glow round the lamp itself, if it is in sight.
    if (!hand) {
        vec3 ray = p / max(seen, 1e-4);
        for (int i = 0; i < GLOWING; i++) {
            if (float(i) >= LampCount) break;
            vec4 how = texelFetch(LampSampler, ivec2(1, i), 0);
            if (how.g <= 0.0) continue;
            vec3 lamp = texelFetch(LampSampler, ivec2(2, i), 0).xyz;
            float along = clamp(dot(lamp, ray), 0.0, seen);
            float off = length(lamp - ray * along);
            vec3 hue = texelFetch(LampSampler, ivec2(0, i), 0).rgb;
            colour += (1.0 - colour) * hue * how.g * how.r * 0.55 * exp(-off * off * 3.5);
        }
    }
    fragColor = vec4(colour, 1.0);
}
