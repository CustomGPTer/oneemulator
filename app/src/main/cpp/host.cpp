// One Emulator's game host.
//
// Loads one libretro engine (a .so inside the app), gives it the game, and on every refresh of the screen runs the right
// number of frames, draws the picture (picture.h) and feeds the sound to AAudio. Everything here runs on the game
// screen's drawing thread, apart from the input setters. The game has its own process, so every engine starts clean.

#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <unistd.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <deque>
#include <mutex>
#include <vector>
#ifndef ONE_HARNESS
#include <aaudio/AAudio.h>
#endif
#include "host.h"
#include "libretro.h"
#include "picture.h"
#include "trophies.h"
#include <zlib.h>

namespace {

// ------------------------------------------------------------------ the engine
struct Core {
    void* lib = nullptr;
    void (*init)(); void (*deinit)();
    void (*set_environment)(retro_environment_t); void (*set_video_refresh)(retro_video_refresh_t);
    void (*set_audio_sample)(retro_audio_sample_t); void (*set_audio_sample_batch)(retro_audio_sample_batch_t);
    void (*set_input_poll)(retro_input_poll_t); void (*set_input_state)(retro_input_state_t);
    void (*get_system_info)(retro_system_info*); void (*get_system_av_info)(retro_system_av_info*);
    void (*set_controller_port_device)(unsigned, unsigned);
    void (*reset)(); void (*run)();
    size_t (*serialize_size)(); bool (*serialize)(void*, size_t); bool (*unserialize)(const void*, size_t);
    bool (*load_game)(const retro_game_info*); void (*unload_game)();
    void* (*get_memory_data)(unsigned); size_t (*get_memory_size)(unsigned);
    void (*cheat_reset)(); void (*cheat_set)(unsigned, bool, const char*);
} core{};

std::string systemDir, saveDir, engineName, gamePath;
std::vector<uint8_t> gameData;
host::Opener opener = nullptr;
std::map<std::string, std::string> options, optionDefaults, optionChoices;
bool optionsChanged = true, loaded = false, gameLoaded = false;
retro_pixel_format pixFmt = RETRO_PIXEL_FORMAT_0RGB1555;
retro_system_av_info av{};
unsigned rotation = 0;
double displayHz = 60.0;
int64_t framesRun = 0;
retro_keyboard_event_t keyboardCb = nullptr;
retro_audio_callback audioCb{};
retro_frame_time_callback frameTimeCb{};

// Discs: engines offer the original interface or the longer one; both end up here.
struct Disk {
    retro_set_eject_state_t eject = nullptr; retro_get_eject_state_t ejected = nullptr;
    retro_get_image_index_t index = nullptr; retro_set_image_index_t setIndex = nullptr; retro_get_num_images_t count = nullptr;
} disk;
bool haveDisk = false;
template <typename T> void takeDisk(const T& c) { disk = {c.set_eject_state, c.get_eject_state, c.get_image_index, c.set_image_index, c.get_num_images}; haveDisk = true; }

// The controllers an engine offers for each port, and the one the app asked for by name.
// Where the machine's memory is, as the engine describes it (for cheats written straight into it, and achievements).
std::vector<retro_memory_descriptor> memoryAt; std::deque<std::string> memoryNames;

std::vector<std::vector<std::pair<std::string, unsigned>>> portTypes;
std::string wanted[4];

#ifdef ONE_HARNESS
std::string described;                           // what each button does, in the engine's own words
#endif

// Notices from the engine, kept until the app picks them up.
std::mutex msgLock; std::deque<std::string> messages; std::string lastMessage;
void post(const std::string& m) {
    if (m.empty()) return;
    std::lock_guard<std::mutex> g(msgLock);
    if (m == lastMessage) return;
    lastMessage = m;
    if (messages.size() < 8) messages.push_back(m);
}

// ------------------------------------------------------------------ input
std::atomic<uint32_t> buttons[4];
std::atomic<int16_t> axes[4][4];                 // left x, left y, right x, right y
std::atomic<int> pointerX{0}, pointerY{0}; std::atomic<bool> pointerDown{false};
std::atomic<int> mouseX{0}, mouseY{0}, mouseButtons{0}; int mouseDx = 0, mouseDy = 0;
constexpr unsigned KEYS = RETROK_LAST;
std::atomic<bool> keyDown[KEYS];
std::atomic<uint32_t> shake[4];                  // strong << 16 | weak

// ------------------------------------------------------------------ picture
struct HW { bool on = false; retro_hw_render_callback cb{}; GLuint fbo = 0, tex = 0, rb = 0; unsigned w = 0, h = 0; } hw;
GLuint srcTex = 0; unsigned texW = 0, texH = 0, frameW = 0, frameH = 0;
bool frameFromHw = false, haveFrame = false, freshFrame = false, glReady = false;
std::vector<uint32_t> convert;                   // the last picture an engine drew in memory, as RGBA
picture::Screen screen;

// ------------------------------------------------------------------ copies for elsewhere
// What's heard, for a video clip or another phone: each reader has its own second or so of it.
struct Tap {
    std::atomic<bool> on{false}; std::vector<int16_t> buf; std::atomic<int64_t> head{0}, tail{0}; static constexpr int64_t N = 48000 * 2;
    void open(bool o) { if (o && buf.empty()) buf.resize((size_t)N * 2); head.store(0); tail.store(0); on.store(o); }
    void push(float l, float r) { int64_t h = head.load(); if (h - tail.load() >= N) return; size_t at = (size_t)(h % N) * 2; buf[at] = (int16_t)(std::clamp(l, -1.0f, 1.0f) * 32767); buf[at + 1] = (int16_t)(std::clamp(r, -1.0f, 1.0f) * 32767); head.store(h + 1); }
    int take(int16_t* o, int most) { int64_t t = tail.load(); int n = (int)std::min<int64_t>(head.load() - t, most); for (int i = 0; i < n; i++) { size_t at = (size_t)((t + i) % N) * 2; o[i * 2] = buf[at]; o[i * 2 + 1] = buf[at + 1]; } tail.store(t + n); return n; }
} clipTap, castTap;

// The picture for another phone: the newest one, as the older machines draw it (16 bits a dot), squeezed against the last one sent.
struct Cast { std::atomic<bool> on{false}; std::mutex lock; std::vector<uint16_t> now, sent; unsigned w = 0, h = 0, turn = 0; float shape = 0; int64_t made = 0, took = -1; std::atomic<bool> whole{true}; } cast;
void castFrame(const uint32_t* px, unsigned w, unsigned h) {
    std::lock_guard<std::mutex> g(cast.lock); cast.now.resize((size_t)w * h); cast.w = w; cast.h = h; cast.turn = rotation; cast.shape = av.geometry.aspect_ratio;
    for (size_t i = 0, n = (size_t)w * h; i < n; i++) { uint32_t c = px[i]; cast.now[i] = (uint16_t)(((c & 0xF8) << 8) | ((c >> 5) & 0x7E0) | ((c >> 19) & 0x1F)); }
    cast.made++;
}

// This phone is the other one: pictures and sound arrive from the first, and there's no engine here.
struct Guest { bool on = false; std::mutex lock; std::vector<uint16_t> pic, spare; unsigned w = 0, h = 0, turn = 0; float shape = 0; bool fresh = false; std::vector<int16_t> sound; } guest;

// ------------------------------------------------------------------ sound
constexpr int OUT_RATE = 48000, RING = OUT_RATE;  // a second of stereo
std::vector<float> ring(RING * 2);
std::atomic<int64_t> rHead{0}, rTail{0};
std::atomic<bool> muted{false}, flushAudio{false}, audioBroken{false};
std::atomic<int> underruns{0}; std::atomic<float> volume{1.0f};
double srcRate = 44100, resamplePos = 0; float prevL = 0, prevR = 0;
bool discardAudio = false;
// How much sound waits in the queue: as little as this phone can manage. It starts at 48 ms and grows only if it runs dry.
double cushion = 0.048;
void dropQueuedAudio() { flushAudio.store(true); resamplePos = 0; prevL = prevR = 0; }

// ------------------------------------------------------------------ time
double acc = 0, rwAcc = 0; int refreshes = 0;
std::chrono::steady_clock::time_point lastTick;
bool paused = false, rewinding = false, runAhead = false;
float speed = 1;
double pace = 1;                                  // the screen's rate over the game's, when they're locked together
std::vector<uint8_t> pendingState; double pendingLeft = 0; int pendingEnd = -2;
constexpr double PENDING_LIMIT = 60;
std::atomic<int> loadResult{0};                   // 0 nothing, 1 in, 2 waiting, -1 refused, -2 ran out of time

// The PSP engine starts a game in its own time, over a second or so, and can't be saved until it has: its first sound says so.
bool soundSeen = false, ended = false;
bool settled() { return engineName != "ppsspp" || soundSeen; }

// The parts an arcade set is short of, by name. The engine only says so in its log, and shows a page of its own instead.
std::string missing;
void log_cb(enum retro_log_level level, const char* fmt, ...) {
    char buf[1024]; va_list ap; va_start(ap, fmt); vsnprintf(buf, sizeof buf, fmt, ap); va_end(ap);
    if (level == RETRO_LOG_ERROR && engineName == "fbneo") if (const char* a = strstr(buf, "with name "); a && strstr(a, "is required")) {
        a += 10; const char* e = strchr(a, ' '); if (e && missing.size() < 400) { if (!missing.empty()) missing += ", "; missing.append(a, e); }
    }
    if (level >= RETRO_LOG_ERROR) LOGE("%s: %s", engineName.c_str(), buf); else if (level >= RETRO_LOG_INFO) LOGI("%s: %s", engineName.c_str(), buf);
}
bool rumble_cb(unsigned port, enum retro_rumble_effect e, uint16_t strength) {
    if (port > 3) return false;
    uint32_t v = shake[port].load();
    shake[port].store(e == RETRO_RUMBLE_STRONG ? (v & 0xFFFF) | (uint32_t)strength << 16 : (v & 0xFFFF0000u) | strength);
    return true;
}

// The phone's own movement and light, for games whose cartridges had sensors in them. The app fills these in while an engine wants them.
std::atomic<int> sensorsOn{0};                    // 1 leaning, 2 turning, 4 light
std::atomic<float> sensed[7];
bool sensor_state(unsigned port, enum retro_sensor_action a, unsigned) {
    if (port) return false;
    switch (a) {
        case RETRO_SENSOR_ACCELEROMETER_ENABLE: sensorsOn |= 1; return true;
        case RETRO_SENSOR_ACCELEROMETER_DISABLE: sensorsOn &= ~1; return true;
        case RETRO_SENSOR_GYROSCOPE_ENABLE: sensorsOn |= 2; return true;
        case RETRO_SENSOR_GYROSCOPE_DISABLE: sensorsOn &= ~2; return true;
        case RETRO_SENSOR_ILLUMINANCE_ENABLE: sensorsOn |= 4; return true;
        case RETRO_SENSOR_ILLUMINANCE_DISABLE: sensorsOn &= ~4; return true;
        default: return false;
    }
}
float sensor_input(unsigned port, unsigned id) { return port || id > 6 ? 0 : sensed[id].load(); }

retro_time_t now_usec() { return std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now().time_since_epoch()).count(); }
uint64_t cpu_features() { return RETRO_SIMD_NEON | RETRO_SIMD_ASIMD; }
retro_perf_tick_t perf_counter() { return (retro_perf_tick_t)now_usec() * 1000; }
void perf_none(retro_perf_counter*) {}
void perf_log() {}

uintptr_t hw_fb() { return hw.fbo; }
retro_proc_address_t hw_proc(const char* s) { return (retro_proc_address_t)eglGetProcAddress(s); }

void makeHwFbo(unsigned w, unsigned h) {
    if (hw.fbo && w <= hw.w && h <= hw.h) return;
    if (hw.fbo) { glDeleteFramebuffers(1, &hw.fbo); glDeleteTextures(1, &hw.tex); glDeleteRenderbuffers(1, &hw.rb); }
    hw.w = w; hw.h = h;
    glGenTextures(1, &hw.tex); glBindTexture(GL_TEXTURE_2D, hw.tex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, (GLsizei)w, (GLsizei)h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glGenRenderbuffers(1, &hw.rb); glBindRenderbuffer(GL_RENDERBUFFER, hw.rb);
    glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, (GLsizei)w, (GLsizei)h);
    glGenFramebuffers(1, &hw.fbo); glBindFramebuffer(GL_FRAMEBUFFER, hw.fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, hw.tex, 0);
    glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, hw.rb);
    if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) LOGE("engine picture buffer incomplete");
    glClearColor(0, 0, 0, 1); glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT | GL_STENCIL_BUFFER_BIT);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
}

bool environment(unsigned cmd, void* data) {
    if (!data) {
        // Engines sometimes ask "do you support this?", or take an interface back, by passing nothing.
        switch (cmd) {
            case RETRO_ENVIRONMENT_SET_DISK_CONTROL_INTERFACE:
            case RETRO_ENVIRONMENT_SET_DISK_CONTROL_EXT_INTERFACE: haveDisk = false; disk = Disk{}; return true;
            case RETRO_ENVIRONMENT_SET_KEYBOARD_CALLBACK: keyboardCb = nullptr; return true;
            case RETRO_ENVIRONMENT_SET_AUDIO_CALLBACK: audioCb = {}; return true;
            case RETRO_ENVIRONMENT_SET_FRAME_TIME_CALLBACK: frameTimeCb = {}; return true;
            case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS:
            case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME:
            case RETRO_ENVIRONMENT_SET_SUPPORT_ACHIEVEMENTS:
            case RETRO_ENVIRONMENT_SET_HW_SHARED_CONTEXT: return true;
            default: return false;
        }
    }
    switch (cmd) {
        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE: ((retro_log_callback*)data)->log = log_cb; return true;
        case RETRO_ENVIRONMENT_GET_PERF_INTERFACE: *(retro_perf_callback*)data = {now_usec, cpu_features, perf_counter, perf_none, perf_none, perf_none, perf_log}; return true;
        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
        case RETRO_ENVIRONMENT_GET_CORE_ASSETS_DIRECTORY: *(const char**)data = systemDir.c_str(); return true;
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY: *(const char**)data = saveDir.c_str(); return true;
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: { auto f = *(retro_pixel_format*)data; if (f > RETRO_PIXEL_FORMAT_RGB565) return false; pixFmt = f; return true; }
        case RETRO_ENVIRONMENT_GET_CAN_DUPE: *(bool*)data = true; return true;
        case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: *(unsigned*)data = 0; return true;
        case RETRO_ENVIRONMENT_SET_VARIABLES: {
            for (auto* v = (const retro_variable*)data; v->key; v++) {
                // "Description; first|second|third": the first is the engine's own choice.
                std::string val = v->value ? v->value : ""; auto semi = val.find("; ");
                std::string choices = semi == std::string::npos ? val : val.substr(semi + 2);
                optionDefaults[v->key] = choices.substr(0, choices.find('|')); optionChoices[v->key] = choices;
            }
            return true;
        }
        case RETRO_ENVIRONMENT_GET_VARIABLE: {
            auto* v = (retro_variable*)data; if (!v->key) return false;
            auto it = options.find(v->key); if (it != options.end()) { v->value = it->second.c_str(); return true; }
            auto d = optionDefaults.find(v->key); if (d != optionDefaults.end()) { v->value = d->second.c_str(); return true; }
            v->value = nullptr; return false;
        }
        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: *(bool*)data = optionsChanged; optionsChanged = false; return true;
        case RETRO_ENVIRONMENT_SET_HW_RENDER: {
            auto* cb = (retro_hw_render_callback*)data;
            if (cb->context_type != RETRO_HW_CONTEXT_OPENGLES2 && cb->context_type != RETRO_HW_CONTEXT_OPENGLES3 && cb->context_type != RETRO_HW_CONTEXT_OPENGLES_VERSION) return false;
            if (cb->context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION && (cb->version_major > 3 || (cb->version_major == 3 && cb->version_minor > 0))) return false;
            cb->get_current_framebuffer = hw_fb; cb->get_proc_address = hw_proc; hw.cb = *cb; hw.on = true;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_PREFERRED_HW_RENDER: *(unsigned*)data = RETRO_HW_CONTEXT_OPENGLES3; return true;
        case RETRO_ENVIRONMENT_SET_HW_SHARED_CONTEXT: return true;
        case RETRO_ENVIRONMENT_SET_GEOMETRY: {
            auto* g = (retro_game_geometry*)data;
            av.geometry.base_width = g->base_width; av.geometry.base_height = g->base_height; av.geometry.aspect_ratio = g->aspect_ratio;
            av.geometry.max_width = std::max(av.geometry.max_width, g->max_width); av.geometry.max_height = std::max(av.geometry.max_height, g->max_height);
            return true;
        }
        case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO:
            av = *(retro_system_av_info*)data; srcRate = av.timing.sample_rate > 0 ? av.timing.sample_rate : 44100;
            if (hw.on && glReady) makeHwFbo(av.geometry.max_width, av.geometry.max_height);
            return true;
        case RETRO_ENVIRONMENT_SET_ROTATION: rotation = *(unsigned*)data & 3; return true;
        case RETRO_ENVIRONMENT_GET_LANGUAGE: *(unsigned*)data = RETRO_LANGUAGE_ENGLISH; return true;
        case RETRO_ENVIRONMENT_GET_RUMBLE_INTERFACE: ((retro_rumble_interface*)data)->set_rumble_state = rumble_cb; return true;
        case RETRO_ENVIRONMENT_GET_SENSOR_INTERFACE: ((retro_sensor_interface*)data)->set_sensor_state = sensor_state; ((retro_sensor_interface*)data)->get_sensor_input = sensor_input; return true;
        case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS: return true;
        case RETRO_ENVIRONMENT_GET_INPUT_DEVICE_CAPABILITIES:
            *(uint64_t*)data = (1 << RETRO_DEVICE_JOYPAD) | (1 << RETRO_DEVICE_ANALOG) | (1 << RETRO_DEVICE_KEYBOARD) | (1 << RETRO_DEVICE_POINTER) | (1 << RETRO_DEVICE_MOUSE) | (1 << RETRO_DEVICE_LIGHTGUN); return true;
        case RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE: *(int*)data = discardAudio ? 1 : 3; return true;
        case RETRO_ENVIRONMENT_GET_FASTFORWARDING: *(bool*)data = speed > 1; return true;
        case RETRO_ENVIRONMENT_GET_TARGET_REFRESH_RATE: *(float*)data = (float)displayHz; return true;
        case RETRO_ENVIRONMENT_SET_KEYBOARD_CALLBACK: keyboardCb = ((retro_keyboard_callback*)data)->callback; return true;
        case RETRO_ENVIRONMENT_SET_AUDIO_CALLBACK: audioCb = *(retro_audio_callback*)data; return true;
        case RETRO_ENVIRONMENT_SET_FRAME_TIME_CALLBACK: frameTimeCb = *(retro_frame_time_callback*)data; return true;
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_INTERFACE: takeDisk(*(retro_disk_control_callback*)data); return true;
        case RETRO_ENVIRONMENT_GET_DISK_CONTROL_INTERFACE_VERSION: *(unsigned*)data = 1; return true;
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_EXT_INTERFACE: takeDisk(*(retro_disk_control_ext_callback*)data); return true;
        case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO: {
            portTypes.clear();
            for (auto* p = (const retro_controller_info*)data; p->types; p++) {
                std::vector<std::pair<std::string, unsigned>> t;
                for (unsigned i = 0; i < p->num_types; i++) t.emplace_back(p->types[i].desc ? p->types[i].desc : "", p->types[i].id);
                portTypes.push_back(std::move(t));
            }
            return true;
        }
        case RETRO_ENVIRONMENT_SET_MESSAGE: { auto* m = (const retro_message*)data; if (m->msg) post(m->msg); return true; }
        case RETRO_ENVIRONMENT_SET_MESSAGE_EXT: {
            // Progress bars and chatter aren't for the player; warnings are.
            auto* m = (const retro_message_ext*)data;
            if (m->msg && m->type != RETRO_MESSAGE_TYPE_PROGRESS && m->level >= RETRO_LOG_WARN && m->target != RETRO_MESSAGE_TARGET_LOG) post(m->msg);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_MESSAGE_INTERFACE_VERSION: *(unsigned*)data = 1; return true;
#ifdef ONE_HARNESS
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
            described.clear(); for (auto* d = (const retro_input_descriptor*)data; d->description; d++) if (d->port == 0) described += "  " + std::to_string(d->device & 255) + "/" + std::to_string(d->index) + "/" + std::to_string(d->id) + " " + d->description + "\n";
            return true;
#else
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS: return true;
#endif
        case RETRO_ENVIRONMENT_SET_MEMORY_MAPS: {
            auto* m = (const retro_memory_map*)data; memoryAt.clear(); memoryNames.clear();
            for (unsigned i = 0; i < m->num_descriptors; i++) { auto d = m->descriptors[i]; if (d.addrspace) { memoryNames.emplace_back(d.addrspace); d.addrspace = memoryNames.back().c_str(); } memoryAt.push_back(d); }
            return true;
        }
        case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME:
        case RETRO_ENVIRONMENT_SET_SUBSYSTEM_INFO: case RETRO_ENVIRONMENT_SET_SERIALIZATION_QUIRKS: case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL:
        case RETRO_ENVIRONMENT_SET_SUPPORT_ACHIEVEMENTS: case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY: case RETRO_ENVIRONMENT_SET_MINIMUM_AUDIO_LATENCY:
            return true;
        case RETRO_ENVIRONMENT_SHUTDOWN: ended = true; return true;
        case RETRO_ENVIRONMENT_GET_USERNAME: *(const char**)data = "Player"; return true;
        default: return false;
    }
}

void uploadSoftware(const void* data, unsigned w, unsigned h, size_t pitch) {
    if (w > texW || h > texH || !srcTex) {
        texW = std::max({w, texW, av.geometry.max_width}); texH = std::max({h, texH, av.geometry.max_height});
        if (!srcTex) glGenTextures(1, &srcTex);
        glBindTexture(GL_TEXTURE_2D, srcTex);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, (GLsizei)texW, (GLsizei)texH, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    }
    convert.resize((size_t)w * h);
    for (unsigned y = 0; y < h; y++) {
        const uint8_t* row = (const uint8_t*)data + y * pitch; uint32_t* o = convert.data() + (size_t)y * w;
        if (pixFmt == RETRO_PIXEL_FORMAT_XRGB8888) {
            const auto* p = (const uint32_t*)row;
            for (unsigned x = 0; x < w; x++) { uint32_t c = p[x]; o[x] = 0xFF000000u | ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF); }
        } else if (pixFmt == RETRO_PIXEL_FORMAT_RGB565) {
            const auto* p = (const uint16_t*)row;
            for (unsigned x = 0; x < w; x++) { uint32_t c = p[x], r = c >> 11, g = (c >> 5) & 63, b = c & 31; o[x] = 0xFF000000u | (((b << 3) | (b >> 2)) << 16) | (((g << 2) | (g >> 4)) << 8) | ((r << 3) | (r >> 2)); }
        } else {
            const auto* p = (const uint16_t*)row;
            for (unsigned x = 0; x < w; x++) { uint32_t c = p[x], r = (c >> 10) & 31, g = (c >> 5) & 31, b = c & 31; o[x] = 0xFF000000u | (((b << 3) | (b >> 2)) << 16) | (((g << 3) | (g >> 2)) << 8) | ((r << 3) | (r >> 2)); }
        }
    }
    glBindTexture(GL_TEXTURE_2D, srcTex);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 4); glPixelStorei(GL_UNPACK_ROW_LENGTH, 0); glPixelStorei(GL_UNPACK_SKIP_ROWS, 0); glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
    glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, (GLsizei)w, (GLsizei)h, GL_RGBA, GL_UNSIGNED_BYTE, convert.data());
    if (cast.on.load()) castFrame(convert.data(), w, h);
}

void video_cb(const void* data, unsigned w, unsigned h, size_t pitch) {
    if (!data || !w || !h) return;                // nothing new: the last picture stays
    frameW = w; frameH = h; haveFrame = freshFrame = true;
    frameFromHw = data == RETRO_HW_FRAME_BUFFER_VALID;
    if (!frameFromHw) uploadSoftware(data, w, h, pitch);
}

// ------------------------------------------------------------------ sound
void pushAudio(const int16_t* s, size_t frames) {
    if (discardAudio || speed > 1 || muted.load()) return;
    if (int dry = underruns.exchange(0); dry > 0 && framesRun > 120) cushion = std::min(cushion + 0.010, 0.120);
    // A correction too small to hear keeps the queue at its size, so sound never drifts away from the game or crackles.
    int64_t head = rHead.load(); double fill = (double)(head - rTail.load()), target = OUT_RATE * cushion;
    double adjust = std::clamp((target - fill) / target * 0.005, -0.005, 0.005);
    double rate = srcRate * pace * speed / OUT_RATE * (1.0 - adjust);
    for (size_t i = 0; i < frames; i++) {
        float l = s[i * 2] / 32768.0f, r = s[i * 2 + 1] / 32768.0f;
        while (resamplePos < 1.0) {
            float t = (float)resamplePos;
            if (head - rTail.load() < RING - 2) { size_t at = (size_t)(head % RING) * 2; ring[at] = prevL + (l - prevL) * t; ring[at + 1] = prevR + (r - prevR) * t; head++;
                if (clipTap.on.load()) clipTap.push(ring[at], ring[at + 1]);
                if (castTap.on.load()) castTap.push(ring[at], ring[at + 1]); }
            resamplePos += rate;
        }
        resamplePos -= 1.0; prevL = l; prevR = r;
    }
    rHead.store(head);
}
size_t audio_batch(const int16_t* d, size_t n) { if (n) soundSeen = true; pushAudio(d, n); return n; }
void audio_sample(int16_t l, int16_t r) { int16_t s[2] = {l, r}; pushAudio(s, 1); }

#ifndef ONE_HARNESS
AAudioStream* stream = nullptr;
aaudio_data_callback_result_t audioOut(AAudioStream*, void*, void* data, int32_t n) {
    auto* out = (float*)data; int64_t tail = rTail.load(), head = rHead.load();
    if (flushAudio.exchange(false)) tail = head;
    static float level = 0; float want = muted.load() ? 0.0f : volume.load();
    bool playing = tail < head;
    for (int32_t i = 0; i < n; i++) {
        level += (want - level) * 0.004f;          // fades in and out, so pausing never clicks
        if (tail < head) { size_t at = (size_t)(tail % RING) * 2; out[i * 2] = ring[at] * level; out[i * 2 + 1] = ring[at + 1] * level; tail++; }
        else { out[i * 2] = out[i * 2 + 1] = 0; if (playing && want > 0 && i > 0) { underruns++; playing = false; } }
    }
    rTail.store(tail);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}
bool openAudio() {
    AAudioStreamBuilder* b = nullptr; if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return false;
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_FLOAT); AAudioStreamBuilder_setChannelCount(b, 2); AAudioStreamBuilder_setSampleRate(b, OUT_RATE);
    AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY); AAudioStreamBuilder_setSharingMode(b, AAUDIO_SHARING_MODE_SHARED);
    AAudioStreamBuilder_setUsage(b, AAUDIO_USAGE_GAME); AAudioStreamBuilder_setContentType(b, AAUDIO_CONTENT_TYPE_MUSIC);
    AAudioStreamBuilder_setDataCallback(b, audioOut, nullptr);
    // Headphones pulled out, Bluetooth gone: reopened from the drawing thread, never from this callback.
    AAudioStreamBuilder_setErrorCallback(b, [](AAudioStream*, void*, aaudio_result_t) { audioBroken.store(true); }, nullptr);
    if (AAudioStreamBuilder_openStream(b, &stream) != AAUDIO_OK) stream = nullptr;
    else if (AAudioStream_requestStart(stream) != AAUDIO_OK) { AAudioStream_close(stream); stream = nullptr; }
    AAudioStreamBuilder_delete(b);
    return stream != nullptr;
}
void closeAudio() { if (stream) { AAudioStream_requestStop(stream); AAudioStream_close(stream); stream = nullptr; } }
#else
int64_t soundOut = 0; bool drawing = true;
bool openAudio() { return true; }
void closeAudio() {}
void drainAudio() { int64_t h = rHead.load(); if (flushAudio.exchange(false)) rTail.store(h); soundOut += h - rTail.load(); rTail.store(h); }
#endif

// Sound is wanted while the game is on screen. If it breaks or won't open it's tried again, waiting longer each time.
bool audioWanted = false, audioOpen = false; double audioClock = 0, audioNext = 0, audioWait = 0, audioSince = 0;
void tryAudio() {
    if (!audioWanted || audioOpen || audioClock < audioNext) return;
    if (openAudio()) { audioOpen = true; audioSince = audioClock; return; }
    audioWait = audioWait > 0 ? std::min(audioWait * 2, 10.0) : 1; audioNext = audioClock + audioWait;
}
void startAudio() { audioWanted = true; audioWait = audioNext = 0; tryAudio(); if (audioCb.set_state) audioCb.set_state(true); }
void stopAudio() { audioWanted = false; if (audioOpen) { closeAudio(); audioOpen = false; } audioBroken.store(false); }
void keepAudio(double dt) {
    audioClock += dt;
    if (audioBroken.exchange(false) && audioOpen) {
        closeAudio(); audioOpen = false;
        if (audioClock - audioSince > 2) audioWait = audioNext = 0;
        else { audioWait = audioWait > 0 ? std::min(audioWait * 2, 10.0) : 1; audioNext = audioClock + audioWait; }
    }
    tryAudio();
}

// ------------------------------------------------------------------ input, as engines ask for it
void input_poll() { mouseDx = mouseX.exchange(0); mouseDy = mouseY.exchange(0); }
int16_t input_state(unsigned port, unsigned device, unsigned index, unsigned id) {
    if (port > 3) return 0;
    switch (device & RETRO_DEVICE_MASK) {
        case RETRO_DEVICE_JOYPAD:
            return id == RETRO_DEVICE_ID_JOYPAD_MASK ? (int16_t)(buttons[port].load() & 0xFFFF) : (int16_t)((buttons[port].load() >> id) & 1);
        case RETRO_DEVICE_ANALOG:
            if (index == RETRO_DEVICE_INDEX_ANALOG_BUTTON) return ((buttons[port].load() >> id) & 1) ? 0x7FFF : 0;
            return index > 1 || id > 1 ? (int16_t)0 : axes[port][index * 2 + id].load();
        case RETRO_DEVICE_KEYBOARD: return id < KEYS && keyDown[id].load() ? 1 : 0;
        case RETRO_DEVICE_POINTER:
            if (port || index) return id == RETRO_DEVICE_ID_POINTER_COUNT && !port ? (pointerDown.load() ? 1 : 0) : 0;
            switch (id) { case RETRO_DEVICE_ID_POINTER_X: return (int16_t)pointerX.load(); case RETRO_DEVICE_ID_POINTER_Y: return (int16_t)pointerY.load();
                case RETRO_DEVICE_ID_POINTER_PRESSED: case RETRO_DEVICE_ID_POINTER_COUNT: return pointerDown.load() ? 1 : 0; default: return 0; }
        case RETRO_DEVICE_MOUSE:
            if (port) return 0;
            switch (id) { case RETRO_DEVICE_ID_MOUSE_X: return (int16_t)mouseDx; case RETRO_DEVICE_ID_MOUSE_Y: return (int16_t)mouseDy;
                case RETRO_DEVICE_ID_MOUSE_LEFT: return mouseButtons.load() & 1; case RETRO_DEVICE_ID_MOUSE_RIGHT: return (mouseButtons.load() >> 1) & 1; default: return 0; }
        case RETRO_DEVICE_LIGHTGUN:
            switch (id) { case RETRO_DEVICE_ID_LIGHTGUN_SCREEN_X: return (int16_t)pointerX.load(); case RETRO_DEVICE_ID_LIGHTGUN_SCREEN_Y: return (int16_t)pointerY.load();
                case RETRO_DEVICE_ID_LIGHTGUN_TRIGGER: return pointerDown.load() ? 1 : 0; case RETRO_DEVICE_ID_LIGHTGUN_START: return (buttons[port].load() >> RETRO_DEVICE_ID_JOYPAD_START) & 1; default: return 0; }
        default: return 0;
    }
}

// ------------------------------------------------------------------ drawing
picture::Source source() {
    picture::Source s; if (!haveFrame) return s;
    s.tex = frameFromHw ? hw.tex : srcTex; s.texW = (float)(frameFromHw ? hw.w : texW); s.texH = (float)(frameFromHw ? hw.h : texH);
    s.w = frameW; s.h = frameH; s.flip = frameFromHw && hw.cb.bottom_left_origin; s.turn = rotation;
    return s;
}
struct Other { int w = 1, h = 1; float glow = 0; std::vector<picture::Pane> panes; } other;
void draw() { screen.draw(source(), av.geometry.aspect_ratio, freshFrame); freshFrame = false; }

// ------------------------------------------------------------------ rewind
// Each step keeps only what changed since the one before, as runs: [words to skip][words that changed][their XOR]...
// Comparing is one pass over memory, so even a PlayStation's four megabytes take about a millisecond.
struct Rewind {
    bool on = false; size_t cap = 96u << 20, bytes = 0; int every = 2, count = 0;
    std::deque<std::vector<uint32_t>> steps; std::vector<uint8_t> last, now; std::vector<uint32_t> work;
} rw;
void clearRewind() { rw.steps.clear(); rw.last.clear(); rw.last.shrink_to_fit(); rw.bytes = 0; rw.count = 0; }

void pack(const uint8_t* a, const uint8_t* b, size_t n, std::vector<uint32_t>& out) {
    out.clear(); const size_t words = n / 8; const auto* x = (const uint64_t*)a; const auto* y = (const uint64_t*)b; size_t i = 0, from = 0;
    while (i < words) {
        while (i < words && x[i] == y[i]) i++;
        if (i == words) break;
        size_t start = i; while (i < words && x[i] != y[i]) i++;
        out.push_back((uint32_t)(start - from)); out.push_back((uint32_t)(i - start));
        size_t at = out.size(); out.resize(at + (i - start) * 2);
        auto* o = (uint8_t*)(out.data() + at); for (size_t k = start; k < i; k++) { uint64_t d = x[k] ^ y[k]; memcpy(o + (k - start) * 8, &d, 8); }
        from = i;
    }
    // The odd bytes at the end.
    uint32_t tail[2] = {0, 0}; for (size_t k = words * 8; k < n; k++) ((uint8_t*)tail)[k - words * 8] = a[k] ^ b[k];
    out.push_back(tail[0]); out.push_back(tail[1]);
}
void unpack(uint8_t* s, size_t n, const std::vector<uint32_t>& d) {
    size_t at = 0, end = d.size() - 2, pos = 0;
    while (at + 2 <= end) {
        size_t skip = d[at], run = d[at + 1]; at += 2; pos += skip;
        auto* w = (uint64_t*)s + pos; for (size_t k = 0; k < run; k++) { uint64_t v; memcpy(&v, d.data() + at + k * 2, 8); w[k] ^= v; }
        at += run * 2; pos += run;
    }
    const auto* t = (const uint8_t*)(d.data() + end); for (size_t k = n / 8 * 8; k < n; k++) s[k] ^= t[k - n / 8 * 8];
}

void rewindKeep() {
    if (!rw.on || !settled() || ++rw.count < rw.every) return;
    rw.count = 0;
    size_t n = core.serialize_size(); if (!n) return;
    // Bigger machines are kept a little less often.
    rw.every = n > 6u << 20 ? 8 : n > 1u << 20 ? 5 : n > 200u << 10 ? 3 : 2;
    rw.now.resize(n);
    if (!core.serialize(rw.now.data(), n)) return;
    if (rw.last.size() == n) {
        pack(rw.last.data(), rw.now.data(), n, rw.work);
        rw.steps.emplace_back(rw.work.begin(), rw.work.end()); rw.bytes += rw.work.size() * 4 + 64;
        while (rw.bytes > rw.cap && !rw.steps.empty()) { rw.bytes -= rw.steps.front().size() * 4 + 64; rw.steps.pop_front(); }
        rw.last.swap(rw.now);
    } else { rw.steps.clear(); rw.bytes = 0; rw.last.assign(rw.now.begin(), rw.now.end()); }
}
bool rewindStep() {
    if (rw.steps.empty() || rw.last.empty()) return false;
    std::vector<uint32_t> d = std::move(rw.steps.back()); rw.steps.pop_back(); rw.bytes -= d.size() * 4 + 64;
    unpack(rw.last.data(), rw.last.size(), d);
    if (!core.unserialize(rw.last.data(), rw.last.size())) { clearRewind(); return false; }
    return true;
}

// ------------------------------------------------------------------ cheats
// Most go to the engine. Some engines have none of their own, so those are written into the machine's memory every frame.
struct Poke { int kind = 1, size = 3, times = 1, bit = 0; bool big = false; uint32_t at = 0, value = 0, addValue = 0, addAt = 0; };
std::vector<Poke> pokes;
/** A place in the machine's main memory, counted through every piece the engine says is memory. */
uint8_t* ram(uint32_t at, size_t len) {
    bool any = false;
    for (auto& d : memoryAt) if ((d.flags & RETRO_MEMDESC_SYSTEM_RAM) && d.ptr && d.len) { any = true; if (at + len <= d.len) return (uint8_t*)d.ptr + d.offset + at; if (at < d.len) return nullptr; at -= (uint32_t)d.len; }
    if (any) return nullptr;
    auto* m = (uint8_t*)core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM); return m && at + len <= core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM) ? m + at : nullptr;
}
void applyPokes() {
    bool go = true;
    for (auto& p : pokes) {
        bool doit = go; go = true;
        const int bits = p.size <= 3 ? 1 << p.size : p.size == 4 ? 16 : 32; const size_t len = bits > 8 ? (size_t)bits / 8 : 1; const uint32_t mask = bits == 32 ? ~0u : (1u << bits) - 1;
        const int shift = bits < 8 ? p.bit & 7 : 0;
        uint32_t at = p.at, v = p.value;
        for (int i = 0; i < p.times; i++, at += p.addAt * (uint32_t)len, v += p.addValue) {
            uint8_t* m = ram(at, len); if (!m) continue;
            uint32_t was = 0; for (size_t k = 0; k < len; k++) was |= (uint32_t)m[p.big ? len - 1 - k : k] << (k * 8);
            uint32_t now = (was >> shift) & mask, set = now;
            switch (p.kind) {                       // the kinds the cheat lists use
                case 1: set = v; break; case 2: set = now + v; break; case 3: set = now - v; break;
                case 4: go = now == (v & mask); break; case 5: go = now != (v & mask); break; case 6: go = now < (v & mask); break; case 7: go = now > (v & mask); break; default: break;
            }
            if (p.kind > 3 || !doit || set == now) continue;
            was = (was & ~(mask << shift)) | ((set & mask) << shift);
            for (size_t k = 0; k < len; k++) m[p.big ? len - 1 - k : k] = (uint8_t)(was >> (k * 8));
        }
    }
}

void runOnce() { if (frameTimeCb.callback) frameTimeCb.callback(frameTimeCb.reference); if (audioCb.callback) audioCb.callback(); core.run(); }
void runFrame() {
    framesRun++;
    if (runAhead && !hw.on) {
        // One frame in the dark, remembered; the next one shown; then back. What you press shows a frame sooner.
        static std::vector<uint8_t> st;
        discardAudio = false; runOnce();
        size_t n = core.serialize_size();
        if (n) { st.resize(n); if (core.serialize(st.data(), n)) {
            discardAudio = true; runOnce(); discardAudio = false;
            if (!core.unserialize(st.data(), n)) { runAhead = false; LOGE("this engine can't step back, so quick response is off"); }
        } }
    } else runOnce();
    if (!pokes.empty()) applyPokes();
    trophies::frame();
}

template <typename T> bool sym(T& f, const char* name) { f = (T)dlsym(core.lib, name); if (!f) LOGE("missing %s", name); return f != nullptr; }

} // namespace

// ================================================================== what the app calls
namespace host {

bool open(const std::string& path, const std::string& sys, const std::string& save, const std::map<std::string, std::string>& opts, Opener op) {
    if (loaded) close();
    soundSeen = ended = false; missing.clear(); memoryAt.clear(); pokes.clear();
    systemDir = sys; saveDir = save; options = opts; opener = op;
    engineName = path.substr(path.find_last_of('/') + 1); if (auto a = engineName.find("libcore_"); a == 0) engineName = engineName.substr(8, engineName.size() - 11);
    core.lib = dlopen(path.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!core.lib) { LOGE("dlopen: %s", dlerror()); return false; }
    // Every engine carries a small shim that asks us for "/one/..." files, so games open where they are.
    if (auto set = (void (*)(Opener))dlsym(core.lib, "retro_one_vfs_set")) set(op); else LOGE("%s has no file shim", engineName.c_str());
    if (!(sym(core.init, "retro_init") && sym(core.deinit, "retro_deinit") && sym(core.set_environment, "retro_set_environment") && sym(core.set_video_refresh, "retro_set_video_refresh") &&
        sym(core.set_audio_sample, "retro_set_audio_sample") && sym(core.set_audio_sample_batch, "retro_set_audio_sample_batch") && sym(core.set_input_poll, "retro_set_input_poll") &&
        sym(core.set_input_state, "retro_set_input_state") && sym(core.get_system_info, "retro_get_system_info") && sym(core.get_system_av_info, "retro_get_system_av_info") &&
        sym(core.set_controller_port_device, "retro_set_controller_port_device") && sym(core.reset, "retro_reset") && sym(core.run, "retro_run") && sym(core.serialize_size, "retro_serialize_size") &&
        sym(core.serialize, "retro_serialize") && sym(core.unserialize, "retro_unserialize") && sym(core.load_game, "retro_load_game") && sym(core.unload_game, "retro_unload_game") &&
        sym(core.get_memory_data, "retro_get_memory_data") && sym(core.get_memory_size, "retro_get_memory_size") && sym(core.cheat_reset, "retro_cheat_reset") && sym(core.cheat_set, "retro_cheat_set"))) return false;
    core.set_environment(environment);
    core.set_video_refresh(video_cb); core.set_audio_sample(audio_sample); core.set_audio_sample_batch(audio_batch); core.set_input_poll(input_poll); core.set_input_state(input_state);
    core.init();
    loaded = true;
    return true;
}

void glInit() { screen.init(); srcTex = 0; texW = texH = 0; hw.fbo = 0; hw.w = hw.h = 0; glReady = true; }
void resize(int w, int h) { screen.viewW = w; screen.viewH = h; }

static bool readAll(const std::string& p) {
    int fd = !p.compare(0, 5, "/one/") && opener ? opener(p.c_str()) : ::open(p.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) return false;
    FILE* f = fdopen(fd, "rb"); if (!f) { ::close(fd); return false; }
    gameData.clear(); uint8_t buf[65536]; size_t r;
    while ((r = fread(buf, 1, sizeof buf, f)) > 0) gameData.insert(gameData.end(), buf, buf + r);
    bool ok = !ferror(f); fclose(f); return ok;
}

std::string load(const std::string& path) {
    if (!loaded) return "engine";
    gamePath = path;
    retro_system_info si{}; core.get_system_info(&si);
    retro_game_info gi{}; gi.path = gamePath.c_str();
    if (!si.need_fullpath) { if (!readAll(gamePath)) return "file"; gi.data = gameData.data(); gi.size = gameData.size(); }
    if (!core.load_game(&gi)) return "game";
    gameLoaded = true;
    core.get_system_av_info(&av); srcRate = av.timing.sample_rate > 0 ? av.timing.sample_rate : 44100;
    LOGI("%s %s: %ux%u at %.3f, sound %.0f", si.library_name, si.library_version, av.geometry.base_width, av.geometry.base_height, av.timing.fps, srcRate);
    for (unsigned p = 0; p < 4; p++) {
        unsigned dev = RETRO_DEVICE_JOYPAD;
        if (!wanted[p].empty() && p < portTypes.size()) for (auto& t : portTypes[p]) {
            std::string d = t.first; for (auto& ch : d) ch = (char)tolower(ch);
            if (d.find(wanted[p]) != std::string::npos) { dev = t.second; break; }
        }
        core.set_controller_port_device(p, dev);
    }
    if (hw.on) { makeHwFbo(std::max(av.geometry.max_width, 640u), std::max(av.geometry.max_height, 480u)); if (hw.cb.context_reset) hw.cb.context_reset(); }
    startAudio();
    lastTick = std::chrono::steady_clock::now(); acc = 0; framesRun = 0;
    return "";
}

void step(double dt) {
    if (guest.on) {
        keepAudio(dt); pace = 1; speed = 1; std::vector<int16_t> heard; bool got = false;
        { std::lock_guard<std::mutex> g(guest.lock); heard.swap(guest.sound); if (guest.fresh) { guest.fresh = false; guest.spare = guest.pic; got = true; frameW = guest.w; frameH = guest.h; rotation = guest.turn; av.geometry.aspect_ratio = guest.shape; } }
        if (!heard.empty()) pushAudio(heard.data(), heard.size() / 2);
        if (got) { video_cb(guest.spare.data(), frameW, frameH, frameW * 2); framesRun++; }
        draw(); return;
    }
    if (!gameLoaded) { draw(); return; }
    keepAudio(dt);
    const double real = dt; dt = std::min(dt, 0.25);
    if (!pendingState.empty()) {
        if (settled() && core.unserialize(pendingState.data(), pendingState.size())) { pendingState.clear(); pendingState.shrink_to_fit(); loadResult.store(1); dropQueuedAudio(); clearRewind(); trophies::jumped(); }
        else if (!paused && (pendingLeft -= real) <= 0) { pendingState.clear(); pendingState.shrink_to_fit(); loadResult.store(pendingEnd); }
    }
    if (!paused) {
        const double fps = av.timing.fps > 1 ? av.timing.fps : 60.0;
        // When the screen's rate is a whole number of times the game's (60, 90 no, 120 yes), the two are locked together:
        // each frame is up for exactly the same time, and the sound is stretched by the hair's breadth that takes.
        const double times = displayHz / fps; const int lock = speed == 1 && std::abs(times / std::round(times) - 1) < 0.0065 ? (int)std::round(times) : 0;
        int n = 0;
        if (rewinding) {
            pace = 1; rwAcc += dt * fps / rw.every * 1.0; int steps = std::min((int)rwAcc, 3); rwAcc -= steps; if (rwAcc > 3) rwAcc = 0;
            bool any = false; for (int i = 0; i < steps; i++) any |= rewindStep();
            if (any) { discardAudio = true; runOnce(); discardAudio = false; }
            acc = 0; refreshes = 0;
        } else if (lock > 0) {
            pace = times / lock; refreshes += std::max(1, (int)std::lround(dt * displayHz));
            n = refreshes / lock; refreshes %= lock; if (n > 3) n = 3;
            acc = 0; rwAcc = 0;
        } else {
            pace = 1; acc += dt * fps * speed; n = (int)acc;
            const int most = speed > 1 ? (int)std::ceil(speed * 3) : std::max(2, (int)std::ceil(fps / displayHz));
            if (n > most) { n = most; acc = 0; } else acc -= n;
            refreshes = 0; rwAcc = 0;
        }
        // At high speed only the last frame of each refresh is worth drawing round, but every one is kept for rewind.
        for (int i = 0; i < n; i++) { runFrame(); rewindKeep(); }
    }
#ifdef ONE_HARNESS
    if (drawing) draw();
    drainAudio();
#else
    draw();
#endif
}

void frame() {
    auto now = std::chrono::steady_clock::now(); double dt = std::chrono::duration<double>(now - lastTick).count(); lastTick = now;
    step(dt);
}

void setButtons(int p, int m) { if (p >= 0 && p < 4) buttons[p].store((uint32_t)m); }
void setAxis(int p, int a, int v) { if (p >= 0 && p < 4 && a >= 0 && a < 4) axes[p][a].store((int16_t)std::clamp(v, -32767, 32767)); }
void setPointer(float x, float y, bool down) {
    pointerX.store((int)(std::clamp(x, 0.0f, 1.0f) * 65534.0f) - 32767); pointerY.store((int)(std::clamp(y, 0.0f, 1.0f) * 65534.0f) - 32767); pointerDown.store(down);
}
void mouse(int dx, int dy, int b) { mouseX += dx; mouseY += dy; mouseButtons.store(b); }
void key(bool down, int k, int ch, int mods) { if (k > 0 && (unsigned)k < KEYS) keyDown[k].store(down); if (keyboardCb) keyboardCb(down, (unsigned)k, (uint32_t)ch, (uint16_t)mods); }
void releaseKeys() { for (unsigned k = 1; k < KEYS; k++) if (keyDown[k].exchange(false) && keyboardCb) keyboardCb(false, k, 0, 0); }

void setPaused(bool p) { paused = p; muted.store(p); if (!p) lastTick = std::chrono::steady_clock::now(); for (auto& s : shake) s.store(0); }
void setSpeed(float t) { float v = std::clamp(t, 0.1f, 16.0f); if (v != speed) { if (speed > 1 || v > 1) dropQueuedAudio(); speed = v; acc = 0; } }
void setRewinding(bool r) { bool now = r && rw.on; if (now != rewinding) dropQueuedAudio(); rewinding = now; rwAcc = 0; }
void setDisplayRate(double hz) { if (hz > 20 && hz < 400) displayHz = hz; }
void setDevice(int p, const std::string& n) { if (p >= 0 && p < 4) wanted[p] = n; }
void setOption(const std::string& k, const std::string& v) { auto& o = options[k]; if (o != v) { o = v; optionsChanged = true; } }
void background(bool away) { if (away) stopAudio(); else if (gameLoaded) startAudio(); }
void setVolume(float v) { volume.store(std::clamp(v, 0.0f, 1.0f)); }

void look(int style, int fit, float glow, float corner, float aspect, const float back[3]) {
    screen.look = std::clamp(style, 0, (int)picture::LOOKS - 1); screen.fit = fit; screen.glow = glow; screen.corner = corner; screen.aspect = aspect; memcpy(screen.back, back, sizeof screen.back);
}
void area(float l, float t, float r, float b, const std::vector<float>& p) {
    screen.area = {l, t, r, b}; screen.panes.clear();
    for (size_t i = 0; i + 8 <= p.size(); i += 8) screen.panes.push_back({p[i], p[i + 1], p[i + 2], p[i + 3], {p[i + 4], p[i + 5], p[i + 6], p[i + 7]}});
}
/** A second screen of the player's own: the phone, while the first is a television. */
void second(int w, int h, float glow, const std::vector<float>& p) { other = {w, h, glow, {}}; for (size_t i = 0; i + 8 <= p.size(); i += 8) other.panes.push_back({p[i], p[i + 1], p[i + 2], p[i + 3], {p[i + 4], p[i + 5], p[i + 6], p[i + 7]}}); }
void paintSecond() {
    if (other.panes.empty()) { glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, other.w, other.h); glDisable(GL_SCISSOR_TEST); glClearColor(0, 0, 0, 1); glClear(GL_COLOR_BUFFER_BIT); return; }
    // The same picture and style, laid out for that screen; what was shown on the first is kept, since touches are worked out by the app.
    auto shown = screen.shown; std::swap(screen.viewW, other.w); std::swap(screen.viewH, other.h); std::swap(screen.glow, other.glow); std::swap(screen.panes, other.panes);
    screen.draw(source(), av.geometry.aspect_ratio, false);
    std::swap(screen.viewW, other.w); std::swap(screen.viewH, other.h); std::swap(screen.glow, other.glow); std::swap(screen.panes, other.panes); screen.shown = shown;
}
int sensors() { return sensorsOn.load(); }
void sense(int id, float v) { if (id >= 0 && id < 7) sensed[id].store(v); }
std::vector<float> rects() { std::vector<float> o; for (auto& p : screen.shown) o.insert(o.end(), {p.at.l, p.at.t, p.at.r, p.at.b}); return o; }
void tune(bool rewind, int mb, bool ahead) { runAhead = ahead; rw.cap = (size_t)std::max(mb, 8) << 20; if (rw.on != rewind) { rw.on = rewind; clearRewind(); } }

void reset() {
    if (!gameLoaded) return;
    pendingState.clear(); pendingState.shrink_to_fit(); loadResult.store(0);
    core.reset(); clearRewind(); dropQueuedAudio(); trophies::restarted();
}

bool saveState(Bytes& out) { if (!gameLoaded || !settled() || ended) return false; size_t n = core.serialize_size(); if (!n) return false; out.resize(n); return core.serialize(out.data(), n); }

int loadState(const uint8_t* d, size_t n) {
    if (!gameLoaded) return -1;
    pendingState.clear(); pendingState.shrink_to_fit(); loadResult.store(0);
    // A frame first, so engines that clear their buffers when a game opens are fully up before the state goes in.
    if (!haveFrame) { discardAudio = true; runOnce(); discardAudio = false; }
    if (!d || !n) { loadResult.store(-1); return -1; } // nothing in it
    if (!settled()) { pendingState.assign(d, d + n); pendingLeft = PENDING_LIMIT; pendingEnd = -2; loadResult.store(2); return 2; }
    if (core.unserialize(d, n)) { clearRewind(); dropQueuedAudio(); loadResult.store(1); trophies::jumped(); return 1; }
    // Some 3D engines finish starting the game over the first few seconds: tried again each frame until then.
    if (!haveFrame || (hw.on && framesRun < 120)) { pendingState.assign(d, d + n); pendingLeft = haveFrame ? 4 : PENDING_LIMIT; pendingEnd = haveFrame ? -1 : -2; loadResult.store(2); return 2; }
    loadResult.store(-1); return -1;
}
int lastLoad() { return loadResult.load(); }

bool getMemory(unsigned id, Bytes& out) {
    if (!gameLoaded) return false;
    void* d = core.get_memory_data(id); size_t n = core.get_memory_size(id); if (!d || !n) return false;
    out.assign((uint8_t*)d, (uint8_t*)d + n); return true;
}
/**
 * Puts saved memory back. 1 in, 0 this game has none, -1 refused. An in-game save may be shorter than the memory: some
 * engines report their largest size until the game has run, then the real one. The rest is filled with 0xFF, as unwritten
 * cartridge memory reads. A clock has one fixed size and must be complete.
 */
int setMemory(unsigned id, const uint8_t* data, size_t len) {
    if (!gameLoaded) return 0;
    void* d = core.get_memory_data(id); size_t n = core.get_memory_size(id); if (!d || !n) return 0;
    if (!len) return -1;
    if (len < n) { if (id != RETRO_MEMORY_SAVE_RAM) return -1; memset(d, 0xFF, n); }
    memcpy(d, data, std::min(n, len)); return 1;
}

bool screenshot(std::vector<uint32_t>& out, unsigned& w, unsigned& h) {
    if (!haveFrame || !frameW) return false;
    w = frameW; h = frameH; std::vector<uint32_t> px((size_t)w * h);
    if (frameFromHw) {
        glBindFramebuffer(GL_FRAMEBUFFER, hw.fbo); glPixelStorei(GL_PACK_ALIGNMENT, 4); glPixelStorei(GL_PACK_ROW_LENGTH, 0); glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
        glReadPixels(0, 0, (GLsizei)w, (GLsizei)h, GL_RGBA, GL_UNSIGNED_BYTE, px.data());
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        if (hw.cb.bottom_left_origin) for (unsigned y = 0; y < h / 2; y++) std::swap_ranges(px.begin() + y * w, px.begin() + (y + 1) * w, px.begin() + (h - 1 - y) * w);
    } else { if (convert.size() < px.size()) return false; std::copy(convert.begin(), convert.begin() + (long)px.size(), px.begin()); }
    for (auto& c : px) c = 0xFF000000u | ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF);
    unsigned r = rotation & 3; if (!r) { out.swap(px); return true; }
    unsigned ow = (r & 1) ? h : w, oh = (r & 1) ? w : h; out.assign((size_t)ow * oh, 0);
    for (unsigned y = 0; y < h; y++) for (unsigned x = 0; x < w; x++) {
        unsigned nx = r == 1 ? y : r == 2 ? w - 1 - x : h - 1 - y, ny = r == 1 ? w - 1 - x : r == 2 ? h - 1 - y : x;
        out[(size_t)ny * ow + nx] = px[(size_t)y * w + x];
    }
    w = ow; h = oh; return true;
}

int discCount() { return haveDisk && disk.count ? (int)disk.count() : 0; }
int discIndex() { return haveDisk && disk.index ? (int)disk.index() : 0; }
/** Open the tray, swap, close it. True only when every step worked and the engine reports the disc asked for. */
bool setDisc(int i) {
    if (!haveDisk || !disk.eject || !disk.setIndex) return false;
    if (!(disk.ejected && disk.ejected()) && !disk.eject(true)) return false;
    bool swapped = disk.setIndex((unsigned)i), closed = disk.eject(false);
    return swapped && closed && (!disk.index || (int)disk.index() == i);
}
/** Set when the engine has stopped by itself, or shows a page about missing parts instead of the game. */
bool stopped() { return ended; }
std::string missingParts() { return missing; }
std::string message() { std::lock_guard<std::mutex> g(msgLock); if (messages.empty()) return ""; auto m = messages.front(); messages.pop_front(); return m; }
double fps() { return av.timing.fps; }
bool usesGpu() { return hw.on; }
float rewindSeconds() { return av.timing.fps > 1 ? (float)((double)rw.steps.size() * rw.every / av.timing.fps) : 0; }
void rumble(int p, float& strong, float& weak) { uint32_t v = p >= 0 && p < 4 ? shake[p].load() : 0; strong = (float)(v >> 16) / 65535.0f; weak = (float)(v & 0xFFFF) / 65535.0f; }

void close() {
    stopAudio(); trophies::stop(); clipTap.on = castTap.on = cast.on = false; guest.on = false;
    if (gameLoaded) { if (hw.on && hw.cb.context_destroy) hw.cb.context_destroy(); core.unload_game(); gameLoaded = false; }
    if (loaded) { core.deinit(); loaded = false; }
    pendingState.clear(); loadResult.store(0); clearRewind();
    haveFrame = false; frameW = frameH = 0; frameFromHw = false; hw = HW{}; rotation = 0; av = {}; framesRun = 0;
    keyboardCb = nullptr; audioCb = {}; frameTimeCb = {}; haveDisk = false; disk = Disk{}; portTypes.clear(); optionDefaults.clear(); optionChoices.clear(); optionsChanged = true;
    pixFmt = RETRO_PIXEL_FORMAT_0RGB1555; paused = rewinding = false; speed = 1; for (auto& s : shake) s.store(0);
}

/**
 * Turns on exactly these cheats. An engine's own go to it; the rest ("!kind,size,big,address,value,times,...") are written into
 * memory here. Several engines copy a code into a small buffer without looking, so theirs are handed over in short pieces.
 */
void cheats(const std::vector<std::string>& codes) {
    if (!gameLoaded) return;
    core.cheat_reset(); pokes.clear(); unsigned n = 0;
    const bool small = engineName == "snes9x" || engineName == "gpgx" || engineName == "pico" || engineName == "pce" || engineName == "fceumm" || engineName == "fuse";
    for (auto& c : codes) {
        if (c.empty()) continue;
        if (c[0] == '!') {
            Poke p; int big = 0; unsigned at = 0, v = 0, av_ = 0, aa = 0;
            if (sscanf(c.c_str(), "!%d,%d,%d,%u,%u,%d,%u,%u,%d", &p.kind, &p.size, &big, &at, &v, &p.times, &av_, &aa, &p.bit) >= 5) { p.big = big; p.at = at; p.value = v; p.addValue = av_; p.addAt = aa; p.size = std::clamp(p.size, 0, 5); p.times = std::clamp(p.times, 1, 4096); pokes.push_back(p); }
            continue;
        }
        if (engineName == "mupen" && c.size() > 1700) continue;    // more parts than it has room for
        if (!small) { core.cheat_set(n++, true, c.c_str()); continue; }
        std::string piece; size_t i = 0;
        while (i <= c.size()) {
            size_t e = c.find('+', i); if (e == std::string::npos) e = c.size();
            std::string part = c.substr(i, e - i); i = e + 1;
            if (part.empty() || part.size() > 200) continue;
            if (!piece.empty() && piece.size() + part.size() > 200) { core.cheat_set(n++, true, piece.c_str()); piece.clear(); }
            if (!piece.empty()) piece += '+';
            piece += part;
        }
        if (!piece.empty()) core.cheat_set(n++, true, piece.c_str());
    }
}

#ifdef ONE_HARNESS
/** One byte of the machine's main memory, or -1. */
int peek(uint32_t at) { auto* m = ram(at, 1); return m ? *m : -1; }
#endif

// ------------------------------------------------------------------ for a video clip
/** The picture's shape as it's seen, width over height. */
float shape() { return haveFrame && frameW ? screen.shape(source(), av.geometry.aspect_ratio) : 0; }
/** Draws the game alone, filling a place of its own (a video's frame). */
void paintClip(int w, int h) {
    auto shown = screen.shown; auto panes = std::move(screen.panes); auto area = screen.area; int vw = screen.viewW, vh = screen.viewH, fit = screen.fit; float glow = screen.glow, corner = screen.corner;
    screen.panes.clear(); screen.area = {0, 0, (float)w, (float)h}; screen.viewW = w; screen.viewH = h; screen.fit = picture::FILL; screen.glow = 0; screen.corner = 0;
    screen.draw(source(), av.geometry.aspect_ratio, false);
    screen.shown = shown; screen.panes = std::move(panes); screen.area = area; screen.viewW = vw; screen.viewH = vh; screen.fit = fit; screen.glow = glow; screen.corner = corner;
}
void clipSound(bool on) { clipTap.open(on); }
int takeClipSound(int16_t* out, int most) { return clipTap.on.load() ? clipTap.take(out, most) : 0; }

// ------------------------------------------------------------------ two phones
void castOn(bool on) { cast.whole = true; cast.on = on; castTap.open(on); }
/** Someone new is watching: the next picture is sent whole. */
void castWhole() { cast.whole = true; }
/**
 * The newest picture, if there's been one since the last time, ready to send: width, height (two bytes each), which way up,
 * whether it's whole, its shape (four bytes), then the dots squeezed. Called from the sending thread.
 */
bool takeCast(Bytes& out) {
    static std::vector<uint16_t> now, diff; unsigned w, h, turn; float shape; bool whole;
    {
        std::lock_guard<std::mutex> g(cast.lock); if (cast.made == cast.took || cast.now.empty()) return false;
        cast.took = cast.made; now = cast.now; w = cast.w; h = cast.h; turn = cast.turn; shape = cast.shape;
    }
    whole = cast.whole.exchange(false) || cast.sent.size() != now.size();
    if (whole) diff = now; else { diff.resize(now.size()); for (size_t i = 0; i < now.size(); i++) diff[i] = now[i] ^ cast.sent[i]; }
    uLongf n = compressBound((uLong)(diff.size() * 2)); out.resize(12 + n);
    out[0] = (uint8_t)w; out[1] = (uint8_t)(w >> 8); out[2] = (uint8_t)h; out[3] = (uint8_t)(h >> 8); out[4] = (uint8_t)turn; out[5] = whole; out[6] = out[7] = 0; memcpy(&out[8], &shape, 4);
    if (compress2(out.data() + 12, &n, (const Bytef*)diff.data(), (uLong)(diff.size() * 2), 1) != Z_OK) return false;
    out.resize(12 + n); cast.sent.swap(now); return true;
}
int takeCastSound(int16_t* out, int most) { return castTap.on.load() ? castTap.take(out, most) : 0; }

/** This phone shows a game that's running on another. */
void guestStart(double fps) {
    guest.on = true; av = {}; av.timing.fps = fps > 1 ? fps : 60; av.timing.sample_rate = srcRate = OUT_RATE; pixFmt = RETRO_PIXEL_FORMAT_RGB565; hw.on = false; framesRun = 0; cushion = 0.070;
    lastTick = std::chrono::steady_clock::now(); startAudio();
}
/** A picture from the other phone. False when it makes no sense, and the link should be dropped. */
bool guestPicture(const uint8_t* d, size_t n) {
    if (n < 12) return false;
    unsigned w = d[0] | d[1] << 8, h = d[2] | d[3] << 8; if (!w || !h || w > 1024 || h > 1024) return false;
    static std::vector<uint16_t> got; got.resize((size_t)w * h); uLongf len = (uLongf)(got.size() * 2);
    if (uncompress((Bytef*)got.data(), &len, d + 12, (uLong)(n - 12)) != Z_OK || len != got.size() * 2) return false;
    std::lock_guard<std::mutex> g(guest.lock);
    if (!d[5]) { if (guest.pic.size() != got.size()) return false; for (size_t i = 0; i < got.size(); i++) got[i] ^= guest.pic[i]; }
    guest.pic.swap(got); guest.w = w; guest.h = h; guest.turn = d[4] & 3; memcpy(&guest.shape, d + 8, 4); if (!(guest.shape > 0.1f && guest.shape < 10)) guest.shape = 0; guest.fresh = true; return true;
}
void guestSound(const int16_t* d, size_t frames) {
    std::lock_guard<std::mutex> g(guest.lock); if (guest.sound.size() > OUT_RATE) guest.sound.clear();   // half a second behind: catch up
    guest.sound.insert(guest.sound.end(), d, d + frames * 2);
}

// ------------------------------------------------------------------ for achievements
const std::vector<retro_memory_descriptor>& memoryMap() { return memoryAt; }
void* memoryData(unsigned id, size_t& n) { n = 0; if (!gameLoaded) return nullptr; n = core.get_memory_size(id); return core.get_memory_data(id); }
Opener fileOpener() { return opener; }

const std::map<std::string, std::string>& allOptions() { return optionChoices; }
std::string controllers() { std::string o; for (size_t p = 0; p < portTypes.size() && p < 3; p++) { o += "port " + std::to_string(p) + ":"; for (auto& t : portTypes[p]) o += " [" + t.first + "=" + std::to_string(t.second) + "]"; o += "\n"; }
#ifdef ONE_HARNESS
    o += described;
#endif
    return o; }
#ifdef ONE_HARNESS
int64_t soundFrames() { return soundOut; }
void setDrawing(bool on) { drawing = on; }
#else
int64_t soundFrames() { return rTail.load(); }
#endif
int64_t gameFrames() { return framesRun; }

} // namespace host
