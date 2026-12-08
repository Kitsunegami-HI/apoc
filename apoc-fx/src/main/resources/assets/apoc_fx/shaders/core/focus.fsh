#version 150

// Depth of field: the picture stays sharp within SharpDepth blocks of FocusDistance and turns into the blurred copy
// further from it, reaching it fully SharpDepth (at least 2) blocks further on. The sky counts as far away.

uniform sampler2D DiffuseSampler;  // the picture
uniform sampler2D BlurSampler;     // the same picture, blurred
uniform sampler2D DepthSampler;    // the world's depth, copied while it was drawn
uniform mat4 InvViewProjMat;       // inverse of projection * model-view the world was drawn with
uniform float FocusDistance;       // blocks from the camera to what stays sharp
uniform float SharpDepth;          // blocks before and behind it that stay sharp
uniform float Amount;              // 0..1, how much of the effect shows

in vec2 texCoord;

out vec4 fragColor;

float viewDistance(vec2 uv, float depth) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = InvViewProjMat * ndc;
    return length(view.xyz / view.w);
}

void main() {
    vec3 sharp = texture(DiffuseSampler, texCoord).rgb;
    vec3 soft = texture(BlurSampler, texCoord).rgb;
    float depth = texture(DepthSampler, texCoord).r;
    float dist = depth >= 1.0 ? 1.0e6 : viewDistance(texCoord, depth);
    float outside = max(abs(dist - FocusDistance) - SharpDepth, 0.0);
    float confusion = clamp(outside / max(SharpDepth, 2.0), 0.0, 1.0);
    fragColor = vec4(mix(sharp, soft, confusion * Amount), 1.0);
}
