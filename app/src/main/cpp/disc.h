// Reads the data on a squeezed disc image (.chd), a sector at a time, for telling what a disc is.
#pragma once
#include <cstdint>
#include <functional>
#include <memory>

namespace disc {
/** Gives up to n bytes from a place in the file; how many it really gave. */
using Reader = std::function<size_t(int64_t at, void* to, size_t n)>;
struct Image;
/** The disc, ready to read from its first track that holds data (or the last, -2, the largest, -3, or by number); null when it isn't one or has none. */
std::shared_ptr<Image> open(Reader read, int64_t size, int which = -1);
/** Where that track starts, in sectors from the beginning of the disc. */
int64_t start(Image& d);
/** The 2048 bytes of data in a sector, counted from the start of that track. */
bool sector(Image& d, int64_t lba, uint8_t* out);
}
