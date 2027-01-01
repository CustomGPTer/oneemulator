#version 300 es
// The glass body of the 1.
precision highp float;
layout(location = 0) in vec3 aP;
layout(location = 1) in vec3 aN;
uniform mat4 uProj; uniform float uT; uniform float uExit; uniform vec2 uHalf; uniform float uSize;
out vec3 vN; out vec3 vP; out vec3 vL;
float sat(float x) { return clamp(x, 0.0, 1.0); }
float inOut(float x) { x = sat(x); return x * x * x * (x * (x * 6.0 - 15.0) + 10.0); }
float outCubic(float x) { x = 1.0 - sat(x); return 1.0 - x * x * x; }
vec2 turn(vec2 v, float a) { float c = cos(a), s = sin(a); return vec2(c * v.x + s * v.y, c * v.y - s * v.x); }
vec3 pose(vec3 p, float a) { vec2 xz = turn(p.xz, a); vec2 yz = turn(vec2(p.y, xz.y), 0.06); return vec3(xz.x, yz.x, yz.y); }
void main() {
    float form = inOut((uT - 1.53) / 1.5);
    float a = mix(2.6, 0.42, form) + sin(uT * 0.8) * 0.07;
    vec3 n = pose(aN, a);
    vec3 p = pose(aP, a) * uSize + vec3(0.0, uHalf.y * 0.17, 0.0);
    float cam = 7.6 - uExit * uExit * 5.2 + 0.5 * (1.0 - outCubic(uT / 2.6));
    vP = vec3(p.xy, p.z - cam); vN = n; vL = aP;
    gl_Position = uProj * vec4(vP, 1.0);
}
