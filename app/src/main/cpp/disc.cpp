#include "disc.h"
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>
#include <libchdr/chd.h>

namespace disc {
struct Image {
    Reader read; int64_t size = 0, at = 0; core_file io{}; chd_file* chd = nullptr;
    uint32_t unit = 0, hunk = 0, hunks = 0; int64_t first = 0, count = 0;      // where the data track starts and how long it is, in units
    int64_t lead = 0;                                                          // sectors of the disc before it
    int offset = 0; bool raw = false;                                          // where a sector's data starts inside a unit
    std::vector<uint8_t> buf; int64_t held = -1;
    ~Image() { if (chd) chd_close(chd); }
};
namespace {
Image& of(core_file* f) { return *(Image*)f->argp; }
uint64_t ioSize(core_file* f) { return (uint64_t)of(f).size; }
size_t ioRead(void* to, size_t s, size_t n, core_file* f) { auto& d = of(f); size_t got = d.read(d.at, to, s * n); d.at += (int64_t)got; return s ? got / s : 0; }
int ioClose(core_file*) { return 0; }
int ioSeek(core_file* f, int64_t o, int w) { auto& d = of(f); int64_t p = w == SEEK_SET ? o : w == SEEK_CUR ? d.at + o : d.size + o; if (p < 0) return -1; d.at = p; return 0; }

/** Finds a track from the notes the image carries about them: the first with data (-1), the last (-2), the largest (-3), or by number. */
bool track(Image& d, int want) {
    char note[512]; int64_t start = 0, before = 0; bool found = false;
    for (uint32_t i = 0; i < 99; i++) {
        uint32_t len = 0; memset(note, 0, sizeof note);
        bool ok = false;
        for (uint32_t tag : {CDROM_TRACK_METADATA2_TAG, CDROM_TRACK_METADATA_TAG, GDROM_TRACK_METADATA_TAG}) if (chd_get_metadata(d.chd, tag, i, note, sizeof note - 1, &len, nullptr, nullptr) == CHDERR_NONE) { ok = true; break; }
        if (!ok) return found;
        int n = 0, frames = 0, gap = 0; char type[64] = "", sub[64] = "", gapType[64] = "";
        if (sscanf(note, "TRACK:%d TYPE:%63s SUBTYPE:%63s FRAMES:%d", &n, type, sub, &frames) < 4) return found;
        if (const char* p = strstr(note, "PREGAP:")) sscanf(p, "PREGAP:%d PGTYPE:%63s", &gap, gapType);
        const bool data = strcmp(type, "AUDIO") != 0;
        if (want == -1 ? data : want == -2 ? true : want == -3 ? frames > d.count : n == want) {
            // A gap whose own data is kept in the image comes before the first sector.
            int skip = gapType[0] == 'V' ? gap : 0; d.first = start + skip; d.count = frames - skip; d.lead = before + skip;
            std::string t = type; d.raw = t.find("RAW") != std::string::npos; d.offset = t == "MODE2" || t == "MODE2_FORM_MIX" ? 8 : 0;
            found = true; if (want == -1 || want > 0) return true;
        }
        start += (frames + 3) / 4 * 4; before += frames;                       // each track is filled up to a whole four sectors
    }
    return found;
}
}

std::shared_ptr<Image> open(Reader read, int64_t size, int which) {
    auto d = std::make_shared<Image>(); d->read = std::move(read); d->size = size; d->io = {d.get(), ioSize, ioRead, ioClose, ioSeek};
    if (chd_open_core_file(&d->io, CHD_OPEN_READ, nullptr, &d->chd) != CHDERR_NONE) { d->chd = nullptr; return nullptr; }
    auto* h = chd_get_header(d->chd); d->hunk = h->hunkbytes; d->hunks = h->totalhunks; d->unit = h->unitbytes ? h->unitbytes : 2448;
    if (d->hunk == 0 || d->hunk > 16u << 20 || d->unit > d->hunk) return nullptr;
    if (!track(*d, which)) {
        if (d->unit != 2048 || which > 1) return nullptr;                                   // a DVD: one long run of plain sectors
        d->count = (int64_t)(h->logicalbytes / 2048);
    }
    d->buf.resize(d->hunk);
    return d;
}

int64_t start(Image& d) { return d.lead; }

bool sector(Image& d, int64_t lba, uint8_t* out) {
    if (lba < 0 || lba >= d.count) return false;
    int64_t at = (d.first + lba) * d.unit; int64_t h = at / d.hunk; size_t in = (size_t)(at % d.hunk);
    if (h >= d.hunks || in + d.unit > d.hunk) return false;
    if (h != d.held) { d.held = -1; if (chd_read(d.chd, (uint32_t)h, d.buf.data()) != CHDERR_NONE) return false; d.held = h; }
    const uint8_t* s = d.buf.data() + in; int o = d.offset;
    if (d.raw) o = s[15] == 2 ? 24 : 16;                                       // a whole raw sector: its data follows its heading
    memcpy(out, s + o, 2048);
    return true;
}
}
