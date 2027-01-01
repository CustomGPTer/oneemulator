#version 300 es
// Puts it together: deep space, the lines, their glow, rays from the middle, and a fine grain so dark areas stay smooth.
precision highp float;
in vec2 vUv;
uniform sampler2D uScene, uNear, uFar;
uniform float uT; uniform vec2 uRes; uniform vec2 uMid; uniform float uExit; uniform vec3 uBg;
out vec4 o;
float bell(float x) { return exp(-min(x * x, 40.0)); }
float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float noise(vec2 p) { vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y); }
float fbm(vec2 p) { float s = 0.0, a = 0.5; for (int i = 0; i < 4; i++) { s += a * noise(p); p = p * 2.03 + 7.1; a *= 0.5; } return s; }
void main() {
    vec2 q = (vUv - uMid) * uRes / min(uRes.x, uRes.y);
    float d = length(q);
    float in1 = smoothstep(0.0, 0.9, uT), formed = smoothstep(1.9, 2.8, uT);
    float cloud = fbm(q * 1.7 + vec2(uT * 0.05, -uT * 0.03));
    float cloud2 = fbm(q * 2.3 + 11.0 - vec2(uT * 0.04));
    vec3 bg = vec3(0.004, 0.006, 0.016);
    bg += vec3(0.035, 0.055, 0.19) * exp(-d * 1.5) * in1;
    bg += vec3(0.16, 0.025, 0.12) * pow(max(cloud, 0.0001), 2.2) * bell(length(q - vec2(-0.35, -0.75)) * 1.05) * (0.35 + formed);
    bg += vec3(0.01, 0.10, 0.16) * cloud2 * cloud2 * bell(length(q - vec2(0.45, 0.75)) * 1.05) * (0.35 + formed);
    // The light they come out of, and the burst as the 1 forms.
    float burst = bell((uT - 2.16) * 4.2);
    bg += vec3(0.55, 0.72, 1.0) * exp(-d * 24.0) * smoothstep(0.0, 0.25, uT) * (1.0 - smoothstep(1.2, 1.9, uT)) * 0.9;
    bg += vec3(0.62, 0.60, 1.0) * (exp(-d * 3.4) * 0.55 + exp(-d * 11.0) * 0.5) * burst;
    float wave = (uT - 2.13) * 1.7;
    if (wave > 0.0) bg += mix(vec3(0.3, 0.6, 1.0), vec3(1.0, 0.35, 0.8), vUv.y) * bell((d - wave) * 16.0) * 0.30 * exp(-wave * 1.7);
    vec2 to = (uMid - vUv) * 0.052;
    vec3 rays = vec3(0.0); vec2 uv = vUv; float w = 1.0;
    for (int i = 0; i < 14; i++) { uv += to; rays += texture(uNear, uv).rgb * w; w *= 0.87; }
    vec2 ab = (vUv - 0.5) * 0.0022;
    vec3 sc = vec3(texture(uScene, vUv + ab).r, texture(uScene, vUv).g, texture(uScene, vUv - ab).b);
    vec3 c = bg + sc + texture(uNear, vUv).rgb * 0.62 + texture(uFar, vUv).rgb * 0.72 + rays * (0.030 + 0.075 * burst);
    c *= 1.0 - 0.42 * smoothstep(0.55, 1.35, length((vUv - 0.5) * vec2(1.15, 1.0)) * 1.25);
    c = 1.0 - exp(-c * 1.28);
    c += (hash(vUv * uRes + fract(uT) * 61.0) - 0.5) / 160.0;
    // Opens out into the app.
    c += vec3(0.5, 0.55, 0.8) * exp(-d * 5.0) * uExit * (1.0 - uExit) * 1.6;
    o = vec4(mix(c, uBg, smoothstep(0.35, 1.0, uExit)), 1.0);
}
