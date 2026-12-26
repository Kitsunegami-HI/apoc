import json
from pathlib import Path

import numpy as np
from PIL import Image

out = Path(__file__).resolve().parents[1] / "build" / "guide"
a = out / "textures"
a.mkdir(exist_ok=True, parents=True)
pal = {
    "oak": "704833",
    "beam": "614431",
    "trim": "966344",
    "chestnut": "825135",
    "honey": "b18052",
    "cream": "e3d8bd",
    "linen": "f2dfb6",
    "ochre": "dfbc83",
    "sage": "a6b59b",
    "rose": "cf9276",
    "chalk": "e5decf",
    "shale": "53616a",
    "terra": "ac5940",
    "rust": "924b3b",
    "moss": "657565",
    "stone": "aba396",
    "curb": "b8ad95",
    "pave": "b7aa95",
    "road": "9f9887",
    "brick": "a2775b",
    "iron": "403936",
    "brass": "c5984c",
    "sea": "487671",
    "blue": "456376",
    "red": "a74435",
    "green": "54785e",
    "leaf": "547242",
    "bloom": "d99591",
    "wheat": "e7b656",
    "mint": "82c4ad",
    "plum": "885668",
    "soil": "45342b",
    "glass": "6d8284",
    "warm": "aa8557",
    "amber": "e8a154",
    "bottle": "60bfb8",
    "shade": "3c4247",
    "water": "749492",
    "light": "ffd577",
    "bark": "67503d",
}


def create():
    # 16 x 16 blocks per homogeneous procedural swatch; all geometry uses 32 texels per block.
    N = 512
    y, x = np.mgrid[:N, :N]
    rng = np.random.default_rng(341)

    def noise(dx, dy=None):
        dy = dy or dx
        h = rng.standard_normal((N // dy + 2, N // dx + 2))
        u, v = x // dx, y // dy
        i, j = (x % dx) / dx, (y % dy) / dy
        return (h[v, u] * (1 - i) + h[v, u + 1] * i) * (1 - j) + (h[v + 1, u] * (1 - i) + h[v + 1, u + 1] * i) * j

    for key, col in pal.items():
        C = np.array(list(bytes.fromhex(col)), float)
        t = noise(56) * 5 + noise(13) * 3 + noise(5) * 2 + noise(1) * 2.6
        if key in ("beam", "oak", "trim", "chestnut", "honey", "bark"):
            t += noise(26, 2) * 7 + noise(6, 1) * 5 + 4 * np.sin(y * 1.3 + noise(24, 5) * 1.7)
            if key in ("oak", "chestnut"):
                t += np.where(y % 9 == 0, -23, np.where(y % 9 == 1, 10, 0))
        if key in ("stone", "curb", "pave", "road", "brick", "terra", "rust", "shale", "moss"):
            roof = key in ("terra", "rust", "shale", "moss")
            wid, hi = {
                "stone": (21, 10),
                "pave": (16, 12),
                "road": (13, 9),
                "brick": (14, 7),
                "curb": (26, 12),
            }.get(key, (9, 9))
            j = y // hi
            shift = (j % 2) * (wid // 2)
            i = (x + shift) // wid
            u = (x + shift) % wid
            v = y % hi
            q = rng.standard_normal((84, 84))[j, i]
            t += q * 8 + noise(4) * 3
            if roof:
                t += (
                    v * 2
                    - 9
                    + np.where(v == 0, -36, np.where(v == hi - 1, 15, 0))
                    + np.where(u == 0, -23, np.where(u == 1, 9, 0))
                )
                t -= ((u < 2) | (u >= wid - 1)) * (v > hi - 3) * 15
            else:
                d = np.minimum(np.minimum(u, wid - u), np.minimum(v, hi - v)) + noise(3) * 0.26
                t += np.where(d < 0.7, -42, np.where((d < 1.6) & ((u < 2) | (v < 2)), 12, 0))
                t -= ((np.minimum(u, wid - u) + np.minimum(v, hi - v)) < 2.4) * 17
        if key in ("glass", "warm", "amber"):
            t += np.sin(0.25 * (x + y)) * 6 + noise(26) * 8
            t += np.where(((x + y) % 11 == 0) | ((x - y) % 11 == 0), -53, 0)
        if key in ("red", "blue", "green", "sea", "linen"):
            t += np.cos(x * 0.68 + noise(12) * 0.25) * 3.5 + ((x + y) % 2) * 2
        if key == "water":
            t += noise(12, 2) * 11
        rgb = C + t[:, :, None] * np.array([1.04, 1, 0.87])
        Image.fromarray(np.uint8(np.clip(rgb, 0, 255))).save(a / (key + ".png"))


if __name__ == "__main__":
    create()
    (out / "palette.json").write_text(
        json.dumps({n: "#" + v.upper() for n, v in pal.items()}, indent=2), encoding="utf8"
    )
    from lamp import make_lamp

    make_lamp()
    print(len(pal), "swatches saved in guide/textures")
