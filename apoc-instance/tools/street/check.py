"""What is asked of the street without a game: who gets where, what is whole, what there is to search."""
from __future__ import annotations

import math
import re
from collections import Counter, deque

import bank
import road
from scene import AIR, B, Feet, VOID
from nbt_writer import audit_blockstates, boxes_of
from tools.structures.wild.wild_kit import bumps

# Cells one must get to and cells one must not, feet at y: the marks, both shops upstairs and down, the cars that went off the road
THERE = {"the axe": (67, 1, 37), "beside the sleeper": (79, 1, 37), "the grocer's": (65, 1, 34), "his back room": (62, 1, 28), "his rooms": (64, 6, 32), "the noodle shop": (91, 1, 53), "its kitchen": (90, 1, 58),
         "the cook's rooms": (90, 6, 52), "the door of the flats": (98, 1, 30), "the van in the gully": (30, -5, 75), "the tunnel": (8, 4, 60)}
# The same of the second stretch; the marks of the story are asked for besides, by their names
BEHIND = {"the lane behind the flats": (108, 1, 24), "behind the pachinko hall's corner": (118, 1, 44), "the surgery bay": (157, 2, 31), "the ward": (158, 2, 25), "the pharmacy": (150, 2, 25), "behind the clinic": (140, 2, 21),
          "over the police box": (148, 7, 54), "the seat on the dike": (196, 8, 40), "the field to the north": (232, 0, 30), "the field to the south": (232, 0, 62), "the stair to the pad": (263, 1, 34)}
MARKS = ("tunnel", "flat", "clinic", "lobby", "guard", "yard", "porch", "far_road", "dike", "gateway", "shelter", "camp", "generator", "pad")
NOT = {"the edge": lambda x, z: x < 3 or z < 3 or z > 92 or x > 270, "the river": lambda x, z: bank.RIVER[0] <= x <= bank.RIVER[1] and z not in range(42, 48),
       "behind the houses": lambda x, z: x > 43 and z < 26 and x < 92 or 53 < x < 152 and z > 61 or 119 < x < 135 and z < 26 or 166 < x < 185 and z < 26}
SHUT = {"a shut house": lambda x, z: 26 < z < 35 and (44 < x < 60 or 68 < x < 75 or 76 < x < 91 or 126 < x < 134) or 51 < z < 60 and (70 < x < 85 or 95 < x < 101 or 104 < x < 119 or 120 < x < 135) or 53 < z < 60 and 59 < x < 67}


# The two wrecks whose shape stands in no file but in the block's own class: cells wide, high and long, and their boxes in sixteenths, nose to the north.
WRECKS = {"sedan_wreck": (2, 2, 4, ((1, 0, 0, 31, 15, 18), (1, 0, 18, 31, 26, 48), (1, 0, 48, 31, 16, 64))),
          "box_truck_wreck": (2, 3, 5, ((1, 0, 0, 31, 20, 14), (1, 0, 14, 31, 36, 30), (0, 0, 30, 32, 46, 80)))}
TURNS = {"north": lambda b: b, "east": lambda b: (16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3]), "south": lambda b: (16 - b[3], b[1], 16 - b[5], 16 - b[0], b[4], 16 - b[2]),
         "west": lambda b: (b[2], b[1], 16 - b[3], b[5], b[4], 16 - b[0])}


def own_boxes(name, props):
    """What one bumps into in a cell of a thing the wild's walker has no shape or a wrong one for; None for all others."""
    short = name.split(":")[1]
    if short == "safehouse_gate" and props["open"] == "true" or short in ("dead_reeds", "loose_hay"):      # it has gone up into its lintel; and one goes through these as through other plants
        return []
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


NOTHING = (VOID, {}, None)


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
                    self.b.cells[x, y, z] = NOTHING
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
        return b[2] >= a[2] or not any(q[4] > b[2] + 1e-6 and q[1] < high + self.HIGH - 1e-6 for q in self.under(b[0] + .5, b[1] + .5))      # nor through a floor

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


# What is as it is to be: in houses of the towns that stand here as they do there, the stair of the footbridge, broken off in the west and shut with tin in the east, and the last flight in the flats, full of furniture
CLIMBED = {"ivy", "ivy_hanging", "caged_ladder"}
KNOWN = ("tv_old", "downpipe@(76", "wall_vent@(76", "Stair@(95, 14", "Stair@(109, 11, 3", "Stair@(103, 15, 29)", "Stair@(103, 16, 28)", "Stair@(104, 17, 28)", "Stair@(144, 11, 57)", "Stair@(239, 16, 17)", "Stair@(243, 12, 16)")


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


def fall(b):
    """Of the floor that gives way: that it is one block thick over an empty room with level ground, that there is no way round it, and that who has come down gets on and gets back."""
    bad, (x, y, z) = [], b.marks["flat"]
    nine = [(x + dx, z + dz) for dx in (-1, 0, 1) for dz in (-1, 0, 1)]
    full = lambda at: at and B.is_full(at)
    for cx, cz in nine:
        if not full(b.at(cx, y - 1, cz)) or not full(b.at(cx, y - 5, cz)) or any(b.at(cx, h, cz) and "structure_block" not in b.at(cx, h, cz) for h in (y + 1, y, y - 2, y - 3, y - 4)):
            bad.append(f"the floor that gives way is not as it should be at {(cx, cz)}: " + ", ".join(f"{h} {b.at(cx, h, cz)}" for h in range(y + 1, y - 6, -1)))
    gate, kept = (b.marks["gate"][0], b.marks["gate"][2], b.marks["gate"][1]), dict(b.cells)
    try:
        for cx, cz in nine:
            b.set(cx, y, cz, "minecraft:barrier"); b.set(cx, y + 1, cz, "minecraft:barrier")
        round_ = sorted((a[0], a[1]) for a in Walk(b).runs([gate]) if a[0] > 115)
        if round_:
            bad.append(f"one gets past the flats without the floor that gives way, to {round_[:4]}, {len(round_)} columns")
        b.cells.clear(); b.cells.update(kept)
        for cx, cz in nine:
            b.set(cx, y - 1, cz, VOID)
        px, py, pz = b.marks["pit"]
        came = Walk(b).runs([(px, pz, py)])
        for name in ("clinic", "shelter", "gate"):
            mx, my, mz = b.marks[name]
            if not any(abs(c[0] - mx) <= 1 and abs(c[1] - mz) <= 1 and abs(c[2] + b.low - my) <= 1.3 for c in came):
                bad.append(f"who has come down in the flats does not get to `{name}`")
    finally:
        b.cells.clear(); b.cells.update(kept)
    return bad


SEEN_THROUGH = ("glass", "window", "fence", "mesh", "railing", "guard_pipe", "safehouse_gate", "door", "weeds", "scaffolding")


def sees(b, eye, to):
    """What is in the way from one point to another, as (x, y, z, name); None for nothing. Glass and wire are nothing."""
    far = math.dist(eye, to)
    for i in range(1, int(far * 12)):
        p = [e + (t - e) * i / (far * 12) for e, t in zip(eye, to)]
        x, y, z = map(math.floor, p)
        name, props, _ = b.get(x, y, z)
        if name in (VOID, AIR, "minecraft:barrier") or any(s in name for s in SEEN_THROUGH):
            continue
        for q in own_boxes(name, props) or (bumps(name, props) if not name.endswith("_leaves") else ((0, 0, 0, 16, 16, 16),)):
            if all(q[k] / 16 <= p[k] - (x, y, z)[k] <= q[k + 3] / 16 for k in range(3)):
                return x, y, z, name
    return None


def seen(b):
    """What the story has one see from where one stands."""
    eye = lambda name, up=1.62: (b.marks[name][0] + .5, b.marks[name][1] + up, b.marks[name][2] + .5)
    sx, sy, sz = bank.SAFE
    bad = []
    for what, a, c in (("`guard` to `yard`", eye("guard"), eye("yard", 1)), ("the door of the duty room to `yard`", (151.5, 2.62, 55.5), eye("yard", 1)), ("`porch` to `far_road`", eye("porch"), eye("far_road", 1)),
                       ("the gate to `gateway`", (sx + 2.5, sy + 2.62, sz + 15), eye("gateway", 1)), ("`dike` to the balloon", eye("dike"), (sx + 8.8, sy + 21.5, sz + 6.5)), ("`dike` to its rope", eye("dike"), (sx + 11, sy + 12.5, sz + 6.5)),
                       ("`dike` to the gate", eye("dike"), (sx + 2, sy + 2.5, sz + 15))):
        if got := sees(b, a, c):
            bad.append(f"{what}: {got[3]} at {got[:3]} is in the way")
    feet = Walk(b)                                                      # what runs at the gate finds nothing in its way on the two middle rows of the lane
    for x in range(b.marks["gateway"][0], b.marks["shelter"][0] + 1):
        for z in (44, 45):
            if not any(abs(h + b.low - 1) < .2 for h in feet.heights(x, z)):
                bad.append(f"from `gateway` to the gate {b.name(x, 1, z)} is in the way at {(x, z)}")
    far = math.dist(b.marks["dike"], b.marks["shelter"])
    if far > 90:
        bad.append(f"from the dike to the safehouse it is {far:.0f}")
    return bad


def check(b, tell=print):
    b.auto_connect_blocks()
    bad = []
    try:
        audit_blockstates({at: NOTHING if c[0] in ("minecraft:structure_block", "minecraft:barrier", "minecraft:light") else c for at, c in b.cells.items()}, lambda x, y, z: 0 <= x < b.sx and 0 <= y < b.sy and 0 <= z < b.sz)
    except AssertionError as e:
        for one in str(e).split("\n  ")[1:]:
            if not any(known in one for known in KNOWN):
                bad.append(one)
    for (x, y, z), (name, *_) in b.cells.items():
        if name == "apoc_facility:industrial_lamp" and b.cells.get((x, y + 1, z), (VOID,))[0] in (VOID, AIR):
            bad.append(f"the lamp at {(x, y + b.low, z)} hangs from nothing")
    got, foot, stuck = walked(b)
    for what, (x, y, z) in {**THERE, **BEHIND, **{f"`{name}`": b.marks[name] for name in MARKS}}.items():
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
    bad += fall(b) + seen(b)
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
