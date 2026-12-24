// The atmosphere's clouds (apoc-fx): an overcast sky on what of the picture is sky. A line of sight meets a shell of
// cloud round the world, so the masses lie flat towards the horizon; heights and widths are in heights of the cloud.
// The pattern is taken from the way one looks and from where the cloud has drifted to: it stays in place when the camera
// turns. Colours come already darkened for the time of day.

uniform sampler2D AirSampler;  // AirNoise: r masses, g billows, a regions
uniform vec3 CloudDark;        // the undersides
uniform vec3 CloudLight;       // the gaps between them
uniform vec4 CloudShape;       // x: share of the sky under the masses; y: how much of the clouds shows, 0: none; z: how far the land is lighter and darker under them
uniform vec4 CloudOver;        // x: share of the haze that is over the clouds; y: the most of the sky it covers
uniform vec4 CloudOffset;      // where the camera is over the masses (xy) and the billows (zw), in textures
uniform vec4 CloudGlow;        // xyz: where the sun or the moon stands; w: how much light comes through from there
uniform vec4 CloudLow;         // rgb: the light in the gap over the horizon while the sun is low; a: on which side, 1 east, -1 west

const float CLOUD_ROUND = 12.0;   // the world's radius
const float CLOUD_MASSES = 11.0;  // how wide the texture lies for the masses (AirNoise.MASSES_WIDE)
const float CLOUD_BILLOWS = 5.3;  // and for the billows (AirNoise.BILLOWS_WIDE)
const float CLOUD_HEIGHT = 600.0; // blocks up (AtmosphereClient.CLOUD_HEIGHT)
const mat2 CLOUD_TURN = mat2(0.80, 0.60, -0.60, 0.80);

// How much of the clouds there is at a height over the horizon: at it, only the haze.
float cloudSeam(float up) {
    return smoothstep(0.0, 0.12, up);
}

// What the sky is on the whole at that height, clouds and haze together: far land goes over into this.
vec3 cloudFar(vec3 haze, float up) {
    return mix(haze, mix(CloudLight, CloudDark, CloudShape.x * 0.8), CloudShape.y * cloudSeam(up));
}

// The light in the gap over the horizon where the sun is low, and on the haze before it.
vec3 cloudLow(vec3 dir) {
    float toLow = max(dir.x * CloudLow.a, 0.0);
    return CloudLow.rgb * CloudShape.y * toLow * toLow * toLow * smoothstep(-0.35, 0.0, dir.y) * (1.0 - smoothstep(0.02, 0.45, dir.y));
}

// Where a line of sight meets the clouds, from over the camera. To be asked for every pixel: how it changes from one to the
// next says how finely the texture is read, and that is not known within a branch.
vec2 cloudAt(vec3 dir) {
    float up = max(dir.y, 0.0);
    return dir.xz * (sqrt(CLOUD_ROUND * CLOUD_ROUND * up * up + 2.0 * CLOUD_ROUND + 1.0) - CLOUD_ROUND * up);
}

// How the light falls on open land under them, about 1: wide patches, a quarter of the masses' width, that go as they go.
float cloudLight(vec2 from) {
    float gap = smoothstep(0.25, 0.75, textureLod(AirSampler, 4.0 * (CloudOffset.xy + from / (CLOUD_HEIGHT * CLOUD_MASSES)), 1.0).r);
    return 1.0 + CloudShape.z * mix(-0.26, 0.22, gap);
}

// The sky with clouds over it; at, acrossX and acrossY: cloudAt and its change to the next pixels.
vec3 cloudSky(vec3 under, vec3 dir, vec2 at, vec2 acrossX, vec2 acrossY) {
    float up = max(dir.y, 0.0), seam = cloudSeam(dir.y);
    vec3 low = cloudLow(dir);
    if (seam <= 0.0) return under + low;
    vec2 wide = at / CLOUD_MASSES + CloudOffset.xy, fine = CLOUD_TURN * at / CLOUD_BILLOWS + CloudOffset.zw;
    // Less of what is fine where it is far.
    float level = 1.0 - smoothstep(0.05, 0.45, up);
    vec2 wideX = acrossX / CLOUD_MASSES, wideY = acrossY / CLOUD_MASSES;
    vec2 fineX = CLOUD_TURN * acrossX * (exp2(2.2 * level) / CLOUD_BILLOWS), fineY = CLOUD_TURN * acrossY * (exp2(2.2 * level) / CLOUD_BILLOWS);
    float soft = exp2(1.5 * level);
    float masses = textureGrad(AirSampler, wide, wideX * soft, wideY * soft).r, regions = textureGrad(AirSampler, wide * 0.37, wideX * 0.37, wideY * 0.37).a;
    float billows = textureGrad(AirSampler, fine, fineX, fineY).g;
    // One and the same roll a little further off: where it is thicker there one looks at the edge that is turned up to the light.
    float further = textureGrad(AirSampler, fine + CLOUD_TURN * dir.xz * (0.16 / CLOUD_BILLOWS), fineX, fineY).g;
    // Heavier overhead, and lighter low down, where the light comes in under them.
    float heavy = mix(-0.10, 0.20, smoothstep(0.08, 0.6, up));
    float thick = 0.5 + (masses - 0.5) * 0.85 + (billows - 0.5) * 0.32 + (regions - 0.5) * 0.7 + heavy;
    float edge = 1.0 - CloudShape.x;
    float weight = 2.8 * (thick - edge - (0.6 - 0.5 * smoothstep(0.1, 0.55, up)) * clamp(further - billows, -0.5, 0.5));
    float tone = 0.5 + 0.5 * weight / sqrt(1.0 + weight * weight);
    // A few tones laid side by side, as a broad brush leaves them, and not one smooth change.
    float strokes = tone * 5.0;
    tone = mix(tone, (floor(strokes) + smoothstep(0.2, 0.8, fract(strokes))) / 5.0, 0.6);
    vec3 color = mix(CloudLight, CloudDark, tone);
    float toGlow = max(dot(dir, CloudGlow.xyz), 0.0);
    color += CloudLight * CloudGlow.w * pow(toGlow, 6.0) * (1.0 - 0.6 * tone);
    return mix(under, color, CloudShape.y * seam * mix(0.8, 1.0, tone)) + low * (1.0 - 0.75 * seam * tone);
}
