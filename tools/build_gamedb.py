#!/usr/bin/env python3
"""Builds the offline game catalogue in app/src/main/assets/gamedb from libretro-database.

Usage: build_gamedb.py <libretro-database checkout> <output dir>
Each system gets <id>.db (gzip-compressed text, so the Android build leaves it alone) with one line per known file:
crc32<TAB>serial<TAB>title<TAB>year<TAB>publisher<TAB>developer<TAB>genre<TAB>players<TAB>rating<TAB>list (which of the system's lists it is in)
"""
import gzip, os, re, sys

SYSTEMS = {
    "nes": ["Nintendo - Nintendo Entertainment System", "Nintendo - Family Computer Disk System"],
    "snes": ["Nintendo - Super Nintendo Entertainment System", "Nintendo - Satellaview", "Nintendo - Sufami Turbo"],
    "gb": ["Nintendo - Game Boy"],
    "gbc": ["Nintendo - Game Boy Color"],
    "gba": ["Nintendo - Game Boy Advance"],
    "n64": ["Nintendo - Nintendo 64", "Nintendo - Nintendo 64DD"],
    "nds": ["Nintendo - Nintendo DS"],
    "sg": ["Sega - SG-1000"],
    "sms": ["Sega - Master System - Mark III"],
    "gg": ["Sega - Game Gear"],
    "md": ["Sega - Mega Drive - Genesis"],
    "mcd": ["Sega - Mega-CD - Sega CD"],
    "s32x": ["Sega - 32X"],
    "dc": ["Sega - Dreamcast"],
    "ps1": ["Sony - PlayStation"],
    "psp": ["Sony - PlayStation Portable"],
    "pce": ["NEC - PC Engine - TurboGrafx 16", "NEC - PC Engine SuperGrafx", "NEC - PC Engine CD - TurboGrafx-CD"],
    "ngp": ["SNK - Neo Geo Pocket Color", "SNK - Neo Geo Pocket"],
    "ws": ["Bandai - WonderSwan Color", "Bandai - WonderSwan"],
    "a26": ["Atari - 2600"],
    "a78": ["Atari - 7800"],
    "lynx": ["Atari - Lynx"],
    "c64": ["Commodore - 64"],
    "amiga": ["Commodore - Amiga"],
    "zx": ["Sinclair - ZX Spectrum +3", "Sinclair - ZX Spectrum"],
    "arcade": ["FBNeo - Arcade Games"],
    "ps2": ["Sony - PlayStation 2"],
    "wii": ["Nintendo - Wii"],
    "n3ds": ["Nintendo - Nintendo 3DS"],
}
MAIN = ["no-intro", "redump", "fbneo-split", "tosec"]
# A second list only fills in what the first ones don't have.
ONLY_IF_FEW = {"tosec"}
META = {"releaseyear": (3, "releaseyear"), "publisher": (4, "publisher"), "developer": (5, "developer"), "genre": (6, "genre"), "maxusers": (7, "users"), "esrb": (8, "esrb_rating")}
TOKEN = re.compile(r'"((?:[^"\\]|\\.)*)"|(\(|\))|([^\s()"]+)')

def blocks(path):
    """Yields each top-level 'game ( ... )' block as a dict; rom/disc entries go in a list."""
    text = open(path, encoding="utf-8", errors="replace").read()
    toks = [(m.group(1), m.group(2), m.group(3)) for m in TOKEN.finditer(text)]
    i = 0
    def value(i):
        s, p, w = toks[i]
        return (s if s is not None else w), i + 1
    def group(i):
        d, roms = {}, []
        while i < len(toks):
            s, p, w = toks[i]
            if p == ")": return d, roms, i + 1
            key = w if w is not None else s; i += 1
            if i < len(toks) and toks[i][1] == "(":
                sub, _, i = group(i + 1)
                if key in ("rom", "disk"): roms.append(sub)
            elif i < len(toks):
                v, i = value(i); d.setdefault(key, v)
        return d, roms, i
    while i < len(toks):
        s, p, w = toks[i]
        if w == "game" and i + 1 < len(toks) and toks[i + 1][1] == "(":
            d, roms, i = group(i + 2); d["_roms"] = roms; yield d
        else: i += 1

def clean(v): return (v or "").replace("\t", " ").replace("\n", " ").strip()

def build(db, out):
    os.makedirs(out, exist_ok=True)
    md = os.path.join(db, "metadat")
    total = 0
    for sid, names in SYSTEMS.items():
        rows = {}
        for ci, name in enumerate(names):
            for folder in MAIN:
                p = os.path.join(md, folder, name + ".dat")
                if not os.path.exists(p) or (folder in ONLY_IF_FEW and len(rows) > 200): continue
                for g in blocks(p):
                    title = clean(g.get("name") or g.get("comment"))
                    serial = clean(g.get("serial"))
                    if sid == "arcade":
                        # Arcade games are known by their set's file name (sf2.zip), which goes in the serial column.
                        sets = [clean(r.get("name")) for r in g["_roms"]]
                        for s in sets:
                            key = re.sub(r"\.(zip|7z)$", "", s, flags=re.I).lower()
                            if key: rows.setdefault("S:" + key, ["", key, title, clean(g.get("year") or g.get("releaseyear")), clean(g.get("manufacturer") or g.get("publisher")), "", "", "", "", str(ci)])
                        continue
                    for r in g["_roms"] or [{}]:
                        crc = (r.get("crc") or "").upper()
                        ser = clean(r.get("serial")) or serial
                        if (r.get("name") or "").lower().endswith((".cue", ".gdi")): continue
                        if not crc and not ser: continue
                        rows.setdefault(crc or ("S:" + ser), [crc, ser, title, "", "", "", "", "", "", str(ci)])
        bycrc = {r[0]: r for r in rows.values() if r[0]}
        byname = {}
        for r in rows.values(): byname.setdefault(r[2], []).append(r)
        for name in names:
            for folder, (col, field) in META.items():
                p = os.path.join(md, folder, name + ".dat")
                if not os.path.exists(p): continue
                for g in blocks(p):
                    v = clean(g.get(field))
                    if not v: continue
                    targets = []
                    for r in g["_roms"]:
                        c = (r.get("crc") or "").upper()
                        if c in bycrc: targets.append(bycrc[c])
                    if not targets: targets = byname.get(clean(g.get("comment") or g.get("name")), [])
                    for t in targets:
                        if not t[col]: t[col] = v
        if sid in ("ps1", "ps2", "psp", "mcd", "dc", "pce", "wii"):
            # A disc's tracks all carry the same details: one line per disc is enough (cartridges keep every file).
            seen = {}
            for r in rows.values():
                if sid == "pce" and r[9] != "2": seen[("c", r[0])] = r; continue
                k = (r[1], r[2]); o = seen.get(k)
                if o is None: seen[k] = r
            rows = seen
        lines = sorted("\t".join(r) for r in rows.values())
        total += len(lines)
        # mtime 0, so the same data always gives the same file.
        with open(os.path.join(out, sid + ".db"), "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", compresslevel=9, mtime=0) as f:
            f.write(("\n".join(lines) + "\n").encode())
        print(f"{sid}: {len(lines)} entries, {len(set(r[2] for r in rows.values()))} titles")
    print("total", total)

if __name__ == "__main__":
    build(sys.argv[1], sys.argv[2])
