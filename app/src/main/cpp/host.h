// The game host: what the app's Java side (jni.cpp) and the engine checks (tools/harness) both call.
#pragma once
#include <cstdint>
#include <map>
#include <string>
#include <vector>

#ifdef ONE_HARNESS
#include <cstdarg>
#include <cstdio>
extern bool harnessQuiet;
static inline void hostLog(int bad, const char* fmt, ...) { if (harnessQuiet && !bad) return; va_list a; va_start(a, fmt); fputs(bad ? "E " : "I ", stderr); vfprintf(stderr, fmt, a); va_end(a); size_t n = strlen(fmt); if (!n || fmt[n - 1] != '\n') fputc('\n', stderr); }
#define LOGI(...) hostLog(0, __VA_ARGS__)
#define LOGE(...) hostLog(1, __VA_ARGS__)
#else
#include <android/log.h>
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "OneHost", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "OneHost", __VA_ARGS__)
#endif

namespace host {
using Bytes = std::vector<uint8_t>;

/** Opens a game file the app knows as "/one/...": a new file descriptor each time, or -1. */
using Opener = int (*)(const char* path);

struct Rects { std::vector<float> at; };   // l, t, r, b for each piece of the picture on screen

bool open(const std::string& engine, const std::string& systemDir, const std::string& saveDir, const std::map<std::string, std::string>& options, Opener opener);
void glInit();
void resize(int w, int h);
/** An error word ("engine", "file", "game"), or empty when the game is running. */
std::string load(const std::string& path);
void frame();
void step(double dt);

void setButtons(int port, int mask);
void setAxis(int port, int axis, int value);
void setPointer(float x, float y, bool down);          // on the engine's whole picture, 0 to 1
void mouse(int dx, int dy, int buttons);
void key(bool down, int retroKey, int ch, int mods);
void releaseKeys();

void setPaused(bool p);
void setSpeed(float times);                             // 1 is the game's own; under 1 is slow motion
void setRewinding(bool r);
void setDisplayRate(double hz);
void setDevice(int port, const std::string& name);
void setOption(const std::string& key, const std::string& value);
void background(bool away);
void setVolume(float v);

void look(int style, int fit, float glow, float corner, float aspect, const float back[3]);
void area(float l, float t, float r, float b, const std::vector<float>& panes);
void second(int w, int h, float glow, const std::vector<float>& panes);   // the phone's own screen while the game is on a television
void paintSecond();                                     // with that screen's surface current
std::vector<float> rects();
int sensors();                                          // which of the phone's sensors the game wants: 1 leaning, 2 turning, 4 light
void sense(int id, float value);
void tune(bool rewind, int rewindMb, bool runAhead);

void reset();
bool saveState(Bytes& out);
int loadState(const uint8_t* data, size_t n);
int lastLoad();
bool getMemory(unsigned id, Bytes& out);
int setMemory(unsigned id, const uint8_t* data, size_t n);
bool screenshot(std::vector<uint32_t>& out, unsigned& w, unsigned& h);
int discCount();
int discIndex();
bool setDisc(int i);
std::string message();
bool stopped();
std::string missingParts();
double fps();
bool usesGpu();
float rewindSeconds();
void rumble(int port, float& strong, float& weak);
void close();

/** Turns on exactly these cheats, and any others off. */
void cheats(const std::vector<std::string>& codes);
#ifdef ONE_HARNESS
int peek(uint32_t at);
#endif

// A video clip of the game: its shape, a frame of it, and what's heard (stereo, 48,000 a second).
float shape();
void paintClip(int w, int h);
void clipSound(bool on);
int takeClipSound(int16_t* out, int most);

// Two phones. The one with the game:
void castOn(bool on);
void castWhole();
bool takeCast(Bytes& out);
int takeCastSound(int16_t* out, int most);
// and the one that joins it:
void guestStart(double fps);
bool guestPicture(const uint8_t* data, size_t n);
void guestSound(const int16_t* data, size_t frames);

// For achievements (trophies.cpp).
void* memoryData(unsigned id, size_t& n);
Opener fileOpener();

// For the checks.
const std::map<std::string, std::string>& allOptions();
std::string controllers();
int64_t soundFrames();
int64_t gameFrames();
void setDrawing(bool on);   // checks only
}
