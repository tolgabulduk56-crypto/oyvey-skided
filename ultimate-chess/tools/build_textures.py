"""Creates the material sheet of the boards and pieces: 4 x 4 tiles of 128 pixels.

Tiles 0-7 are brightness patterns that are multiplied with a color, tiles 8-15 are soft shapes with
alpha. Usage: python3 tools/build_textures.py <materials.png>
"""
import sys
import numpy as np
from PIL import Image

N = 128
rng = np.random.default_rng(7)


def noise(cx, cy, octaves=4, seed=0):
    """Smooth noise in 0..1 with cx by cy cells that repeats at the borders."""
    g = np.random.default_rng(seed)
    out = np.zeros((N, N))
    total = 0
    for o in range(octaves):
        w, h = cx << o, cy << o
        grid = g.random((h, w))
        x = np.arange(N) / N * w
        y = np.arange(N) / N * h
        x0, y0 = x.astype(int), y.astype(int)
        fx, fy = x - x0, y - y0
        fx, fy = fx * fx * (3 - 2 * fx), (fy * fy * (3 - 2 * fy))[:, None]
        a = grid[y0 % h][:, x0 % w] * (1 - fx) + grid[y0 % h][:, (x0 + 1) % w] * fx
        b = grid[(y0 + 1) % h][:, x0 % w] * (1 - fx) + grid[(y0 + 1) % h][:, (x0 + 1) % w] * fx
        out += (a * (1 - fy) + b * fy) / 2 ** o
        total += 1 / 2 ** o
    return out / total


def grey(v):
    v = np.clip(v, 0, 1)
    return np.dstack([v, v, v, np.ones_like(v)])


def soft(a):
    return np.dstack([np.ones((N, N, 3)), np.clip(a, 0, 1)])


y, x = np.mgrid[0:N, 0:N]
u, v = (x + 0.5) / N * 2 - 1, (y + 0.5) / N * 2 - 1
r = np.hypot(u, v)


def wood(rings, contrast, seed, pores):
    warp = noise(3, 1, 3, seed) * 1.7 + noise(2, 2, 2, seed + 1) * 0.6
    lines = 0.5 + 0.5 * np.sin((x / N * rings + warp * 1.6) * 2 * np.pi)
    fibre = noise(48, 3, 2, seed + 2)
    return grey(0.97 - contrast * (lines ** 1.5) * 0.7 - pores * (fibre - 0.35) - 0.06 * noise(3, 2, 2, seed + 3))


veins = np.abs(noise(3, 3, 5, 40) - 0.5) * 2
marble = 0.98 - 0.34 * np.exp(-(veins * 13) ** 2) - 0.07 * noise(4, 4, 4, 41)
brushed = 0.9 + 0.1 * noise(2, 64, 2, 50) - 0.08 * noise(3, 3, 3, 51)
felt = 0.86 + 0.14 * noise(32, 32, 2, 60)
panel = np.full((N, N), 0.72)
for k in range(0, N, 32):
    panel[k:k + 1, :] = 0.95
    panel[:, k:k + 1] = 0.95
panel += 0.05 * noise(8, 8, 2, 61)
stripes = 0.8 + 0.2 * (np.sin(y / N * 32 * np.pi) > 0)

box = np.maximum(np.abs(u), np.abs(v))
smooth = lambda a, b, t: (lambda s: s * s * (3 - 2 * s))(np.clip((t - a) / (b - a), 0, 1))
corner = np.hypot(np.maximum(np.abs(u) - 0.55, 0), np.maximum(np.abs(v) - 0.55, 0))

tiles = [
    grey(np.ones((N, N))),
    wood(3, 0.13, 10, 0.12),
    wood(5, 0.34, 20, 0.3),
    wood(2, 0.2, 30, 0.42),
    grey(marble),
    grey(brushed),
    grey(felt),
    grey(panel),
    soft(np.exp(-(r * 2.1) ** 2) * (1 - smooth(0.85, 1.0, r))),
    soft(1 - smooth(0.0, 0.43, corner)),
    soft(0.85 * (1 - smooth(0.25, 0.98, r))),
    soft(smooth(0.66, 0.72, r) * (1 - smooth(0.9, 0.96, r))),
    soft(1 - smooth(0.86, 0.96, r)),
    soft(np.maximum(smooth(0.72, 0.99, box) * 0.95, 0.1)),
    grey(stripes),
    soft(np.clip(0.06 / (np.abs(u) + 0.03) * 0.06 / (np.abs(v) + 0.03), 0, 1) * (1 - smooth(0.7, 1.0, r)) + np.exp(-(r * 5) ** 2)),
]
sheet = np.vstack([np.hstack(tiles[i:i + 4]) for i in range(0, 16, 4)])
Image.fromarray((np.clip(sheet, 0, 1) * 255).round().astype(np.uint8), "RGBA").save(sys.argv[1], optimize=True)
