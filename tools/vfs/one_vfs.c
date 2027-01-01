/*
 * Lets an engine open games straight from a folder the player picked, without copying them first.
 *
 * Android gives an app a folder through a document provider, not as a path. The app names each file in it
 * "/one/<folder>/<name>"; this shim, linked into every engine, catches the C library calls that open or look at such
 * a path and asks the app for a file descriptor instead. Every other path goes to the C library untouched.
 *
 * Linked with -Wl,--wrap=<call> for each __wrap_ function below. Game folders are read-only.
 */
#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <stdarg.h>
#include <stdio.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

typedef int (*one_open_fn)(const char *path);

static one_open_fn one_open;

/* "retro_" so that engines whose export list is retro_* let it through. */
__attribute__((visibility("default"))) void retro_one_vfs_set(one_open_fn f) { one_open = f; }

static int ours(const char *p) { return p && !strncmp(p, "/one/", 5); }

static int ask(const char *p) {
    int fd = one_open ? one_open(p) : -1;
    if (fd < 0) errno = ENOENT;
    return fd;
}

static int look(const char *p, struct stat *st) {
    int fd = ask(p);
    if (fd < 0) return -1;
    int r = fstat(fd, st);
    int e = errno;
    close(fd);
    errno = e;
    return r;
}

FILE *__real_fopen(const char *, const char *);
FILE *__wrap_fopen(const char *p, const char *m) {
    if (!ours(p)) return __real_fopen(p, m);
    if (strpbrk(m, "wa+")) { errno = EROFS; return NULL; }
    int fd = ask(p);
    if (fd < 0) return NULL;
    FILE *f = fdopen(fd, "rb");
    if (!f) close(fd);
    return f;
}
FILE *__real_fopen64(const char *, const char *);
FILE *__wrap_fopen64(const char *p, const char *m) { return ours(p) ? __wrap_fopen(p, m) : __real_fopen64(p, m); }

#define OPEN_BODY(REAL_CALL)                                                   \
    int mode = 0;                                                              \
    if (flags & (O_CREAT | O_TMPFILE)) { va_list a; va_start(a, flags); mode = va_arg(a, int); va_end(a); } \
    if (!ours(p)) return REAL_CALL;                                            \
    if ((flags & O_ACCMODE) != O_RDONLY) { errno = EROFS; return -1; }         \
    return ask(p);

int __real_open(const char *, int, ...);
int __wrap_open(const char *p, int flags, ...) { OPEN_BODY(__real_open(p, flags, mode)) }
int __real_open64(const char *, int, ...);
int __wrap_open64(const char *p, int flags, ...) { OPEN_BODY(__real_open64(p, flags, mode)) }
int __real_openat(int, const char *, int, ...);
int __wrap_openat(int d, const char *p, int flags, ...) { OPEN_BODY(__real_openat(d, p, flags, mode)) }
int __real___open_2(const char *, int);
int __wrap___open_2(const char *p, int flags) { return ours(p) ? __wrap_open(p, flags) : __real___open_2(p, flags); }

int __real_stat(const char *, struct stat *);
int __wrap_stat(const char *p, struct stat *s) { return ours(p) ? look(p, s) : __real_stat(p, s); }
int __real_lstat(const char *, struct stat *);
int __wrap_lstat(const char *p, struct stat *s) { return ours(p) ? look(p, s) : __real_lstat(p, s); }
int __real_stat64(const char *, struct stat64 *);
int __wrap_stat64(const char *p, struct stat64 *s) { return ours(p) ? look(p, (struct stat *)s) : __real_stat64(p, s); }
int __real_lstat64(const char *, struct stat64 *);
int __wrap_lstat64(const char *p, struct stat64 *s) { return ours(p) ? look(p, (struct stat *)s) : __real_lstat64(p, s); }
int __real_fstatat(int, const char *, struct stat *, int);
int __wrap_fstatat(int d, const char *p, struct stat *s, int f) { return ours(p) ? look(p, s) : __real_fstatat(d, p, s, f); }

int __real_access(const char *, int);
int __wrap_access(const char *p, int m) {
    if (!ours(p)) return __real_access(p, m);
    if (m & W_OK) { errno = EROFS; return -1; }
    int fd = ask(p);
    if (fd < 0) return -1;
    close(fd);
    return 0;
}
int __real_faccessat(int, const char *, int, int);
int __wrap_faccessat(int d, const char *p, int m, int f) { return ours(p) ? __wrap_access(p, m) : __real_faccessat(d, p, m, f); }

DIR *__real_opendir(const char *);
DIR *__wrap_opendir(const char *p) { if (ours(p)) { errno = EACCES; return NULL; } return __real_opendir(p); }

char *__real_realpath(const char *, char *);
char *__wrap_realpath(const char *p, char *out) {
    if (!ours(p)) return __real_realpath(p, out);
    if (!out) return strdup(p);
    return strcpy(out, p);
}
