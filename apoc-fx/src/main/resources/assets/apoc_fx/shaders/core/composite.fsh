#version 150

// The view blurred: the picture mixed with its blurred copy by Amount, so the blur fades in and out smoothly.

uniform sampler2D DiffuseSampler;  // the picture
uniform sampler2D BlurSampler;     // the same picture, blurred (at half size, read smoothly)
uniform float Amount;              // 0..1

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec3 sharp = texture(DiffuseSampler, texCoord).rgb;
    vec3 soft = texture(BlurSampler, texCoord).rgb;
    fragColor = vec4(mix(sharp, soft, Amount), 1.0);
}
