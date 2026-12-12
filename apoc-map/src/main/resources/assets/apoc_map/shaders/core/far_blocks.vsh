#version 150

// The far view's ground as blocks, drawn into its own framebuffer: positions are blocks from the node's north-west
// corner, placed by the model-view matrix; the colour per vertex already holds the face's light.
in vec3 Position;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec3 nodePos;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    nodePos = Position;
}
