#version 150

// Each cell a block: its faces' colour (with vanilla's light per face already in it) varied a little per cell, and on
// walls per cell-high band, so merged faces still read as separate blocks; then the sky's light: the level's sky
// brightness (dark at night) and the hue of this frame's fog (warm at sunset). Not vanilla's light map, not a pack's.
uniform float SkyLight;  // the level's sky brightness, 0.2 at night to 1 at noon
uniform vec3 SkyTint;    // the hue of the light from the sky: vanilla's fog colour this frame, toned down
uniform float Jitter;    // how much a cell's brightness varies, either way
uniform ivec2 CellOrigin; // the node's first cell, in cells of its level from the world's origin
uniform float CellSize;   // blocks across a cell
uniform int MarkEstimated; // tint estimated ground (its alpha is one short of full), to see where the survey ends

in vec4 vertexColor;
in vec3 nodePos;

out vec4 fragColor;

float cellHash(ivec3 p) {
    uint h = uint(p.x) * 73856093u ^ uint(p.y) * 19349663u ^ uint(p.z) * 83492791u;
    h = (h ^ (h >> 13u)) * 1274126177u;
    h ^= h >> 16u;
    return float(h & 65535u) / 65535.0;
}

void main() {
    // Which cell this pixel belongs to (walls sit a hair inside their own column), and on a wall which band of it.
    vec3 n = cross(dFdx(nodePos), dFdy(nodePos));
    bool wall = abs(n.y) < 0.5 * length(n);
    ivec2 cell = ivec2(floor(nodePos.xz / CellSize)) + CellOrigin;
    int band = wall ? int(floor(nodePos.y / CellSize)) + 1 : 0;
    float j = cellHash(ivec3(cell.x, band, cell.y));
    vec3 rgb = vertexColor.rgb * (1.0 + (j - 0.5) * 2.0 * Jitter);
    if (MarkEstimated == 1 && vertexColor.a < 0.999) rgb = mix(rgb, vec3(1.0, 0.25, 0.2), 0.35);
    fragColor = vec4(rgb * SkyTint * SkyLight, 1.0);
}
