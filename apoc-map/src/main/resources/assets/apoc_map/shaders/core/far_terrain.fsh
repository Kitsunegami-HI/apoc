#version 150

// Lit by the sun and the sky, not by vanilla's light map or a shader pack: the far view is composited on its own.
uniform vec3 SunDir;     // towards the sun, world space
uniform float SkyLight;  // the level's sky brightness, 0.2 at night to 1 at noon
uniform vec3 SkyTint;    // the hue of the light from the sky: vanilla's fog colour this frame, toned down
uniform vec4 Haze;       // a colour laid over everything and how much of it (silhouettes: the sky's; terrain: none)

in vec4 vertexColor;
in vec3 worldNormal;

out vec4 fragColor;

void main() {
    vec3 n = normalize(worldNormal);
    float sunLight = max(dot(n, SunDir), 0.0);
    // Light from the whole sky, brightest on flat ground, plus a little from the north-west as on the 2D map.
    float skyDome = 0.5 + 0.5 * n.y;
    float northWest = max(dot(n, normalize(vec3(-1.0, 1.4, -1.0))), 0.0);
    // What faces down gets a little thrown back by the ground.
    vec3 light = (0.45 * skyDome + 0.2 * (1.0 - skyDome)) * SkyTint + vec3(0.4 * sunLight + 0.15 * northWest);
    fragColor = vec4(mix(vertexColor.rgb * light * SkyLight, Haze.rgb, Haze.a), vertexColor.a);
}
