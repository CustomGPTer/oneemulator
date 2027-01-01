// How the game's picture gets to the phone's screen: the picture styles, the light that spills into the empty edges, and
// games with two screens. Everything is drawn with OpenGL ES 3.
//
// The shaders are written plainly on purpose (no reversed smoothstep, no mod() on whole numbers, no pow() of a negative):
// phones' graphics chips differ in what they make of those.
#pragma once
#include <GLES3/gl3.h>
#include <algorithm>
#include <cmath>
#include <cstring>
#include <map>
#include <string>
#include <vector>

namespace picture {

enum Look { SHARP = 0, SMOOTH = 1, TV = 2, LCD = 3, ROUND = 4, LOOKS = 5 };
enum Fit { FIT = 0, WHOLE = 1, FILL = 2 };

struct Rect { float l = 0, t = 0, r = 0, b = 0; float w() const { return r - l; } float h() const { return b - t; } };
/** One piece of the engine's picture (0 to 1 from the top left) and where it goes on the screen, in pixels. */
struct Pane { float u0, v0, u1, v1; Rect at; };

/** The engine's latest picture. */
struct Source { GLuint tex = 0; float texW = 0, texH = 0; unsigned w = 0, h = 0; bool flip = false; unsigned turn = 0; };

static const char* VERT = R"(#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;   // -1 to 1
layout(location = 1) in vec2 aUv;    // the picture, 0 to 1
layout(location = 2) in vec2 aAt;    // this pane, 0 to 1 from the top left of the screen
out vec2 vUv; out vec2 vAt;
void main() { vUv = aUv; vAt = aAt; gl_Position = vec4(aPos, 0.0, 1.0); })";

// Shared by every style: samples stay inside the picture (uLo to uHi, half a texel in from its edge), so nothing from the
// unused part of the texture ever shows; and the corners are rounded with a clean edge.
#define PIC_HEAD R"(#version 300 es
precision highp float;
in vec2 vUv; in vec2 vAt; out vec4 o;
uniform sampler2D uTex;
uniform vec2 uTexSize;   // the texture, in texels
uniform vec2 uSrc;       // the picture, in the game's own pixels
uniform vec2 uOut;       // the picture on screen, in screen pixels (turned the same way as the game's)
uniform vec2 uLo, uHi;
uniform vec2 uBox; uniform float uCorner;
vec3 at(vec2 uv) { return texture(uTex, clamp(uv, uLo, uHi)).rgb; }
float cut() {
    if (uCorner < 0.5) return 1.0;
    vec2 q = abs((vAt - 0.5) * uBox) - uBox * 0.5 + uCorner;
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - uCorner;
    return clamp(0.5 - d, 0.0, 1.0);
}
)"

// Every pixel a crisp square, with only the join between two blended, so it's even at any size.
static const char* F_SHARP = PIC_HEAD R"(
void main() {
    vec2 px = vUv * uTexSize; vec2 k = max(uOut / uSrc, vec2(1.0));
    vec2 base = floor(px), f = px - base - 0.5;
    vec2 e = 0.5 - 0.5 / k;
    f = sign(f) * max(abs(f) - e, vec2(0.0)) * k;
    o = vec4(at((base + 0.5 + f) / uTexSize), 1.0) * cut();
})";

// Smooth curves (Catmull-Rom in nine reads): for games drawn in 3D and for anyone who prefers it soft but not blurred.
static const char* F_SMOOTH = PIC_HEAD R"(
void main() {
    vec2 px = vUv * uTexSize - 0.5; vec2 b = floor(px), f = px - b;
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f)), w1 = 1.0 + f * f * (-2.5 + 1.5 * f), w2 = f * (0.5 + f * (2.0 - 1.5 * f)), w3 = f * f * (-0.5 + 0.5 * f);
    vec2 w12 = w1 + w2; vec2 p0 = (b - 0.5) / uTexSize, p12 = (b + 0.5 + w2 / w12) / uTexSize, p3 = (b + 2.5) / uTexSize;
    vec3 c = at(p12) * w12.x * w12.y;
    c += at(vec2(p12.x, p0.y)) * w12.x * w0.y + at(vec2(p0.x, p12.y)) * w0.x * w12.y + at(vec2(p3.x, p12.y)) * w3.x * w12.y + at(vec2(p12.x, p3.y)) * w12.x * w3.y;
    float s = w12.x * w12.y + w12.x * w0.y + w0.x * w12.y + w3.x * w12.y + w12.x * w3.y;
    o = vec4(clamp(c / s, 0.0, 1.0), 1.0) * cut();
})";

// A good television: each line a soft beam that widens where it's bright, a fine colour grille, and slightly darker corners.
static const char* F_TV = PIC_HEAD R"(
uniform float uLines;
vec3 lin(vec3 c) { return c * c; }
vec3 row(float y, float x) {
    // Along a line the picture is softened a little, as a real tube does.
    float px = x * uTexSize.x - 0.5; float b = floor(px), f = px - b; f = f * f * (3.0 - 2.0 * f);
    vec3 l = lin(at(vec2((b + 0.5) / uTexSize.x, y))), r = lin(at(vec2((b + 1.5) / uTexSize.x, y)));
    return mix(l, r, f);
}
vec3 beam(vec3 c, float d) { vec3 w = 0.36 + 0.26 * sqrt(c); vec3 q = d / w; return c * exp(-q * q * 1.35) / w * 0.52; }
void main() {
    float step = uSrc.y / uLines / uTexSize.y;           // one television line, in texture
    float y = vUv.y / step - 0.5; float b = floor(y), f = y - b;
    vec3 c = beam(row((b + 0.5) * step, vUv.x), f) + beam(row((b + 1.5) * step, vUv.x), 1.0 - f);
    // Red, green and blue stripes: one screen pixel each, two on very fine screens.
    float fine = uOut.y / uLines > 7.0 ? 2.0 : 1.0;
    int m = int(floor(gl_FragCoord.x / fine)) % 3;
    vec3 grille = m == 0 ? vec3(1.12, 0.92, 0.92) : (m == 1 ? vec3(0.92, 1.12, 0.92) : vec3(0.92, 0.92, 1.12));
    c = sqrt(clamp(c * grille * 1.12, 0.0, 1.0));
    vec2 q = vAt * (1.0 - vAt); float v = clamp(q.x * q.y * 26.0, 0.0, 1.0);
    o = vec4(c * mix(0.80, 1.0, sqrt(v)), 1.0) * cut();
})";

// A handheld's screen: every pixel its own small cell with a fine gap round it.
static const char* F_LCD = PIC_HEAD R"(
void main() {
    vec2 px = vUv * uTexSize; vec2 base = floor(px), f = px - base; vec2 k = uOut / uSrc;
    vec3 c = at((base + 0.5) / uTexSize);
    // The gap is about a screen pixel wide, whatever the size, and fades away when the cells are too small for one.
    vec2 gap = clamp(1.15 / k, vec2(0.0), vec2(0.30));
    vec2 edge = min(f, 1.0 - f) / max(gap, vec2(0.001));
    float cell = clamp(edge.x, 0.0, 1.0) * clamp(edge.y, 0.0, 1.0);
    float strong = clamp((min(k.x, k.y) - 1.8) / 1.6, 0.0, 1.0);
    c *= mix(1.0, mix(0.70, 1.05, cell), strong);
    // The faintest hint of the three colours side by side inside each cell.
    float s = f.x * 3.0; vec3 sub = vec3(clamp(1.4 - s, 0.0, 1.0), clamp(1.4 - abs(s - 1.5), 0.0, 1.0), clamp(s - 1.6, 0.0, 1.0));
    c *= mix(vec3(1.0), 0.90 + 0.22 * sub, strong * 0.55);
    o = vec4(clamp(c + 0.008, 0.0, 1.0), 1.0) * cut();
})";

// Pixel art with its staircases rounded off: each corner of a pixel takes its neighbours' colour where they agree.
static const char* F_ROUND = PIC_HEAD R"(
float apart(vec3 a, vec3 b) { vec3 d = abs(a - b); return d.r * 0.3 + d.g * 0.55 + d.b * 0.15; }
void main() {
    vec2 px = vUv * uTexSize; vec2 base = floor(px), f = px - base; vec2 s = vec2(f.x < 0.5 ? -1.0 : 1.0, f.y < 0.5 ? -1.0 : 1.0);
    vec2 t = 1.0 / uTexSize; vec2 m = (base + 0.5) * t;
    vec3 c = at(m), h = at(m + vec2(s.x, 0.0) * t), v = at(m + vec2(0.0, s.y) * t), d = at(m + s * t);
    vec3 h2 = at(m + vec2(-s.x, 0.0) * t), v2 = at(m + vec2(0.0, -s.y) * t);
    vec2 q = abs(f - 0.5) * 2.0;                       // 0 in the middle of the pixel, 1 at its corner
    float k = max(uOut.x / uSrc.x, 1.0);
    float join = apart(h, v) < 0.06 && apart(c, h) > 0.05 && (apart(h2, h) > 0.06 || apart(v2, v) > 0.06) ? 1.0 : 0.0;
    float solid = apart(c, d) < 0.04 ? 0.35 : 0.0;     // a thin diagonal line stays a line
    float cutoff = q.x + q.y - (1.18 + solid);
    float a = join * clamp(cutoff * k * 0.55 + 0.5, 0.0, 1.0);
    vec3 r = mix(c, mix(h, v, 0.5), a);
    o = vec4(r, 1.0) * cut();
})";

// The picture shrunk to a few colours, for the light round it. Mixed a little at a time, so it never flickers.
static const char* F_SHRINK = R"(#version 300 es
precision highp float;
in vec2 vUv; out vec4 o; uniform sampler2D uTex; uniform vec2 uLo, uHi, uCell; uniform float uMix;
void main() {
    vec3 c = vec3(0.0);
    for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) c += texture(uTex, clamp(vUv + (vec2(float(x), float(y)) - 1.5) * 0.25 * uCell, uLo, uHi)).rgb;
    o = vec4(c / 16.0, uMix);
})";
static const char* F_BLUR = R"(#version 300 es
precision highp float;
in vec2 vUv; out vec4 o; uniform sampler2D uTex; uniform vec2 uStep;
void main() {
    vec3 c = texture(uTex, vUv).rgb * 0.18; float w[4]; w[0] = 0.16; w[1] = 0.12; w[2] = 0.08; w[3] = 0.05;
    for (int i = 0; i < 4; i++) { vec2 s = uStep * (float(i) + 1.0); c += (texture(uTex, vUv + s).rgb + texture(uTex, vUv - s).rgb) * w[i]; }
    o = vec4(c, 1.0);
})";
// Light spilling out of the picture's edges into the rest of the screen, fading with distance.
static const char* F_GLOW = R"(#version 300 es
precision highp float;
in vec2 vAt; out vec4 o; uniform sampler2D uTex; uniform vec4 uPic; uniform vec2 uView; uniform float uStrength; uniform vec3 uBack; uniform float uReach;
float grain(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
void main() {
    vec2 p = vAt * uView; vec2 n = clamp(p, uPic.xy, uPic.zw); float d = length(p - n);
    vec2 uv = (n - uPic.xy) / max(uPic.zw - uPic.xy, vec2(1.0));
    vec3 c = texture(uTex, uv * 0.94 + 0.03).rgb;
    float f = exp(-d / uReach * 2.2);
    c = uBack + c * f * uStrength;
    c += (grain(gl_FragCoord.xy) - 0.5) / 200.0;
    o = vec4(c, 1.0);
})";

class Screen {
public:
    int look = SHARP, fit = FIT;
    float glow = 0.6f, corner = 0, back[3] = {0.012f, 0.014f, 0.024f};
    float aspect = 0;                     // 0: the engine's own shape
    int viewW = 1, viewH = 1;
    Rect area{0, 0, 1, 1};                // where the picture may go
    std::vector<Pane> panes;              // two-screen games; empty for one picture fitted into [area]
    std::vector<Pane> shown;              // what was really drawn last (for touches)

    void init() {
        const char* fs[LOOKS] = {F_SHARP, F_SMOOTH, F_TV, F_LCD, F_ROUND};
        for (int i = 0; i < LOOKS; i++) prog[i] = link(fs[i]);
        shrink = link(F_SHRINK); blur = link(F_BLUR); spill = link(F_GLOW);
        glGenBuffers(1, &vbo); glGenVertexArrays(1, &vao);
        for (int i = 0; i < 3; i++) {
            glGenTextures(1, &gTex[i]); glBindTexture(GL_TEXTURE_2D, gTex[i]);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, G, G, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
            for (GLenum k : {GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) glTexParameteri(GL_TEXTURE_2D, k, GL_LINEAR);
            for (GLenum k : {GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T}) glTexParameteri(GL_TEXTURE_2D, k, GL_CLAMP_TO_EDGE);
            glGenFramebuffers(1, &gFbo[i]); glBindFramebuffer(GL_FRAMEBUFFER, gFbo[i]);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, gTex[i], 0);
            glClearColor(0, 0, 0, 1); glClear(GL_COLOR_BUFFER_BIT);
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        places.clear(); lit = false;
    }

    /** The picture's shape on screen. */
    float shape(const Source& s, float engine) const {
        float a = aspect > 0 ? aspect : (engine > 0 ? engine : (float)s.w / (float)s.h);
        return (s.turn & 1) && aspect <= 0 ? 1.0f / a : a;
    }

    void draw(const Source& s, float engineAspect, bool fresh) {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glBindVertexArray(vao);
        glViewport(0, 0, viewW, viewH);
        glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE); glDepthMask(GL_TRUE);
        for (GLenum k : {GL_DEPTH_TEST, GL_STENCIL_TEST, GL_BLEND, GL_SCISSOR_TEST, GL_CULL_FACE}) glDisable(k);
        glClearColor(back[0], back[1], back[2], 1); glClear(GL_COLOR_BUFFER_BIT);
        shown.clear();
        if (!s.tex || !s.w || s.texW <= 0) return;
        if (panes.empty()) shown.push_back(Pane{0, 0, 1, 1, place(s, shape(s, engineAspect))}); else shown = panes;
        glActiveTexture(GL_TEXTURE0);
        // The light first, then the picture over it.
        Rect all = shown[0].at; for (auto& p : shown) { all.l = std::min(all.l, p.at.l); all.t = std::min(all.t, p.at.t); all.r = std::max(all.r, p.at.r); all.b = std::max(all.b, p.at.b); }
        bool empty = all.l > 1 || all.t > 1 || all.r < viewW - 1 || all.b < viewH - 1;
        if (glow > 0.01f && empty) { if (fresh || !lit) light(s); spread(all); }
        for (auto& p : shown) pane(s, p);
        glBindVertexArray(0); glUseProgram(0); glBindTexture(GL_TEXTURE_2D, 0);
    }

private:
    static constexpr int G = 48;
    GLuint prog[LOOKS] = {}, shrink = 0, blur = 0, spill = 0, vbo = 0, vao = 0, gTex[3] = {}, gFbo[3] = {};
    bool lit = false;
    std::map<std::pair<GLuint, std::string>, GLint> places;
    GLint u(GLuint p, const char* n) { auto k = std::make_pair(p, std::string(n)); auto i = places.find(k); if (i != places.end()) return i->second; return places[k] = glGetUniformLocation(p, n); }

    static GLuint compile(GLenum type, const char* src) {
        GLuint s = glCreateShader(type); glShaderSource(s, 1, &src, nullptr); glCompileShader(s);
        GLint ok = 0; glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
        if (!ok) { char log[1024]; glGetShaderInfoLog(s, sizeof log, nullptr, log); LOGE("shader: %s", log); }
        return s;
    }
    static GLuint link(const char* fs) {
        GLuint p = glCreateProgram(), v = compile(GL_VERTEX_SHADER, VERT), f = compile(GL_FRAGMENT_SHADER, fs);
        glAttachShader(p, v); glAttachShader(p, f); glLinkProgram(p); glDeleteShader(v); glDeleteShader(f);
        GLint ok = 0; glGetProgramiv(p, GL_LINK_STATUS, &ok); if (!ok) LOGE("program didn't link");
        return p;
    }

    /** One picture fitted into the area. */
    Rect place(const Source& s, float a) const {
        float aw = std::max(area.w(), 1.0f), ah = std::max(area.h(), 1.0f), w = aw, h = aw / a;
        if (fit == FILL) h = ah;
        else {
            if (h > ah) { h = ah; w = ah * a; }
            if (fit == WHOLE) {
                // Whole steps of the game's own lines, when at least one fits; the width keeps the shape.
                float lines = (float)((s.turn & 1) ? s.w : s.h), k = std::floor(h / lines);
                if (k >= 1) { h = lines * k; w = h * a; }
            }
        }
        float x = std::round(area.l + (aw - w) / 2), y = std::round(area.t + (ah - h) / 2);
        return Rect{x, y, x + std::round(w), y + std::round(h)};
    }

    /** The texture place of a point of the picture (0 to 1, as the player sees it), turned for engines that ask for it. */
    static void uv(const Source& s, float x, float y, float* out) {
        float a = x, b = y;
        switch (s.turn & 3) { case 1: a = 1 - y; b = x; break; case 2: a = 1 - x; b = 1 - y; break; case 3: a = y; b = 1 - x; break; default: break; }
        float u1 = (float)s.w / s.texW, v1 = (float)s.h / s.texH;
        out[0] = a * u1; out[1] = s.flip ? (1 - b) * v1 : b * v1;
    }

    void quad(const Rect& r, float w, float h, const float t[4][2]) {
        float l = r.l / w * 2 - 1, rr = r.r / w * 2 - 1, top = 1 - r.t / h * 2, bot = 1 - r.b / h * 2;
        // Screen corners: top left, top right, bottom left, bottom right.
        float q[24] = {l, top, t[0][0], t[0][1], 0, 0, rr, top, t[1][0], t[1][1], 1, 0, l, bot, t[2][0], t[2][1], 0, 1, rr, bot, t[3][0], t[3][1], 1, 1};
        glBindBuffer(GL_ARRAY_BUFFER, vbo); glBufferData(GL_ARRAY_BUFFER, sizeof q, q, GL_STREAM_DRAW);
        for (int i = 0; i < 3; i++) { glEnableVertexAttribArray((GLuint)i); glVertexAttribPointer((GLuint)i, 2, GL_FLOAT, GL_FALSE, 24, (void*)(intptr_t)(i * 8)); }
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    void corners(const Source& s, const Pane& p, float t[4][2]) { uv(s, p.u0, p.v0, t[0]); uv(s, p.u1, p.v0, t[1]); uv(s, p.u0, p.v1, t[2]); uv(s, p.u1, p.v1, t[3]); }

    /** The limits samples stay within, for one pane. */
    void limits(GLuint p, const Source& s, const float t[4][2]) {
        float lx = std::min(t[0][0], t[3][0]), hx = std::max(t[0][0], t[3][0]), ly = std::min(t[0][1], t[3][1]), hy = std::max(t[0][1], t[3][1]);
        glUniform2f(u(p, "uLo"), lx + 0.5f / s.texW, ly + 0.5f / s.texH); glUniform2f(u(p, "uHi"), hx - 0.5f / s.texW, hy - 0.5f / s.texH);
    }

    void pane(const Source& s, const Pane& p) {
        bool side = s.turn & 1;
        float sw = (float)s.w * (side ? p.v1 - p.v0 : p.u1 - p.u0), sh = (float)s.h * (side ? p.u1 - p.u0 : p.v1 - p.v0);
        float ow = side ? p.at.h() : p.at.w(), oh = side ? p.at.w() : p.at.h();
        // Interlaced and high-resolution pictures (480 lines) still have a television's 240 or so lines.
        float lines = sh > 300 ? sh / 2 : sh;
        int l = look;
        if (l == TV && oh / lines < 2.2f) l = SMOOTH;                       // too few screen pixels for the lines to show
        if (l == ROUND && ow / sw < 1.5f) l = SHARP;
        GLuint g = prog[l]; glUseProgram(g);
        glBindTexture(GL_TEXTURE_2D, s.tex);
        GLint f = l == LCD || l == ROUND ? GL_NEAREST : GL_LINEAR;
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, f); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, f);
        float t[4][2]; corners(s, p, t);
        glUniform1i(u(g, "uTex"), 0); glUniform2f(u(g, "uTexSize"), s.texW, s.texH); glUniform2f(u(g, "uSrc"), sw, sh); glUniform2f(u(g, "uOut"), ow, oh);
        limits(g, s, t);
        glUniform2f(u(g, "uBox"), p.at.w(), p.at.h()); glUniform1f(u(g, "uCorner"), corner); glUniform1f(u(g, "uLines"), lines);
        glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        quad(p.at, (float)viewW, (float)viewH, t);
        glDisable(GL_BLEND);
    }

    void light(const Source& s) {
        glViewport(0, 0, G, G);
        const Rect full{0, 0, (float)G, (float)G};
        glBindFramebuffer(GL_FRAMEBUFFER, gFbo[0]); glUseProgram(shrink); glBindTexture(GL_TEXTURE_2D, s.tex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        Pane whole{0, 0, 1, 1, full}; float t[4][2]; corners(s, whole, t); limits(shrink, s, t);
        glUniform1i(u(shrink, "uTex"), 0); glUniform2f(u(shrink, "uCell"), (float)s.w / s.texW / G, (float)s.h / s.texH / G); glUniform1f(u(shrink, "uMix"), lit ? 0.10f : 1.0f);
        glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        // Kept the same way up as the screen: the top of the picture is the top of the texture's rows.
        quad(full, G, G, t);
        glDisable(GL_BLEND);
        glUseProgram(blur); glUniform1i(u(blur, "uTex"), 0);
        // A target's first row is the bottom of what was drawn, so each pass is drawn upright again.
        const float up[4][2] = {{0, 1}, {1, 1}, {0, 0}, {1, 0}};
        glBindFramebuffer(GL_FRAMEBUFFER, gFbo[1]); glBindTexture(GL_TEXTURE_2D, gTex[0]); glUniform2f(u(blur, "uStep"), 1.6f / G, 0); quad(full, G, G, up);
        glBindFramebuffer(GL_FRAMEBUFFER, gFbo[2]); glBindTexture(GL_TEXTURE_2D, gTex[1]); glUniform2f(u(blur, "uStep"), 0, 1.6f / G); quad(full, G, G, up);
        glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, viewW, viewH);
        lit = true;
    }

    void spread(const Rect& pic) {
        glUseProgram(spill); glBindTexture(GL_TEXTURE_2D, gTex[2]); glUniform1i(u(spill, "uTex"), 0);
        // The small picture's rows run upwards, so the picture's top is v = 1.
        glUniform4f(u(spill, "uPic"), pic.l, (float)viewH - pic.b, pic.r, (float)viewH - pic.t); glUniform2f(u(spill, "uView"), (float)viewW, (float)viewH);
        glUniform1f(u(spill, "uStrength"), glow); glUniform3f(u(spill, "uBack"), back[0], back[1], back[2]); glUniform1f(u(spill, "uReach"), 0.62f * (float)std::max(viewW, viewH));
        // vAt here runs from the bottom left, to match.
        const float none[4][2] = {{0, 0}, {0, 0}, {0, 0}, {0, 0}};
        Rect full{0, 0, (float)viewW, (float)viewH};
        float l = -1, rr = 1, top = 1, bot = -1;
        float q[24] = {l, top, 0, 0, 0, 1, rr, top, 0, 0, 1, 1, l, bot, 0, 0, 0, 0, rr, bot, 0, 0, 1, 0}; (void)none; (void)full;
        glBindBuffer(GL_ARRAY_BUFFER, vbo); glBufferData(GL_ARRAY_BUFFER, sizeof q, q, GL_STREAM_DRAW);
        for (int i = 0; i < 3; i++) { glEnableVertexAttribArray((GLuint)i); glVertexAttribPointer((GLuint)i, 2, GL_FLOAT, GL_FALSE, 24, (void*)(intptr_t)(i * 8)); }
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4); glBindBuffer(GL_ARRAY_BUFFER, 0);
    }
};

} // namespace picture
