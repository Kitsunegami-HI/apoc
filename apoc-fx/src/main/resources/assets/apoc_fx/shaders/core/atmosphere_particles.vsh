#version 150

#moj_import <apoc_fx:haze.glsl>
#moj_import <apoc_fx:atmosphere_time.glsl>

// The atmosphere's particles: one instance per particle, its place worked out here from the instance number. Each lies
// in a box around the camera in world coordinates, wrapping around as it drifts (Shift: the layer's drift so far less
// the camera, wrapped into the box), so it moves with the world when the camera turns. Particles below the top of
// their column (the height map, as vanilla's rain uses) are not drawn: nothing falls under a roof. Unless Roofed is 0:
// motes under trees.

in vec3 Position;  // the quad's corner, -1..1

uniform mat4 ViewProjMat;
uniform sampler2D HeightSampler;  // per column: the height of the first open block above it
uniform vec3 Box;                 // the box's edges, blocks
uniform vec3 Shift;
uniform vec3 MapCamera;           // x, z: the camera from the height map's corner; y: the camera's height
uniform float MapSize;
uniform vec3 CamLeft;
uniform vec3 CamUp;
uniform vec3 Velocity;            // blocks a second: wind and fall
uniform vec2 SizeRange;
uniform int Seed;                 // the layer's pattern, all 32 bits
uniform float Flutter;
uniform float Time;               // seconds, wrapped (atmosphere_time.glsl)
uniform float Count;              // how many to draw; the last fades by its fraction
uniform float Streak;             // 1: lines along the velocity; 0: tumbling flakes
uniform float Roofed;
uniform float Pulse;              // how much each goes and comes back by itself
uniform float Halo;               // over 0: with a soft light round it, HALO_WIDE times as wide
uniform float Above;              // so high over the camera there are none any more

out vec2 corner;
out float fade;
out float hazed;
out float camDist;

const float HALO_WIDE = 6.0;      // and in the fragment shader

uint particleMix(uint x) {
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    x ^= x >> 16;
    return x;
}

// Mixed with the layer's seed after the particle's own number, so two layers never line up as a whole.
float particleRandom(uint id, uint salt) {
    return float(particleMix(particleMix(id * 16u + salt) ^ uint(Seed)) & 0xFFFFFFu) / 16777216.0;
}

void main() {
    uint id = uint(gl_InstanceID);
    vec3 start = vec3(particleRandom(id, 0u), particleRandom(id, 1u), particleRandom(id, 2u)) * Box;
    vec3 rel = mod(start + Shift + Box * 0.5, Box) - Box * 0.5;
    float phase = particleRandom(id, 3u) * 6.2831853;
    float rate = 0.6 + particleRandom(id, 4u) * 0.8;
    rel.x += Flutter * 0.5 * sin(Time * timeAngular(1.3 * rate) + phase);
    rel.z += Flutter * 0.5 * cos(Time * timeAngular(1.1 * rate) + phase * 1.7);

    vec3 edges = abs(rel) / (Box * 0.5);
    fade = 1.0 - smoothstep(0.75, 1.0, max(max(edges.x, edges.y), edges.z));
    fade *= smoothstep(1.0, 2.0, length(rel));
    fade *= clamp(Count - float(gl_InstanceID), 0.0, 1.0);
    fade *= 1.0 - smoothstep(Above - 1.0, Above, rel.y);
    if (Pulse > 0.0) {
        float beat = 0.5 - 0.5 * cos((Time * timeTurns(1.0 / (3.0 + 3.0 * particleRandom(id, 8u))) + particleRandom(id, 9u)) * 6.2831853);
        fade *= 1.0 - Pulse * (1.0 - beat * beat);
    }

    vec2 column = floor(MapCamera.xz + rel.xz);
    vec2 cell = (column + 0.5) / MapSize;
    bool hidden = fade <= 0.0 || cell.x < 0.0 || cell.y < 0.0 || cell.x > 1.0 || cell.y > 1.0;
    if (!hidden && Roofed > 0.5) hidden = MapCamera.y + rel.y < texture(HeightSampler, cell).r;
    if (hidden) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);  // beyond the far plane: clipped away
        corner = vec2(0.0);
        fade = 0.0;
        hazed = 0.0;
        camDist = 0.0;
        return;
    }

    float size = SizeRange.x + (SizeRange.y - SizeRange.x) * particleRandom(id, 5u);
    vec3 offset;
    if (Streak > 0.5) {
        float speed = length(Velocity);
        vec3 axis = speed > 0.01 ? Velocity / speed : -CamUp;
        vec3 side = cross(axis, -normalize(rel));
        float sideLength = length(side);
        side = sideLength > 1e-3 ? side / sideLength : CamLeft;
        float stretch = max(size * 4.0, speed * 0.05);
        offset = side * Position.x * size * 0.5 + axis * Position.y * stretch;
    } else {
        float spin = Time * timeAngular(0.8 + particleRandom(id, 6u) * 2.0) + phase;
        vec3 across = CamLeft * cos(spin) + CamUp * sin(spin);
        vec3 along = CamUp * cos(spin) - CamLeft * sin(spin);
        float tumble = 0.35 + 0.65 * abs(sin(Time * timeAngular(0.5 + particleRandom(id, 7u) * 1.5) + phase * 2.0));
        // What shines round itself is round from every side.
        if (Halo > 0.0) offset = (CamLeft * Position.x + CamUp * Position.y) * size * HALO_WIDE;
        else offset = (across * Position.x + along * Position.y * tumble) * size;
    }
    vec3 at = rel + offset;
    gl_Position = ViewProjMat * vec4(at, 1.0);
    corner = Position.xy;
    camDist = length(at);
    float relLength = length(rel);
    hazed = hazeCover(rel / relLength, relLength, false);
}
