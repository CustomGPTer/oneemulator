#version 300 es
// Every line of the opening: the machines' outlines, the "1" they turn into, its ring, and the streaks of light.
precision highp float;
layout(location = 0) in vec2 aCorner;   // x: which end (0 or 1), y: which side (-1 or 1)
layout(location = 1) in vec3 aA;        // the machine's line, in its own space
layout(location = 2) in vec3 aB;
layout(location = 3) in vec3 aC;        // where it ends up
layout(location = 4) in vec3 aD;
layout(location = 5) in vec4 aMeta;     // machine number (-1: a streak), seed, kind of target (0 the 1, 1 its ring), brightness
uniform mat4 uProj;
uniform vec2 uRes;
uniform float uT;
uniform float uPx;      // one density-independent pixel
uniform float uExit;    // 0 to 1 as the app opens
uniform vec2 uHalf;     // half the width and height seen at the centre
uniform float uCount;
uniform float uSize;
out float vSide;
out vec3 vCol;
out float vAlong;

const vec3 BLUE = vec3(0.30, 0.42, 1.0), PINK = vec3(1.0, 0.24, 0.72), CYAN = vec3(0.12, 0.82, 1.0);
float sat(float x) { return clamp(x, 0.0, 1.0); }
float outCubic(float x) { x = 1.0 - sat(x); return 1.0 - x * x * x; }
float inOut(float x) { x = sat(x); return x * x * x * (x * (x * 6.0 - 15.0) + 10.0); }
// Written plainly on purpose: no smoothstep with its limits reversed, no mod() on whole numbers, no pow() of a negative
// and no "out" values from functions. Phones' graphics chips differ in what they make of those.
float falls(float from, float to, float x) { return 1.0 - smoothstep(to, from, x); }
vec2 turn(vec2 v, float a) { float c = cos(a), s = sin(a); return vec2(c * v.x + s * v.y, c * v.y - s * v.x); }
vec3 hue(float i) {
    int k = int(i + 0.5) % 6;
    if (k == 0) return CYAN;
    if (k == 1) return vec3(0.48, 0.30, 1.0);
    if (k == 2) return vec3(1.0, 0.36, 0.16);
    if (k == 3) return vec3(0.16, 0.95, 0.52);
    if (k == 4) return PINK;
    return vec3(1.0, 0.72, 0.16);
}
vec3 centre() { return vec3(0.0, uHalf.y * 0.17, 0.0); }

// How far machine i is along its way in.
float way(float i) { return (uT - 0.05 - (i / uCount) * 0.62) / 1.15; }
// Where machine i has got to: out of the far light, round in a spiral, to its place round the middle.
vec3 machine(vec3 p0, float i) {
    float e = outCubic(way(i));
    int n = int(i + 0.5);
    float odd = (n % 2 == 0) ? -1.0 : 1.0;
    vec3 p = p0 * (mix(0.55, 0.47, e) * uSize);
    vec2 xz = turn(p.xz, (1.0 - e) * 5.0 + sin(uT * 1.1 + i * 1.7) * 0.55);
    p = vec3(xz.x, p.y, xz.y);
    vec2 yz = turn(p.yz, (1.0 - e) * 2.0 * odd + sin(uT * 0.9 + i) * 0.22);
    p = vec3(p.x, yz.x, yz.y);
    // Fourteen places round an empty middle: three across and five down, or the other way on a wide screen.
    int slot = n < 7 ? n : n + 1;
    float c = float(slot % 3) - 1.0, q = float(slot / 3) - 2.0;
    vec2 grid = vec2(c * 0.59 + 0.06 * sin(i * 5.3), -q * 0.385 + 0.05 * cos(i * 3.1) + c * 0.05);
    vec2 place = uHalf.x < uHalf.y ? grid * vec2(uHalf.x, uHalf.y * 0.86) : grid.yx * vec2(uHalf.x * 0.92, uHalf.y);
    // The spiral: the place itself, turned back by however much is left to go. (No atan needed.)
    vec2 now = turn(place, (1.0 - e) * 3.4 - 0.03 * (uT - 1.2));
    vec2 far = now * (0.6 / max(length(now), 0.001));
    vec2 at = mix(far, now, e);
    return vec3(p.x + at.x, p.y + at.y + uHalf.y * 0.05 * e, p.z + mix(-60.0, sin(i * 4.1) * 0.7, e));
}
// The 1 turns to face us as it forms, then sways very slightly. Its ring goes round it at a slant.
vec3 one(vec3 p0, float ring) {
    float form = inOut((uT - 1.53) / 1.5);
    vec3 p = p0;
    if (ring > 0.5) {
        vec2 xy = turn(p.xy, uT * 0.9) * (1.0 + 0.9 * (1.0 - outCubic((uT - 1.93) / 0.9)));
        vec2 yz = turn(vec2(xy.y, p.z), 1.32);
        xy = turn(vec2(xy.x, yz.x), -0.30);
        p = vec3(xy, yz.y);
    } else {
        vec2 xz = turn(p.xz, mix(2.6, 0.42, form) + sin(uT * 0.8) * 0.07);
        vec2 yz = turn(vec2(p.y, xz.y), 0.06);
        p = vec3(xz.x, yz.x, yz.y);
    }
    return p * uSize + centre();
}
void main() {
    vec3 A, B; vec3 col; float glow = aMeta.w; float width = 1.15;
    float seed = aMeta.y;
    if (aMeta.x < -0.5) {
        // A streak of light rushing past. They slow to drifting stars as the 1 forms.
        float slow = smoothstep(1.5, 2.5, uT);
        float dist = uT * 34.0 - slow * max(uT - 2.0, 0.0) * 33.0 + uExit * uExit * 30.0;
        float speed = mix(1.0, 0.03, slow) + uExit * 1.2;
        float z = fract((aA.z + dist) / 62.0) * 62.0 - 56.0;
        A = vec3(aA.xy, z); B = vec3(aA.xy, z - 0.05 - 3.4 * speed * (0.4 + seed));
        float fade = smoothstep(-56.0, -30.0, z) * falls(6.0, 1.0, z);
        col = mix(BLUE, mix(CYAN, vec3(1.0), 0.4), seed) * fade * smoothstep(0.0, 0.3, uT);
        glow *= mix(0.75, 0.6, slow);
        width = 0.55 + 0.5 * seed;
    } else {
        float shown = smoothstep(0.0, 0.25, way(aMeta.x));
        vec3 a = machine(aA, aMeta.x), b = machine(aB, aMeta.x);
        float begin = 1.46 + seed * 0.42;
        float m = inOut((uT - begin) / 0.72);
        vec3 c = one(aC, aMeta.z), d = one(aD, aMeta.z);
        // Each line breaks away along its own curve.
        vec3 swirl = vec3(cos(seed * 40.0 + uT * 3.0), sin(seed * 57.0 + uT * 2.0), 1.2 * cos(seed * 23.0)) * sin(m * 3.14159) * 0.85;
        A = mix(a, c, m) + swirl; B = mix(b, d, m) + swirl;
        float up = sat((aC.y + 1.3) / 2.6);
        vec3 last = aMeta.z > 0.5 ? mix(CYAN, PINK, 0.5 + 0.5 * sin(atan(aC.y, aC.x + 0.0001) + uT)) : mix(PINK, mix(BLUE, CYAN, smoothstep(0.45, 1.0, up)), smoothstep(0.0, 0.62, up));
        col = mix(hue(aMeta.x), last, smoothstep(0.35, 1.0, m));
        col += vec3(0.9, 0.95, 1.0) * sin(m * 3.14159) * 0.55;
        glow *= shown * mix(1.15, aMeta.z > 0.5 ? 0.30 : 0.52, m);
        // The far side of the ring passes behind the 1.
        if (aMeta.z > 0.5) { vec3 h = (c - centre()) / uSize; glow *= 1.0 - m * falls(0.1, -0.1, h.z) * (0.45 + 0.55 * falls(0.62, 0.40, abs(h.x))); }
        width = mix(1.0, aMeta.z > 0.5 ? 0.8 : 1.25, m);
    }
    float cam = 7.6 - uExit * uExit * 5.2 + 0.5 * (1.0 - outCubic(uT / 2.6));
    vec4 pa = uProj * vec4(A.xy, A.z - cam, 1.0), pb = uProj * vec4(B.xy, B.z - cam, 1.0);
    // Keep the end nearer than the camera out of trouble.
    if (pa.w < 0.12 && pb.w < 0.12) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
    if (pa.w < 0.12) pa = mix(pb, pa, (pb.w - 0.12) / (pb.w - pa.w));
    if (pb.w < 0.12) pb = mix(pa, pb, (pa.w - 0.12) / (pa.w - pb.w));
    vec2 sa = pa.xy / pa.w * uRes * 0.5, sb = pb.xy / pb.w * uRes * 0.5;
    vec2 dir = sb - sa; float len = length(dir); dir = len > 0.001 ? dir / len : vec2(1.0, 0.0);
    vec4 p = aCorner.x < 0.5 ? pa : pb;
    float w = uPx * width * clamp(7.6 / p.w, 0.35, 3.0);
    float grow = max(w, 0.8) * 2.6;
    vec2 off = vec2(-dir.y, dir.x) * aCorner.y * grow;
    p.xy += off / (uRes * 0.5) * p.w;
    gl_Position = p;
    vSide = aCorner.y * 2.6;
    vAlong = aCorner.x;
    vCol = col * glow * min(w / 0.8, 1.0) * clamp(11.0 / p.w, 0.12, 1.0);
}
