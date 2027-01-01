#include "trophies.h"
#include <fcntl.h>
#include <unistd.h>
#include <atomic>
#include <cstdio>
#include <cstring>
#include <strings.h>
#include <deque>
#include <map>
#include <memory>
#include <mutex>
#include "disc.h"
#include "host.h"
#include "libretro.h"
extern "C" {
#include "rc_client.h"
#include "rc_hash.h"
#include "src/libretro/rc_libretro.h"
}

namespace host { const std::vector<retro_memory_descriptor>& memoryMap(); }

namespace trophies {
namespace {
rc_client_t* client = nullptr; int console = 0; bool playing = false, held = false, mapped = false; int tries = 0;
std::string gameHash;
rc_libretro_memory_regions_t regions{};

struct Ask { rc_client_server_callback_t done; void* data; };
struct Answer { int number, status; std::string body; };
std::mutex lock; std::deque<std::string> asks, events; std::map<int, Ask> waiting; std::deque<Answer> answers; int numbers = 0;

void say(const std::string& s) { std::lock_guard<std::mutex> g(lock); if (events.size() < 60) events.push_back(s); }
std::string clean(const char* s) { std::string o = s ? s : ""; for (auto& c : o) if (c == '\t' || c == '\n' || c == '\r') c = ' '; return o; }

void map() {
    if (mapped) rc_libretro_memory_destroy(&regions);
    auto& m = host::memoryMap(); retro_memory_map all{m.data(), (unsigned)m.size()};
    mapped = rc_libretro_memory_init(&regions, m.empty() ? nullptr : &all, [](uint32_t id, rc_libretro_core_memory_info_t* i) { size_t n = 0; i->data = (uint8_t*)host::memoryData(id, n); i->size = i->data ? n : 0; }, (uint32_t)console) != 0;
}
uint32_t read(uint32_t at, uint8_t* to, uint32_t n, rc_client_t*) { return mapped ? rc_libretro_memory_read(&regions, at, to, n) : 0; }

void ask(const rc_api_request_t* r, rc_client_server_callback_t done, void* data, rc_client_t*) {
    std::lock_guard<std::mutex> g(lock); int n = ++numbers; waiting[n] = {done, data};
    asks.push_back(std::to_string(n) + "\n" + r->url + "\n" + (r->content_type ? r->content_type : "") + "\n" + (r->post_data ? r->post_data : ""));
}
void settle() {
    for (;;) {
        Answer a; Ask k{};
        {
            std::lock_guard<std::mutex> g(lock); if (answers.empty()) return;
            a = std::move(answers.front()); answers.pop_front(); auto i = waiting.find(a.number); if (i == waiting.end()) continue; k = i->second; waiting.erase(i);
        }
        rc_api_server_response_t r{}; r.body = a.body.c_str(); r.body_length = a.body.size(); r.http_status_code = a.status; k.done(&r, k.data);
    }
}

std::string line(const rc_client_achievement_t* a, bool open) {
    char pic[256] = ""; rc_client_achievement_get_image_url(a, open ? RC_CLIENT_ACHIEVEMENT_STATE_UNLOCKED : RC_CLIENT_ACHIEVEMENT_STATE_ACTIVE, pic, sizeof pic);
    return std::to_string(a->id) + "\t" + clean(a->title) + "\t" + clean(a->description) + "\t" + std::to_string(a->points) + "\t" + pic;
}
void happened(const rc_client_event_t* e, rc_client_t*) {
    switch (e->type) {
        case RC_CLIENT_EVENT_ACHIEVEMENT_TRIGGERED: say("won\t" + line(e->achievement, true)); break;
        case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_SHOW: case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_UPDATE:
            say("progress\t" + line(e->achievement, false) + "\t" + clean(e->achievement->measured_progress)); break;
        case RC_CLIENT_EVENT_GAME_COMPLETED: { auto* g = rc_client_get_game_info(client); say(std::string("all\t0\t") + clean(g ? g->title : "")); break; }
        case RC_CLIENT_EVENT_DISCONNECTED: say("offline"); break;
        case RC_CLIENT_EVENT_RECONNECTED: say("online"); break;
        case RC_CLIENT_EVENT_SERVER_ERROR: LOGE("achievements: %s", e->server_error && e->server_error->error_message ? e->server_error->error_message : "?"); break;
        default: break;
    }
}
void loaded(int result, const char* why, rc_client_t* c, void*) {
    if (result != RC_OK) { say(result == RC_NO_GAME_LOADED ? "none" : std::string("failed\t") + clean(why)); return; }
    rc_client_user_game_summary_t s{}; rc_client_get_user_game_summary(c, &s); auto* g = rc_client_get_game_info(c);
    playing = true;
    if (!s.num_promoted_achievements) { say("none"); return; }
    say("ready\t" + std::to_string(g ? g->id : 0) + "\t" + clean(g ? g->title : "") + "\t" + std::to_string(s.num_unlocked_achievements) + "\t" + std::to_string(s.num_promoted_achievements));
}
void signedIn(int result, const char* why, rc_client_t* c, void*) {
    if (result != RC_OK) { say((result == RC_INVALID_CREDENTIALS || result == RC_EXPIRED_TOKEN || result == RC_ACCESS_DENIED ? "signin\t" : "failed\t") + clean(why)); return; }
    rc_client_begin_load_game(c, gameHash.c_str(), loaded, nullptr);
}

// ------------------------------------------------------------------ reading game files, wherever they are
void* fileOpen(const char* path) { auto o = host::fileOpener(); int fd = !strncmp(path, "/one/", 5) && o ? o(path) : open(path, O_RDONLY | O_CLOEXEC); if (fd < 0) return nullptr; FILE* f = fdopen(fd, "rb"); if (!f) close(fd); return f; }
void fileSeek(void* f, int64_t o, int w) { fseeko((FILE*)f, (off_t)o, w); }
int64_t fileTell(void* f) { return ftello((FILE*)f); }
size_t fileRead(void* f, void* b, size_t n) { return fread(b, 1, n, (FILE*)f); }
void fileClose(void* f) { fclose((FILE*)f); }

// Squeezed discs go through our own reader; the rest through the library's.
rc_hash_cdreader_t plain{};
struct Track { bool ours; void* theirs = nullptr; std::shared_ptr<disc::Image> image; FILE* file = nullptr; };
bool squeezed(const char* p) { const char* e = strrchr(p, '.'); return e && !strcasecmp(e, ".chd"); }
void* trackOpen(const char* path, uint32_t track, const rc_hash_iterator_t* it) {
    if (!squeezed(path)) { void* t = plain.open_track_iterator ? plain.open_track_iterator(path, track, it) : plain.open_track(path, track); if (!t) return nullptr; auto* r = new Track{false}; r->theirs = t; return r; }
    auto* f = (FILE*)fileOpen(path); if (!f) return nullptr; fseeko(f, 0, SEEK_END); int64_t size = ftello(f);
    auto d = disc::open([f](int64_t at, void* to, size_t n) -> size_t { return fseeko(f, (off_t)at, SEEK_SET) ? 0 : fread(to, 1, n, f); }, size, (int32_t)track);
    if (!d) { fclose(f); return nullptr; }
    auto* r = new Track{true}; r->image = d; r->file = f; return r;
}
void* trackOpenPlain(const char* path, uint32_t track) { return trackOpen(path, track, nullptr); }
size_t trackRead(void* h, uint32_t sector, void* to, size_t want) {
    auto* t = (Track*)h; if (!t->ours) return plain.read_sector(t->theirs, sector, to, want);
    size_t got = 0; uint8_t b[2048]; int64_t lba = (int64_t)sector - disc::start(*t->image);
    while (got < want) { if (!disc::sector(*t->image, lba++, b)) break; size_t n = std::min(want - got, sizeof b); memcpy((uint8_t*)to + got, b, n); got += n; }
    return got;
}
void trackClose(void* h) { auto* t = (Track*)h; if (t->ours) { t->image.reset(); fclose(t->file); } else plain.close_track(t->theirs); delete t; }
uint32_t trackFirst(void* h) { auto* t = (Track*)h; return t->ours ? (uint32_t)disc::start(*t->image) : plain.first_track_sector(t->theirs); }
}

std::string hash(int system, const std::string& path) {
    rc_hash_iterator_t it; rc_hash_initialize_iterator(&it, path.c_str(), nullptr, 0);
    it.callbacks.filereader = {fileOpen, fileSeek, fileTell, fileRead, fileClose};
    rc_hash_get_default_cdreader(&plain); it.callbacks.cdreader = {trackOpenPlain, trackRead, trackClose, trackFirst, trackOpen};
    char h[33] = ""; bool ok = rc_hash_generate(h, (uint32_t)system, &it) != 0; rc_hash_destroy_iterator(&it);
    return ok ? h : "";
}

void start(const std::string& user, const std::string& token, const std::string& h, int system) {
    stop(); console = system; gameHash = h; tries = 0;
    client = rc_client_create(read, ask); if (!client) return;
    // Saves, rewind, slow motion and cheats are all here, so it's always their casual mode, never hardcore.
    rc_client_set_hardcore_enabled(client, 0); rc_client_set_event_handler(client, happened); rc_client_set_allow_background_memory_reads(client, 0);
    if (const char* h2 = getenv("ONE_RA_HOST")) rc_client_set_host(client, h2);
    map(); rc_client_begin_login_with_token(client, user.c_str(), token.c_str(), signedIn, nullptr);
}
void stop() {
    if (client) { rc_client_destroy(client); client = nullptr; }
    if (mapped) { rc_libretro_memory_destroy(&regions); mapped = false; }
    playing = held = false; std::lock_guard<std::mutex> g(lock); asks.clear(); events.clear(); waiting.clear(); answers.clear();
}
void frame() {
    if (!client) return;
    settle(); if (!client) return;
    // Some engines only have their memory once they've been going a little while.
    if (playing && (!mapped || !regions.total_size) && tries < 20) { tries++; map(); }
    if (held) rc_client_idle(client); else rc_client_do_frame(client);
}
void idle() { if (client) { settle(); if (client) rc_client_idle(client); } }
void jumped() { if (client && playing) rc_client_deserialize_progress_sized(client, nullptr, 0); }
void restarted() { if (client && playing) rc_client_reset(client); }
void hold(bool on) { if (held != on) { held = on; if (!on) jumped(); } }

std::string request() { std::lock_guard<std::mutex> g(lock); if (asks.empty()) return ""; auto s = std::move(asks.front()); asks.pop_front(); return s; }
void reply(int n, int status, const std::string& body) { std::lock_guard<std::mutex> g(lock); answers.push_back({n, status, body}); }
std::string event() { std::lock_guard<std::mutex> g(lock); if (events.empty()) return ""; auto s = std::move(events.front()); events.pop_front(); return s; }

std::string list() {
    if (!client || !playing) return "";
    auto* g = rc_client_get_game_info(client); if (!g) return "";
    char pic[256] = ""; rc_client_game_get_image_url(g, pic, sizeof pic); std::string o = clean(g->title) + "\t" + pic + "\n";
    auto* l = rc_client_create_achievement_list(client, RC_CLIENT_ACHIEVEMENT_CATEGORY_PROMOTED, RC_CLIENT_ACHIEVEMENT_LIST_GROUPING_LOCK_STATE); if (!l) return o;
    for (uint32_t b = 0; b < l->num_buckets; b++) for (uint32_t i = 0; i < l->buckets[b].num_achievements; i++) {
        auto* a = l->buckets[b].achievements[i]; bool won = a->unlocked != RC_CLIENT_ACHIEVEMENT_UNLOCKED_NONE;
        o += std::string(won ? "1\t" : a->state == RC_CLIENT_ACHIEVEMENT_STATE_DISABLED ? "2\t" : "0\t") + line(a, won) + "\t" + clean(a->measured_progress) + "\t" + std::to_string((int)a->measured_percent) + "\n";
    }
    rc_client_destroy_achievement_list(l); return o;
}
}
