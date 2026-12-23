// The atmosphere's clouds (apoc-fx): an overcast sky on what of the picture is sky. A line of sight meets a shell of
// cloud round the world, so the masses lie flat towards the horizon; heights and widths are in heights of the cloud.
// The pattern is taken from the way one looks and from where the cloud has drifted to: it stays in place when the camera
// turns. Colours come already darkened for the time of day.

uniform sampler2D AirSampler;  // AirNoise: r masses, g billows, a regions
uniform vec3 CloudDark;        // the undersides
uniform vec3 CloudLight;       // the gaps between them
uniform vec4 CloudShape;       // x: share of the sky under the masses; y: how much of the clouds shows, 0: none
uniform vec4 CloudOver;        // x: share of the haze that is over the clouds; y: the most of the sky it covers
uniform vec4 CloudOffset;      // where the camera is over the masses (xy) and the billows (zw), in textures
uniform vec4 CloudGlow;        // xyz: where the sun or the moon stands; w: how much light comes through from there

const float CLOUD_ROUND = 30.0;   // the world's radius
const float CLOUD_MASSES = 11.0;   // the width of one texture of masses
const float CLOUD_BILLOWS = 5.3;  // and of billows
const float CLOUD_FLAT = 0.07;
const mat2 CLOUD_TURN = mat2(0.80, 0.60, -0.60, 0.80);

// How much of the clouds there is at a height over the horizon: at it, only the haze.
float cloudSeam(float up) {
    return smoothstep(0.015, 0.24, up);
}

// What the sky is on the whole at that height, clouds and haze together: far land goes over into this.
vec3 cloudFar(vec3 haze, float up) {
    return mix(haze, mix(CloudLight, CloudDark, CloudShape.x * 0.8), CloudShape.y * cloudSeam(up));
}

vec3 cloudSky(vec3 under, vec3 dir) {
    float up = max(dir.y, 0.0);
    float seam = cloudSeam(dir.y);
    if (seam <= 0.0) return under;
    float reach = sqrt(CLOUD_ROUND * CLOUD_ROUND * up * up + 2.0 * CLOUD_ROUND + 1.0) - CLOUD_ROUND * up;
    // Pressed flatter the further off than a real ceiling is: long level strokes.
    vec2 at = dir.xz * reach;
    at *= 1.0 + CLOUD_FLAT * length(at);
    vec2 wide = at / CLOUD_MASSES + CloudOffset.xy, fine = CLOUD_TURN * at / CLOUD_BILLOWS + CloudOffset.zw;
    // Less of what is fine where it is far.
    float blur = 2.2 * (1.0 - smoothstep(0.05, 0.45, up));
    float masses = texture(AirSampler, wide, blur * 0.7).r, regions = texture(AirSampler, wide * 0.37).a;
    float billows = texture(AirSampler, fine, blur).g;
    // One and the same roll a little further off: where it is thicker there one looks at the edge that is turned up to the light.
    float further = texture(AirSampler, fine + CLOUD_TURN * dir.xz * (0.16 / CLOUD_BILLOWS), blur).g;
    float thick = 0.5 + (masses - 0.5) * 0.85 + (billows - 0.5) * 0.32 + (regions - 0.5) * 0.7;
    float edge = 1.0 - CloudShape.x;
    float weight = 1.9 * (thick - edge - (0.6 - 0.5 * smoothstep(0.1, 0.55, up)) * clamp(further - billows, -0.5, 0.5));
    float tone = 0.5 + 0.5 * weight / sqrt(1.0 + weight * weight);
    // A few tones laid side by side, as a broad brush leaves them, and not one smooth change.
    float strokes = tone * 5.0;
    tone = mix(tone, (floor(strokes) + smoothstep(0.2, 0.8, fract(strokes))) / 5.0, 0.6);
    vec3 color = mix(CloudLight, CloudDark, tone);
    float toGlow = max(dot(dir, CloudGlow.xyz), 0.0);
    color += CloudLight * CloudGlow.w * pow(toGlow, 6.0) * (1.0 - 0.6 * tone);
    return mix(under, color, CloudShape.y * seam * mix(0.8, 1.0, tone));
}
