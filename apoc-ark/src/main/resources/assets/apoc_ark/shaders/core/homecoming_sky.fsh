#version 150

// The evening over the sea of cloud one comes home across (client/ferry/HomecomingScreen): a camera over a thick floor of cloud that is
// marched through, the sun going down behind the ark. Drawn small and laid over the screen by homecoming.fsh, which sets the ark in it:
// alpha is how much of what stands as far off as the ark is seen through the cloud before it.

uniform vec4 Look; // x: seconds, y: width to height, z: how far to the right it looks, w: how high the horizon is over the middle, in heights

in vec2 texCoord;

out vec4 fragColor;

const float CAMERA = 2.35, FAR = 120.0, STEPS = 92.0, ARK = 46.0;
const vec3 SUN = normalize(vec3(0.02, 0.018, 1.0));

float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float hash3(vec3 p) { p = fract(p * vec3(0.1031, 0.1030, 0.0973)); p += dot(p, p.yzx + 33.33); return fract((p.x + p.y) * p.z); }
float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}
float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f); vec2 e = vec2(0, 1);
    return mix(mix(mix(hash3(i), hash3(i + e.yxx), f.x), mix(hash3(i + e.xyx), hash3(i + e.yyx), f.x), f.y),
               mix(mix(hash3(i + e.xxy), hash3(i + e.yxy), f.x), mix(hash3(i + e.xyy), hash3(i + e.yyy), f.x), f.y), f.z);
}
// How thick the sea of cloud is there: heaps over a floor that is never seen.
float thick(vec3 q, bool fine) {
    vec2 p = q.xz + vec2(Look.x * 0.05, 0.0);
    float top = 0.15 + 1.5 * noise(p * 0.17) * noise(p * 0.17) + 0.75 * noise(p * 0.45 + 4.0);
    float d = (top - q.y) * 0.9;
    if (d < -0.55) return d;
    vec3 r = vec3(p.x, q.y * 1.25, p.y);
    d += (noise(r * 1.25) - 0.5) * 1.05;
    if (fine) d += (noise(r * 2.9 + 3.0) - 0.5) * 0.5 + (noise(r * 6.3) - 0.5) * 0.22;
    return d;
}
vec3 sky(vec3 d) {
    float up = max(d.y, 0.0), to = max(dot(normalize(vec3(d.x, 0.0, d.z)), vec3(0, 0, 1)), 0.0);
    vec3 low = mix(vec3(0.40, 0.33, 0.43), vec3(0.93, 0.58, 0.38), pow(to, 7.0));
    vec3 c = mix(low, mix(vec3(0.40, 0.31, 0.42), vec3(0.66, 0.43, 0.43), pow(to, 5.0)), smoothstep(0.0, 0.12, up));
    c = mix(c, vec3(0.245, 0.215, 0.36), smoothstep(0.07, 0.30, up));
    c = mix(c, vec3(0.066, 0.074, 0.165), smoothstep(0.22, 0.80, up));
    float s = max(dot(d, SUN), 0.0);
    c += vec3(1.0, 0.60, 0.32) * (0.34 * pow(s, 40.0) + 0.35 * pow(s, 500.0));
    vec2 p = d.xz / max(d.y, 0.03); float w = noise(p * vec2(0.4, 1.9) + 3.0) * noise(p * vec2(1.1, 4.3) + Look.x * 0.01);
    c = mix(c, mix(vec3(0.80, 0.50, 0.44), vec3(0.27, 0.22, 0.36), smoothstep(0.05, 0.32, up)), 0.6 * smoothstep(0.25, 0.72, w) * smoothstep(0.02, 0.09, up) * (1.0 - smoothstep(0.25, 0.5, up)));
    return c;
}
void main() {
    vec2 p = (texCoord - 0.5) * vec2(Look.y, 1.0);
    vec3 d = normalize(vec3(p.x + Look.z, p.y - Look.w, 1.05)), behind = sky(d);
    if (d.y > 0.06) {
        fragColor = vec4(behind, 1.0);
        return;
    }
    vec3 o = vec3(0.0, CAMERA, Look.x * 0.5), low = sky(normalize(vec3(d.x, 0.01, d.z))), sum = vec3(0.0);
    float left = 1.0, ark = -1.0, t = max(0.3, d.y < 0.0 ? (CAMERA - 2.3) / -d.y : 4.0);
    // Nobody begins at the same step as the one beside it: else the steps show as rings far out.
    t += (0.09 + t * 0.023) * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    for (float i = 0.0; i < STEPS && left > 0.02 && t < FAR; i++) {
        vec3 q = o + d * t;
        if (ark < 0.0 && t > ARK) ark = left;
        if (q.y > 2.9 && d.y > 0.0) break;
        float k = thick(q, t < 26.0), on = 0.09 + t * 0.023;
        if (k > 0.0) {
            float lit = clamp(1.0 - 1.35 * max(0.0, thick(q + vec3(0.0, 0.30, 0.42), false)), 0.0, 1.0), head = smoothstep(-0.2, 1.9, q.y);
            vec3 c = mix(vec3(0.095, 0.092, 0.19), vec3(0.35, 0.29, 0.41), head) + vec3(0.95, 0.51, 0.33) * lit * (0.14 + 0.54 * head) * (0.5 + 0.5 * d.z * d.z);
            c = mix(c, low, 1.0 - exp(-t * t * 0.00075));
            float a = 1.0 - exp(-k * on * 3.4);
            sum += left * a * c;
            left *= 1.0 - a;
        }
        t += max(on, -k * 0.7);
    }
    fragColor = vec4(sum + left * (d.y < 0.0 ? low : behind), ark < 0.0 ? left : ark);
}
