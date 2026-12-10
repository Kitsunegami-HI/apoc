#version 150

#moj_import <apoc_fx:haze.glsl>

// A beam of light in the air: a cone, brightest along its axis and at its lamp. Adds up the light along the line of
// sight, as far as what the depth copied before translucent terrain holds (or the hand: the depth taken at the
// insertion point, within NearHand blocks). Everything is relative to the camera.

uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;
uniform vec3 BeamFrom;
uniform vec3 BeamAxis;   // unit length
uniform vec3 BeamShape;  // its length, its radius at the lamp, its radius at the end
uniform vec4 BeamColor;  // a: how bright

out vec4 fragColor;

const int STEPS = 20;

vec3 unproject(vec2 at, float depth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

void main() {
    vec2 at = gl_FragCoord.xy / ScreenSize;
    vec3 dir = normalize(unproject(at, 0.5));
    float depth = texture(DepthSampler, at).r;
    float until = depth < 1.0 ? length(unproject(at, depth)) : 1e6;
    float nearDepth = texture(NearSampler, at).r;
    if (nearDepth < 1.0) {
        float hand = length(unproject(at, nearDepth));
        if (hand < NearHand) until = min(until, hand);
    }

    // Where the line of sight is alongside the beam...
    float beamLength = BeamShape.x;
    float along = dot(dir, BeamAxis);
    float offset = dot(BeamFrom, BeamAxis);
    float start = 0.0;
    float stop = until;
    if (abs(along) > 1e-4) {
        float t0 = offset / along;
        float t1 = (offset + beamLength) / along;
        start = max(start, min(t0, t1));
        stop = min(stop, max(t0, t1));
    }
    // ...and within its widest of its axis.
    vec3 across = dir - BeamAxis * along;
    vec3 away = BeamFrom - BeamAxis * offset;
    float slant = dot(across, across);
    float widest = max(BeamShape.y, BeamShape.z);
    if (slant > 1e-6) {
        float closest = dot(across, away) / slant;
        float reach = widest / sqrt(slant);
        start = max(start, closest - reach);
        stop = min(stop, closest + reach);
    }
    if (stop <= start) discard;

    float stride = (stop - start) / float(STEPS);
    float light = 0.0;
    for (int i = 0; i < STEPS; i++) {
        float t = start + (float(i) + 0.5) * stride;
        float s = (along * t - offset) / beamLength;
        if (s <= 0.0 || s >= 1.0) continue;
        float radius = mix(BeamShape.y, BeamShape.z, s);
        float q = length(across * t - away) / radius;
        if (q >= 1.0) continue;
        float core = (1.0 - q * q) * (1.0 - q * q);
        // Spread over a wider disc it is thinner; towards its end it dies away.
        float thin = pow(BeamShape.y / radius, 1.25) / BeamShape.y;
        float fading = 1.0 - smoothstep(0.55, 1.0, s);
        // A lamp shows through more haze than a wall does.
        light += core * thin * fading * pow(1.0 - hazeCover(dir, t, false), 0.3);
    }
    // Haze is what there is in the air to be lit.
    float amount = 1.0 - exp(-light * stride * BeamColor.a * (0.28 + 5.0 * HazeDensity));
    if (amount < 0.002) discard;
    fragColor = vec4(BeamColor.rgb * amount, 1.0);
}
