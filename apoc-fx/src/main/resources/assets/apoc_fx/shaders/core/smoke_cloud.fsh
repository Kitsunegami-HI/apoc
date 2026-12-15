#version 150

// Localized world-space volumetric smoke/gas ellipsoid integrated against copied scene depth and hand depth.
// Avoids every GLSL built-in/reserved identifier in declarations (checked by ShaderNamesTest).

uniform sampler2D DepthSampler;
uniform sampler2D NearSampler;
uniform mat4 InvViewProjMat;
uniform vec2 ScreenSize;
uniform float NearHand;
uniform vec3 Eye;
uniform vec4 CloudCenter;  // xyz: camera-relative centre, w: ageSeconds
uniform vec4 CloudShape;   // xyz: ellipsoid radii, w: extinction density
uniform vec4 CloudColor;   // rgb: ambient-lit smoke colour, a: distance attenuation
uniform float CloudSeed;

in vec2 texCoord;
out vec4 fragColor;

const int MARCH_STEPS = 12;

vec3 worldFromUv(vec2 uv, float zVal) {
    vec4 ndc = InvViewProjMat * vec4(uv * 2.0 - 1.0, zVal * 2.0 - 1.0, 1.0);
    return ndc.xyz / ndc.w;
}

float hash3(vec3 p) {
    vec3 q = fract(p * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yxz + 33.33);
    return fract((q.x + q.y) * q.z);
}

float valueNoise3(vec3 p) {
    vec3 cellId = floor(p);
    vec3 fracPos = fract(p);
    vec3 f = fracPos * fracPos * (3.0 - 2.0 * fracPos);

    float n000 = hash3(cellId);
    float n100 = hash3(cellId + vec3(1.0, 0.0, 0.0));
    float n010 = hash3(cellId + vec3(0.0, 1.0, 0.0));
    float n110 = hash3(cellId + vec3(1.0, 1.0, 0.0));
    float n001 = hash3(cellId + vec3(0.0, 0.0, 1.0));
    float n101 = hash3(cellId + vec3(1.0, 0.0, 1.0));
    float n011 = hash3(cellId + vec3(0.0, 1.0, 1.0));
    float n111 = hash3(cellId + vec3(1.0, 1.0, 1.0));

    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    return mix(mix(nx00, nx10, f.y), mix(nx01, nx11, f.y), f.z);
}

float billowNoise(vec3 p) {
    return 0.65 * valueNoise3(p) + 0.35 * valueNoise3(p * 2.13 + vec3(11.7, 5.3, 19.1));
}

void main() {
    vec2 atUv = texCoord;
    vec3 rayDir = normalize(worldFromUv(atUv, 0.5) - Eye);

    float worldZ = texture(DepthSampler, atUv).r;
    float until = worldZ < 1.0 ? length(worldFromUv(atUv, worldZ) - Eye) : 1.0e6;
    float nearZ = texture(NearSampler, atUv).r;
    if (nearZ < 1.0) {
        float handDist = length(worldFromUv(atUv, nearZ) - Eye);
        if (handDist < NearHand) until = min(until, handDist);
    }

    vec3 radii = max(CloudShape.xyz, vec3(0.1));
    vec3 relOrigin = (Eye - CloudCenter.xyz) / radii;
    vec3 relDir = rayDir / radii;

    float qA = dot(relDir, relDir);
    float qB = dot(relOrigin, relDir);
    float qC = dot(relOrigin, relOrigin) - 1.0;
    float disc = qB * qB - qA * qC;
    if (disc <= 0.0) discard;

    float root = sqrt(disc);
    float hitA = max(0.0, (-qB - root) / qA);
    float hitB = min(until, (-qB + root) / qA);
    if (hitB <= hitA) discard;

    float stride = (hitB - hitA) / float(MARCH_STEPS);
    float drift = CloudCenter.w * 0.35;
    vec3 seedShift = vec3(CloudSeed * 13.7, CloudSeed * 5.3 - drift, CloudSeed * 9.1);
    float optical = 0.0;

    for (int idx = 0; idx < MARCH_STEPS; idx++) {
        float tCur = hitA + (float(idx) + 0.5) * stride;
        vec3 unitPt = relOrigin + relDir * tCur;
        float rSq = dot(unitPt, unitPt);
        if (rSq >= 1.0) continue;

        vec3 worldPt = Eye + rayDir * tCur - CloudCenter.xyz;
        float billow = billowNoise(worldPt * 0.62 + seedShift);
        float warped = rSq + (0.5 - billow) * 0.72;
        float radial = 1.0 - smoothstep(0.14, 0.92, warped);
        optical += radial * (0.45 + 0.95 * billow);
    }

    float tau = optical * stride * CloudShape.w * CloudColor.a;
    float alphaVal = clamp(1.0 - exp(-tau), 0.0, 1.0);
    if (alphaVal < 0.003) discard;
    fragColor = vec4(CloudColor.rgb, alphaVal);
}
