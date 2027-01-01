#version 300 es
precision mediump float;
in float vSide; in vec3 vCol; in float vAlong;
out vec4 o;
void main() {
    float core = exp(-vSide * vSide * 2.6);
    o = vec4(vCol * core + vec3(1.0) * dot(vCol, vec3(0.3)) * exp(-vSide * vSide * 9.0) * 0.55, 1.0);
}
