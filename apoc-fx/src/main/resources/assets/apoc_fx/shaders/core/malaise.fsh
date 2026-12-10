#version 150

// How the world looks to someone unwell: seen double, reddish at the edge, with lights that are not there, the colour gone.

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float Ghost;   // how far apart the two pictures are, as a share of the height; 0 for one
uniform float Fever;   // 0..1, how red the edge is now
uniform float Lights;  // 0..1, how many lights
uniform float Gray;    // 0..1, how much of the colour is gone
uniform float Time;    // seconds

in vec2 texCoord;

out vec4 fragColor;

// Where and how the lights are: a new lot each time one of them comes round.
vec4 lot(float which, float turn) {
    vec4 p = fract(vec4(which, turn, which + 3.7, turn + 1.9) * vec4(0.1031, 0.1030, 0.0973, 0.1099));
    p += dot(p, p.wzxy + 33.33);
    return fract((p.xxyz + p.yzzw) * p.zywx);
}

// How bright the lights are here. Each is a speck or a short streak, shows for less than half a second and is elsewhere the next time.
float lights(vec2 at, vec2 size) {
    float sum = 0.0;
    for (int i = 0; i < 9; i++) {
        float which = float(i);
        float every = 0.9 + 0.35 * which;
        float turn = floor(Time / every);
        float age = fract(Time / every) * every / 0.4;
        if (age >= 1.0) continue;
        vec4 here = lot(which + 1.0, turn);
        if (here.w > Lights) continue;
        vec4 more = lot(which + 11.0, turn);
        vec2 from = at - here.xy * size;
        float angle = more.x * 6.2832;
        vec2 along = vec2(cos(angle), sin(angle));
        float reach = here.z < 0.4 ? 0.0 : 0.02 + 0.08 * more.y;
        float off = length(from - along * clamp(dot(from, along), -reach, reach));
        float wide = off / (0.0018 + 0.0022 * more.z);
        sum += sin(age * 3.1416) * (exp(-wide * wide) + 0.3 * exp(-wide * wide / 20.0));
    }
    return min(sum, 1.0);
}

void main() {
    vec2 size = vec2(OutSize.x / OutSize.y, 1.0);
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    if (Ghost > 0.0) {
        vec2 apart = vec2(Ghost, Ghost * 0.25) / size;
        color = 0.5 * (texture(DiffuseSampler, texCoord - apart).rgb + texture(DiffuseSampler, texCoord + apart).rgb);
    }
    if (Lights > 0.0) color += vec3(0.75, 0.85, 1.0) * lights(texCoord * size, size);
    vec2 fromCenter = (texCoord - 0.5) * vec2(1.0, 0.8);
    float edge = Fever * smoothstep(0.28, 0.66, length(fromCenter));
    color = mix(color, color * vec3(0.8, 0.4, 0.34) + vec3(0.13, 0.015, 0.01), edge);
    color = mix(color, vec3(dot(color, vec3(0.2126, 0.7152, 0.0722))), Gray);
    fragColor = vec4(min(color, 1.0), 1.0);
}
