#version 150

#moj_import <apoc_fx:haze.glsl>

// A particle over the finished picture: hidden behind what the depth copied before translucent terrain holds, and
// behind the hand (the depth taken at the insertion point, within NearHand blocks); hazed by its own distance.

uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;
uniform vec4 ParticleColor;  // rgb already darkened for the time of day (not for added light); a: opacity
uniform float Streak;
uniform float Additive;
uniform float Halo;          // how bright the light round it is, beside its middle; 0: none

const float HALO_WIDE = 6.0;

in vec2 corner;
in float fade;
in float hazed;
in float camDist;

out vec4 fragColor;

float sceneDistance(vec2 at, float depth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return length(p.xyz / p.w);
}

void main() {
    if (fade <= 0.0) discard;
    vec2 at = gl_FragCoord.xy / ScreenSize;
    float depth = texture(DepthSampler, at).r;
    if (depth < 1.0 && camDist > sceneDistance(at, depth) * 1.01 + 0.05) discard;
    float nearDepth = texture(NearSampler, at).r;
    if (nearDepth < 1.0) {
        float handDistance = sceneDistance(at, nearDepth);
        if (handDistance < NearHand && handDistance < camDist) discard;
    }
    float shape;
    if (Streak > 0.5) {
        shape = (1.0 - corner.x * corner.x) * (1.0 - smoothstep(0.5, 1.0, abs(corner.y)));
    } else if (Halo > 0.0) {
        float from = min(length(corner), 1.0), middle = from * HALO_WIDE;
        shape = max(1.0 - smoothstep(0.45, 1.0, middle * middle), Halo * (1.0 - from) * (1.0 - from));
    } else {
        shape = 1.0 - smoothstep(0.45, 1.0, dot(corner, corner));
    }
    float alpha = ParticleColor.a * shape * fade;
    if (alpha <= 0.002) discard;
    vec3 color = Additive > 0.5 ? ParticleColor.rgb * (1.0 - hazed) : mix(ParticleColor.rgb, HazeColor, hazed);
    fragColor = vec4(color, alpha);
}
