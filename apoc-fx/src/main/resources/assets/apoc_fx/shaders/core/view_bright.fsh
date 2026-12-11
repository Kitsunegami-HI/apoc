#version 150

// What is brighter than Threshold in the picture, black for the rest.

uniform sampler2D DiffuseSampler;
uniform float Threshold;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    float lum = dot(texture(DiffuseSampler, texCoord).rgb, vec3(0.2126, 0.7152, 0.0722));
    fragColor = vec4(vec3(max(lum - Threshold, 0.0) / (1.0 - Threshold)), 1.0);
}
