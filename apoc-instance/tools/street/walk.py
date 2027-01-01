"""The ways PrologueScenes (-PinstanceScenes=prologue) goes through the street on foot, found by where one can go: {name: [[x, z], ...]}; and
where what is used on the way stands: {"things": {name: [x, y, z]}}, in the template's blocks."""
from __future__ import annotations

import json
from heapq import heappop, heappush

from check import Walk

# Each way begins where the last one ended, but after one without a name, from there: (name, x, y, z of its end)
STOPS = (("kit", 13, 4, 64), ("her", 18, 4, 65), ("out", 25, 4, 63), ("bend", 42, 4, 57), ("grocer", 64, 1, 33), ("street", 69, 1, 43), ("axe", 67, 1, 37), ("beside", 74, 1, 38), ("strike", 79, 1, 37),
         ("open", 79, 1, 41), ("noodles", 91, 1, 54), ("bridge", 91, 1, 42), ("door", 98, 1, 30), ("flat", 112, 5, 30),
         (None, 112, 1, 30), ("splints", 113, 1, 31), ("lane", 140, 1, 44), ("clinic", 154, 1, 40), ("hall", 151, 2, 32), ("dressings", 151, 2, 31), ("out_again", 151, 2, 37), ("guard", 149, 1, 54), ("yard_door", 150, 1, 55),
         ("porch", 151, 2, 37), ("burn_dressings", 154, 2, 31), ("her_burnt", 151, 2, 36), ("surgery_kit", 161, 2, 31), ("bed", 159, 2, 31), ("steps", 182, 1, 44), ("dike", 195, 8, 44), ("gateway", 228, 1, 44),
         ("shelter", 249, 1, 44), ("generator", 257, 1, 45), ("pad", 260, 7, 45))
DOOR = 151                              # the clinic's door, whose leaf takes a quarter of the way where it stands open: he keeps to the other side
INNER, BETWEEN = 155, 32.0                # the double door to the bed, along x: he goes through between its two leaves
# What he uses, by what it is called in the template
THINGS = {"apoc_facility:safehouse_generator": "generator", "apoc_raid:pickup_beacon": "beacon", "apoc_medical:surgery_bed": "bed"}


def ways(b):
    feet, out = Walk(b), {}
    x, y, z = b.marks["gate"]
    here = min(((x, z, h) for h in feet.heights(x, z)), key=lambda c: abs(c[2] + b.low - y))
    for name, gx, gy, gz in STOPS:
        if name is None:
            here = min(((gx, gz, h) for h in feet.heights(gx, gz)), key=lambda c: abs(c[2] + b.low - gy))
            continue
        came, todo, end = {here: None}, [(0, here)], None
        cost = {here: 0}
        while todo:
            c, a = heappop(todo)
            if (a[0], a[1]) == (gx, gz) and abs(a[2] + b.low - gy) <= 1:
                end = a
                break
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for h in feet.heights(a[0] + dx, a[1] + dz):
                    n = (a[0] + dx, a[1] + dz, h)
                    # not over what stands about if there is a way round it, and not by one who is asleep
                    much = c + 1 + 6 * (h - a[2] > .6) + 2 * (h - a[2] > .1) + (30 if name in ("noodles", "street") and abs(n[0] - 80) < 2 and n[1] < 39 else 0)
                    if much < cost.get(n, 1e9) and feet.over(a, n, 1.05, 3):
                        came[n], cost[n] = a, much
                        heappush(todo, (much, n))
        if end is None:
            raise SystemExit(f"no way to {name}")
        path, a = [], end
        while a:
            path.append(a)
            a = came[a]
        path = path[::-1]
        kept = [i for i, q in enumerate(path) if i in (0, len(path) - 1) or (path[i + 1][0] - q[0], path[i + 1][1] - q[1]) != (q[0] - path[i - 1][0], q[1] - path[i - 1][1])]
        go = {i: [path[i][0] + (.38 if path[i][0] == DOOR else .5), path[i][1] + .5] for i in kept[1:] or kept}
        for i, q in enumerate(path):
            if q[0] == INNER and abs(q[1] + .5 - BETWEEN) < 1:
                go.pop(i, None)
                go.update({j: [path[j][0] + .5, BETWEEN] for j in (i - 1, i + 1)})
        out[name] = [go[i] for i in sorted(go)]
        here = end
    return out


def things(b):
    out = {}
    for (x, y, z), (name, _, tag) in sorted(b.cells.items(), reverse=True):
        kind = str((tag or {}).get("type", ""))
        if "prologue_" in kind:
            out[kind.split("prologue_")[1].strip("')")] = [x, y, z]
        elif name in THINGS:
            out[THINGS[name]] = [x, y, z]
    return out


def tell(b, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    got = ways(b)
    path.write_text(json.dumps({**got, "things": things(b)}), encoding="utf-8")
    print(f"wrote {path}: " + ", ".join(f"{k} {len(v)}" for k, v in got.items()))
