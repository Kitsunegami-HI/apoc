#version 150

// How warm it shows, whether it burns, and that it is there. Hidden behind what the depth copied before translucent
// terrain holds, compared as distance from the camera, with some slack: that depth has it too, a fraction of a pixel off
// (and what burns has its own flames before it).

uniform sampler2D SkinSampler;
uniform sampler2D DepthSampler;  // the world's depth, copied while it was drawn
uniform mat4 InvViewProjMat;     // inverse of ViewProjMat
uniform vec2 OutSize;            // of what this is drawn into, in pixels
uniform float Reach;             // blocks to where it ends; 0: nowhere

in vec3 spot;
in vec2 skinCoord;
in vec4 warmth;
in vec3 facing;

out vec4 fragColor;

void main() {
    vec4 skin = texture(SkinSampler, skinCoord);
    if (skin.a * warmth.a < 0.1) discard;
    float away = length(spot);
    vec2 screenCoord = gl_FragCoord.xy / OutSize;
    float sceneDepth = texture(DepthSampler, screenCoord).r;
    if (sceneDepth < 1.0) {
        vec4 before = InvViewProjMat * vec4(screenCoord * 2.0 - 1.0, sceneDepth * 2.0 - 1.0, 1.0);
        if (away > length(before.xyz / before.w) * 1.004 + 0.06 + warmth.g) discard;
    }
    // Less towards the edges of a body, and a little of what its skin looks like.
    float turned = abs(dot(normalize(facing), spot / away));
    float shown = warmth.r * (0.62 + 0.38 * turned) * (0.82 + 0.36 * dot(skin.rgb, vec3(0.2126, 0.7152, 0.0722)));
    if (Reach > 0.0) shown *= 1.0 - smoothstep(0.7 * Reach, Reach, away);
    fragColor = vec4(shown, warmth.g, step(0.004, warmth.r), 1.0);
}
