import json
from pathlib import Path

from model import (
    R,
    blk,
    blocks,
    box,
    civic,
    flowerbox,
    home,
    lamp_post,
    mesh,
    pennant,
    quad,
    seat,
    tree,
    well,
)

base = Path(__file__).resolve().parents[1] / "build"

for i in range(-48, 48, 8):
    for j in range(-48, 48, 8):
        for x in range(i, i + 8):
            for z in range(j, j + 8):
                blk(x, 0, z, "sidewalk_paver" if -36 <= x <= 35 and -32 <= z <= 32 else "town_turf")
        if -32 <= i < 32:
            for f, t in [(0, "pave"), (1, "curb"), (2, "road"), (3, "curb"), (4, "pave")]:
                lo, hi = [(0, 4), (4, 4.42), (4.42, 12.58), (12.58, 13), (13, 18)][f]
                if j == 0:
                    quad(t, (i, 1.04, lo), (8, 0, 0), (0, 0, hi - lo))
for x, z in [(-26, 4), (13, 3), (27, 3), (-17, 14), (23, 14), (-31, 12), (7, 15)]:
    tree(x, z, 6, 3)
for x in range(-43, 46, 6):
    for z in range(-42, 46, 6):
        if (abs(x) > 36 or abs(z) > 35) and not (-42 <= x <= 41 and -31 <= z <= 42):
            tree(x, z, R.randint(6, 13), R.randint(3, 5))


def line(x, z, k, n, phase=0):
    for i in range(n):
        a = (i + phase) % 6
        W = [9, 8, 10, 8, 9, 9][a]
        t = ["rust", "shale", "terra", "moss", "rust", "shale"][a]
        c = ["rose", "cream", "chalk", "ochre", "cream", "sage"][a]
        col = ["blue", "red", "sea", "green", "blue", "red"][a]
        kind = ["inn", "bread", "herb", "inn", "weave", "inn"][a]
        tall = a in (0, 3)
        h = 14 if tall else (10 if a != 2 else 11)
        home(x, z, k, W, 10, h, t, c, col, kind, a in (1, 2, 4), tall)
        x += [1, 0, -1, 0][k] * (W + 1)
        z += [0, -1, 0, 1][k] * (W + 1)


line(-24, 0, 0, 4)
line(21, -1, 0, 2, 4)
line(35, 18, 2, 3, 1)
line(1, 19, 2, 4, 4)
line(-30, 15, 1, 3, 3)
line(-31, -17, 0, 5, 1)
line(32, 31, 2, 6, 1)
civic()
well(16, 8.5)
seat(10, 2.55)
seat(19.2, 14.1)
for x, z in [(-12.5, 2.5), (10.5, 14.5), (21.5, 2.5), (-24.5, 14.5)]:
    lamp_post(x, z)
for x, z in [(-26, 4), (13, 3), (27, 3), (-17, 14), (23, 14), (7, 15)]:
    for i in [-1, 1]:
        flowerbox(x + i * 1.11, 1.02, z - 0.245, 1.05)
for x in (-12, 25):
    pennant(x, 0.45, 18 if x > 0 else 19, 9.62)
for u in (-33, 43):
    for v in range(-28, 34, 2):
        if u < 0 and -16 < v < 16:
            continue
        box("leaf", u - 1, 1, v, u + 1, 2.8 + R.uniform(0, 0.7), v + 2)
        for y in range(1, 3):
            for xx in (-1, 0):
                blk(u + xx, y, v, "town_leaves")
for i in range(-29, 32, 5):
    tree(46, i, R.randint(6, 11), 3)
# Extend the square's paving under the clock.
quad("pave", (32, 1.04, 0), (3, 0, 0), (0, 0, 4))
quad("road", (32, 1.04, 4), (3, 0, 0), (0, 0, 9))
quad("pave", (32, 1.04, 13), (3, 0, 0), (0, 0, 5))

views = {
    "row": ((4, 3.25, 16.6), (-5, 8.12, 0), 58),
    "lane": ((-18, 3.1, 8), (15, 7, 8.3), 54),
    "square": ((5.5, 3.35, 13.2), (18, 7.65, 6.8), 58),
    "loft": ((19, 9.6, 14), (-2, 6.8, 0), 55),
    "herbs": ((-2.25, 2.85, 7.6), (-0.35, 3.72, 0), 53),
    "bakery": ((-11.4, 2.7, 7), (-9.2, 3.43, 0), 58),
    "dusk": ((4, 3.25, 16.6), (-5, 8.12, 0), 58),
    "evening": ((-11, 3.15, 10), (21, 7, 6), 54),
    "well": ((20, 3.62, 13.8), (15.6, 3.75, 8.1), 57),
    "bells": ((18.6, 6.4, 8.35), (35, 13.37, 8.6), 76),
    "roof": ((-14, 30, 17), (4, 7, 4), 63),
    "street": ((10, 3.1, 7.1), (-7, 5.69, 3), 55),
}


def save_scene():
    folder = base / "scene"
    (folder / "meshes").mkdir(exist_ok=True, parents=True)
    data = [{"at": [0, 0, 0], "blocks": [[n, *p] for p, n in blocks.items()]}]
    for mat, q in mesh.items():
        rel = f"scene/meshes/{mat}.json"
        image = f"guide/textures/{mat}.png"
        if not (base / image).is_file():
            raise FileNotFoundError(image)
        (base / rel).write_text(
            json.dumps(
                {"file": image, "two_sided": True, "ambientocclusion": True, "quads": q}, separators=(",", ":")
            ),
            encoding="utf8",
        )
        data.append({"mesh": rel})
    shots = []
    for n, (eye, to, fov) in views.items():
        night = n in ("dusk", "evening")
        shots.append(
            {
                "id": n,
                "out": f"guide/preview/{n}.png",
                "eye": eye,
                "look": to,
                "fov": fov,
                "width": 1680,
                "height": 1080,
                "ss": 2,
                "ambient": 0.42 if night else 0.695,
                "sky": ["526681", "E8B297"] if night else ["A8C4D1", "F5E7D1"],
                "fog": [23, 105] if night else [27, 103],
                "sun": [-0.44, 0.85, 0.58],
            }
        )
    (folder / "town.json").write_text(
        json.dumps({"scene": data, "shots": shots}, separators=(",", ":")), encoding="utf8"
    )
    print(len(blocks), "blocks,", sum(map(len, mesh.values())), "quads,", len(shots), "views")


if __name__ == "__main__":
    save_scene()
