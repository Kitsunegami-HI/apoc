#version 150

#moj_import <apoc_fx:haze.glsl>

// The atmosphere's haze and flashes over the finished picture, by the depth copied before translucent terrain. Where
// the depth taken at the insertion point has something within NearHand blocks (the first-person hand), nothing is
// added: that copy has the hand, the other does not.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform mat4 InvViewProjMat;
uniform float NearHand;
uniform vec3 Flash;   // the flash's colour times how much of it shows

in vec2 texCoord;

out vec4 fragColor;

vec3 unproject(vec2 at, float depth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    float nearDepth = texture(NearSampler, texCoord).r;
    if (nearDepth < 1.0 && length(unproject(texCoord, nearDepth)) < NearHand) {
        fragColor = vec4(color, 1.0);
        return;
    }
    float depth = texture(DepthSampler, texCoord).r;
    bool sky = depth >= 1.0;
    vec3 rel = unproject(texCoord, sky ? 0.999 : depth);
    float dist = length(rel);
    vec3 dir = rel / max(dist, 1e-4);
    color = mix(color, HazeColor, hazeCover(dir, dist, sky));
    color = mix(color, HazeDirectional.rgb, hazeToward(dir, dist, sky));
    float distant = sky ? 1.0 : smoothstep(4.0, 64.0, dist);
    color += Flash * (0.35 + 0.65 * distant);
    fragColor = vec4(color, 1.0);
}
