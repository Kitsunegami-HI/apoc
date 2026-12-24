// The atmosphere's haze (apoc-fx), shared by the haze pass and the particles. Positions are relative to the camera,
// so the camera is at height 0 and the base height is given relative to it. An exponential fog: HazeDensity per block
// at and below the base, halving every HazeFalloff blocks above it (0: the same at every height). Along a line of
// sight it adds up to an optical depth, and covers 1 - exp(-depth) of what lies behind; the integral has a closed
// form, so nothing is stepped. The same arithmetic in Java: dev.apoc.fx.atmosphere.HazeMath.

uniform vec3 HazeColor;        // already darkened for the time of day
uniform float HazeDensity;     // per block at the base; 0: no haze
uniform float HazeBase;        // the base height, relative to the camera
uniform float HazeFalloff;     // blocks for the density to halve above the base; 0: flat
uniform float HazeSky;         // the most of the sky the haze may cover
uniform float HazeClear;       // blocks in front of the camera with no haze (indoors)
uniform vec4 HazeDirectional;  // rgb: colour of the haze on one side of the horizon; a: how much
uniform vec2 HazeBearing;      // x, z: the way that side lies, unit length

const float HAZE_SKY_DISTANCE = 4096.0;

// Integral of exp(-k (dy t - base)) from ta to tb, over a stretch wholly at or above the base.
float hazeRising(float dy, float k, float ta, float tb) {
    if (tb <= ta) return 0.0;
    float ea = exp(-k * (dy * ta - HazeBase));
    float eb = exp(-k * (dy * tb - HazeBase));
    return (ea - eb) / (k * dy);
}

// The optical depth from t0 to t1 blocks along a line of sight rising dy per block.
float hazeOptical(float dy, float t0, float t1) {
    if (t1 <= t0 || HazeDensity <= 0.0) return 0.0;
    if (HazeFalloff <= 0.0) return HazeDensity * (t1 - t0);
    float k = 0.6931472 / HazeFalloff;
    if (abs(dy) < 1e-4) return HazeDensity * (HazeBase >= 0.0 ? 1.0 : exp(k * HazeBase)) * (t1 - t0);
    float split = clamp(HazeBase / dy, t0, t1);
    if (dy > 0.0) return HazeDensity * ((split - t0) + hazeRising(dy, k, split, t1));
    return HazeDensity * ((t1 - split) + hazeRising(dy, k, t0, split));
}

// How much of what lies along dir (unit length) at dist blocks the haze covers; the sky is far away.
float hazeCover(vec3 dir, float dist, bool sky) {
    float far = sky ? HAZE_SKY_DISTANCE : dist;
    float amount = 1.0 - exp(-hazeOptical(dir.y, min(HazeClear, far), far));
    return sky ? min(amount, HazeSky) : amount;
}

// The same towards the sky for a share of the haze.
float hazeCoverPart(vec3 dir, float share, float most) {
    return min(1.0 - exp(-share * hazeOptical(dir.y, HazeClear, HAZE_SKY_DISTANCE)), most);
}

// The extra haze low on the horizon on one side, over what is far away (and the sky).
float hazeToward(vec3 dir, float dist, bool sky) {
    if (HazeDirectional.a <= 0.0) return 0.0;
    float across = length(dir.xz);
    float facing = across > 1e-4 ? dot(dir.xz / across, HazeBearing) : 0.0;
    float spread = smoothstep(0.45, 1.0, facing);
    float low = 1.0 - smoothstep(0.02, 0.45, dir.y);
    float distant = sky ? 1.0 : smoothstep(24.0, 160.0, dist);
    return 1.0 - exp(-5.0 * HazeDirectional.a * spread * low * distant);
}
