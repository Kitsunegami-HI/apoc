#version 150

#moj_import <apoc_fx:haze.glsl>

// A beam of light in the air: a cone, brightest along its axis and at its lamp. Adds up the light along the line of
// sight, as far as what the depth copied before translucent terrain holds (or the hand: the depth taken at the
// insertion point, within NearHand blocks). Everything is relative to the camera, and the line of sight starts at the
// eye, which is off the camera while the view bobs.

uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;
uniform vec3 BeamFrom;
uniform vec3 BeamAxis;   // unit length
uniform vec3 BeamShape;  // its length, its radius at the lamp, its radius at the end
uniform vec4 BeamColor;  // a: how bright
uniform vec3 Eye;        // where the eye is: as the player walks, the view bobs it a tenth of a block off the camera

out vec4 fragColor;

const int STEPS = 20;

vec3 unproject(vec2 at, float depth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

void main() {
    vec2 at = gl_FragCoord.xy / ScreenSize;
    // From the eye, not the camera: a point this near (a tenth of a block) is as near the eye as the bob takes it.
    vec3 dir = normalize(unproject(at, 0.5) - Eye);
    float depth = texture(DepthSampler, at).r;
    float until = depth < 1.0 ? length(unproject(at, depth) - Eye) : 1e6;
    float nearDepth = texture(NearSampler, at).r;
    if (nearDepth < 1.0) {
        float hand = length(unproject(at, nearDepth) - Eye);
        if (hand < NearHand) until = min(until, hand);
    }

    // Where the line of sight is alongside the beam...
    vec3 lamp = BeamFrom - Eye;
    float beamLength = BeamShape.x;
    float along = dot(dir, BeamAxis);
    float offset = dot(lamp, BeamAxis);
    float start = 0.0;
    float stop = until;
    if (abs(along) > 1e-4) {
        float t0 = offset / along;
        float t1 = (offset + beamLength) / along;
        start = max(start, min(t0, t1));
        stop = min(stop, max(t0, t1));
    }
    // ...and inside it: where |across * t - away| < edge + widening * t. No wider than that, or the steps would miss a thin beam.
    vec3 across = dir - BeamAxis * along;
    vec3 away = lamp - BeamAxis * offset;
    float taper = (BeamShape.z - BeamShape.y) / beamLength;
    float widening = taper * along;
    float edge = BeamShape.y - taper * offset;
    float a = dot(across, across) - widening * widening;
    float b = dot(across, away) + edge * widening;
    float crossing = b * b - a * (dot(away, away) - edge * edge);
    if (a > 1e-6) {
        if (crossing <= 0.0) discard;
        float reach = sqrt(crossing) / a;
        start = max(start, b / a - reach);
        stop = min(stop, b / a + reach);
    } else if (a < -1e-6 && crossing > 0.0) {
        // So nearly along it that it widens faster than it is left: in, and not out again, or the other way round.
        if (widening > 0.0) start = max(start, (b - sqrt(crossing)) / a);
        else stop = min(stop, (b + sqrt(crossing)) / a);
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
