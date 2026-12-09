#version 150

// The far view's terrain, drawn into its own framebuffer: positions are blocks from the shard's corner, placed by the
// model-view matrix; colour per vertex (alpha fades the edges of what was surveyed); normals in world space.
in vec3 Position;
in vec4 Color;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec3 worldNormal;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    worldNormal = Normal;
}
