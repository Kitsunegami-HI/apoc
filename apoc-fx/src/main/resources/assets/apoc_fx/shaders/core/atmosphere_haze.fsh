#version 150

#moj_import <apoc_fx:haze.glsl>
#moj_import <apoc_fx:clouds.glsl>
#moj_import <apoc_fx:mist.glsl>

// The atmosphere's haze, clouds, mist and flashes over the finished picture, by the depth copied before translucent terrain;
// over water by its face, or every ledge of the bed would show in the mist on it.
// Where the depth taken at the insertion point has something within NearHand blocks (the first-person hand), nothing is
// added: that copy has the hand, the other does not.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D FaceSampler;  // the depth with translucent terrain in it
uniform sampler2D NearSampler;
uniform sampler2D SkySampler;   // the picture when only the sky had been drawn
uniform mat4 InvViewProjMat;
uniform float NearHand;
uniform vec3 Flash;   // the flash's colour times how much of it shows

in vec2 texCoord;

out vec4 fragColor;

vec3 unproject(vec2 at, float depth) {
    vec4 p = InvViewProjMat * vec4(at * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

vec3 faceAt(ivec2 pixel) {
    ivec2 size = textureSize(FaceSampler, 0), at = clamp(pixel, ivec2(0), size - 1);
    return unproject((vec2(at) + 0.5) / vec2(size), texelFetch(FaceSampler, at, 0).r);
}

// Whether what is translucent there lies level, as water does and a window does not: by the neighbours on its nearer sides.
bool liesLevel(vec3 at) {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 left = at - faceAt(pixel - ivec2(1, 0)), right = faceAt(pixel + ivec2(1, 0)) - at;
    vec3 down = at - faceAt(pixel - ivec2(0, 1)), up = faceAt(pixel + ivec2(0, 1)) - at;
    vec3 face = cross(dot(left, left) < dot(right, right) ? left : right, dot(down, down) < dot(up, up) ? down : up);
    return abs(face.y) > 0.7 * length(face);
}

// Less than a step of the picture's 8 bits, or slow changes of tone would show as bands.
float dither(vec2 pixel) {
    return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715)))) - 0.5;
}

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    // The eye is not quite at the camera while the view bobs. Of the sky that would show: the clouds would tremble.
    vec3 ray = normalize(unproject(texCoord, 0.999) - unproject(texCoord, 0.0));
    vec2 clouds = cloudAt(ray), acrossX = dFdx(clouds), acrossY = dFdy(clouds);
    float nearDepth = texture(NearSampler, texCoord).r;
    if (nearDepth < 1.0 && length(unproject(texCoord, nearDepth)) < NearHand) {
        fragColor = vec4(color, 1.0);
        return;
    }
    float depth = texture(DepthSampler, texCoord).r;
    bool sky = depth >= 1.0;
    vec3 rel = unproject(texCoord, sky ? 0.999 : depth);
    float faceDepth = texture(FaceSampler, texCoord).r;
    if (faceDepth < depth) {
        vec3 face = unproject(texCoord, faceDepth);
        if (liesLevel(face)) {
            rel = face;
            sky = false;
        }
    }
    float dist = length(rel);
    vec3 dir = sky ? ray : rel / max(dist, 1e-4);
    if (CloudShape.z > 0.0 && !sky) color *= mix(1.0, cloudLight(rel.xz), mistOpen(rel));
    float haze = hazeCover(dir, dist, sky);
    if (CloudShape.y <= 0.0) {
        color = mix(color, HazeColor, haze);
    } else {
        // Land far off goes over into the sky behind it, which is not the haze's colour any more.
        vec3 beyond = mix(HazeColor, cloudFar(HazeColor, dir.y) + cloudLow(dir), sky ? 1.0 : smoothstep(64.0, 224.0, dist));
        vec3 land = mix(color, beyond, haze);
        if (sky) {
            // Sky is what nothing was drawn over since: rain, and land that writes no depth, are before the clouds.
            vec3 drawn = abs(color - texture(SkySampler, texCoord).rgb);
            float covered = smoothstep(0.012, 0.09, max(drawn.r, max(drawn.g, drawn.b)));
            float over = hazeCoverPart(dir, CloudOver.x, CloudOver.y);
            // No sun, moon or stars through a closed sky.
            vec3 behind = mix(color, HazeColor, min(2.0 * CloudShape.y, 1.0));
            vec3 clear = mix(behind, HazeColor, hazeCoverPart(dir, 1.0 - CloudOver.x, HazeSky));
            land = mix(mix(cloudSky(clear, dir, clouds, acrossX, acrossY), HazeColor, over), land, covered);
        }
        color = land;
    }
    vec2 mist = mistAlong(dir, sky ? HAZE_SKY_DISTANCE : dist);
    if (mist.x > 0.0) color = mix(color, mix(MistColor, HazeColor, hazeCover(dir, mist.y, false)), 1.0 - exp(-mist.x));
    if (CloudShape.y > 0.0 || mist.x > 0.0) color += dither(gl_FragCoord.xy) / 255.0;
    color = mix(color, HazeDirectional.rgb, hazeToward(dir, dist, sky));
    float distant = sky ? 1.0 : smoothstep(4.0, 64.0, dist);
    color += Flash * (0.35 + 0.65 * distant);
    fragColor = vec4(color, 1.0);
}
