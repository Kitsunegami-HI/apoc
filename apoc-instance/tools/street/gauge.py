"""The numbers of docs/scene-content.md for this street, by the towns' own yardstick (tools/city/lib/measure), beside what is usual there. It wants numpy and Pillow:

    uv run --project tools/art python -B -X utf8 apoc-instance/tools/street/gauge.py
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import layout  # noqa: E402
from look import SHOTS, cells  # noqa: E402
from scene import B, WIDE  # noqa: E402

import numpy as np  # noqa: E402
from lib import measure as M, picture  # noqa: E402

AWAY = 37 - 32                          # the pavement of the north side comes to the first row of a chunk, as in a town


class Stretch(M.District):
    def __init__(self, b):
        self.cells = {(x, y, z - AWAY): s for (x, y, z), s in cells(b).items() if 0 <= y < 48 and z >= AWAY}
        long = WIDE // 16 + 1
        self.plan, self.roads = ["." * long] * 6, {(x, 2): "minor" for x in range(long)}
        self.states = [B.AIR, *sorted(set(self.cells.values()))]
        number = {s: i for i, s in enumerate(self.states)}
        self.grid = np.zeros((WIDE + 14, 48, 100), int)
        for c, s in self.cells.items():
            self.grid[c] = number[s]
        self.homes = np.zeros((long + 2, 10), bool)
        self.shapes = np.array([M.shape(s) if i else np.zeros((16, 16, 16), bool) for i, s in enumerate(self.states)])
        of = lambda what: np.array([what(B.short(s), s) for s in self.states], bool)
        self.green = of(lambda n, s: n in M.PLANTS or n in ("fern", "town_trunk", "town_branch"))
        self.sign = of(lambda n, s: n.startswith(M.ON_A_WALL) or n in ("standing_board", "lantern_red", "noren") and M.signs.says(s) is not None)
        self.thin = of(lambda n, s: n in M.CARS or n.startswith(("utility_pole", "overhead_wires", "street_lamp", "traffic_light", "gantry")))
        self.wall = of(lambda n, s: M.is_wall(n) or n.startswith(("highway", "roof_t", "rough_rock", "dry_stone")) or n.endswith(("_slab", "_stairs")) or n in M.OPENINGS | {"timber_post", "steel_post", "wire_mesh_fence"})
        chest = of(lambda n, s: s != B.AIR and (n not in M.PLANTS or n == "garden_hedge") and max((q[4] for q in B.boxes(s)), default=0) >= 12)
        self.low, self.high = chest[self.grid[:, 1]], chest[self.grid[:, 2]]

    def seen(self, eye, look):
        """As `view`, from one of the places the pictures are taken from."""
        hit, c = M.rays(self.grid, self.shapes, np.array((eye[0], eye[1], eye[2] - AWAY)), np.subtract(look, eye))
        signs = {}
        for s, at in zip(hit[self.sign[hit]], c[self.sign[hit]]):
            name = B.short(self.states[s])
            signs[name, B.split(self.states[s])[1].get("of"), tuple(int(v) // 4 for v in at)] = signs.get((name, B.split(self.states[s])[1].get("of"), tuple(int(v) // 4 for v in at)), 0) + 1
        green, up = self.green[hit], c[:, 1] > 0
        share = lambda on: 100 * (on & (hit > 0)).mean()
        return dict(sky=100 * (hit == 0).mean(), ground=share(~up & ~green), green=share(green), walls=share(up & ~green & ~self.thin[hit] & self.wall[hit]), signs=len({k[:2] for k, n in signs.items() if n >= .001 * len(hit)}))


if __name__ == "__main__":
    b = layout.build()
    b.auto_connect_blocks()
    d = Stretch(b)
    for what, lots in (("the street, x 48 to 95", (3, 4, 5)), ("the street past the footbridge, x 112 to 175", (7, 8, 9, 10))):
        got = {}
        for x in lots:
            for k, v in d.stretch(x, 2, "x").items():
                got.setdefault(k, []).extend(v)
        M.table(what, got, {k: M.STREET[k]["minor"] for k in got})
    print("  what one sees, %:" + " " * 18 + "sky  ground  walls  green  signs")
    for name in ("4_bend", "5_mouth", "6_street", "7_grocer", "9_middle", "b_bridge", "d_looking_back", "p_out", "p_east", "p_bridge", "q_clinic", "s_rest", "s_steps", "t_dike"):
        eye, look, *_ = SHOTS[name]
        v = d.seen(eye, look)
        print(f"  {name:32}{v['sky']:6.0f}{v['ground']:8.0f}{v['walls']:7.0f}{v['green']:7.0f}{v['signs']:7}")
    # the two shops, storey by storey
    import houses
    for h in (houses.grocer(), houses.noodles()):
        h.lots = (1, 1)
        inside = h.joined()
        for i, storey in enumerate(picture.storeys(h, inside)):
            full = M.furnished(inside, storey)
            print(f"  {h.name_}, storey {i}: furniture on 100 of its floor and floor within 2 of some, %: {full and [round(v) for v in full]}")
