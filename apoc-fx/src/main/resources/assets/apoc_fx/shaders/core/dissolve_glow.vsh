#version 150

// The glow and sparks of things dissolving, in camera-relative world coordinates, projected as the world was drawn.
in vec3 Position;
in vec2 UV0;     // 0,0 on a glowing cell; -1..1 across a spark, which the fragment shader rounds off
in vec4 Color;

uniform mat4 ViewProjMat;  // projection * model-view the world was drawn with

out vec2 spriteCoord;
out vec4 tint;
out float camDist;

void main() {
    gl_Position = ViewProjMat * vec4(Position, 1.0);
    spriteCoord = UV0;
    tint = Color;
    camDist = length(Position);
}
