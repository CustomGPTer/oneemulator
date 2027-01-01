#!/usr/bin/env python3
"""Leaves FinalBurn Neo's home console and computer games out of its build. One Emulator plays those on other engines, and
only uses this one for arcade games, so they'd be dead weight.  Usage: fbneo_arcade.py <FBNeo checkout>"""
import pathlib, re, sys

root = pathlib.Path(sys.argv[1])
GONE = {"CHANNELF": "channelf", "COLECO": "coleco", "GBA": "gba", "MD": "megadrive", "MSX": "msx", "NES": "nes", "SG1000": "sg1000", "SMS": "sms", "SNES": "snes", "SPECTRUM": "spectrum"}

names = set()
for d in GONE.values():
    for f in (root / "src/burn/drv" / d).glob("*.cpp"):
        names |= set(re.findall(r"^\s*struct\s+BurnDriver[DX]?\s+(\w+)\s*=", f.read_text(errors="replace"), re.M))

mk = root / "src/burner/libretro/Makefile.common"; s = mk.read_text()
for k in GONE: s = re.sub(r"^\t\$\(%s_DIR\) \\\n" % k, "", s, count=1, flags=re.M)
mk.write_text(s)

lst = root / "src/dep/generated/driverlist.h"; keep = []; cut = 0
for l in lst.read_text(errors="replace").splitlines(True):
    m = re.match(r"\s*(?:DRV\s+|&)(\w+)", l)
    if m and m.group(1) in names or any(f'"{d}/d_' in l for d in GONE.values()): cut += 1
    else: keep.append(l)
lst.write_text("".join(keep))
print(f"left out {cut // 3} console and computer games; {sum(l.lstrip().startswith('&') for l in keep)} arcade games stay")
