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
const float CLOUD_MASSES = 7.0;   // the width of one texture of masses
const float CLOUD_BILLOWS = 3.1;  // and of billows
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
    vec2 at = dir.xz * reach;
    vec2 wide = at / CLOUD_MASSES + CloudOffset.xy;
    vec4 masses = texture(AirSampler, wide);
    float billows = texture(AirSampler, CLOUD_TURN * at / CLOUD_BILLOWS + CloudOffset.zw).g;
    float regions = texture(AirSampler, wide * 0.37).a;
    float thick = masses.r + (billows - 0.5) * 0.42 + (regions - 0.5) * 0.35;
    float edge = 1.0 - CloudShape.x;
    float body = smoothstep(edge - 0.30, edge + 0.42, thick);
    // The side turned to the light beyond is paler than the flat one towards the eye.
    float beyond = texture(AirSampler, wide + dir.xz * 0.035).r;
    float relief = clamp((beyond - masses.r) * 1.6, -1.0, 1.0);
    float tone = clamp(body + 0.22 * relief * body, 0.0, 1.0);
    vec3 color = mix(CloudLight, CloudDark, tone);
    float toGlow = max(dot(dir, CloudGlow.xyz), 0.0);
    color += CloudLight * CloudGlow.w * pow(toGlow, 6.0) * (1.0 - 0.6 * tone);
    return mix(under, color, CloudShape.y * seam * mix(0.8, 1.0, body));
}
