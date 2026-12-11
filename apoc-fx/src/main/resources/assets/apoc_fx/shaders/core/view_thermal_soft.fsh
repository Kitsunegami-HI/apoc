#version 150

// What a thermal imager's pass wants blurred: how bright the picture is, and how warm.

uniform sampler2D DiffuseSampler;
uniform sampler2D HeatSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    fragColor = vec4(dot(texture(DiffuseSampler, texCoord).rgb, vec3(0.2126, 0.7152, 0.0722)), texture(HeatSampler, texCoord).rg, 1.0);
}
