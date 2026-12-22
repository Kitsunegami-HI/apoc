#version 150

// Something near is wrong: the picture is drawn towards where it is, colour fades and the edges close in, in slow beats.

uniform sampler2D DiffuseSampler;

uniform vec2 OutSize;
uniform vec2 Centre;
uniform float Amount;
uniform float Beat;
uniform float Draw;

in vec2 texCoord;

out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const int TAPS = 6;

void main() {
    vec2 to = texCoord - Centre;
    // Drawn in: what is seen here lies further out. Not at the very edge, where there is nothing further out to see.
    vec2 rim = smoothstep(vec2(0.0), vec2(0.16), texCoord) * smoothstep(vec2(0.0), vec2(0.16), 1.0 - texCoord);
    float inwards = Amount * Draw * rim.x * rim.y;
    vec2 at = Centre + to * (1.0 + inwards * (0.05 + 0.05 * Beat));
    vec2 smear = to * inwards * 0.035;
    vec3 colour = vec3(0.0);
    for (int i = 0; i < TAPS; i++) colour += texture(DiffuseSampler, clamp(at + smear * (float(i) / float(TAPS - 1) - 0.5), 0.001, 0.999)).rgb;
    colour /= float(TAPS);

    colour = mix(colour, vec3(dot(colour, LUMA)), Amount * 0.65);

    vec2 fromMiddle = (texCoord - 0.5) * vec2(OutSize.x / OutSize.y, 1.0) / (0.5 * length(vec2(OutSize.x / OutSize.y, 1.0)));
    float edge = smoothstep(mix(1.1, 0.25 + 0.08 * Beat, Amount), 1.25, length(fromMiddle));
    colour *= 1.0 - edge * Amount * 0.95;
    fragColor = vec4(colour, 1.0);
}
