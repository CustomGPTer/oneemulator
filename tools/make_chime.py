#!/usr/bin/env python3
"""Makes the opening's sound: a rush of air, a chip note for each machine as it arrives, then a deep bell chord as the 1 forms.

Usage: make_chime.py app/src/main/res/raw/opening.ogg     (needs numpy and ffmpeg)
Timed to assets/opening: machines arrive from 0.05 s, the lines gather to 2.16 s, the light runs up the glass at 2.8 s.
"""
import subprocess, sys
import numpy as np
SR = 48000; N = int(SR * 5.2); t = np.arange(N) / SR; rng = np.random.default_rng(85)
L = np.zeros(N); R = np.zeros(N)
def add(sig, at, pan=0.0, gain=1.0):
    i = int(at * SR); n = min(len(sig), N - i)
    if n <= 0: return
    L[i:i + n] += sig[:n] * gain * np.cos((pan + 1) * np.pi / 4); R[i:i + n] += sig[:n] * gain * np.sin((pan + 1) * np.pi / 4)
def hz(m): return 440 * 2 ** ((m - 69) / 12)
def sweep_noise(length, f0, f1, q=0.6):
    """Noise through a band that slides from f0 to f1."""
    n = int(length * SR); x = rng.standard_normal(n); lo = bp = 0.0; out = np.empty(n)
    f = 2 * np.sin(np.pi * np.minimum(f0 * (f1 / f0) ** (np.arange(n) / n), SR / 7) / SR)
    for i in range(n):
        lo += f[i] * bp; hp = x[i] - lo - q * bp; bp += f[i] * hp; out[i] = bp
    return out
# the rush
for pan in (-0.7, 0.7):
    r = sweep_noise(2.2, 180, 3800); e = (np.arange(len(r)) / len(r)) ** 2.4; add(r * e, 0, pan, 0.10)
sub = np.sin(2 * np.pi * np.cumsum(38 + 40 * (np.arange(int(2.16 * SR)) / (2.16 * SR)) ** 2) / SR) * (np.arange(int(2.16 * SR)) / (2.16 * SR)) ** 1.6; add(sub, 0, 0, 0.22)
# a note for each machine: soft square waves climbing a pentatonic scale
scale = [57, 60, 62, 64, 67, 69, 72, 74, 76, 79, 81, 84, 86, 88]
for i, m in enumerate(scale):
    n = int(0.5 * SR); tt = np.arange(n) / SR; f = hz(m)
    sq = sum(np.sin(2 * np.pi * f * k * tt) / k for k in (1, 3, 5, 7)) * 0.7
    s = sq * np.exp(-tt * 11) * np.minimum(1, tt * 400)
    at = 0.34 + i * 0.078; pan = -0.8 if i % 3 == 0 else (0.8 if i % 3 == 2 else 0)
    add(s, at, pan, 0.060); add(s, at + 0.17, -pan, 0.022); add(s, at + 0.34, pan, 0.009)
# the glass gathering: a shimmer of tiny high pings, quicker and quicker
for i in range(70):
    at = 1.45 + 0.72 * (1 - (1 - i / 70) ** 1.7); m = rng.choice([88, 91, 93, 95, 98, 100]); n = int(0.16 * SR); tt = np.arange(n) / SR
    add(np.sin(2 * np.pi * hz(m) * tt) * np.exp(-tt * 42), at, rng.uniform(-1, 1), 0.014 + 0.012 * i / 70)
# the 1: boom, bell chord and a warm bed under it
HIT = 2.16; n = int(3.0 * SR); tt = np.arange(n) / SR
boom = np.sin(2 * np.pi * np.cumsum(46 + 70 * np.exp(-tt * 16)) / SR) * np.exp(-tt * 2.3); add(boom, HIT, 0, 0.62)
add(sweep_noise(0.9, 5200, 500) * np.exp(-np.arange(int(0.9 * SR)) / SR * 6), HIT, 0, 0.07)
for m, g, p in ((45, .5, 0), (57, .42, -.3), (64, .40, .35), (69, .34, -.5), (73, .34, .5), (76, .30, -.15), (80, .20, .7), (83, .15, -.7)):   # A major 9
    f = hz(m); bell = sum(a * np.sin(2 * np.pi * f * r * tt + ph) * np.exp(-tt * d) for r, a, d, ph in ((1, 1, 1.25, 0), (2.0, .42, 2.0, .4), (3.01, .2, 3.2, .8), (4.2, .10, 5.5, 0), (5.43, .05, 8, 0)))
    add(bell * np.minimum(1, tt * 260), HIT + abs(p) * 0.012, p, g * 0.135)
    pad = sum(np.sin(2 * np.pi * f * (1 + dt) * tt + k) for k, dt in enumerate((-.003, .0, .0034))) / 3 * np.minimum(1, tt / .5) * np.exp(-np.maximum(0, tt - .8) * 1.5); add(pad, HIT, -p, g * 0.085)
# light running up the glass
for i, m in enumerate((81, 85, 88, 92, 95, 100)):
    n2 = int(0.8 * SR); t2 = np.arange(n2) / SR; add(np.sin(2 * np.pi * hz(m) * t2) * np.exp(-t2 * 6.5), 2.74 + i * 0.062, -0.6 + i * 0.24, 0.034)
# a large, soft room
def room(x, seed):
    r = np.random.default_rng(seed); n = int(2.2 * SR); k = np.arange(n) / SR; h = r.standard_normal(n) * np.exp(-k * 3.0) * np.minimum(1, k * 60)
    H = np.fft.rfft(h, N + n); return np.fft.irfft(np.fft.rfft(x, N + n) * H, N + n)[:N] * 0.0065
wl, wr = room(L, 1) , room(R, 2); L += wl * 1.0 + wr * 0.25; R += wr * 1.0 + wl * 0.25
fade = np.minimum(1, (N / SR - t) / 1.1); mix = np.stack([L, R], 1) * fade[:, None]
mix = np.tanh(mix / np.abs(mix).max() * 1.35) / np.tanh(1.35) * 0.86
raw = (mix * 32767).astype("<i2").tobytes()
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(SR), "-ac", "2", "-i", "-", "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact", "-c:a", "libvorbis", "-q:a", "5", sys.argv[1]], input=raw, check=True)
