#!/usr/bin/env python3
"""Works out the opening's lines once, so the app only has to load and draw them.

Usage: make_opening.py app/src/main/res/raw/shapes.json app/src/main/assets/opening/lines.bin
Header: line count, body vertex count, machine count (int32 each). Then per line 16 floats: A(3) B(3) C(3) D(3) meta(4); then per body
vertex 6 floats: position, normal. Little endian.
"""
import json, math, random, struct, sys
ORDER = ["pocket", "cart", "pad", "wide", "arcade", "disc", "fold", "stick", "slim", "keys", "bar", "cartridge", "cd", "floppy"]
DEPTH = {"cart": .22, "disc": .14, "arcade": .3, "keys": .1, "cd": .015, "floppy": .03, "stick": .22}
ONE = [(.44, -1.3), (.44, 1.3), (.03, 1.3), (-.64, .84), (-.64, .33), (-.10, .67), (-.10, -1.3)]

def cut(pts, step):
    """Splits a line into pieces no longer than step."""
    out = []
    for (a, b) in zip(pts, pts[1:]):
        n = max(1, math.ceil(math.dist(a, b) / step))
        for i in range(n): out.append((tuple(a[k] + (b[k] - a[k]) * i / n for k in range(len(a))), tuple(a[k] + (b[k] - a[k]) * (i + 1) / n for k in range(len(a)))))
    return out
def inset(p, d):
    n = len(p); out = []
    for i in range(n):
        a, b, c = p[i - 1], p[i], p[(i + 1) % n]
        u = (b[0] - a[0], b[1] - a[1]); v = (c[0] - b[0], c[1] - b[1]); lu = math.hypot(*u); lv = math.hypot(*v)
        n1 = (-u[1] / lu, u[0] / lu); n2 = (-v[1] / lv, v[0] / lv)
        k = 1 + n1[0] * n2[0] + n1[1] * n2[1]
        out.append((b[0] + d * (n1[0] + n2[0]) / k, b[1] + d * (n1[1] + n2[1]) / k))
    return out
def main(shapes, out):
    random.seed(1985)
    S = json.load(open(shapes)); lines = []
    for i, name in enumerate(ORDER):
        z = DEPTH.get(name, .09)
        for j, f in enumerate(S[name]):
            p = [(f[k], f[k + 1]) for k in range(0, len(f), 2)]
            for (a, b) in cut(p, .16): lines.append((a + (z,), b + (z,), i, 1.0))
            if j == 0:   # the outline has a back and edges too
                for (a, b) in cut(p, .2): lines.append((a + (-z,), b + (-z,), i, .45))
                for q in p[::max(1, len(p) // 14)]: lines.append((q + (z,), q + (-z,), i, .5))
    T = .20
    front, back, inner = ONE, ONE, inset(ONE, .075)
    def ring(p, z): return [(x, y, z) for x, y in p + [p[0]]]
    goal = []
    goal += [(a, b, 0, 1.0) for a, b in cut(ring(front, T), .05)]
    goal += [(a, b, 0, .55) for a, b in cut(ring(back, -T), .07)]
    goal += [(a, b, 0, .5) for a, b in cut(ring(inner, T), .06)]
    for x, y in ONE: goal += [(a, b, 0, .8) for a, b in cut([(x, y, T), (x, y, -T)], .1)]
    for i in range(1, 26):
        y = -1.3 + 2.6 * i / 26; goal += [((.44, y, T), (.44, y, -T), 0, .16)]
    for r, bri in ((1.62, 1.0), (1.66, .5), (1.86, .28)):
        n = int(210 * r / 1.62)
        for i in range(n):
            a0, a1 = 2 * math.pi * i / n, 2 * math.pi * (i + 1) / n
            goal.append(((r * math.cos(a0), r * math.sin(a0), 0), (r * math.cos(a1), r * math.sin(a1), 0), 1, bri))
    random.shuffle(lines)
    rows = []
    for k, (a, b, i, bri) in enumerate(lines):
        c, d, kind, gb = goal[k % len(goal)]
        rep = len(lines) / len(goal)
        # The same place on the 1 takes several lines: they share its brightness.
        low = (c[1] + 1.3) / 2.6 if kind == 0 else random.random()
        seed = min(1, max(0, .55 * low + .45 * random.random()))
        rows.append(a + b + c + d + (float(i), seed, float(kind), bri * (1.0 if kind == 0 and gb > .3 else .8) if False else bri * .55 + gb * .45 / max(1, rep) * 1.2))
    for _ in range(420):
        a = random.random() * 2 * math.pi; r = .9 + 11 * random.random() ** 1.3
        rows.append((r * math.cos(a), r * math.sin(a), -62 * random.random()) + (0,) * 9 + (-1.0, random.random(), 0.0, .35 + .65 * random.random()))
    # The body: front and back faces, and the sides.
    tri = [(0, 1, 2), (0, 2, 5), (0, 5, 6), (2, 3, 5), (3, 4, 5)]
    body = []
    for t in tri:
        for q in t: body.append((*ONE[q], T, 0, 0, 1))
        for q in reversed(t): body.append((*ONE[q], -T, 0, 0, -1))
    for i in range(len(ONE)):
        (x0, y0), (x1, y1) = ONE[i], ONE[(i + 1) % len(ONE)]; l = math.hypot(x1 - x0, y1 - y0); n = ((y1 - y0) / l, -(x1 - x0) / l, 0)
        q = [(x0, y0, T), (x0, y0, -T), (x1, y1, -T), (x0, y0, T), (x1, y1, -T), (x1, y1, T)]
        body += [p + n for p in q]
    with open(out, "wb") as f:
        f.write(struct.pack("<iii", len(rows), len(body), len(ORDER)))
        for r in rows: f.write(struct.pack("<16f", *r))
        for b in body: f.write(struct.pack("<6f", *b))
    print(len(lines), "lines onto", len(goal), "places;", len(rows), "in all;", len(body), "body vertices")
if __name__ == "__main__": main(sys.argv[1], sys.argv[2])
