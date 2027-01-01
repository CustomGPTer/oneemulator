#!/usr/bin/env python3
"""Packs the open cheat lists (libretro-database, CC BY-SA 4.0) for the app.

    tools/build_cheats.py <libretro-database checkout> app/src/main/assets/cheats

One pair of files for each system: <id>.idx (gzip) lists the games as "key <tab> list's name <tab> block <tab> start <tab>
length", and <id>.bin holds the blocks, each squeezed on its own with xz, so one game's list is read without the rest.
A game's list is lines of "name <tab> code", or for engines with no cheats of their own "name <tab> !type,size,big,address,value,
times,add to value,add to address" (written straight into the game's memory).
"""
import gzip, lzma, os, re, sys
S = {'nes': ['Nintendo - Nintendo Entertainment System', 'Nintendo - Family Computer Disk System'], 'snes': ['Nintendo - Super Nintendo Entertainment System', 'Nintendo - Satellaview'],
     'n64': ['Nintendo - Nintendo 64'], 'gb': ['Nintendo - Game Boy'], 'gbc': ['Nintendo - Game Boy Color'], 'gba': ['Nintendo - Game Boy Advance'], 'nds': ['Nintendo - Nintendo DS'],
     'sg': ['Sega - SG-1000'], 'sms': ['Sega - Master System - Mark III'], 'gg': ['Sega - Game Gear'], 'md': ['Sega - Mega Drive - Genesis'], 'mcd': ['Sega - Mega-CD - Sega CD'], 's32x': ['Sega - 32X'],
     'dc': ['Sega - Dreamcast'], 'ps1': ['Sony - PlayStation'], 'psp': ['Sony - PlayStation Portable'], 'pce': ['NEC - PC Engine - TurboGrafx 16', 'NEC - PC Engine SuperGrafx', 'NEC - PC Engine CD - TurboGrafx-CD'],
     'ws': ['Bandai - WonderSwan', 'Bandai - WonderSwan Color'], 'arcade': ['FBNeo - Arcade Games'], 'a26': ['Atari - 2600'], 'a78': ['Atari - 7800'], 'lynx': ['Atari - Lynx'], 'zx': ['Sinclair - ZX Spectrum +3']}
POKES = {'dc', 'arcade', 'a26', 'a78', 'lynx', 'nes', 'snes', 'sms', 'md', 'pce', 'ngp'}
RUDE = re.compile(r'\b(nude|naked|topless|porn\w*|sex\w*|fuck\w*|shit\w*|cunt\w*|nigg\w*|rape\w*' + ''.join('|' + w + r'\w*' for w in os.environ.get('SKIP_WORDS', '').split()) + r')\b', re.I)
BLOCK = 1 << 19

def key(name):
    name = re.sub(r'\.[A-Za-z0-9]{1,4}$', '', name)
    return ''.join(c for c in re.sub(r'\s*[(\[][^)\]]*[)\]]', '', name).lower() if c.isalnum())

def read(path):
    text = open(path, encoding='utf-8', errors='replace').read()
    c = {}
    for m in re.finditer(r'^cheat(\d+)_(\w+)\s*=\s*(.*?)\s*$', text, re.M):
        c.setdefault(int(m.group(1)), {})[m.group(2)] = m.group(3).strip().strip('"')
    for i in sorted(c): yield c[i]

def line(sys_id, c):
    desc = re.sub(r'\s+', ' ', c.get('desc', '')).strip(' -=*~#_')
    if not desc or RUDE.search(desc): return None
    if c.get('handler', '0') == '1':
        if sys_id not in POKES or c.get('rumble_type', '0') not in ('0', ''): return None
        try: v = [int(c.get(k, d) or d) for k, d in (('cheat_type', '1'), ('memory_search_size', '3'))]
        except ValueError: return None
        if v[0] not in (1, 2, 3, 4, 5, 6, 7) or v[1] not in (0, 1, 2, 3, 4, 5): return None
        n = lambda k, d: str(int(c.get(k, d) or d))
        try: return f"{desc}\t!{v[0]},{v[1]},{1 if c.get('big_endian', 'false') == 'true' else 0},{n('address', '0')},{n('value', '0')},{n('repeat_count', '1')},{n('repeat_add_to_value', '0')},{n('repeat_add_to_address', '0')},{n('address_bit_position', '0')}"
        except ValueError: return None
    code = re.sub(r'\s+', ' ', c.get('code', '')).strip()
    # Codes with a gap for the player to fill in ("????") can't be used as they are.
    if not code or '?' in re.sub(r'^[0-9A-Fa-f]{4}\?[0-9A-Fa-f]{2}:', '', code) or 'X' in code.upper().replace('0X', '') and sys_id in ('ps1', 'n64', 'gba', 'nds'): return None
    return f"{desc}\t{code}"

def main(db, out):
    os.makedirs(out, exist_ok=True); total = games = 0
    for sid, dirs in S.items():
        lists = {}
        for d in dirs:
            p = os.path.join(db, 'cht', d)
            if not os.path.isdir(p): continue
            for f in sorted(os.listdir(p)):
                if not f.endswith('.cht') or '(Rumbles)' in f: continue
                name = f[:-4]; got = lists.setdefault(name, [])
                got += [l for l in (line(sid, c) for c in read(os.path.join(p, f))) if l]
        index = []; blocks = []; cur = bytearray()
        for name in sorted(lists, key=lambda n: (key(n), n)):
            ls = list(dict.fromkeys(lists[name]))
            if not ls or not key(name): continue
            data = '\n'.join(ls).encode()
            if len(cur) + len(data) > BLOCK and cur: blocks.append(bytes(cur)); cur = bytearray()
            index.append((key(name), name, len(blocks), len(cur), len(data))); cur += data; total += len(ls); games += 1
        if cur: blocks.append(bytes(cur))
        packed = [lzma.compress(b, format=lzma.FORMAT_XZ, check=lzma.CHECK_CRC32, preset=9 | lzma.PRESET_EXTREME) for b in blocks]
        at = 0; head = []
        for b in packed: head.append(f"#{at}\t{len(b)}"); at += len(b)
        text = '\n'.join(head + ['\t'.join(map(str, i)) for i in index])
        with open(os.path.join(out, sid + '.idx'), 'wb') as f: f.write(gzip.compress(text.encode(), 9, mtime=0))
        with open(os.path.join(out, sid + '.bin'), 'wb') as f: [f.write(b) for b in packed]
        print(f"{sid:7} {len(index):5} lists {len(blocks):4} blocks {(at + len(text)) / 1e6:7.2f} MB")
    print(games, 'lists', total, 'cheats')

main(sys.argv[1], sys.argv[2])
