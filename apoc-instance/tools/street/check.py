"""What is asked of the street without a game: who gets where, what is whole, what there is to search."""
from __future__ import annotations

import math
import re
from collections import Counter, deque

from scene import AIR, B, Feet, VOID
from nbt_writer import audit_blockstates, boxes_of

# Cells one must get to and cells one must not, feet at y: the marks, both shops upstairs and down, the cars that went off the road
THERE = {"the axe": (67, 1, 37), "beside the sleeper": (79, 1, 37), "the grocer's": (65, 1, 34), "his back room": (62, 1, 28), "his rooms": (64, 6, 32), "the noodle shop": (91, 1, 53), "its kitchen": (90, 1, 58),
         "the cook's rooms": (90, 6, 52), "the door of the flats": (98, 1, 30), "the van in the gully": (30, -5, 75), "the tunnel": (8, 4, 60)}
NOT = {"past the bridge": lambda x, z: x > 102, "the edge": lambda x, z: x < 3 or z < 3 or z > 92,
       "behind the houses": lambda x, z: x > 43 and z < 26 and x < 92 or x > 53 and z > 61}
SHUT = {"a shut house": lambda x, z: 26 < z < 35 and (44 < x < 60 or 68 < x < 75 or 76 < x < 91) or 51 < z < 60 and (70 < x < 85 or 95 < x < 101) or 53 < z < 60 and 59 < x < 67}


# The two wrecks whose shape stands in no file but in the block's own class: cells wide, high and long, and their boxes in sixteenths, nose to the north.
WRECKS = {"sedan_wreck": (2, 2, 4, ((1, 0, 0, 31, 15, 18), (1, 0, 18, 31, 26, 48), (1, 0, 48, 31, 16, 64))),
          "box_truck_wreck": (2, 3, 5, ((1, 0, 0, 31, 20, 14), (1, 0, 14, 31, 36, 30), (0, 0, 30, 32, 46, 80)))}
TURNS = {"north": lambda b: b, "east": lambda b: (16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3]), "south": lambda b: (16 - b[3], b[1], 16 - b[5], 16 - b[0], b[4], 16 - b[2]),
         "west": lambda b: (b[2], b[1], 16 - b[3], b[5], b[4], 16 - b[0])}


def own_boxes(name, props):
    """What one bumps into in a cell of a thing the wild's walker has no shape or a wrong one for; None for all others."""
    short = name.split(":")[1]
    if short == "broken_slab":                                          # it takes every name that ends so for half a block
        return boxes_of(name, props)
    if short not in WRECKS:
        return None
    w, h, _, body = WRECKS[short]
    part = int(props["part"])
    x, y, z = 16 * (part % w), 16 * (part // w % h), 16 * (part // (w * h))
    out = []
    for q in body:
        cut = [max(q[0], x) - x, max(q[1], y) - y, max(q[2], z) - z, min(q[3], x + 16) - x, min(q[4], y + 16) - y, min(q[5], z + 16) - z]
        if all(cut[i] < cut[i + 3] for i in range(3)):
            out.append(TURNS[props["facing"]](cut))
    return out


class Walk(Feet):
    """As the wild's, but the glass doors of shops open too, and a mark is nothing."""

    def column(self, x, z):
        if (x, z) not in self.columns:
            kept, more = {}, []
            for y in range(self.b.sy):
                cell = self.b.cells.get((x, y, z))
                if not cell:
                    continue
                own = own_boxes(*cell[:2]) if cell[0].startswith("apoc_facility:") else None
                if own is not None or cell[0].endswith(("shop_door_glass", "structure_block", ":light")):
                    kept[x, y, z] = cell
                    self.b.cells[x, y, z] = (VOID, {}, None)
                    more += [(x + q[0] / 16, y + q[1] / 16, z + q[2] / 16, x + q[3] / 16, y + q[4] / 16, z + q[5] / 16) for q in own or ()]
            super().column(x, z)
            self.columns[x, z] += more
            self.b.cells.update(kept)
        return self.columns[x, z]

    # Who runs and jumps: over a gap of three on the level or down, of two if it is a block higher there
    LEAPS = tuple((dx, dz, math.hypot(dx, dz)) for dx in range(-4, 5) for dz in range(-4, 5) if 1.1 < math.hypot(dx, dz) <= 4.2)

    def leap(self, a, b, far):
        """Whether one gets from a to b, both (x, z, height), in one jump: up a block and a quarter at most, with nothing in the way at the height of the higher one."""
        if b[2] - a[2] > 1.25 or b[2] - a[2] > .3 and far > 3.7:
            return False
        high, n = max(a[2], b[2]) + .02, int(far * 3)
        for k in range(1, n + 1):
            t = k / n
            for q in self.under(a[0] + .5 + t * (b[0] - a[0]), a[1] + .5 + t * (b[1] - a[1])):
                if q[1] < high + 1.8 and q[4] > high + .05:
                    return False
        return True

    def runs(self, seeds, leaps=True, down=64):
        """{(x, z, height): where one came there from} for whoever walks, jumps up and, with `leaps`, jumps over gaps."""
        came = {(x, z, h): None for x, z, y in seeds for h in self.heights(x, z) if abs(h + self.b.low - y) <= 1}
        walk, jump = deque(came), deque()
        while walk or jump:
            if walk:
                a = walk.popleft()
                for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    for h in self.heights(a[0] + dx, a[1] + dz):
                        n = (a[0] + dx, a[1] + dz, h)
                        if n not in came and self.over(a, n, 1.25, down):
                            came[n] = a
                            walk.append(n)
                jump.append(a)
                continue
            a = jump.popleft()
            if not leaps:
                continue
            for dx, dz, far in self.LEAPS:
                for h in self.heights(a[0] + dx, a[1] + dz):
                    n = (a[0] + dx, a[1] + dz, h)
                    if n not in came and self.leap(a, n, far):
                        came[n] = a
                        walk.append(n)
        return came

    def lost(self, came, home):
        """Of the places in `came` those from which nobody gets back to `home`, by foot or by a jump."""
        ways, todo = {}, deque()
        for a in came:
            if a in home:
                continue
            for dx, dz, far in (*((dx, dz, 1) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))), *self.LEAPS):
                for h in self.heights(a[0] + dx, a[1] + dz):
                    n = (a[0] + dx, a[1] + dz, h)
                    if n in came and (self.over(a, n, 1.25, 64) if far == 1 else self.leap(a, n, far)):
                        ways.setdefault(n, []).append(a)
        safe = set(home)
        todo.extend(n for n in ways if n in safe)
        while todo:
            for a in ways.get(todo.popleft(), ()):
                if a not in safe:
                    safe.add(a)
                    todo.append(a)
        return set(came) - safe


# What is as it is to be: in houses of the towns that stand here as they do there, and the stair of the footbridge, broken off
CLIMBED = {"ivy", "ivy_hanging", "caged_ladder", "steel_scaffolding"}
KNOWN = ("tv_old", "downpipe@(76", "wall_vent@(76", "Stair@(95, 14")


def walked(b):
    """({(x, z): heights}, the same for who only walks, columns one does not come back from) for whoever runs and jumps through the street."""
    feet = Walk(b)
    start = [(b.marks["gate"][0], b.marks["gate"][2], b.marks["gate"][1])]
    on_foot = feet.walk(start, up=1.25, down=64)
    came = feet.runs(start)
    home = {(x, z, h) for (x, z), hs in on_foot[0].items() if (x, z) not in on_foot[1] for h in hs}
    got = {}
    for x, z, h in came:
        got.setdefault((x, z), []).append(h)
    return got, on_foot[0], on_foot[1] | {(x, z) for x, z, h in feet.lost(came, home)}


def check(b, tell=print):
    b.auto_connect_blocks()
    bad = []
    try:
        audit_blockstates(b.cells, lambda x, y, z: 0 <= x < b.sx and 0 <= y < b.sy and 0 <= z < b.sz)
    except AssertionError as e:
        for one in str(e).split("\n  ")[1:]:
            x = int(re.search(r"\((\d+), \d+, \d+\)", one)[1])
            if x < 103 and not any(known in one for known in KNOWN):       # what is beyond the bridge is a front with nothing behind it
                bad.append(one)
    for (x, y, z), (name, *_) in b.cells.items():
        if name == "apoc_facility:industrial_lamp" and b.cells.get((x, y + 1, z), (VOID,))[0] in (VOID, AIR):
            bad.append(f"the lamp at {(x, y + b.low, z)} hangs from nothing")
    got, foot, stuck = walked(b)
    for what, (x, y, z) in THERE.items():
        near = [h for dx in (-1, 0, 1) for dz in (-1, 0, 1) for h in foot.get((x + dx, z + dz), ())]
        if not any(abs(h + b.low - y) <= 1.3 for h in near):
            bad.append(f"nobody gets to {what}, {(x, y, z)}")
    for what, over in (*NOT.items(), *SHUT.items()):                    # by a jump from a roof one may get in by an upper window, if one gets out again
        at = sorted((x, z, [h + b.low for h in hs]) for (x, z), hs in (got if what in NOT else foot).items() if over(x, z))
        if at:
            bad.append(f"one gets into {what}: {at[:6]}, {len(at)} columns")
    up = sorted({(x, y + b.low, z) for (x, y, z), (name, *_) in b.cells.items() if name.split(":")[1] in CLIMBED
                 and any(-.6 <= y - h <= 2.6 for dx in (-1, 0, 1) for dz in (-1, 0, 1) for h in foot.get((x + dx, z + dz), ()))})
    if up:
        bad.append(f"one may climb out by {up[:8]}")
    if stuck:
        bad.append(f"one falls in and does not get out again: {sorted(stuck)[:12]}, {len(stuck)} columns")
    finds = Counter()
    solid = lambda x, y, z: (c := b.cells.get((x, y, z))) and c[0] not in (VOID, AIR) and B.is_full(B.join(*c[:2]))
    for (x, y, z), (name, props, _) in b.cells.items():
        if name not in (VOID, AIR) and (kind := B.searchable(B.join(name, props))):
            at = lambda x, z: any(abs(h - y) <= 2.2 for h in foot.get((x, z), ()))
            reach = any(at(x + dx, z + dz) or at(x + 2 * dx, z + 2 * dz) and not solid(x + dx, y, z + dz) for dx, dz in B.STEP.values())
            finds[name.split(":")[1], kind.split(":")[-1], "in reach" if reach else "shut away"] += 1
    n = sum(1 for name, *_ in b.cells.values() if name not in (VOID, AIR))
    lights = Counter(name.split(":")[1] for name, props, _ in b.cells.values() if props.get("state") == "on")
    tell(f"{n} blocks, {len({(c[0], tuple(sorted(c[1].items()))) for c in b.cells.values()})} states, lights {dict(lights)}, {len(foot)} columns one walks to, {len(got)} with jumps from roof to roof")
    tell("to search: " + ", ".join(f"{v} {k[0]} ({k[1]}, {k[2]})" for k, v in sorted(finds.items(), key=lambda i: (i[0][2], i[0][0]))))
    return bad, foot


def way(b, there, leaps=True):
    """How one gets to the first place of which `there(x, z, y)` is true, for whoever has to stop it: [(x, z, y)]."""
    x, y, z = b.marks["gate"]
    came = Walk(b).runs([(x, z, y)], leaps)
    end = next((a for a in came if there(a[0], a[1], a[2] + b.low)), None)
    out = []
    while end:
        out.append((end[0], end[1], end[2] + b.low))
        end = came[end]
    return out[::-1]
