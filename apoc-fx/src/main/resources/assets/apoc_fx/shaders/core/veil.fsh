#version 150

#moj_import <apoc_fx:haze.glsl>

// Its own colour, by its alpha, where nothing stands before it: neither what the depth copied before translucent terrain
// holds, with some slack (a shader pack may shift its depth by a part of a pixel each frame), nor the hand (the depth
// taken at the insertion point, within NearHand blocks).

uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;

in vec4 tint;
in vec3 place;

out vec4 fragColor;

float away(vec2 at, float depth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return length(p.xyz / p.w);
}

void main() {
    vec2 at = gl_FragCoord.xy / ScreenSize;
    float far = length(place);
    float depth = texture(DepthSampler, at).r;
    if (depth < 1.0 && far > away(at, depth) * 1.005 + 0.02) discard;
    float nearDepth = texture(NearSampler, at).r;
    if (nearDepth < 1.0) {
        float hand = away(at, nearDepth);
        if (hand < NearHand && far > hand) discard;
    }
    fragColor = vec4(tint.rgb, tint.a * (1.0 - hazeCover(place / max(far, 1e-4), far, false)));
}
