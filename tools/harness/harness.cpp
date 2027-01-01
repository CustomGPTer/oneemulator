// Runs one engine with one game on a computer, exactly as the app would, and reports what happened.
//
//   harness <engine.so> <game> [name=value ...]
//     frames=600  shot=out  sys=<dir>  save=<dir>  look=0..4  size=1080x1920  area=l,t,r,b  opt:<key>=<value>
//     wait=<ms after each frame, for engines that start up in their own time>
//     press=<frame>:<mask>:<length>[,...]  state=1  rewind=1  ahead=1  options=1  vfs=1  touch=<frame>:<x>:<y>:<length>
//
// Built for ARM Android and run under qemu with the phone engines themselves (see run.sh), so it checks what ships.
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <fcntl.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include "../../app/src/main/cpp/host.h"
#include "../../app/src/main/cpp/trophies.h"

bool harnessQuiet = true;
static std::string folder; static int asked = 0;
static int opener(const char* p) { std::string s(p); auto i = s.find('/', 5); if (i == std::string::npos) return -1; asked++; return open((folder + s.substr(i)).c_str(), O_RDONLY | O_CLOEXEC); }
static double now() { timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (double)t.tv_sec + (double)t.tv_nsec / 1e9; }
static void ppm(const std::string& f, const uint32_t* px, unsigned w, unsigned h, bool argb) {
    FILE* o = fopen(f.c_str(), "wb"); if (!o) return; fprintf(o, "P6\n%u %u\n255\n", w, h);
    for (size_t i = 0; i < (size_t)w * h; i++) { uint32_t c = px[i]; uint8_t b[3] = {(uint8_t)(argb ? c >> 16 : c), (uint8_t)(c >> 8), (uint8_t)(argb ? c : c >> 16)}; fwrite(b, 1, 3, o); }
    fclose(o);
}
static uint64_t hash(const std::vector<uint32_t>& v) { uint64_t h = 1469598103934665603ull; for (auto x : v) h = (h ^ x) * 1099511628211ull; return h; }
static uint64_t pic() { std::vector<uint32_t> px; unsigned w, h; return host::screenshot(px, w, h) ? hash(px) : 0; }

int main(int n, char** a) {
    if (n < 3) return 2;
    std::string engine = a[1], game = a[2]; std::map<std::string, std::string> k, opts;
    for (int i = 3; i < n; i++) { std::string s = a[i]; auto e = s.find('='); if (e == std::string::npos) continue; if (!s.compare(0, 4, "opt:")) opts[s.substr(4, e - 4)] = s.substr(e + 1); else k[s.substr(0, e)] = s.substr(e + 1); }
    auto num = [&](const char* q, int d) { return k.count(q) ? atoi(k[q].c_str()) : d; };
    setvbuf(stdout, nullptr, _IOLBF, 0); // each line as it happens, so a run that's stuck shows where
    harnessQuiet = !num("log", 0);
    int W = 540, H = 1170; if (k.count("size")) sscanf(k["size"].c_str(), "%dx%d", &W, &H);
    EGLDisplay d = eglGetDisplay(EGL_DEFAULT_DISPLAY); eglInitialize(d, nullptr, nullptr); eglBindAPI(EGL_OPENGL_ES_API);
    EGLint ca[] = {EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, 0x40, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE}; EGLConfig c; EGLint cn = 0;
    if (!eglChooseConfig(d, ca, &c, 1, &cn) || !cn) { puts("no graphics"); return 3; }
    EGLint xa[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, sa[] = {EGL_WIDTH, W, EGL_HEIGHT, H, EGL_NONE};
    EGLContext x = eglCreateContext(d, c, EGL_NO_CONTEXT, xa); EGLSurface s = eglCreatePbufferSurface(d, c, sa); eglMakeCurrent(d, s, s, x);
    if (num("vfs", 1)) { auto i = game.find_last_of('/'); folder = game.substr(0, i); game = "/one/test" + game.substr(i); }
    host::glInit(); host::resize(W, H);
    float back[3] = {0.012f, 0.014f, 0.024f}; host::look(num("look", 0), num("fit", 0), (float)num("glow", 60) / 100, (float)num("corner", 0), 0, back);
    float ar[4] = {0, 0, (float)W, (float)H}; if (k.count("area")) sscanf(k["area"].c_str(), "%f,%f,%f,%f", ar, ar + 1, ar + 2, ar + 3);
    std::vector<float> panes; if (k.count("panes")) { const char* q = k["panes"].c_str(); char* e; while (*q) { panes.push_back(strtof(q, &e)); q = *e ? e + 1 : e; } }
    host::area(ar[0], ar[1], ar[2], ar[3], panes);
    for (int p = 0; p < 4; p++) { char q[8]; snprintf(q, 8, "dev%d", p); if (k.count(q)) host::setDevice(p, k[q]); }
    if (!host::open(engine, k.count("sys") ? k["sys"] : "/tmp/sys", k.count("save") ? k["save"] : "/tmp/save", opts, opener)) { puts("RESULT engine didn't open"); return 4; }
    double t0 = now(); std::string err = host::load(game);
    if (num("options", 0)) { for (auto& o : host::allOptions()) printf("OPT %s = %s\n", o.first.c_str(), o.second.c_str()); printf("%s", host::controllers().c_str()); }
    if (!err.empty()) { printf("RESULT load failed: %s (files asked for: %d)\n", err.c_str(), asked); for (std::string m; !(m = host::message()).empty();) printf("MSG %s\n", m.c_str()); return 5; }
    double t1 = now(); host::tune(num("rewind", 0), 64, num("ahead", 0)); if (k.count("speed")) host::setSpeed(strtof(k["speed"].c_str(), nullptr));
    int frames = num("frames", 300); double dt = 1.0 / host::fps(); host::setDisplayRate(host::fps());
    auto drive = [&](int f) {
        int m = 0; const char* q = k["press"].c_str(); int at, mask, len, used; while (sscanf(q, "%d:%d:%d%n", &at, &mask, &len, &used) == 3) { if (f >= at && f < at + len) m |= mask; q += used; if (*q == ',') q++; }
        host::setButtons(0, m);
        if (k.count("touch")) { float tx, ty; if (sscanf(k["touch"].c_str(), "%d:%f:%f:%d", &at, &tx, &ty, &len) == 4) host::setPointer(tx, ty, f >= at && f < at + len); }
        host::step(dt);
        if (num("wait", 0)) usleep((useconds_t)num("wait", 0) * 1000);
    };
    host::setDrawing(num("draw", 0));
    for (int f = 0; f < frames; f++) { drive(f); for (std::string m; !(m = host::message()).empty();) printf("MSG %s\n", m.c_str()); }
    double t2 = now();
    std::vector<uint32_t> px; unsigned w = 0, h = 0; bool have = host::screenshot(px, w, h); size_t colours = 0; { std::map<uint32_t, int> cs; for (auto v : px) if (cs.size() < 5000) cs[v]++; colours = cs.size(); }
    std::string out = k.count("shot") ? k["shot"] : "";
    if (!out.empty()) { if (have) ppm(out + "-game.ppm", px.data(), w, h, true); std::vector<uint32_t> scr((size_t)W * H); host::setDrawing(true); host::step(0); host::setDrawing(false); glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, scr.data()); for (int y = 0; y < H / 2; y++) std::swap_ranges(scr.begin() + y * W, scr.begin() + (y + 1) * W, scr.begin() + (H - 1 - y) * W); ppm(out + "-screen.ppm", scr.data(), (unsigned)W, (unsigned)H, false); }
    printf("RESULT ok %s picture %ux%u colours %zu fps %.3f start %.1fs speed %.0f%% sound %lld files %d gl %x\n", host::usesGpu() ? "3d" : "2d", w, h, colours, host::fps(), t1 - t0, frames / host::fps() / (t2 - t1) * 100, (long long)host::soundFrames(), asked, glGetError());
    if (num("state", 1)) {
        host::Bytes st, st2; bool ok = host::saveState(st); uint64_t before = pic(); for (int f = 0; f < 30; f++) drive(frames + f); uint64_t after = pic();
        int r = ok ? host::loadState(st.data(), st.size()) : -9; for (int f = 0; f < 30; f++) drive(frames + f); uint64_t again = pic(); if (r == 2) r = 20 + host::lastLoad();
        printf("STATE save %d size %zu load %d %s (moved %d)\n", ok, st.size(), r, after == again ? "same picture again" : "picture differs", before != after);
        if (after != again && !out.empty() && host::screenshot(px, w, h)) { ppm(out + "-after.ppm", px.data(), w, h, true); printf("AFTER %ux%u\n", w, h); }
    }
    // Where a machine that's been saved and loaded parts from one that hasn't: statediff=<frames>.
    if (int n = num("statediff", 0)) {
        host::Bytes a, b, c; host::saveState(a); if (!out.empty()) { FILE* o = fopen((out + ".state").c_str(), "wb"); fwrite(a.data(), 1, a.size(), o); fclose(o); } for (int f = 0; f < n; f++) drive(f); host::saveState(c); uint64_t p1 = pic(); host::loadState(a.data(), a.size()); host::saveState(b); size_t d = 0; for (size_t i = 0; i < std::min(a.size(), b.size()); i++) if (a[i] != b[i] && d++ < 12) printf("STRAIGHT %zx: %02x %02x\n", i, a[i], b[i]); printf("STRAIGHT %zu differ\n", d);
        for (int f = 0; f < n; f++) drive(f); host::saveState(b); std::swap(b, c); printf("LATER the picture %s\n", pic() == p1 ? "matches" : "differs");
        d = 0; for (size_t i = 0; i < std::min(c.size(), b.size()); i++) if (c[i] != b[i] && d++ < 12) printf("LATER %zx: %02x %02x\n", i, b[i], c[i]); printf("LATER %zu differ\n", d);
    }
    // Saving and loading over and over, a few frames apart: an engine with threads of its own can lock up here.
    if (int n = num("cycles", 0)) {
        host::Bytes st; int saved = 0, loaded = 0; double worst = 0, c0 = now();
        for (int i = 0; i < n; i++) {
            double a = now(); if (!host::saveState(st)) { printf("CYCLE %d not saved\n", i + 1); drive(0); continue; } saved++; for (int f = 0; f < 1 + i % 3; f++) drive(f);
            if (host::loadState(st.data(), st.size()) == 1) loaded++; for (int f = 0; f < 1 + i % 4; f++) drive(f); worst = std::max(worst, now() - a);
            printf("CYCLE %d %.2fs\n", i + 1, now() - a);
        }
        printf("CYCLES %d saved %d loaded %d worst %.2fs all %.0fs\n", n, saved, loaded, worst, now() - c0); fflush(stdout);
    }
    // Achievements, with made-up answers in place of the website's: trophies=<their number for the machine>.
    if (int system = num("trophies", 0)) {
        std::string h = trophies::hash(system, game); printf("HASH %s\n", h.c_str()); trophies::start("tester", "token", h, system); int won = 0, sent = 0, when = 0;
        const std::string pic = "\"https://media.retroachievements.org/Images/1.png\"", rest = ",\"Author\":\"x\",\"Modified\":1,\"Created\":1,\"Flags\":3,\"Type\":\"\",\"Rarity\":1,\"RarityHardcore\":1}";
        const std::string sets = "{\"Success\":true,\"GameId\":77,\"Title\":\"Test Game\",\"ConsoleId\":" + std::to_string(system) + ",\"ImageIconUrl\":" + pic + ",\"RichPresenceGameId\":77,\"RichPresencePatch\":\"\",\"Sets\":[{\"AchievementSetId\":1,\"GameId\":77,\"Title\":\"\",\"Type\":\"core\",\"ImageIconUrl\":" + pic + ",\"Achievements\":["
            "{\"ID\":501,\"MemAddr\":\"" + (k.count("when") ? k["when"] : "0xH0000>=0.60.") + "\",\"Title\":\"Sixty frames\",\"Description\":\"Keep going\",\"Points\":5,\"BadgeName\":\"00001\"" + rest + ","
            "{\"ID\":502,\"MemAddr\":\"0xH0000>=0.99999.\",\"Title\":\"Never\",\"Description\":\"Not today\",\"Points\":10,\"BadgeName\":\"00002\"" + rest + "],\"Leaderboards\":[]}]}";
        auto answer = [&](const std::string& r) {
            std::vector<std::string> f; size_t i = 0; for (int n = 0; n < 3; n++) { size_t e = r.find('\n', i); f.push_back(r.substr(i, e - i)); i = e + 1; } f.push_back(r.substr(i));
            int number = atoi(f[0].c_str()); const std::string& body = f[3]; std::string o = "{\"Success\":true}";
            if (f[1].compare(0, 31, "https://retroachievements.org/d") != 0) printf("ASK elsewhere: %s\n", f[1].c_str());
            auto is = [&](const char* q) { return body.find(q) != std::string::npos; };
            if (is("r=login2")) o = "{\"Success\":true,\"User\":\"tester\",\"Token\":\"token\",\"Score\":0,\"SoftcoreScore\":10,\"Messages\":0}";
            else if (is("r=achievementsets")) o = sets;
            else if (is("r=startsession")) o = "{\"Success\":true,\"HardcoreUnlocks\":[],\"Unlocks\":[],\"ServerNow\":1798700000}";
            else if (is("r=awardachievement")) { sent++; printf("SENT %s\n", body.c_str()); if (sent == 1 && num("drop", 0)) { trophies::reply(number, -2, ""); return; } o = "{\"Success\":true,\"Score\":0,\"SoftcoreScore\":15,\"AchievementID\":501,\"AchievementsRemaining\":1}"; }
            trophies::reply(number, 200, o);
        };
        for (int f = 0; f < num("tframes", 400); f++) {
            if (num("hold", 0)) { if (f == 10) trophies::hold(true); if (f == 200) trophies::hold(false); }
            if (f == 5) { host::Bytes st; if (host::saveState(st)) host::loadState(st.data(), st.size()); }
            drive(f); for (std::string r; !(r = trophies::request()).empty();) answer(r);
            for (std::string e; !(e = trophies::event()).empty();) { printf("EVENT %d %s\n", f, e.c_str()); if (!e.compare(0, 4, "won\t")) { won++; when = f; } }
        }
        printf("TROPHIES won %d at %d sent %d\n%s", won, when, sent, trophies::list().c_str()); trophies::stop();
    }
    // A cheat, typed the way the app hands it over: cheat=<code> place=<where in memory, hex> is=<what it should be there, hex>.
    if (k.count("cheat")) {
        unsigned at = strtoul(k["place"].c_str(), nullptr, 16); int want = (int)strtoul(k["is"].c_str(), nullptr, 16), held = 0;
        int before = host::peek(at); uint64_t was = pic(); host::cheats({k["cheat"]}); if (before < 0) { drive(0); drive(1); printf("CHEAT the picture %s\n", pic() != was ? "changed" : "is the same"); } for (int f = 0; f < 60; f++) { drive(f); held += host::peek(at) == want; }
        int now_ = host::peek(at); host::cheats({}); for (int f = 0; f < 60; f++) drive(f);
        printf("CHEAT %s: %02x before, %02x with it, held %d of 60, %02x after it's off\n", now_ == want && held > 50 ? "works" : "DOES NOTHING", before, now_, held, host::peek(at));
    }
    if (num("rewind", 0)) { float sec = host::rewindSeconds(); uint64_t q = pic(); host::setRewinding(true); for (int f = 0; f < 60; f++) host::step(dt); uint64_t r = pic(); host::setRewinding(false); printf("REWIND %.1fs kept, picture changed %d, left %.1fs\n", (double)sec, q != r, (double)host::rewindSeconds()); }
    host::Bytes sram; if (host::getMemory(0, sram)) printf("SRAM %zu\n", sram.size());
    if (int dn = host::discCount()) printf("DISCS %d now %d\n", dn, host::discIndex());
    host::close(); puts("CLOSED"); fflush(stdout); _exit(0);
}
