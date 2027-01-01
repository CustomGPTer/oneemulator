#version 300 es
precision mediump float;
in vec2 vUv; uniform sampler2D uTex; uniform vec2 uStep; out vec4 o;
void main() {
    vec3 c = texture(uTex, vUv).rgb * 0.196;
    c += (texture(uTex, vUv + uStep * 1.41).rgb + texture(uTex, vUv - uStep * 1.41).rgb) * 0.297;
    c += (texture(uTex, vUv + uStep * 3.29).rgb + texture(uTex, vUv - uStep * 3.29).rgb) * 0.0945;
    c += (texture(uTex, vUv + uStep * 5.18).rgb + texture(uTex, vUv - uStep * 5.18).rgb) * 0.0104;
    o = vec4(c, 1.0);
}
