#version 150

// A film grade for camera shots: less saturation, more contrast, cooler shadows, a vignette.

uniform sampler2D DiffuseSampler;
uniform float Amount;  // 0..1, how much of the grade shows

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    vec3 graded = mix(vec3(luma), color, 0.75);
    graded = (graded - 0.5) * 1.12 + 0.5;
    float shadows = 1.0 - smoothstep(0.0, 0.5, luma);
    graded += vec3(-0.02, 0.0, 0.03) * shadows;
    vec2 fromCenter = (texCoord - 0.5) * vec2(1.0, 0.8);
    graded *= 1.0 - 0.35 * smoothstep(0.35, 0.85, length(fromCenter));
    fragColor = vec4(mix(color, clamp(graded, 0.0, 1.0), Amount), 1.0);
}
