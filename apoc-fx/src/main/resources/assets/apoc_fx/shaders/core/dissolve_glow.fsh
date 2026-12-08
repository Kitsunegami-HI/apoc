#version 150

// Added light over the finished picture. Hidden behind what the depth copied before translucent terrain holds,
// compared as distance from the camera, with some slack: a shader pack may shift its depth by a fraction of a pixel
// each frame (temporal anti-aliasing).

uniform sampler2D DepthSampler;  // the world's depth, copied while it was drawn
uniform mat4 InvViewProjMat;     // inverse of ViewProjMat
uniform vec2 ScreenSize;         // of the picture, in pixels

in vec2 spriteCoord;
in vec4 tint;
in float camDist;

out vec4 fragColor;

void main() {
    vec2 screenCoord = gl_FragCoord.xy / ScreenSize;
    float sceneDepth = texture(DepthSampler, screenCoord).r;
    if (sceneDepth < 1.0) {
        vec4 behind = InvViewProjMat * vec4(screenCoord * 2.0 - 1.0, sceneDepth * 2.0 - 1.0, 1.0);
        float sceneDist = length(behind.xyz / behind.w);
        if (camDist > sceneDist * 1.01 + 0.05) discard;
    }
    float falloff = 1.0 - min(dot(spriteCoord, spriteCoord), 1.0);
    falloff *= falloff;
    fragColor = vec4(tint.rgb, tint.a * falloff);
}
