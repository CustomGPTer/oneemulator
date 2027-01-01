// Between the app and the game host. Everything except the input setters is called on the game screen's drawing thread.
#include <jni.h>
#include <pthread.h>
#include <algorithm>
#include <cstring>
#include "host.h"
#include "disc.h"
#include "trophies.h"

namespace {
JavaVM* vm = nullptr; jclass vfs = nullptr; jmethodID vfsOpen = nullptr; pthread_key_t leave;

/** Java text as ordinary UTF-8. (GetStringUTFChars writes emoji its own way, which matches no file name.) */
std::string jstr(JNIEnv* e, jstring s) {
    if (!s) return "";
    jsize n = e->GetStringLength(s); std::vector<jchar> u((size_t)n + 1); e->GetStringRegion(s, 0, n, u.data()); std::string r;
    for (jsize i = 0; i < n; i++) {
        uint32_t c = u[(size_t)i];
        if (c >= 0xD800 && c < 0xDC00 && i + 1 < n && u[(size_t)i + 1] >= 0xDC00 && u[(size_t)i + 1] < 0xE000) c = 0x10000 + ((c - 0xD800) << 10) + (u[(size_t)++i] - 0xDC00);
        if (c < 0x80) r += (char)c;
        else if (c < 0x800) { r += (char)(0xC0 | c >> 6); r += (char)(0x80 | (c & 63)); }
        else if (c < 0x10000) { r += (char)(0xE0 | c >> 12); r += (char)(0x80 | (c >> 6 & 63)); r += (char)(0x80 | (c & 63)); }
        else { r += (char)(0xF0 | c >> 18); r += (char)(0x80 | (c >> 12 & 63)); r += (char)(0x80 | (c >> 6 & 63)); r += (char)(0x80 | (c & 63)); }
    }
    return r;
}
/** Text from an engine as Java text, whatever bytes are in it (anything that isn't UTF-8 becomes a question mark). */
jstring text(JNIEnv* e, const std::string& s) {
    std::vector<jchar> u;
    for (size_t i = 0; i < s.size();) {
        auto b = (uint8_t)s[i]; int more = b < 0x80 ? 0 : (b >> 5) == 6 ? 1 : (b >> 4) == 14 ? 2 : (b >> 3) == 30 ? 3 : -1;
        uint32_t c = more == 1 ? b & 31 : more == 2 ? b & 15 : more == 3 ? b & 7 : b; bool good = more >= 0 && i + (size_t)more < s.size();
        for (int k = 1; good && k <= more; k++) { auto x = (uint8_t)s[i + (size_t)k]; if ((x & 0xC0) != 0x80) good = false; c = c << 6 | (x & 63); }
        if (!good) { u.push_back('?'); i++; continue; }
        i += (size_t)more + 1;
        if (c >= 0x10000) { c -= 0x10000; u.push_back((jchar)(0xD800 + (c >> 10))); u.push_back((jchar)(0xDC00 + (c & 0x3FF))); } else u.push_back((jchar)c);
    }
    return e->NewString(u.data(), (jsize)u.size());
}
jbyteArray bytes(JNIEnv* e, const host::Bytes& v) { jbyteArray a = e->NewByteArray((jsize)v.size()); if (a) e->SetByteArrayRegion(a, 0, (jsize)v.size(), (const jbyte*)v.data()); return a; }
host::Bytes vec(JNIEnv* e, jbyteArray a) { host::Bytes v((size_t)e->GetArrayLength(a)); e->GetByteArrayRegion(a, 0, (jsize)v.size(), (jbyte*)v.data()); return v; }
std::vector<float> floats(JNIEnv* e, jfloatArray a) { std::vector<float> v; if (!a) return v; v.resize((size_t)e->GetArrayLength(a)); e->GetFloatArrayRegion(a, 0, (jsize)v.size(), v.data()); return v; }

/** An engine wants a file of the game's folder. Engines read from threads of their own too, so any thread may call. */
int ask(const char* path) {
    JNIEnv* e = nullptr;
    if (vm->GetEnv((void**)&e, JNI_VERSION_1_6) != JNI_OK) { if (vm->AttachCurrentThread(&e, nullptr) != JNI_OK) return -1; pthread_setspecific(leave, vm); }
    jstring p = text(e, path); int fd = e->CallStaticIntMethod(vfs, vfsOpen, p);
    if (e->ExceptionCheck()) { e->ExceptionClear(); fd = -1; }
    e->DeleteLocalRef(p);
    return fd;
}
}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* v, void*) {
    vm = v; JNIEnv* e; if (v->GetEnv((void**)&e, JNI_VERSION_1_6) != JNI_OK) return -1;
    pthread_key_create(&leave, [](void* x) { ((JavaVM*)x)->DetachCurrentThread(); });
    jclass c = e->FindClass("uk/jj/oneemulator/emu/Vfs"); if (!c) return -1;
    vfs = (jclass)e->NewGlobalRef(c); vfsOpen = e->GetStaticMethodID(vfs, "open", "(Ljava/lang/String;)I");
    return vfsOpen ? JNI_VERSION_1_6 : -1;
}

#define FN(ret, name) extern "C" JNIEXPORT ret JNICALL Java_uk_jj_oneemulator_emu_Native_##name
FN(jboolean, open)(JNIEnv* e, jclass, jstring engine, jstring sys, jstring save, jobjectArray keys, jobjectArray vals) {
    std::map<std::string, std::string> o;
    for (jsize i = 0; i < e->GetArrayLength(keys); i++) o[jstr(e, (jstring)e->GetObjectArrayElement(keys, i))] = jstr(e, (jstring)e->GetObjectArrayElement(vals, i));
    return host::open(jstr(e, engine), jstr(e, sys), jstr(e, save), o, ask);
}
FN(void, glInit)(JNIEnv*, jclass) { host::glInit(); }
FN(void, resize)(JNIEnv*, jclass, jint w, jint h) { host::resize(w, h); }
FN(jstring, load)(JNIEnv* e, jclass, jstring p) { auto r = host::load(jstr(e, p)); return r.empty() ? nullptr : text(e, r); }
FN(void, frame)(JNIEnv*, jclass) { host::frame(); }
FN(void, setButtons)(JNIEnv*, jclass, jint p, jint m) { host::setButtons(p, m); }
FN(void, setAxis)(JNIEnv*, jclass, jint p, jint a, jint v) { host::setAxis(p, a, v); }
FN(void, setPointer)(JNIEnv*, jclass, jfloat x, jfloat y, jboolean d) { host::setPointer(x, y, d); }
FN(void, mouse)(JNIEnv*, jclass, jint x, jint y, jint b) { host::mouse(x, y, b); }
FN(void, key)(JNIEnv*, jclass, jboolean d, jint k, jint c, jint m) { host::key(d, k, c, m); }
FN(void, releaseKeys)(JNIEnv*, jclass) { host::releaseKeys(); }
FN(void, setPaused)(JNIEnv*, jclass, jboolean p) { host::setPaused(p); }
FN(void, setSpeed)(JNIEnv*, jclass, jfloat s) { host::setSpeed(s); }
FN(void, setRewinding)(JNIEnv*, jclass, jboolean r) { host::setRewinding(r); }
FN(void, setDisplayRate)(JNIEnv*, jclass, jfloat hz) { host::setDisplayRate(hz); }
FN(void, setDevice)(JNIEnv* e, jclass, jint p, jstring n) { host::setDevice(p, jstr(e, n)); }
FN(void, setOption)(JNIEnv* e, jclass, jstring k, jstring v) { host::setOption(jstr(e, k), jstr(e, v)); }
FN(void, background)(JNIEnv*, jclass, jboolean a) { host::background(a); }
FN(void, setVolume)(JNIEnv*, jclass, jfloat v) { host::setVolume(v); }
FN(void, look)(JNIEnv*, jclass, jint l, jint f, jfloat g, jfloat c, jfloat a, jint back) {
    float b[3] = {(float)(back >> 16 & 255) / 255, (float)(back >> 8 & 255) / 255, (float)(back & 255) / 255}; host::look(l, f, g, c, a, b);
}
FN(void, area)(JNIEnv* e, jclass, jfloat l, jfloat t, jfloat r, jfloat b, jfloatArray panes) { host::area(l, t, r, b, floats(e, panes)); }
FN(void, second)(JNIEnv* e, jclass, jint w, jint h, jfloat g, jfloatArray panes) { host::second(w, h, g, floats(e, panes)); }
FN(void, paintSecond)(JNIEnv*, jclass) { host::paintSecond(); }
FN(jint, sensors)(JNIEnv*, jclass) { return host::sensors(); }
FN(void, sense)(JNIEnv*, jclass, jint i, jfloat v) { host::sense(i, v); }
FN(jfloatArray, rects)(JNIEnv* e, jclass) { auto v = host::rects(); jfloatArray a = e->NewFloatArray((jsize)v.size()); e->SetFloatArrayRegion(a, 0, (jsize)v.size(), v.data()); return a; }
FN(void, tune)(JNIEnv*, jclass, jboolean r, jint mb, jboolean a) { host::tune(r, mb, a); }
FN(void, reset)(JNIEnv*, jclass) { host::reset(); }
FN(jbyteArray, saveState)(JNIEnv* e, jclass) { host::Bytes v; return host::saveState(v) ? bytes(e, v) : nullptr; }
FN(jint, loadState)(JNIEnv* e, jclass, jbyteArray a) { if (!a) return -1; auto v = vec(e, a); return host::loadState(v.data(), v.size()); }
FN(jint, lastLoad)(JNIEnv*, jclass) { return host::lastLoad(); }
FN(jbyteArray, getMemory)(JNIEnv* e, jclass, jint id) { host::Bytes v; return host::getMemory((unsigned)id, v) ? bytes(e, v) : nullptr; }
FN(jint, setMemory)(JNIEnv* e, jclass, jint id, jbyteArray a) { if (!a) return 0; auto v = vec(e, a); return host::setMemory((unsigned)id, v.data(), v.size()); }
FN(jintArray, screenshot)(JNIEnv* e, jclass) {
    std::vector<uint32_t> px; unsigned w = 0, h = 0; if (!host::screenshot(px, w, h)) return nullptr;
    px.push_back(w); px.push_back(h); jintArray a = e->NewIntArray((jsize)px.size()); if (a) e->SetIntArrayRegion(a, 0, (jsize)px.size(), (const jint*)px.data()); return a;
}
FN(jint, discCount)(JNIEnv*, jclass) { return host::discCount(); }
FN(jint, discIndex)(JNIEnv*, jclass) { return host::discIndex(); }
FN(jboolean, setDisc)(JNIEnv*, jclass, jint i) { return host::setDisc(i); }
FN(jfloat, fps)(JNIEnv*, jclass) { return (jfloat)host::fps(); }
FN(jlong, gameFrames)(JNIEnv*, jclass) { return host::gameFrames(); }
FN(jfloat, rewindSeconds)(JNIEnv*, jclass) { return host::rewindSeconds(); }
FN(jint, rumble)(JNIEnv*, jclass, jint p) { float s, w; host::rumble(p, s, w); return (jint)(s * 255) << 8 | (jint)(w * 255); }
FN(jstring, message)(JNIEnv* e, jclass) { auto m = host::message(); return m.empty() ? nullptr : text(e, m); }
FN(jboolean, stopped)(JNIEnv*, jclass) { return host::stopped(); }
FN(jstring, missingParts)(JNIEnv* e, jclass) { auto m = host::missingParts(); return m.empty() ? nullptr : text(e, m); }
FN(void, close)(JNIEnv*, jclass) { host::close(); }

FN(void, cheats)(JNIEnv* e, jclass, jobjectArray codes) { std::vector<std::string> v; for (jsize i = 0; i < e->GetArrayLength(codes); i++) { auto s = (jstring)e->GetObjectArrayElement(codes, i); v.push_back(jstr(e, s)); e->DeleteLocalRef(s); } host::cheats(v); }
FN(jfloat, shape)(JNIEnv*, jclass) { return host::shape(); }
FN(void, paintClip)(JNIEnv*, jclass, jint w, jint h) { host::paintClip(w, h); }
FN(void, clipSound)(JNIEnv*, jclass, jboolean on) { host::clipSound(on); }
FN(jint, takeClipSound)(JNIEnv* e, jclass, jshortArray a) { static int16_t b[9600]; int n = host::takeClipSound(b, std::min(4800, (int)e->GetArrayLength(a) / 2)); if (n > 0) e->SetShortArrayRegion(a, 0, n * 2, b); return n; }

FN(void, castOn)(JNIEnv*, jclass, jboolean on) { host::castOn(on); }
FN(void, castWhole)(JNIEnv*, jclass) { host::castWhole(); }
FN(jbyteArray, takeCast)(JNIEnv* e, jclass) { host::Bytes v; return host::takeCast(v) ? bytes(e, v) : nullptr; }
FN(jbyteArray, takeCastSound)(JNIEnv* e, jclass) { static int16_t b[9600]; int n = host::takeCastSound(b, 4800); if (n <= 0) return nullptr; jbyteArray a = e->NewByteArray(n * 4); if (a) e->SetByteArrayRegion(a, 0, n * 4, (const jbyte*)b); return a; }
FN(void, guestStart)(JNIEnv*, jclass, jfloat fps) { host::guestStart(fps); }
FN(jboolean, guestPicture)(JNIEnv* e, jclass, jbyteArray a) { auto v = vec(e, a); return host::guestPicture(v.data(), v.size()); }
FN(void, guestSound)(JNIEnv* e, jclass, jbyteArray a) { auto v = vec(e, a); host::guestSound((const int16_t*)v.data(), v.size() / 4); }

FN(jstring, trophyHash)(JNIEnv* e, jclass, jint c, jstring p) { return text(e, trophies::hash(c, jstr(e, p))); }
FN(void, trophyStart)(JNIEnv* e, jclass, jstring u, jstring t, jstring h, jint c) { trophies::start(jstr(e, u), jstr(e, t), jstr(e, h), c); }
FN(void, trophyStop)(JNIEnv*, jclass) { trophies::stop(); }
FN(void, trophyIdle)(JNIEnv*, jclass) { trophies::idle(); }
FN(void, trophyHold)(JNIEnv*, jclass, jboolean on) { trophies::hold(on); }
FN(jstring, trophyRequest)(JNIEnv* e, jclass) { auto s = trophies::request(); return s.empty() ? nullptr : text(e, s); }
FN(void, trophyReply)(JNIEnv* e, jclass, jint n, jint status, jbyteArray body) { std::string s; if (body) { auto v = vec(e, body); s.assign(v.begin(), v.end()); } trophies::reply(n, status, s); }
FN(jstring, trophyEvent)(JNIEnv* e, jclass) { auto s = trophies::event(); return s.empty() ? nullptr : text(e, s); }
FN(jstring, trophyList)(JNIEnv* e, jclass) { return text(e, trophies::list()); }

// ---------------------------------------------------------------------- squeezed discs (library/Disc.kt)
extern "C" JNIEXPORT jlong JNICALL Java_uk_jj_oneemulator_library_Chd_open(JNIEnv* e, jclass, jobject file, jlong size) {
    // Every read goes back to the app's own file, wherever that is: the phone, a picked folder or the network.
    struct File { jobject at; jmethodID read; ~File() { JNIEnv* x = nullptr; if (vm->GetEnv((void**)&x, JNI_VERSION_1_6) == JNI_OK) x->DeleteGlobalRef(at); } };
    auto f = std::make_shared<File>(); f->read = e->GetMethodID(e->GetObjectClass(file), "read", "(JI)[B"); if (!f->read) { e->ExceptionClear(); return 0; }
    f->at = e->NewGlobalRef(file);
    auto d = disc::open([f](int64_t at, void* to, size_t n) -> size_t {
        JNIEnv* x = nullptr; if (vm->GetEnv((void**)&x, JNI_VERSION_1_6) != JNI_OK || n > 64u << 20) return 0;
        auto b = (jbyteArray)x->CallObjectMethod(f->at, f->read, (jlong)at, (jint)n); if (x->ExceptionCheck()) { x->ExceptionClear(); return 0; } if (!b) return 0;
        auto got = (size_t)x->GetArrayLength(b); if (got > n) got = n; x->GetByteArrayRegion(b, 0, (jsize)got, (jbyte*)to); x->DeleteLocalRef(b); return got;
    }, size);
    return d ? (jlong)new std::shared_ptr<disc::Image>(d) : 0;
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_uk_jj_oneemulator_library_Chd_sector(JNIEnv* e, jclass, jlong h, jlong lba) {
    uint8_t b[2048]; if (!h || !disc::sector(**(std::shared_ptr<disc::Image>*)h, lba, b)) return nullptr;
    jbyteArray a = e->NewByteArray(2048); if (a) e->SetByteArrayRegion(a, 0, 2048, (const jbyte*)b); return a;
}
extern "C" JNIEXPORT void JNICALL Java_uk_jj_oneemulator_library_Chd_close(JNIEnv*, jclass, jlong h) { delete (std::shared_ptr<disc::Image>*)h; }
