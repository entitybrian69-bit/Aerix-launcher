#!/usr/bin/env python3
"""Generates the 21 Haptics mini sounds (tiny OGG Vorbis) shipped as APK assets.

Each sound is a split-second synthesized effect — no third-party audio, no
licensing. Run from the repo root (needs numpy + soundfile):

    PYTHONPATH=/tmp/audio-toolchain/pkgs python3 tools/gen_haptics_sounds.py

Output: app_pojavlauncher/src/main/assets/aerix/haptics/sNN.ogg
"""
import os
import pathlib
import sys

import numpy as np

try:
    import soundfile as sf
except ImportError:
    print("soundfile is required (pip download soundfile numpy cffi pycparser)", file=sys.stderr)
    raise

SR = 44100
OUT = pathlib.Path(__file__).resolve().parents[1] / (
    "app_pojavlauncher/src/main/assets/aerix/haptics"
)


def t_axis(seconds: float) -> np.ndarray:
    return np.arange(int(SR * seconds), dtype=np.float32) / SR


def env_exp(n: int, tau: float, attack: float = 0.002) -> np.ndarray:
    t = np.arange(n, dtype=np.float32) / SR
    e = np.exp(-t / tau)
    a = int(SR * attack)
    if a > 1:
        e[:a] *= np.linspace(0.0, 1.0, a, dtype=np.float32)
    # 8 ms fade-out to kill clicks
    f = int(SR * 0.008)
    if f > 1 and n > f:
        e[-f:] *= np.linspace(1.0, 0.0, f, dtype=np.float32)
    return e


def sine(f, t, phase=0.0):
    return np.sin(2 * np.pi * f * t + phase).astype(np.float32)


def square(f, t):
    return np.sign(np.sin(2 * np.pi * f * t)).astype(np.float32) * 0.7


def saw(f, t):
    return (2.0 * ((f * t) % 1.0) - 1.0).astype(np.float32)


def sweep(f0, f1, t, kind="sine"):
    f = np.linspace(f0, f1, len(t), dtype=np.float32)
    phase = 2 * np.pi * np.cumsum(f) / SR
    if kind == "square":
        return np.sign(np.sin(phase)).astype(np.float32) * 0.7
    return np.sin(phase).astype(np.float32)


def noise(n, seed=0):
    rng = np.random.default_rng(seed)
    return rng.standard_normal(n).astype(np.float32)


def onepole_lp(x, cutoff):
    a = np.exp(-2 * np.pi * cutoff / SR)
    y = np.empty_like(x)
    acc = 0.0
    for i in range(len(x)):
        acc = (1 - a) * x[i] + a * acc
        y[i] = acc
    return y


def onepole_hp(x, cutoff):
    return x - onepole_lp(x, cutoff)


def bandpass(x, center, width=0.6):
    lo = max(40.0, center / (1 + width))
    hi = center * (1 + width)
    return onepole_lp(onepole_hp(x, lo), hi)


def mix(*layers):
    n = max(len(l) for l in layers)
    out = np.zeros(n, dtype=np.float32)
    for l in layers:
        out[: len(l)] += l
    return out


def normalize(x, peak=0.85):
    m = np.max(np.abs(x)) + 1e-9
    return (x * (peak / m)).astype(np.float32)


# ── the 21 sounds ───────────────────────────────────────────────────────────

def s01_soft_click():
    t = t_axis(0.035)
    n = noise(len(t), 1)
    return normalize(mix(onepole_lp(n, 1800) * env_exp(len(t), 0.012), sine(300, t) * env_exp(len(t), 0.015) * 0.6))


def s02_hard_click():
    t = t_axis(0.03)
    n = noise(len(t), 2)
    return normalize(mix(onepole_hp(n, 2500) * env_exp(len(t), 0.006), square(1200, t) * env_exp(len(t), 0.008) * 0.8))


def s03_metal_tick():
    t = t_axis(0.12)
    return normalize(mix(sine(3500, t) * env_exp(len(t), 0.028), sine(7000, t) * env_exp(len(t), 0.012) * 0.4))


def s04_wood_knock():
    t = t_axis(0.12)
    n = noise(len(t), 4)
    body = sine(220, t) * env_exp(len(t), 0.04) + sine(340, t) * env_exp(len(t), 0.025) * 0.5
    return normalize(mix(body, onepole_lp(n, 900) * env_exp(len(t), 0.012) * 0.8))


def s05_glass_tink():
    t = t_axis(0.25)
    return normalize(mix(
        sine(3200, t) * env_exp(len(t), 0.09),
        sine(4800, t) * env_exp(len(t), 0.07) * 0.6,
        sine(6200, t) * env_exp(len(t), 0.05) * 0.35,
    ))


def s06_pop():
    t = t_axis(0.05)
    return normalize(sweep(350, 750, t) * env_exp(len(t), 0.02, attack=0.001))


def s07_bubble():
    t = t_axis(0.08)
    vib = 1 + 0.06 * sine(60, t)
    f = np.linspace(500, 900, len(t), dtype=np.float32) * vib
    phase = 2 * np.pi * np.cumsum(f) / SR
    return normalize(np.sin(phase).astype(np.float32) * env_exp(len(t), 0.03))


def s08_blip_up():
    t = t_axis(0.07)
    return normalize(sweep(440, 880, t, "square") * env_exp(len(t), 0.045, attack=0.001))


def s09_blip_down():
    t = t_axis(0.07)
    return normalize(sweep(880, 440, t, "square") * env_exp(len(t), 0.045, attack=0.001))


def s10_8bit_coin():
    t1 = t_axis(0.035)
    t2 = t_axis(0.14)
    a = square(1318, t1) * env_exp(len(t1), 0.03, attack=0.001)
    b = square(1975, t2) * env_exp(len(t2), 0.09, attack=0.001)
    return normalize(np.concatenate([a, b]))


def s11_8bit_power():
    parts = []
    for f in (1046, 1318, 1568):
        t = t_axis(0.06)
        parts.append(square(f, t) * env_exp(len(t), 0.05, attack=0.001))
    return normalize(np.concatenate(parts))


def s12_bell_chime():
    t = t_axis(0.32)
    return normalize(mix(
        sine(1046, t) * env_exp(len(t), 0.16),
        sine(2093, t) * env_exp(len(t), 0.10) * 0.5,
        sine(3139, t) * env_exp(len(t), 0.06) * 0.25,
    ))


def s13_ong():
    t = t_axis(0.10)
    f = np.linspace(170, 130, len(t), dtype=np.float32)
    phase = 2 * np.pi * np.cumsum(f) / SR
    buzz = saw(1.0, phase / (2 * np.pi))  # re-saw from swept phase
    voiced = bandpass(buzz, 450, 1.2) * 1.0 + bandpass(buzz, 1100, 1.0) * 0.6
    return normalize(voiced * env_exp(len(t), 0.035, attack=0.004))


def s14_whoosh():
    n_samples = int(SR * 0.14)
    n = noise(n_samples, 14)
    out = np.zeros(n_samples, dtype=np.float32)
    steps = 12
    step = n_samples // steps
    for i in range(steps):
        seg = slice(i * step, (i + 1) * step)
        center = 300 * ((2500 / 300) ** (i / (steps - 1)))
        out[seg] = bandpass(n[seg], center, 0.7)
    env = np.abs(np.sin(np.linspace(0, np.pi, n_samples, dtype=np.float32))) ** 1.4
    return normalize(out * env)


def s15_swish():
    n_samples = int(SR * 0.09)
    n = noise(n_samples, 15)
    out = np.zeros(n_samples, dtype=np.float32)
    steps = 10
    step = n_samples // steps
    for i in range(steps):
        seg = slice(i * step, (i + 1) * step)
        center = 1500 * ((4000 / 1500) ** (i / (steps - 1)))
        out[seg] = bandpass(n[seg], center, 0.5)
    env = np.abs(np.sin(np.linspace(0, np.pi, n_samples, dtype=np.float32))) ** 1.6
    return normalize(out * env)


def s16_sword_shing():
    t = t_axis(0.14)
    idx = 4.0 * np.exp(-t / 0.03)
    car = np.sin(2 * np.pi * 2400 * t + idx * np.sin(2 * np.pi * 3200 * t)).astype(np.float32)
    n = onepole_hp(noise(len(t), 16), 3000) * env_exp(len(t), 0.02)
    return normalize(mix(car * env_exp(len(t), 0.06), n * 0.5))


def s17_thunder_zap():
    t = t_axis(0.2)
    n = noise(len(t), 17)
    crack = onepole_hp(n, 1200) * env_exp(len(t), 0.05)
    rumble = sine(80, t) * env_exp(len(t), 0.12, attack=0.01) * 0.8
    return normalize(mix(crack, rumble))


def s18_heart_thud():
    t = t_axis(0.12)
    f = np.linspace(70, 45, len(t), dtype=np.float32)
    phase = 2 * np.pi * np.cumsum(f) / SR
    return normalize(np.sin(phase).astype(np.float32) * env_exp(len(t), 0.045, attack=0.006))


def s19_arrow_tick():
    t = t_axis(0.05)
    f = np.linspace(3200, 1800, len(t), dtype=np.float32)
    phase = 2 * np.pi * np.cumsum(f) / SR
    return normalize(np.sin(phase).astype(np.float32) * env_exp(len(t), 0.018, attack=0.001))


def s20_sparkle():
    parts = []
    for i, f in enumerate((2600, 3500, 4600)):
        t = t_axis(0.09)
        parts.append(sine(f, t) * env_exp(len(t), 0.035, attack=0.001) * (0.9 - 0.15 * i))
        if i < 2:
            gap = np.zeros(int(SR * 0.022), dtype=np.float32)
            parts.append(gap)
    return normalize(np.concatenate(parts))


def s21_deep_impact():
    t = t_axis(0.2)
    n = noise(len(t), 21)
    boom = sine(55, t) * env_exp(len(t), 0.09, attack=0.003)
    crunch = onepole_lp(n, 500) * env_exp(len(t), 0.04)
    return normalize(mix(boom, crunch * 0.7))


SOUNDS = [
    ("s01", "Soft click", s01_soft_click),
    ("s02", "Hard click", s02_hard_click),
    ("s03", "Metal tick", s03_metal_tick),
    ("s04", "Wood knock", s04_wood_knock),
    ("s05", "Glass tink", s05_glass_tink),
    ("s06", "Pop", s06_pop),
    ("s07", "Bubble", s07_bubble),
    ("s08", "Blip up", s08_blip_up),
    ("s09", "Blip down", s09_blip_down),
    ("s10", "8-bit coin", s10_8bit_coin),
    ("s11", "8-bit power", s11_8bit_power),
    ("s12", "Bell chime", s12_bell_chime),
    ("s13", "Ong", s13_ong),
    ("s14", "Whoosh", s14_whoosh),
    ("s15", "Swish", s15_swish),
    ("s16", "Sword shing", s16_sword_shing),
    ("s17", "Thunder zap", s17_thunder_zap),
    ("s18", "Heart thud", s18_heart_thud),
    ("s19", "Arrow tick", s19_arrow_tick),
    ("s20", "Sparkle", s20_sparkle),
    ("s21", "Deep impact", s21_deep_impact),
]


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    for sid, label, fn in SOUNDS:
        data = fn()
        peak = np.max(np.abs(data))
        dur = len(data) / SR
        path = OUT / f"{sid}.ogg"
        sf.write(str(path), data, SR, format="OGG", subtype="VORBIS")
        print(f"{sid} {label:14s} {dur*1000:5.0f} ms  peak {peak:.2f}  {path.stat().st_size:5d} B")
    print(f"\n{len(SOUNDS)} sounds -> {OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
