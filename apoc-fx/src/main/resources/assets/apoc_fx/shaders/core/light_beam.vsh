#version 150

// The hull of a beam of light, relative to the camera.

in vec3 Position;

uniform mat4 ViewProjMat;

void main() {
    gl_Position = ViewProjMat * vec4(Position, 1.0);
}
