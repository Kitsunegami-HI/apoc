"""The ways StreetWalk (-PinstanceScenes=street_walk) goes through the street on foot, found by where one can go: {name: [[x, z], ...]}."""
from __future__ import annotations

import json
from heapq import heappop, heappush

from check import Walk

# Each way begins where the last one ended: (name, x, y, z of its end)
STOPS = (("kit", 13, 4, 64), ("her", 18, 4, 65), ("out", 25, 4, 63), ("bend", 42, 4, 57), ("grocer", 64, 1, 33), ("grocer_upstairs", 64, 6, 32), ("street", 69, 1, 43), ("axe", 67, 1, 37), ("beside", 74, 1, 38), ("strike", 79, 1, 37),
         ("open", 79, 1, 41), ("noodles", 91, 1, 54), ("noodles_upstairs", 91, 6, 54), ("bridge", 91, 1, 42), ("door", 98, 1, 30))


def ways(b):
    feet, out = Walk(b), {}
    x, y, z = b.marks["gate"]
    here = min(((x, z, h) for h in feet.heights(x, z)), key=lambda c: abs(c[2] + b.low - y))
    for name, gx, gy, gz in STOPS:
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
        kept = [q for i, q in enumerate(path) if i in (0, len(path) - 1) or (path[i + 1][0] - q[0], path[i + 1][1] - q[1]) != (q[0] - path[i - 1][0], q[1] - path[i - 1][1])]
        out[name] = [[q[0] + .5, q[1] + .5] for q in kept[1:] or kept]
        here = end
    return out


def tell(b, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    got = ways(b)
    path.write_text(json.dumps(got), encoding="utf-8")
    print(f"wrote {path}: " + ", ".join(f"{k} {len(v)}" for k, v in got.items()))
