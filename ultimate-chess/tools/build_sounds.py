"""Synthesises all sounds of the mod, so that nothing has to be licensed from elsewhere.

usage: build_sounds.py <assets/ultimatechess/sounds>   (needs numpy and oggenc)
"""
import pathlib
import subprocess
import sys
import tempfile
import wave

import numpy as np

RATE = 44100
rng = np.random.default_rng(64)


def t(seconds):
    return np.arange(int(RATE * seconds)) / RATE


def lowpass(x, hz):
    f = np.fft.rfft(x)
    freq = np.fft.rfftfreq(len(x), 1 / RATE)
    return np.fft.irfft(f / (1 + (freq / hz) ** 4), len(x))


def knock(seconds, tones, noise, body=1.0):
    """A piece of wood hitting wood: a few quickly fading modes and a short burst of noise."""
    x = t(seconds)
    out = np.zeros_like(x)
    for hz, level, fade in tones:
        out += level * np.sin(2 * np.pi * hz * x * (1 - 0.02 * x)) * np.exp(-x / fade)
    burst = lowpass(rng.standard_normal(len(x)), 3800) * np.exp(-x / 0.006)
    return body * out + noise * burst


def bell(hz, seconds, fade, partials=((1, 1), (2.01, 0.35), (3.02, 0.12))):
    x = t(seconds)
    attack = np.minimum(1, x / 0.004)
    return attack * sum(a * np.sin(2 * np.pi * hz * k * x) * np.exp(-x * k / fade) for k, a in partials)


def join(*parts):
    """Mixes (start time, signal) pairs."""
    n = max(int(RATE * s) + len(p) for s, p in parts)
    out = np.zeros(n)
    for s, p in parts:
        i = int(RATE * s)
        out[i:i + len(p)] += p
    return out


WOOD = [(310, 0.9, 0.035), (620, 0.5, 0.022), (1130, 0.3, 0.012), (1980, 0.16, 0.007)]
LOW = [(190, 1.0, 0.05), (415, 0.55, 0.03), (890, 0.3, 0.014)]

move = knock(0.22, WOOD, 0.45)
sounds = {
    "move": move,
    "capture": join((0, 0.8 * knock(0.2, [(430, 0.8, 0.02), (990, 0.5, 0.012), (2200, 0.3, 0.006)], 0.8)), (0.045, knock(0.25, LOW, 0.5))),
    "castle": join((0, move), (0.13, 0.95 * knock(0.24, LOW, 0.4))),
    "check": join((0, 0.8 * move), (0.02, 0.5 * bell(880, 0.5, 0.16)), (0.1, 0.45 * bell(1174, 0.5, 0.2))),
    "promote": join((0, 0.8 * move), (0.05, 0.4 * bell(659, 0.6, 0.2)), (0.12, 0.4 * bell(880, 0.6, 0.2)), (0.19, 0.45 * bell(1318, 0.8, 0.3))),
    "illegal": 0.7 * lowpass(np.sign(np.sin(2 * np.pi * 150 * t(0.13))) * np.exp(-t(0.13) / 0.07), 900),
    "click": 0.6 * knock(0.06, [(1500, 0.6, 0.006), (2600, 0.35, 0.004)], 0.2),
    "start": join((0, 0.8 * move), (0.05, 0.38 * bell(523, 0.7, 0.25)), (0.17, 0.38 * bell(784, 0.9, 0.3))),
    "win": join(*[(0.11 * i, 0.42 * bell(hz, 1.1, 0.4)) for i, hz in enumerate((523, 659, 784, 1046))]),
    "loss": join(*[(0.16 * i, 0.42 * bell(hz, 1.0, 0.35)) for i, hz in enumerate((440, 370, 294))]),
    "draw": join((0, 0.42 * bell(494, 0.9, 0.35)), (0.16, 0.42 * bell(494, 1.0, 0.35))),
    "low_time": join(*[(0.16 * i, 0.5 * bell(1244, 0.14, 0.05)) for i in range(3)]),
    "correct": join((0, 0.45 * bell(784, 0.4, 0.14)), (0.09, 0.5 * bell(1174, 0.6, 0.22))),
    "wrong": join((0, 0.5 * bell(277, 0.35, 0.14, ((1, 1), (1.5, 0.5)))), (0.11, 0.5 * bell(208, 0.5, 0.18, ((1, 1), (1.5, 0.5))))),
    "notify": join((0, 0.4 * bell(988, 0.5, 0.18)), (0.1, 0.4 * bell(1318, 0.7, 0.25))),
    "pulse": 0.6 * np.sin(2 * np.pi * (520 * t(0.35) - 420 * t(0.35) ** 2)) * np.exp(-t(0.35) / 0.1) * np.minimum(1, t(0.35) / 0.01),
    "sit": join((0, 0.6 * knock(0.2, [(120, 1, 0.05), (260, 0.5, 0.03)], 0.25)), (0.05, 0.25 * lowpass(rng.standard_normal(int(RATE * 0.22)), 900) * np.hanning(int(RATE * 0.22)))),
}

target = pathlib.Path(sys.argv[1])
target.mkdir(parents=True, exist_ok=True)
with tempfile.TemporaryDirectory() as tmp:
    for name, x in sounds.items():
        fade = int(RATE * 0.01)
        x = np.concatenate([x, np.zeros(200)])
        x[-fade - 200:-200] *= np.linspace(1, 0, fade)
        x = 0.8 * x / np.max(np.abs(x))
        wav = pathlib.Path(tmp) / (name + ".wav")
        with wave.open(str(wav), "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes((x * 32767).astype("<i2").tobytes())
        subprocess.run(["oggenc", "-Q", "-q", "4", "-o", str(target / (name + ".ogg")), str(wav)], check=True)
print(len(sounds), "sounds")
