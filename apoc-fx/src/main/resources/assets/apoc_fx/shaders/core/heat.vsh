#version 150

// What is warm, for a thermal imager: in camera-relative world coordinates, projected as the world was drawn.
in vec3 Position;
in vec2 UV0;
in vec4 Color;   // how warm (0: not at all, but it is in the way), whether it burns, unused, alpha
in vec3 Normal;

uniform mat4 ViewProjMat;  // projection * model-view the world was drawn with

out vec3 spot;
out vec2 skinCoord;
out vec4 warmth;
out vec3 facing;

void main() {
    gl_Position = ViewProjMat * vec4(Position, 1.0);
    spot = Position;
    skinCoord = UV0;
    warmth = Color;
    facing = Normal;
}
