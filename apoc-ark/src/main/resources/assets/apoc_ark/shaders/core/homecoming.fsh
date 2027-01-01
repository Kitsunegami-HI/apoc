#version 150

// The sky of homecoming_sky.fsh over the whole screen, and the ark in it, as sharp as the screen is: a picture of 480 by 300 blocks
// (tools/art, apoc_art.homecoming) whose red is how near, green what shines warm, blue what shines violet.

uniform sampler2D SkySampler;
uniform sampler2D ArkSampler;
uniform vec4 Look; // as homecoming_sky.fsh has it
uniform vec4 Ark;  // x: how wide it is, in heights of the screen; y: how high over the horizon; z: how much of it all shows, out of black

in vec2 texCoord;

out vec4 fragColor;

const vec2 BLOCKS = vec2(480.0, 300.0);

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

void main() {
    vec4 sky = texture(SkySampler, texCoord);
    vec2 at = (texCoord - 0.5) * vec2(Look.y, 1.0) + vec2(Look.z, -Look.w);
    at.y -= Ark.y + 0.0022 * sin(Look.x * 0.5);
    vec2 uv = vec2(at.x / Ark.x + 0.555, 0.43 - at.y / Ark.x * BLOCKS.x / BLOCKS.y);
    vec3 c = sky.rgb;
    // the first stars, each a few pixels square, as the game's are; few of them bright
    float up = (texCoord.y - 0.5 - Look.w) / 1.05;
    vec2 cell = floor(((texCoord - 0.5) * vec2(Look.y, 1.0) + vec2(Look.z, -Look.w)) * 430.0);
    float star = hash(cell + 700.0), bright = hash(cell + 90.0);
    c += vec3(0.84, 0.87, 1.0) * step(0.9982, star) * (0.16 + 0.84 * pow(bright, 4.0)) * (0.75 + 0.25 * sin(Look.x * (0.8 + 2.0 * bright) + 50.0 * bright)) * smoothstep(0.17, 0.5, up);
    if (uv.x > 0.0 && uv.x < 1.0 && uv.y > 0.0 && uv.y < 1.0) {
        vec4 t = texture(ArkSampler, uv);
        // The air before it is as bright as the sky behind, the thicker the lower.
        vec3 hull = mix(vec3(0.62, 0.41, 0.38), vec3(0.070, 0.060, 0.135), 0.52 + 0.38 * t.r - 0.20 * smoothstep(0.50, 0.80, uv.y));
        float blink = 0.82 + 0.18 * sin(Look.x * 1.7 + 40.0 * hash(floor(uv * BLOCKS)));
        hull += vec3(1.0, 0.60, 0.25) * t.g * 1.05 * blink;
        c = mix(c, hull, step(0.5, t.a) * sky.a) + vec3(0.52, 0.38, 0.98) * t.b * (0.72 + 0.10 * sin(Look.x * 1.3)) * sky.a;
    }
    // darker towards the corners, as a lens has it
    vec2 corner = (texCoord - 0.5) * vec2(1.0, 0.9);
    c *= 1.0 - 0.55 * dot(corner, corner);
    fragColor = vec4(c * Ark.z, 1.0);
}
