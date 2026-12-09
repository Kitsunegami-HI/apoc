#version 150

// The atmosphere's colour grade, the lens surface and the vignette, over the finished picture.
// The lens surface (dust, frost, water) is the one thing apoc-fx draws fixed to the screen: it is on the lens. Kept to
// the rim (the middle 60% stays clean, more of it creeps further in), low in contrast (dust at most 30% opaque, frost
// 50%, water 40%) and slow (water runs down at most 5% of the screen a second); the client scales it by vanilla's
// distortion effects setting before it gets here.

uniform sampler2D DiffuseSampler;
uniform vec3 Tint;
uniform vec4 Wash;        // rgb: the colour mixed in; a: how much
uniform float Saturation;
uniform float Contrast;
uniform float Exposure;   // a multiplier (2 to the stops)
uniform float Lift;
uniform float Vignette;
uniform vec4 Dust;        // rgb: colour; a: how much, 0..1
uniform vec4 Frost;
uniform vec4 Water;
uniform float LensTime;   // seconds, wrapped (atmosphere_time.glsl)
uniform vec2 ScreenSize;

#moj_import <apoc_fx:atmosphere_time.glsl>

in vec2 texCoord;

out vec4 fragColor;

float lensHash(vec2 p) {
    uvec2 q = uvec2(ivec2(floor(p)) + ivec2(65536));
    uint h = q.x * 1597334677u ^ q.y * 3812015801u;
    h = (h ^ (h >> 16)) * 0x7feb352du;
    h ^= h >> 15;
    return float(h & 0xFFFFFFu) / 16777216.0;
}

float lensNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = lensHash(i);
    float b = lensHash(i + vec2(1.0, 0.0));
    float c = lensHash(i + vec2(0.0, 1.0));
    float d = lensHash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// 0 within the middle 60% of the screen; towards the rim it grows, further in the more there is.
float lensRim(float amount) {
    vec2 q = abs(texCoord - 0.5) * 2.0;
    float rim = pow(pow(q.x, 4.0) + pow(q.y, 4.0), 0.25);
    float inner = max(0.6, 1.0 - 0.4 * amount);
    return smoothstep(inner, inner + 0.25, rim);
}

void main() {
    vec2 lensUv = texCoord * vec2(ScreenSize.x / max(ScreenSize.y, 1.0), 1.0);

    float streak = 0.0;
    if (Water.a > 0.0) {
        float column = floor(lensUv.x * 40.0);
        float speed = 0.5 + lensHash(vec2(column, 7.0));
        float run = fract(lensUv.y * 0.7 + LensTime * timeTurns(0.02 * speed) + lensHash(vec2(column, 3.0)));
        float middle = 1.0 - abs(fract(lensUv.x * 40.0) - 0.5) * 2.0;
        streak = smoothstep(0.6, 0.95, middle) * smoothstep(0.0, 0.3, run) * (1.0 - smoothstep(0.3, 0.9, run))
                * step(0.55, lensHash(vec2(column, 11.0))) * lensRim(Water.a) * Water.a;
    }
    vec3 color = texture(DiffuseSampler, texCoord + vec2(0.0, 0.004) * streak).rgb;

    color *= Tint;
    color = mix(color, Wash.rgb, Wash.a);
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    color = mix(vec3(luma), color, Saturation);
    color = (color - 0.5) * Contrast + 0.5;
    color *= Exposure;
    color = Lift + color * (1.0 - Lift);
    color = clamp(color, 0.0, 1.0);

    if (streak > 0.0) color = mix(color, color * 1.15 + Water.rgb * 0.1, min(streak, 0.4));
    if (Dust.a > 0.0) {
        float rim = lensRim(Dust.a);
        float blot = smoothstep(0.35, 0.85, lensNoise(lensUv * 6.0) * 0.65 + lensNoise(lensUv * 17.0) * 0.35);
        float speck = step(0.992, lensHash(gl_FragCoord.xy * 0.5));
        float cover = rim * Dust.a * (0.06 + 0.22 * blot + 0.08 * speck);
        color = mix(color * (1.0 - 0.15 * rim * Dust.a), Dust.rgb, min(cover, 0.3));
    }
    if (Frost.a > 0.0) {
        float rim = lensRim(Frost.a);
        float n = lensNoise(lensUv * 8.0) * 0.5 + lensNoise(lensUv * 23.0) * 0.3 + lensNoise(lensUv * 67.0) * 0.2;
        float rime = smoothstep(0.35, 0.8, n);
        color = mix(color, Frost.rgb, min(rim * Frost.a * (0.2 + 0.3 * rime), 0.5));
    }

    vec2 fromCenter = (texCoord - 0.5) * vec2(1.0, 0.8);
    color *= 1.0 - Vignette * smoothstep(0.3, 0.85, length(fromCenter));
    fragColor = vec4(color, 1.0);
}
