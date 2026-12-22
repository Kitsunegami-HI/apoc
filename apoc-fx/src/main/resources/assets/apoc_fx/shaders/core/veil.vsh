#version 150

// What is thin or shines, relative to the camera, projected as the world was drawn.
in vec3 Position;
in vec4 Color;

uniform mat4 ViewProjMat;

out vec4 tint;
out vec3 place;

void main() {
    gl_Position = ViewProjMat * vec4(Position, 1.0);
    tint = Color;
    place = Position;
}
