#version 150

// Puts the far view onto the picture, blended over what is there (alpha blending, set up by the caller): where the far
// view drew, and nothing nearer did. Its colour moves towards the pixel underneath with distance, so it fades into
// whatever sky or fog vanilla or a shader pack drew there.

uniform sampler2D FarColor;   // the far view, its alpha the fade at the edge of what was surveyed
uniform sampler2D FarDepth;   // its depth, in its own projection
uniform sampler2D WorldDepth; // late compositing: a copy of the world's depth; anything nearer than the far plane covers
uniform sampler2D DhDepth;    // with Distant Horizons drawing: its depth, in its own projection
uniform mat4 InvFarProj;      // inverse of the far view's projection
uniform mat4 InvDhProj;       // inverse of Distant Horizons' projection this frame
uniform float FogStart;       // blocks where the fade into the pixel underneath starts
uniform float FogEnd;         // and where it is complete
uniform float Blur;           // texels of the source to blur over (0: none); a blurred source is a haze (silhouettes)
uniform float Opacity;        // how much of it shows over the pixel underneath, at most
uniform vec2 SourceTexel;     // one texel of the source, in texture coordinates
uniform int UseWorld;
uniform int UseDh;
uniform int DhReverseZ;       // Distant Horizons' depth runs 1 near to 0 far
uniform int DhZeroToOne;      // and its clip-space depth runs 0 to 1, not -1 to 1
uniform int DhNearer;         // DH's projection is not known: wherever DH drew, it counts as nearer
uniform int FillCracks;       // a pixel the far view missed between drawn ones takes their colour (where faces meet)

in vec2 texCoord;

out vec4 fragColor;

float viewDistance(mat4 invProj, vec2 uv, float depth, bool zeroToOne) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, zeroToOne ? depth : depth * 2.0 - 1.0, 1.0);
    vec4 view = invProj * ndc;
    return length(view.xyz / view.w);
}

void main() {
    if (UseWorld == 1 && texture(WorldDepth, texCoord).r < 1.0) discard;
    vec4 farColour;
    float farDepth;
    if (Blur > 0.0) {
        // Nine taps, the outer ones weighing less so the edge runs out to nothing: colour averaged by coverage (edges
        // thin out instead of darkening), depth the nearest drawn.
        vec4 sum = vec4(0.0);
        farDepth = 1.0;
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                vec2 uv = texCoord + vec2(float(i), float(j)) * SourceTexel * Blur;
                vec4 c = texture(FarColor, uv);
                float weight = (2.0 - abs(float(i))) * (2.0 - abs(float(j))) / 16.0;
                sum += vec4(c.rgb * c.a, c.a) * weight;
                farDepth = min(farDepth, texture(FarDepth, uv).r);
            }
        }
        farColour = sum.a > 0.0 ? vec4(sum.rgb / sum.a, sum.a) : vec4(0.0);
    } else {
        farColour = texture(FarColor, texCoord);
        farDepth = texture(FarDepth, texCoord).r;
        if (FillCracks == 1 && farDepth >= 1.0) {
            // A pixel of sky with drawn ground on three or four sides is a crack where faces meet, not sky: fill it.
            vec4 sum = vec4(0.0);
            float near = 1.0, drawn = 0.0;
            vec2 d[4] = vec2[](vec2(1.0, 0.0), vec2(-1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, -1.0));
            for (int i = 0; i < 4; i++) {
                vec2 uv = texCoord + d[i] * SourceTexel;
                float depth = texture(FarDepth, uv).r;
                if (depth < 1.0) {
                    drawn += 1.0;
                    sum += texture(FarColor, uv);
                    near = min(near, depth);
                }
            }
            if (drawn >= 3.0) {
                farColour = sum / drawn;
                farDepth = near;
            }
        }
    }
    if (farDepth >= 1.0 || farColour.a <= 0.0) discard;
    float dist = viewDistance(InvFarProj, texCoord, farDepth, false);
    if (UseDh == 1) {
        float dhDepth = texture(DhDepth, texCoord).r;
        bool dhDrew = DhReverseZ == 1 ? dhDepth > 0.0 : dhDepth < 1.0;
        if (dhDrew && (DhNearer == 1 || viewDistance(InvDhProj, texCoord, dhDepth, DhZeroToOne == 1) <= dist)) discard;
    }
    float fade = smoothstep(FogStart, FogEnd, dist);
    fragColor = vec4(farColour.rgb, farColour.a * (1.0 - fade) * Opacity);
}
