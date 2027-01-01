#version 300 es
precision highp float;
in vec3 vN; in vec3 vP; in vec3 vL;
uniform float uT;
out vec4 o;
const vec3 BLUE = vec3(0.30, 0.42, 1.0), PINK = vec3(1.0, 0.24, 0.72), CYAN = vec3(0.12, 0.82, 1.0);
void main() {
    vec3 n = normalize(vN), v = normalize(-vP);
    float f = pow(clamp(1.0 - abs(dot(n, v)), 0.0001, 1.0), 2.2);
    float up = clamp((vL.y + 1.3) / 2.6, 0.0, 1.0);
    vec3 base = mix(PINK, mix(BLUE, CYAN, smoothstep(0.45, 1.0, up)), smoothstep(0.0, 0.62, up));
    float shown = smoothstep(2.12, 2.62, uT);
    // Light runs up the glass once it has formed.
    float beam = (vL.y - vL.x * 0.6 - mix(-2.4, 2.6, clamp((uT - 2.4) / 0.85, 0.0, 1.0))) * 3.4;
    float sweep = exp(-min(beam * beam, 40.0));
    vec3 r = reflect(-v, n);
    float sky = smoothstep(-0.2, 0.9, r.y) * 0.22 + pow(max(dot(r, normalize(vec3(0.5, 0.7, 0.6))), 0.0001), 24.0) * 0.9;
    vec3 c = base * (0.10 + 0.55 * f) + mix(base, vec3(1.0), 0.6) * (sky * 0.55 + sweep * 0.8);
    o = vec4(c * shown, 0.62 * shown);
}
