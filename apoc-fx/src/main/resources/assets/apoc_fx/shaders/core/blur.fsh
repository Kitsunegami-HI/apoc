#version 150

// One direction of a separable Gaussian blur: run once across (BlurDir 1,0) and once down (0,1).
// Only a neighbourhood average, so nothing in it stays fixed on the screen while the world turns.

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;   // size of the target, in pixels
uniform vec2 BlurDir;   // (1, 0) across, (0, 1) down
uniform float Radius;   // in pixels; below 0.5 the picture is copied as it is

in vec2 texCoord;

out vec4 fragColor;

void main() {
    if (Radius < 0.5) {
        fragColor = vec4(texture(DiffuseSampler, texCoord).rgb, 1.0);
        return;
    }
    vec2 texel = BlurDir / OutSize;
    float sigma = Radius * 0.5;
    int taps = int(min(ceil(Radius), 32.0));
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int i = -taps; i <= taps; i++) {
        float x = float(i);
        float w = exp(-(x * x) / (2.0 * sigma * sigma));
        sum += texture(DiffuseSampler, texCoord + texel * x).rgb * w;
        weights += w;
    }
    fragColor = vec4(sum / weights, 1.0);
}
