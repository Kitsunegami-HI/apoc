#version 150

#moj_import <apoc_fx:view.glsl>

// Through a thermal imager. Of the world, drawn bright (BrightWorld), there is only how each place differs from what is
// round it, so what light it is in makes no odds; over that, what is warm (heat).

uniform sampler2D DiffuseSampler;
uniform sampler2D BlurSampler;  // how bright the picture is, how warm, and whether it burns, blurred
uniform sampler2D HeatSampler;  // how warm it shows, whether it burns, and how much there is of it here

uniform vec4 Shape;     // corners, margin, softness, vignette
uniform float Outside;  // how dark
uniform vec3 Picture;   // gain, contrast, haze
uniform vec3 Tint;
uniform float Lines;
uniform float Glow;

in vec2 texCoord;

out vec4 fragColor;

// In the copy of the depth that was taken last, but not in the world's.
bool handOver(vec2 uv) {
    return handAt(uv) && texture(NearSampler, uv).r < texture(DepthSampler, uv).r;
}

// How far within what is warm, 0..1: 1 a little way from where it ends.
float within(vec2 uv, vec2 aspect) {
    float sum = 0.0;
    for (int i = 0; i < 12; i++) {
        float angle = float(i) * 2.399963;
        sum += texture(HeatSampler, uv + vec2(cos(angle), sin(angle)) * sqrt((float(i) + 0.5) / 12.0) * 0.012 / aspect).b;
    }
    return sum / 12.0;
}

void main() {
    // In heights of the screen from its middle; how far out of the frame that is.
    vec2 aspect = vec2(ScreenSize.x / ScreenSize.y, 1.0);
    vec2 at = (texCoord - 0.5) * aspect;
    vec2 past = abs(at) - 0.5 * aspect + Shape.y + Shape.x;
    float off = length(max(past, 0.0)) + min(max(past.x, past.y), 0.0) - Shape.x;
    float inside = 1.0 - smoothstep(-max(0.1 * Shape.z, 0.001), 0.0, off);

    vec2 uv = texCoord;
    if (Lines >= 1.0) uv = (floor(at * Lines) + 0.5) / Lines / aspect + 0.5;
    vec2 px = 0.25 / (Lines >= 1.0 ? Lines : ScreenSize.y) / aspect;
    vec3 c = 0.25 * (texture(DiffuseSampler, uv + px).rgb + texture(DiffuseSampler, uv - px).rgb
            + texture(DiffuseSampler, uv + px * vec2(1.0, -1.0)).rgb + texture(DiffuseSampler, uv + px * vec2(-1.0, 1.0)).rgb);
    vec3 about = texture(BlurSampler, uv).rgb;
    bool hand = handOver(uv);
    float depth = texture(DepthSampler, uv).r;

    float detail = clamp(log2((dot(c, LUMA) + 0.03) / (about.r + 0.03)), -2.0, 2.0);
    float y = Picture.z + 0.1 * Picture.y * detail;
    if (!hand && depth >= 1.0) {
        // The sky is the coldest there is.
        y = 0.25 * Picture.z + 0.03 * Picture.y * detail;
    } else if (!hand) {
        y *= 1.0 - 0.3 * smoothstep(8.0, 72.0, length(place(uv, depth)));
        float lamps = lampsAt(uv);
        y += 0.16 * pow(lamps, 5.0) + 0.6 * smoothstep(0.7, 0.95, lamps) * smoothstep(0.5, 0.8, dot(c, LUMA));
    }
    float grain = Grain.x > 0.0 ? Grain.x * grainAt(at * 1080.0) : 0.0;
    vec3 seen = Tint * max(y + 0.5 * grain, 0.0);

    vec3 warm = hand ? vec3(0.0) : texture(HeatSampler, uv).rgb;
    if (warm.b > 0.0) {
        // Grey where it is hardly warm or a body ends, white, and where it is hottest a touch of orange; what burns, all orange.
        float hot = warm.r / warm.b * Picture.x * mix(0.62, 1.06, within(uv, aspect)) + 0.5 * grain;
        vec3 body = mix(Tint * 0.5, vec3(1.0), smoothstep(0.3, 1.0, hot));
        body = mix(body, vec3(1.0, 0.85, 0.66), 0.5 * smoothstep(0.82, 1.0, hot));
        vec3 fire = mix(vec3(0.82, 0.33, 0.09), vec3(1.0, 0.88, 0.6), smoothstep(0.5, 1.0, hot));
        seen = mix(seen, mix(body, fire, warm.g / warm.b), warm.b);
    }
    seen += (1.0 - warm.b) * Glow * mix(vec3(0.9, 0.95, 1.0), vec3(1.0, 0.7, 0.4), clamp(about.b / max(about.g, 0.01), 0.0, 1.0)) * about.g;

    vec2 out1 = at / aspect * 2.0;
    float shade = inside * (1.0 - Shape.w * smoothstep(0.35, 1.5, dot(out1, out1)));
    vec3 result = seen * shade + texture(DiffuseSampler, texCoord).rgb * (1.0 - Outside) * (1.0 - inside);
    // Where the picture ends, a faint line.
    result += Tint * 0.10 * (1.0 - smoothstep(0.0, 0.0016, abs(off)));
    // Less than one step of brightness, or the dark would show in bands.
    fragColor = vec4(result + (lot(gl_FragCoord.xy, 5.0) - 0.5) / 255.0, 1.0);
}
