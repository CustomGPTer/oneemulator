// Shows the first sectors of a squeezed disc image, read as the app reads them (cpp/disc.cpp). Build it with that file and cpp/chd, and zlib.
#include "disc.h"
#include <cstdio>
#include <cstring>
int main(int c, char** v) { for (int i = 1; i < c; i++) { FILE* f = fopen(v[i], "rb"); fseek(f, 0, SEEK_END); long n = ftell(f); long total = 0; int reads = 0;
  auto d = disc::open([&](int64_t at, void* to, size_t k) { fseek(f, at, SEEK_SET); size_t g = fread(to, 1, k, f); total += g; reads++; return g; }, n);
  printf("%s: ", v[i]); if (!d) { printf("not opened\n"); continue; } uint8_t b[2048];
  for (int64_t l : {0, 1, 16}) { if (!disc::sector(*d, l, b)) { printf("[%ld none] ", (long)l); continue; } printf("[%ld ", (long)l); for (int k = 0; k < 48; k++) putchar(b[k] >= 32 && b[k] < 127 ? b[k] : '.'); printf("] "); } printf(" read %ld KB in %d\n", total / 1024, reads); fclose(f); } }
