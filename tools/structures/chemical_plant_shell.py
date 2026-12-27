"""The chemical plant's outside: ground, fence, buildings, vessels, pipes, and what hangs on its walls (build_chemical_plant.py calls these).

Coordinates are the plant's own: X 0..127 from west to east, Z 0..127 from the railway (north) to the road, y = 0 the ground, 1 what
one stands at on it. Everything that is broken here broke the same night: the main at the third reactor went, in the pit of the hall.
The blast took the roof over it (the second tooth and the third) and blew the glass of the west wall out into the lane.
"""
from __future__ import annotations

import math
import random

from fitter import A, AIR, Fitter
from nbt_writer import CW, DIR_VEC, OPP, big

BLUE, RUST, BLOCKS = "town_corrugated_blue", "town_corrugated_rust", "town_block_wall"
CONCRETE, QUAY, TRUSS, GIRDER = "weathered_concrete", "quay_concrete", "gantry_steel_truss", "highway_girder"
TIN, SHELL, GRATE, RAIL = "roof_tin_red", "tank_shell", "metal_catwalk", "catwalk_railing"

# The hall: its teeth begin at every eighth row, the glass of each looks north
HALL = (48, 36, 92, 92)
EAVE = 17
TEETH = range(36, 92, 8)
# Where the roof came down
HOLE = (56, 69, 45, 59)


def _at(name: str) -> str:
    return name if ":" in name else A + name


class Face:
    """One outside wall: cells are told by how far along it they are (x, or z), how high, and how far out from it."""

    def __init__(self, f: Fitter, facing: str, plane: int, seed: str) -> None:
        self.f, self.w, self.facing, self.plane = f, f.w, facing, plane
        self.rng = random.Random(f"chemical_plant {seed}")
        self.along_x = facing in ("north", "south")
        self.out = 1 if facing in ("south", "east") else -1

    def at(self, a: int, y: int, out: int = 0) -> tuple[int, int, int]:
        p = self.plane + self.out * out
        return (a, y, p) if self.along_x else (p, y, a)

    def set(self, name: str, a: int, y: int, out: int = 0, **props) -> None:
        self.w.set(*self.at(a, y, out), _at(name), {k: str(v) for k, v in props.items()})

    def fill(self, name: str, a0: int, a1: int, y0: int, y1: int, out: int = 0, **props) -> None:
        for a in range(a0, a1 + 1):
            for y in range(y0, y1 + 1):
                self.set(name, a, y, out, **props)

    def hang(self, name: str, a, y, out: int = 1, **props) -> None:
        """Hung on it, looking out. Not where something is already."""
        for aa in ([a] if isinstance(a, int) else a):
            for yy in ([y] if isinstance(y, int) else range(y[0], y[1] + 1)):
                self.f.put(name, *self.at(aa, yy, out), self.facing, **props)

    def pier(self, a: int, y0: int, y1: int, foot: int = 0, name: str = "concrete_pilaster") -> None:
        """A pier before the wall; its ``foot`` lowest blocks are whole ones."""
        for y in range(y0, y1 + 1):
            if y < y0 + foot:
                self.set(QUAY, a, y, 1)
            else:
                self.set(name, a, y, 1, facing=self.facing)

    def windows(self, a0: int, a1: int, y0: int, y1: int, kind: str = "window_ribbon", broken: float = .4, boarded: float = .1) -> None:
        """A strip of windows whose broken panes go in runs of two to four; ``broken``, ``boarded``: how much of it."""
        a = a0
        state = {}
        while a <= a1:
            roll, run = self.rng.random(), self.rng.randint(2, 4)
            what = "broken" if roll < broken else "boarded" if roll < broken + boarded else "whole"
            for k in range(a, min(a + run, a1 + 1)):
                state[k] = what
            a += run
        for a in range(a0, a1 + 1):
            for y in range(y0, y1 + 1):
                one = state[a]
                if one == "broken" and self.rng.random() < .18:
                    one = "whole"
                self.set(kind, a, y, facing=self.facing, condition=one)

    def patch(self, old: str, new: str, a: int, y: int, size: int) -> None:
        """A patch of ``size`` blocks of another sheet, or of plaster gone: it grows from (a, y) and keeps to ``old``."""
        grow, done = [(a, y)], set()
        while grow and len(done) < size:
            k = grow.pop(self.rng.randrange(len(grow)))
            if k in done or self.w.get(*self.at(*k))[0] != _at(old):
                continue
            done.add(k)
            self.set(new, *k)
            grow += [(k[0] + 1, k[1]), (k[0] - 1, k[1]), (k[0], k[1] - 1), (k[0] + 1, k[1]), (k[0] - 1, k[1])]

    def patches(self, old: str, new: str, a0: int, a1: int, y0: int, y1: int, n: int, size=(3, 6)) -> None:
        for k in range(n):
            a = a0 + round((a1 - a0) * (k + self.rng.random()) / n)
            self.patch(old, new, a, self.rng.randint(y0, y1), self.rng.randint(*size))

    def door(self, a: int, y: int, name: str, hinge: str = "left") -> None:
        self.w.place_door(*self.at(a, y), _at(name), self.facing, hinge=hinge)

    def gate(self, a0: int, a1: int, high: int, down: int, state: str = "closed", y: int = 1) -> None:
        """A shutter; the ``down`` highest rows of it are there, the lowest of those in ``state``; the others show only its rails."""
        for a in range(a0, a1 + 1):
            for k in range(high):
                left = high - 1 - k
                how = "open" if left > down - 1 else state if left == down - 1 else "closed"
                self.set("roller_shutter", a, y + k, facing=self.facing, state=how)

    def pipe(self, a0: int, a1: int, y: int, out: int = 1, valves=()) -> None:
        for a in range(a0, a1 + 1):
            if a in valves:
                self.set("pipe_valve", a, y, out, facing=CW[self.facing])
            else:
                self.set("pipe_large", a, y, out, axis="x" if self.along_x else "z")

    def ivy(self, a: int, y0: int, y1: int) -> None:
        for y in range(y0, y1 + 1):
            if self.w.get(*self.at(a, y, 1))[0] == AIR and self.w.get(*self.at(a, y))[0] != AIR:
                self.set("ivy", a, y, 1, **{OPP[self.facing]: "true"})


class Plant:
    def __init__(self, w, markers) -> None:
        self.w, self.f = w, Fitter(w, markers)
        self.rng = random.Random("chemical_plant")

    # ---- small things --------------------------------------------------------------------------------------------------------------
    def set(self, name: str, x: int, y: int, z: int, facing: str | None = None, **props) -> None:
        self.w.set(x, y, z, _at(name), {**({"facing": facing} if facing else {}), **{k: str(v) for k, v in props.items()}})

    def fill(self, name: str, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int, facing: str | None = None, **props) -> None:
        self.w.fill(x0, y0, z0, x1, y1, z1, _at(name), {**({"facing": facing} if facing else {}), **{k: str(v) for k, v in props.items()}})

    def air(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int) -> None:
        self.w.clear_air(x0, y0, z0, x1, y1, z1)

    def ring(self, name: str, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int) -> None:
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(name, x, y, z0)
                self.set(name, x, y, z1)
            for z in range(z0, z1 + 1):
                self.set(name, x0, y, z)
                self.set(name, x1, y, z)

    def is_air(self, x: int, y: int, z: int) -> bool:
        return self.w.get(x, y, z)[0] == AIR

    def loose(self, name: str, x: int, y: int, z: int, facing: str | None = "north", **props) -> None:
        """Litter: only where there is nothing, and something under it."""
        if self.is_air(x, y, z) and not self.is_air(x, y - 1, z):
            self.set(name, x, y, z, facing, **props)

    def flight(self, x, y: int, z, facing: str, steps: int, name: str = "steel_stairs") -> None:
        """Stairs that hold themselves up (steel_stairs have their own strings), climbing the way they face."""
        self.f.stairs(name, x, y, z, facing, steps)

    def rails(self, y: int, cells, facing: str) -> None:
        for x, z in cells:
            if self.w.get(x, y, z)[0] != A + TRUSS:  # a column goes on through it to its foot
                self.set(RAIL, x, y, z, facing)

    def deck(self, x0: int, y: int, z0: int, x1: int, z1: int, facing: str = "north", rails: str = "", gaps=()) -> None:
        """A floor of grating, with a railing on the sides ``rails`` names (n, e, s, w), but not at ``gaps``."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                self.set(GRATE, x, y, z, facing)
        gaps = set(gaps)
        for (x, z), two in {(x0, z0): "nw", (x1, z0): "ne", (x0, z1): "sw", (x1, z1): "se"}.items():
            if set(two) <= set(rails) and (x, z) not in gaps:
                gaps.add((x, z))
                self.set("steel_post", x, y + 1, z, axis="y")
        for side, cells, way in (("n", [(x, z0) for x in range(x0, x1 + 1)], "south"), ("s", [(x, z1) for x in range(x0, x1 + 1)], "north"),
                                 ("w", [(x0, z) for z in range(z0, z1 + 1)], "east"), ("e", [(x1, z) for z in range(z0, z1 + 1)], "west")):
            if side in rails:
                self.rails(y + 1, [c for c in cells if c not in gaps], way)

    def disc(self, cx: int, cz: int, r: int) -> set[tuple[int, int]]:
        """The cells of a round of ``r`` blocks and a third round a block: no lone block sticks out at its four ends."""
        return {(cx + dx, cz + dz) for dx in range(-r, r + 1) for dz in range(-r, r + 1) if math.hypot(dx, dz) <= r + .35}

    def drum(self, name: str, cx: int, cz: int, r: int, y0: int, y1: int, bands=(), band: str = GIRDER, lid: str | None = None) -> None:
        """A hollow round vessel of plates, held by ``bands``."""
        rim = self.disc(cx, cz, r) - self.disc(cx, cz, r - 1)
        within = self.disc(cx, cz, r - 1) - self.disc(cx, cz, r - 2)
        for y in range(y0, y1 + 1):
            for x, z in rim:
                self.set(band if y in bands else name, x, y, z)
        for x, z in self.disc(cx, cz, r):
            self.set(lid or name, x, y1, z)
            if (x, z) not in rim:
                for y in range(y0, y1):  # a band is open at its inner corners: another stands behind it
                    self.set(band if y in bands and (x, z) in within else name if y == y0 else "minecraft:air", x, y, z)

    def ladder(self, x: int, y0: int, y1: int, z: int, facing: str) -> None:
        for y in range(y0, y1 + 1):
            self.set("caged_ladder", x, y, z, facing)

    def pipes(self, *points: tuple[int, int, int]) -> None:
        """A run of large pipe from point to point, each straight on from the last; where it turns there is a flange of the shell it is of."""
        for (x0, y0, z0), (x1, y1, z1) in zip(points, points[1:]):
            axis = "x" if x0 != x1 else "y" if y0 != y1 else "z"
            for x in range(min(x0, x1), max(x0, x1) + 1):
                for y in range(min(y0, y1), max(y0, y1) + 1):
                    for z in range(min(z0, z1), max(z0, z1) + 1):
                        self.set("pipe_large", x, y, z, axis=axis)
        for before, (x, y, z), after in zip(points, points[1:], points[2:]):
            self.elbow(before, (x, y, z), after)

    def elbow(self, before, here, after) -> None:
        """The bend of a pipe: pipe_large_elbow opens down and to the side it faces."""
        sides = []
        for x, y, z in (before, after):
            d = tuple((a > b) - (a < b) for a, b in zip((x, y, z), here))
            sides.append(d)
        down = [d for d in sides if d[1] == -1]
        flat = [d for d in sides if d[1] == 0]
        if down and flat:
            way = next(k for k, v in DIR_VEC.items() if v == flat[0])
            self.set("pipe_large_elbow", *here, way)
        else:
            self.set(SHELL, *here)


# ------------------------------------------------------------------------------------------------------------------- the ground

def ground(p: Plant) -> None:
    """Turf over soil to the very edge of the box, the road before the gate, asphalt and concrete inside the fence."""
    p.fill("town_soil", 0, -6, 0, 127, -1, 127)
    p.fill("town_turf", 0, 0, 0, 127, 0, 127)
    p.air(0, 1, 0, 127, p.w.max_y, 127)

    # The road: whole in the middle, and gone over into gravel and grass where it leaves the place
    for x in range(128):
        edge = min(x, 127 - x)
        for z in range(120, 126):
            if edge < 6 and p.rng.random() > (edge + 1) / 7:
                p.set("road_gravel_shoulder" if p.rng.random() < .6 else "town_turf", x, 0, z)
            elif z == 120:
                p.set("gutter_grate" if x % 8 == 3 else "road_curb", x, 0, z, None if x % 8 == 3 else "north")
            elif z == 121:
                p.set("road_line_edge", x, 0, z, "north")
            elif z == 123 and x % 6 < 3:
                p.set("road_line_dashed", x, 0, z, "east")
            else:
                p.set("road_cracked" if p.rng.random() < .07 else "asphalt_road", x, 0, z)
    # Paving inside, ragged towards the fence, where the grass has come back
    for x in range(4, 126):
        for z in range(4, 119):
            edge = min(x - 3, 126 - x, z - 3, 119 - z)
            if edge <= 2 and p.rng.random() < (.85, .6, .25)[edge - 1 if edge else 0]:
                continue
            roll = p.rng.random()
            p.set("road_cracked" if roll < .06 else "road_patched" if roll < .075 else "asphalt_road", x, 0, z)
    # The way in at the gate: the kerb is let down, the asphalt goes through
    for x in range(58, 70):
        for z in (116, 117, 118, 119, 120):
            p.set("asphalt_road", x, 0, z)


def fence(p: Plant) -> None:
    """Blocks, mesh and barbs; the gate in the south, the railway's in the west, and the north side where the chimney's head fell on it."""
    gate, rail, breach = range(58, 70), range(11, 18), range(91, 98)
    for x in range(3, 127):
        for z, out in ((3, "north"), (119, "south")):
            if z == 119 and x in gate or z == 3 and x in breach:
                continue
            p.set(BLOCKS, x, 1, z)
            p.set("wire_mesh_fence", x, 2, z)
            p.set("wire_mesh_top", x, 3, z, out)
    for z in range(4, 119):
        for x, out in ((3, "west"), (126, "east")):
            if x == 3 and z in rail:
                continue
            p.set(BLOCKS, x, 1, z)
            p.set("wire_mesh_fence", x, 2, z)
            p.set("wire_mesh_top", x, 3, z, out)
    # South gate: two broad piers, the boom down, a leaf of mesh pushed back on each side
    for x in (57, 70):
        p.fill(CONCRETE, x, 1, 118, x, 4, 119)
        p.set("parapet_cap", x, 5, 118, "south")
        p.set("parapet_cap", x, 5, 119, "south")
    for x in (58, 69):
        p.fill("wire_mesh_fence", x, 1, 115, x, 2, 118)
    # The east one is drawn out to a wall for the works' name
    p.fill(CONCRETE, 71, 1, 119, 73, 3, 119)
    p.fill("parapet_cap", 71, 4, 119, 73, 4, 119, "south")
    big(p.w, "name_board", 73, 2, 120, "south", of="chemical")
    # Railway gate, one leaf open inwards and one shut
    for z in (10, 18):
        p.fill(CONCRETE, 3, 1, z, 3, 4, z)
    p.fill("wire_mesh_fence", 3, 1, 11, 3, 3, 12)
    p.fill("wire_mesh_fence", 4, 1, 17, 7, 3, 17)


# ------------------------------------------------------------------------------------------------------------------- the railway

def railway(p: Plant) -> None:
    """The siding (Z13..15) in from the west gate, two tank cars at the loading rack, a buffer at its end."""
    p.fill("road_gravel_shoulder", 0, 0, 12, 54, 0, 16)
    p.fill("road_gravel_shoulder", 0, -1, 13, 54, -1, 15)
    p.air(2, 0, 13, 52, 0, 15)
    for x in range(2, 53):
        big(p.w, "rail_track", x, 0, 13, "east")
    for x in (0, 1):  # silted up, where the line leaves the place
        for z in (12, 13, 14, 15, 16):
            p.set("road_gravel_shoulder" if (x + z) % 3 else "town_turf", x, 0, z)
    p.fill("buffer_stop", 53, 1, 13, 53, 1, 15, "west")
    # The loading rack: a deck along the cars, a roof over both, an arm over each car's lid
    for x in (15, 23, 31, 39, 47):
        p.fill(TRUSS, x, 1, 10, x, 8, 10)
        p.fill(TRUSS, x, 1, 21, x, 8, 21)
        p.fill(TRUSS, x, 8, 11, x, 8, 20)
        p.fill(TRUSS, x, 1, 17, x, 4, 17)
        p.fill(TRUSS, x, 4, 18, x, 4, 20)
    p.deck(15, 5, 17, 47, 20, "east", "s", gaps=[(44, 20), (45, 20)])
    p.rails(6, [(x, 17) for x in range(15, 48) if x not in (23, 24, 39, 40)], "south")
    p.rails(6, [(47, 18), (47, 19)], "west")
    p.flight(10, 1, (18, 19), "east", 5)
    # Its roof: two short slopes with a flat between
    for x in range(14, 49):
        for z, y, way in ((9, 8, "south"), (10, 9, "south"), (21, 9, "north"), (22, 8, "north")):
            p.set(f"{TIN}_stairs", x, y, z, way)
        for z in range(11, 21):
            p.set(TIN, x, 9, z)


# ------------------------------------------------------------------------------------------------------- the tanks in their bund

TANKS = ((13, 43, 6, 11), (13, 58, 6, 11))


def tank_farm(p: Plant) -> None:
    """The bund (X6..41, Z35..66), its floor a block under the yard: two big tanks, three pressure vessels bedded in concrete, and the two
    domed ones whose valves gave way."""
    p.fill(CONCRETE, 6, -2, 35, 41, -1, 66)
    p.air(7, 0, 36, 40, 0, 65)
    p.ring(CONCRETE, 6, 0, 35, 41, 2, 66)
    for x, z in ((6, 35), (41, 35), (6, 66), (41, 66)):
        p.set("parapet_cap", x, 3, z, "south")
    # Ways over it: a gap with a step down on the east, one on the north, one on the south
    for x, z, way in ((41, 50, "east"), (41, 51, "east"), (24, 35, "north"), (25, 35, "north"), (30, 66, "south"), (31, 66, "south")):
        p.air(x, 1, z, x, 2, z)
        dx, _, dz = DIR_VEC[OPP[way]]
        p.set("quay_concrete_slab", x + dx, 0, z + dz, type="bottom")

    for cx, cz, r, top in TANKS:
        p.drum(SHELL, cx, cz, r, 0, top, bands=(0, 4, 8), lid=SHELL)
        for x, z in p.disc(cx, cz, r) - p.disc(cx, cz, r - 1):
            if (x, z) != (cx + 2, cz - 6):
                p.set("rusted_iron_grate", x, top + 1, z)
    # A ladder up the first, and a bridge from top to top
    p.ladder(20, 0, 12, 43, "east")
    p.air(19, 12, 43, 19, 13, 43)
    p.deck(12, 11, 50, 14, 51, "north")
    for x, z in ((12, 50), (12, 51), (14, 50), (14, 51)):
        p.set("rusted_iron_grate", x, 12, z)
    p.air(13, 12, 49, 13, 13, 52)

    # The bed of three pressure vessels, sunk to the waist side by side, and one line over the domes of all three (yard.bund puts them in)
    p.fill(CONCRETE, 24, 0, 37, 32, 0, 49)
    for z in (38, 42, 46):
        p.air(25, 0, z, 31, 0, z + 2)
    p.set("pipe_large_elbow", 28, 3, 39, "south")
    p.fill("pipe_large", 28, 3, 40, 28, 3, 49, axis="z")
    for z in (41, 45):
        p.set("pipe_valve", 28, 3, z, "east")
    p.set("pipe_large_elbow", 28, 3, 50, "north")
    p.fill("pipe_large", 28, 0, 50, 28, 2, 50, axis="y")
    # A low wall across the floor, that what one tank spills need not reach the others; steps over it
    for x in range(21, 41):
        if x not in (23, 24, 33):
            p.set("weathered_concrete_wall", x, 0, 52)
    # The two small ones under their domes; the nearer's is a cage of ribs
    for cx, top, state in ((26, 6, 3), (36, 9, 2)):
        p.drum(SHELL, cx, 59, 3, 0, top, bands=(0, top - 2), lid=SHELL)
        p.f.big("silo_dome", cx - 3, top + 1, 56, "north", variant=state)
    p.air(25, 6, 58, 27, 6, 60)
    # A line up the side of the whole one, to its shoulder
    p.fill("pipe_large", 40, 0, 59, 40, 7, 59, axis="y")
    p.set("pipe_large_elbow", 40, 8, 59, "west")


# ---------------------------------------------------------------------------------------- the columns in their frame, and the flare

def columns(p: Plant) -> None:
    """The distillation frame (X22..40, Z70..88): three columns of three heights, decks between them, stairs to the second deck and
    ladders on from there. It is what one sees of the plant from the road."""
    p.fill(QUAY, 21, 0, 69, 41, 0, 89)
    xs, zs = (22, 31, 40), (70, 79, 88)
    for x in xs:
        for z in zs:
            top = 18 if x < 40 and z < 88 else 12
            p.fill(TRUSS, x, 1, z, x, top, z)
    for y, x1, z1 in ((6, 40, 88), (12, 40, 88), (18, 31, 79)):
        for z in zs:
            if z <= z1:
                p.fill(TRUSS, 22, y, z, x1, y, z)
        for x in xs:
            if x <= x1:
                p.fill(TRUSS, x, y, 70, x, y, z1)
    # Decks, set inside the beams
    p.deck(23, 6, 71, 39, 87, "north")
    p.deck(23, 12, 71, 39, 78, "north")
    p.deck(23, 12, 79, 30, 87, "north")
    p.deck(23, 18, 71, 30, 78, "north")
    for y, x1, z1 in ((7, 40, 88), (13, 40, 88), (19, 31, 79)):
        p.rails(y, [(x, 70) for x in range(22, x1 + 1)], "south")
        p.rails(y, [(x, z1) for x in range(22, x1 + 1)], "north")
        p.rails(y, [(22, z) for z in range(71, z1)], "east")
        p.rails(y, [(x1, z) for z in range(71, z1)], "west")
    # The opening the second flight comes up by
    p.air(31, 13, 80, 40, 13, 88)
    p.rails(13, [(x, 79) for x in range(32, 41) if x not in (33, 34)], "north")
    p.rails(13, [(31, z) for z in range(80, 89)], "west")
    p.rails(13, [(22, 88)] + [(x, 88) for x in range(23, 31)], "north")

    # First column, whole; second, whole; third broken off at the third deck
    p.drum(SHELL, 27, 75, 2, 1, 32, bands=(1, 9, 15, 21, 27, 32))
    p.drum(SHELL, 35, 75, 2, 1, 25, bands=(1, 9, 15, 20, 25))
    p.drum(SHELL, 27, 83, 2, 1, 16, bands=(1, 9))
    for y in (24, 30):
        ring = p.disc(27, 75, 4) - p.disc(27, 75, 2)
        for x, z in ring:
            p.set(GRATE, x, y, z, "north")
        for x, z in ring - p.disc(27, 75, 3):
            p.set("rusted_iron_grate", x, y + 1, z)
    # Up its side from the third deck to its two rings, and to that deck from the second
    p.ladder(27, 19, 31, 78, "south")
    p.air(31, 19, 72, 31, 19, 72)
    p.ladder(32, 13, 19, 72, "east")
    p.fill(TRUSS, 31, 13, 72, 31, 17, 72)
    for x, z in p.disc(35, 75, 3):
        if p.is_air(x, 19, z):
            p.set(GRATE, x, 19, z, "north")
    # Overhead lines: out of each head, down the side, into the second deck's drums
    p.pipes((27, 33, 75), (27, 34, 75), (31, 34, 75), (31, 26, 75))
    p.pipes((35, 26, 75), (35, 27, 75), (38, 27, 75), (38, 13, 75))
    p.pipes((31, 26, 75), (31, 19, 75))

    # Stairs: from the ground on the east side to the first deck, from there back up to the second
    p.air(38, 6, 82, 39, 9, 87)
    p.flight((38, 39), 1, 87, "north", 6)
    p.air(33, 12, 80, 34, 15, 87)
    p.flight((33, 34), 7, 86, "north", 6)
    p.fill(GRATE, 33, 12, 80, 34, 12, 80, "north")
    p.rails(7, [(37, z) for z in range(82, 88)], "west")
    p.air(38, 7, 88, 39, 7, 88)
    p.rails(7, [(32, z) for z in range(82, 86)], "west")
    p.rails(7, [(35, z) for z in range(82, 86)], "east")


def flare(p: Plant) -> None:
    """The flare (12, 80): a thin pipe on three legs, stayed with cables, black at its mouth."""
    p.fill(QUAY, 9, 0, 77, 15, 0, 83)
    p.fill("pipe_large", 12, 1, 80, 12, 33, 80, axis="y")
    p.set("burnt_drum", 12, 34, 80, "north")
    for x, z in ((10, 78), (14, 78), (10, 82), (14, 82)):
        p.fill(TRUSS, x, 1, z, x, 10, z)
    for y in (5, 10):
        p.fill(TRUSS, 10, y, 78, 14, y, 78)
        p.fill(TRUSS, 10, y, 82, 14, y, 82)
        p.fill(TRUSS, 10, y, 79, 10, y, 81)
        p.fill(TRUSS, 14, y, 79, 14, y, 81)
        p.fill(TRUSS, 11, y, 80, 13, y, 80)
        p.set("pipe_large", 12, y, 80, axis="y")
    for y in (17, 24, 30):
        for x, z in ((11, 80), (13, 80), (12, 79), (12, 81)):
            p.set("steel_post", x, y, z, axis="x" if z == 80 else "z")


# --------------------------------------------------------------------------------------------------------- the pipe rack over the lane

def pipe_rack(p: Plant) -> None:
    """The rack over the lane (X43..46): a walk on two rows of pipe, from the columns to the hall's galleries and on to the railway."""
    for z in range(21, 77):
        for x in range(43, 47):
            p.set(GRATE, x, 6, z, "north")
        for x in (43, 46):
            p.set("pipe_large", x, 5, z, axis="z")
        if z not in (74, 75):
            p.set(RAIL, 43, 7, z, "east")
        if z not in (44, 45, 36, 42, 47, 52, 60, 68, 76):  # the hall's piers stand against it there
            p.set(RAIL, 46, 7, z, "west")
    for z in (24, 30, 38, 46, 54, 62, 70):
        for x in (43, 46):
            p.fill(TRUSS, x, 1, z, x, 4, z)
        p.fill(TRUSS, 44, 5, z, 45, 5, z)
    for z, way in ((21, "south"), (76, "north")):
        for x in (43, 46):
            p.set("pipe_large_elbow", x, 5, z, way)
            p.fill("pipe_large", x, 1, z, x, 4, z, axis="y")
    p.set(RAIL, 44, 7, 76, "north")
    p.set(RAIL, 45, 7, 76, "north")
    p.set("steel_post", 43, 7, 76, axis="y")
    p.set("steel_post", 46, 7, 76, axis="y")
    # West to the columns, east to the hall
    p.deck(41, 6, 73, 42, 76, "east", "ns")
    p.deck(47, 6, 43, 48, 46, "east")
    p.air(40, 7, 74, 42, 9, 75)
    p.air(47, 7, 44, 48, 9, 45)


# -------------------------------------------------------------------------------------------- cooling tower, chimney, boiler house

def cooling_tower(p: Plant) -> None:
    """The cooling tower (X66..90, Z12..26): three cells side by side, open to the wind at the foot, slats over that, and a fan's drum on
    each. The middle drum is off and lies in the road behind."""
    x0, z0, x1, z1 = 66, 12, 90, 26
    p.fill(CONCRETE, x0, -2, z0, x1, -1, z1)
    p.fill(QUAY, x0, 0, z0, x1, 0, z1)
    p.air(x0 + 1, 0, z0 + 1, x1 - 1, 0, z1 - 1)
    piers = (66, 74, 82, 90)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            if edge:
                way = "north" if z == z0 else "south" if z == z1 else "west" if x == x0 else "east"
                for y in (4, 5, 6):
                    if (x * 7 + z * 3 + y) % 13 == 0:
                        p.set("boarded_window", x, y, z, way, broken="true")
                    else:
                        p.set("weathered_concrete_slab", x, y, z, type="top")
                p.fill(RUST if (x // 4 + z // 4) % 3 == 0 else "town_corrugated_blue", x, 7, z, x, 10, z)
                p.set(QUAY, x, 7, z)
            p.set(QUAY if edge else CONCRETE, x, 11, z)
    for x in piers:
        for z in (z0, 19, z1):
            p.fill(QUAY, x, 0, z, x, 11, z)
        for z in range(z0 + 1, z1):
            p.set(TRUSS, x, 4, z)
            p.set(QUAY, x, 11, z)
    for x in range(x0, x1 + 1):
        p.set(QUAY, x, 1, z0) if x not in (69, 70, 71, 77, 78, 79, 85, 86, 87) else None
        p.set(QUAY, x, 1, z1) if x not in (69, 70, 71, 77, 78, 79, 85, 86, 87) else None
    # Slats inside, hung between the piers: what the water ran down over
    for x in range(x0 + 1, x1):
        if x not in piers:
            for z in (14, 17, 21, 24):
                p.set("town_wood_slab", x, 4, z, type="top")
    for k, cx in enumerate((70, 78, 86)):
        rim = p.disc(cx, 19, 3) - p.disc(cx, 19, 2)
        for x, z in p.disc(cx, 19, 2):
            p.air(x, 11, z, x, 11, z)
        for d in range(-2, 3):
            p.set(TRUSS, cx + d, 11, 19)
            p.set(TRUSS, cx, 11, 19 + d)
        for x, z in rim:
            for y in range(12, 16):
                if k == 1 and y > 12:
                    continue
                p.set(GIRDER if y == 12 else SHELL, x, y, z)
    deck = {(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)}
    for x, z in deck:
        if x in (x0, x1) or z in (z0, z1):
            way = "south" if z == z0 else "north" if z == z1 else "east" if x == x0 else "west"
            p.set(RAIL, x, 12, z, way)
    for x in (x0, x1):
        for z in (z0, z1):
            p.set("steel_post", x, 12, z, axis="y")
    p.ladder(65, 1, 12, 16, "west")
    p.air(66, 12, 16, 66, 12, 16)
    # Hot water up the south side and in under the deck
    for x in (72, 80, 88):
        p.fill("pipe_large", x, 1, 27, x, 8, 27, axis="y")
        p.set("pipe_large_elbow", x, 9, 27, "north")
        p.set("pipe_large", x, 9, 26, axis="z")
    n, so = Face(p.f, "north", z0, "tower north"), Face(p.f, "south", z1, "tower south")
    for a in (68, 84):
        n.ivy(a, 7, 10)
    so.hang("factory_safety_sign", 75, 8, symbol="hard_hat")
    n.hang("wall_number", 70, 9, face="wall", number=1)
    n.hang("wall_number", 78, 9, face="wall", number=2)
    n.hang("wall_number", 86, 9, face="wall", number=3)


def chimney(p: Plant) -> None:
    """The chimney (94, 9): white and dull red by turns; its lip has come down on the fence behind it, north."""
    cx, cz, top = 94, 9, 35
    for x, z in p.disc(cx, cz, 4):
        p.fill(QUAY, x, 0, z, x, 2, z)
    for y in range(3, top + 1):
        band = "mall_cladding_red" if y >= 15 and (y - 15) // 4 % 2 == 0 else "town_plaster_white"
        r = 3 if y < 15 else 2  # slimmer from the first red up, on a ledge
        for x, z in p.disc(cx, cz, r):
            broken = z < cz and y > top - (cz - z) * 2 + (x > cx)  # torn slantwise down its north side
            p.set("minecraft:air" if (x, z) in p.disc(cx, cz, 1 if y == 14 else r - 1) or broken else band, x, y, z)
    for y, r in ((8, 4), (9, 4), (20, 3)):
        p.set("surface_cracks", cx, y, cz + r, "south", face="wall")


# --------------------------------------------------------------------------------------------------------------------- the hall

def _teeth(p: Plant, x0: int, x1: int, wall: str) -> None:
    """Seven teeth of tin over the hall, a wall of glass five high in the north side of each. Under the glass runs the gutter."""
    rng = random.Random("chemical_plant skylights")
    for z0 in TEETH:
        a, state = x0 + 1, {}
        while a < x1:
            run, how = rng.randint(2, 4), "broken" if rng.random() < .3 else "whole"
            for k in range(a, a + run):
                state[k] = how
            a += run
        for x in range(x0 + 1, x1):
            for y in range(EAVE + 1, EAVE + 6):
                how = state[x] if rng.random() < .7 else "whole"
                p.set("sawtooth_skylight", x, y, z0, "north", condition=how)
        for k in range(7):
            y = EAVE + 6 - k
            for x in range(x0, x1 + 1):
                p.set(f"{TIN}_stairs", x, y, z0 + k, "north")
            for x in (x0, x1):
                for yy in range(EAVE + 1, y):
                    p.set(wall, x, yy, z0 + k)
        for x in range(x0, x1 + 1):
            p.set("town_roof_felt", x, EAVE, z0 + 7)
            if z0 + 8 in TEETH and x0 < x < x1:  # and on under the glass, that stands in the middle of its row: else one sees the sky past its foot
                p.set("town_roof_felt", x, EAVE, z0 + 8)


def _hole(p: Plant) -> None:
    """The blast's own way out: the tin and the glass over the pit are gone, ragged at the edges, and what held them hangs down."""
    x0, x1, z0, z1 = HOLE
    cx, cz, rx, rz = (x0 + x1) / 2, (z0 + z1) / 2, (x1 - x0) / 2, (z1 - z0) / 2
    # Whole sheets went, each row of them another length: the edge jumps two and three blocks from row to row
    ragged = {(x, z): random.Random(f"{x < cx} {z}").uniform(-.5, .34) for x in range(x0 - 4, x1 + 5) for z in range(z0 - 4, z1 + 5)}
    for x in range(x0 - 2, x1 + 3):
        for z in range(z0 - 2, z1 + 3):
            far = math.hypot((x - cx) / rx, (z - cz) / rz)
            for y in range(EAVE - 1, EAVE + 7):
                if p.w.get(x, y, z)[0] != AIR and far + ragged[x, z] < 1:
                    p.set("minecraft:air", x, y, z)
    # Sheets that still hang by one edge, and the ends of two trusses, bent down
    for x, z, n in ((57, 50, 3), (58, 50, 2), (66, 47, 3), (67, 47, 2), (61, 58, 2), (68, 55, 3), (63, 44, 2)):
        top = next((y for y in range(EAVE + 6, EAVE - 3, -1) if p.w.get(x, y, z)[0] != AIR), None)
        if top:
            low = top
            while p.w.get(x, low - 1, z)[0] != AIR:
                low -= 1
            for y in range(low - n, low):
                p.set("corrugated_sheet", x, y, z, "north" if x % 2 else "east")
    # What nothing holds up any more is down below
    loose = {(x, y, z) for x in range(x0 - 6, x1 + 7) for y in range(EAVE - 6, EAVE + 7) for z in range(z0 - 6, z1 + 7) if p.w.get(x, y, z)[0] != AIR}
    held = [k for k in loose if k[0] in (x0 - 6, x1 + 6) or k[2] in (z0 - 6, z1 + 6)]
    loose -= set(held)
    while held:
        x, y, z = held.pop()
        for k in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
            if k in loose:
                loose.discard(k)
                held.append(k)
    for x, y, z in loose:
        p.air(x, y, z, x, y, z)
    for z in (51, 59):
        ends = [x for x in range(x0 - 4, x1 + 5) if p.w.get(x, EAVE - 1, z)[0] == A + TRUSS and p.is_air(x + 1, EAVE - 1, z) and x < cx + 2]
        for x in ends[-1:]:
            p.fill(TRUSS, x, EAVE - (5 if z == 51 else 3), z, x, EAVE - 2, z)


def hall(p: Plant) -> None:
    """The synthesis hall (X48..92, Z36..92): a pit with the reactors in its north half, sheds and booths in the south, galleries
    round it at 7, the master control room hung from its roof at 12."""
    x0, z0, x1, z1 = HALL
    p.fill(QUAY, x0, 0, z0, x1, 0, z1)
    p.ring(BLUE, x0, 1, z0, x1, EAVE, z1)
    p.ring(BLOCKS, x0, 1, z0, x1, 3, z1)
    p.air(x0 + 1, 1, z0 + 1, x1 - 1, EAVE, z1 - 1)
    _teeth(p, x0, x1, BLUE)
    p.fill(BLUE, x0, EAVE + 1, z1, x1, EAVE + 1, z1)
    p.fill(TIN + "_slab", x0, EAVE + 2, z1, x1, EAVE + 2, z1, type="bottom")
    # Under each gutter a truss from wall to wall, on two columns of its own at the walls
    for z in range(z0 + 7, z1, 8):
        for x in range(x0 + 1, x1):
            p.set(TRUSS, x, EAVE - 1, z)
        for x in (x0 + 1, x1 - 1):
            p.fill(TRUSS, x, 1, z, x, EAVE - 2, z)
    for y in (10, 14):
        for z in range(z0 + 1, z1):
            for x in (x0 + 1, x1 - 1):
                if p.is_air(x, y, z):
                    p.set("steel_post", x, y, z, axis="z")
    _hole(p)
    _hall_south(p)
    _hall_west(p)
    _hall_east(p)
    _hall_north(p)


def _hall_south(p: Plant) -> None:
    """The front, to the yard: five bays, the great shutter in the middle one, the name over it."""
    s = Face(p.f, "south", 92, "hall south")
    piers = (48, 57, 66, 75, 84, 92)
    s.patches(BLUE, RUST, 49, 91, 4, 16, 9, (4, 9))
    s.fill(GIRDER, 48, 92, 9, 9)
    for a, b in zip(piers, piers[1:]):
        s.windows(a + 1, b - 1, 11, 13, broken=.4, boarded=.08)
        if a != 66:
            s.windows(a + 1, b - 1, 5, 6, broken=.3, boarded=.25)
    for a in piers:
        s.pier(a, 1, EAVE + 1, foot=9)
    s.gate(68, 73, 5, 2, "half")
    s.fill(QUAY, 67, 67, 1, 6)
    s.fill(QUAY, 74, 74, 1, 6)
    s.fill(QUAY, 67, 74, 6, 6)
    big(p.w, "name_board", 71, 10, 93, "south", of="chemical")
    s.set(QUAY, 71, 7, 1)  # the lamp in the way in hangs on a whole block
    for out in (1, 2, 3):
        for a in range(66, 76):
            if s.w.get(*s.at(a, 7, out))[0] == AIR:
                s.set("concrete_canopy", a, 7, out, facing="south")
    for a in (66, 75):
        s.fill("steel_post", a, a, 1, 6, out=3, axis="y")
    # The way out of the wash-down room, where they came running
    s.door(53, 1, "heavy_bunker_door")
    for a in (52, 53, 54):
        s.hang("concrete_canopy", a, 4)
    s.hang("exhaust_fan", (61, 80), 8, state="off")
    s.hang("exhaust_fan", 88, 8, state="broken")
    s.hang("downpipe", (58, 85), (1, 16))
    s.hang("factory_safety_sign", 76, 3, symbol="hard_hat")
    s.hang("factory_safety_sign", 55, 3, symbol="toxic_gas")
    s.hang("industrial_lamp", 71, 6, state="on")
    s.hang("bunker_wall_pipes", range(77, 84), 4)
    s.hang("electric_meter", 78, 2)
    s.hang("electric_breaker", 79, 2, state="off")
    s.hang("ac_outdoor_unit", 87, 1)
    s.hang("ac_outdoor_unit", 89, 1)
    # Up to the gutter behind the front, and along it to the hole
    s.hang("caged_ladder", 91, (1, EAVE + 1))
    p.air(91, EAVE + 1, 92, 91, EAVE + 2, 92)
    s.set("wall_number", 59, 8, 1, facing="south", face="wall", number=3)
    s.ivy(50, 1, 7)
    s.ivy(51, 1, 4)
    s.ivy(83, 1, 3)


def _hall_west(p: Plant) -> None:
    """The lane's side: a pier at each gutter with its pipe, and hardly a pane left before the pit."""
    s = Face(p.f, "west", 48, "hall west")
    piers = (36, 42, 47, *range(52, 93, 8))
    s.patches(BLUE, RUST, 37, 91, 4, 16, 11, (4, 9))
    s.fill(GIRDER, 36, 92, 9, 9)
    for a, b in zip(piers, piers[1:]):
        near = 47 <= a <= 60
        s.windows(a + 1, b - 1, 11, 13, broken=.95 if near else .35, boarded=0 if near else .1)
        if a not in (42, 68, 76):
            s.windows(a + 1, b - 1, 5, 6, broken=.95 if near else 0 if a >= 76 else .3, boarded=0 if near else .3)
    for a in piers:
        s.pier(a, 1, EAVE, foot=9)
        if a >= 52 or a == 42:
            s.hang("downpipe", a - 1, (1, EAVE - 1))
    s.door(65, 1, "heavy_bunker_door")
    s.hang("concrete_canopy", (64, 65, 66), 3)
    p.air(48, 7, 44, 48, 9, 45)
    s.hang("exhaust_fan", (71, 79), 4, state="off")
    s.hang("vent_grate", (81, 82), 5)
    s.hang("bunker_wall_pipes", range(85, 91), 4)
    s.hang("factory_safety_sign", 63, 2, symbol="corrosive")
    for a in (70, 73, 78, 87):
        s.ivy(a, 1, 2 + a % 5)


def _hall_east(p: Plant) -> None:
    """To the warehouse, across an alley four wide: the bridge at 7, a door under it, and the ducts of the hall's own air."""
    s = Face(p.f, "east", 92, "hall east")
    piers = tuple(range(36, 93, 8))
    s.patches(BLUE, RUST, 37, 91, 4, 16, 11, (4, 9))
    s.fill(GIRDER, 36, 92, 9, 9)
    for a, b in zip(piers, piers[1:]):
        s.windows(a + 1, b - 1, 11, 13, broken=.35, boarded=.15)
        if a not in (60, 68, 84):
            s.windows(a + 1, b - 1, 5, 6, broken=.3, boarded=.3)
    for a in piers:
        s.pier(a, 1, EAVE)
        if a > 36:
            s.hang("downpipe", a - 1, (1, EAVE - 1))
    s.door(64, 1, "heavy_bunker_door")
    s.hang("concrete_canopy", (63, 64, 65), 3)
    s.hang("exhaust_fan", (61, 70), 6, state="off")
    s.hang("wall_vent", (62, 86, 88), 5)
    s.hang("bunker_wall_pipes", range(77, 83), 4)
    s.hang("factory_safety_sign", 62, 2, symbol="hard_hat")
    for a in (39, 55, 57, 79, 89):
        s.ivy(a, 1, 1 + a % 6)


def _hall_north(p: Plant) -> None:
    """The back, to the railway: the first tooth's glass stands on it, and three ducts climb past that to the air."""
    s = Face(p.f, "north", 36, "hall north")
    piers = (48, 57, 66, 75, 84, 92)
    s.patches(BLUE, RUST, 49, 91, 4, 16, 9, (4, 9))
    s.fill(GIRDER, 48, 92, 9, 9)
    for a, b in zip(piers, piers[1:]):
        s.windows(a + 1, b - 1, 11, 13, broken=.45, boarded=.1)
        if a != 66:
            s.windows(a + 1, b - 1, 5, 6, broken=.35, boarded=.25)
    for a in piers:
        s.pier(a, 1, EAVE, foot=9)
    p.w.place_double_swing_door(71, 1, 36, "north", A + "heavy_bunker_door")
    s.hang("concrete_canopy", (69, 71, 72), 4)
    s.set(QUAY, 70, 4, 1)  # what the lamp hangs on
    for a in (51, 54, 87):
        for y in range(4, 25):
            s.set("vent_duct", a, y, 1, facing="north")
        s.set("roof_vent", a, 25, 1, facing="north")
        s.fill("steel_post", a, a, 1, 3, out=1, axis="y")
    s.hang("exhaust_fan", (61, 78), 8, state="off")
    s.hang("downpipe", (58, 83), (1, 16))
    s.hang("bunker_wall_pipes", range(76, 83), 4)
    s.hang("factory_safety_sign", 73, 2, symbol="hard_hat")
    s.hang("industrial_lamp", 70, 3, state="broken")
    for a in (49, 60, 64, 80, 90):
        s.ivy(a, 1, 2 + a % 6)


# ------------------------------------------------------------------------------------------------------------------ the warehouse

def warehouse(p: Plant) -> None:
    """The warehouse of what is dangerous (X97..122, Z36..82): rust on concrete, a lantern of glass along its ridge, two docks south."""
    x0, z0, x1, z1 = 97, 36, 122, 82
    p.fill(QUAY, x0, 0, z0, x1, 0, z1)
    p.ring(RUST, x0, 1, z0, x1, 12, z1)
    p.ring(QUAY, x0, 1, z0, x1, 2, z1)
    p.air(x0 + 1, 1, z0 + 1, x1 - 1, 11, z1 - 1)
    p.fill("town_roof_felt", x0, 12, z0, x1, 12, z1)
    p.ring(TIN + "_slab", x0, 13, z0, x1, 13, z1)
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            p.set(TIN + "_slab", x, 13, z, type="bottom")
    for z in range(z0, z1 + 1):
        for x in (x0, x1):
            p.set(TIN + "_slab", x, 13, z, type="bottom")
    # The lantern: two rows of glass with a small roof of its own
    lx0, lx1, lz0, lz1 = 106, 113, 42, 77
    p.air(lx0 + 1, 12, lz0 + 1, lx1 - 1, 14, lz1 - 1)
    p.ring(RUST, lx0, 13, lz0, lx1, 14, lz1)
    for x, way in ((lx0, "west"), (lx1, "east")):
        s = Face(p.f, way, x, f"lantern {way}")
        for a in range(lz0 + 1, lz1, 7):
            s.windows(a, min(a + 5, lz1 - 1), 13, 14, broken=.35, boarded=.05)
    for k in range(4):
        for z in range(lz0, lz1 + 1):
            p.set(TIN + "_stairs", lx0 + k, 15 + k, z, "east")
            p.set(TIN + "_stairs", lx1 - k, 15 + k, z, "west")
        for z in (lz0, lz1):
            for x in range(lx0 + k + 1, lx1 - k):
                p.set(RUST, x, 15 + k, z)
    for z in range(z0 + 4, z1, 8):
        for x in range(x0 + 1, x1):
            if p.is_air(x, 11, z):
                p.set(TRUSS, x, 11, z)
        for x in (x0 + 1, x1 - 1):
            p.fill(TRUSS, x, 1, z, x, 10, z)

    e = Face(p.f, "east", x1, "warehouse east")
    w = Face(p.f, "west", x0, "warehouse west")
    n = Face(p.f, "north", z0, "warehouse north")
    s = Face(p.f, "south", z1, "warehouse south")
    long, short = (36, 44, 52, 60, 68, 76, 82), (97, 104, 110, 116, 122)
    for face in (e, w):
        face.patches(RUST, BLUE, 37, 81, 3, 11, 7, (3, 8))
        for a, b in zip(long, long[1:]):
            face.windows(a + 1, b - 1, 9, 10, broken=.4, boarded=.12)
        for a in long:
            face.pier(a, 1, 12, foot=2)
            if a > 36 and (face, a) not in ((w, 60), (e, 76)):
                face.hang("downpipe", a - 1, (1, 11))
    for face in (n, s):
        face.patches(RUST, BLUE, 98, 121, 3, 11, 4, (3, 8))
        for a, b in zip(short, short[1:]):
            face.windows(a + 1, b - 1, 9, 10, broken=.4, boarded=.12)
        for a in short:
            face.pier(a, 1, 12, foot=2)
    # East: towards the fence, a back door, fans, an old painted number
    e.door(74, 1, "heavy_bunker_door")
    e.hang("concrete_canopy", (73, 74, 75), 3)
    e.fill(QUAY, 61, 67, 9, 10)
    e.patch(QUAY, "town_plaster_grey_worn", 64, 10, 4)
    e.gate(46, 50, 4, 4, "bent")
    e.hang("concrete_canopy", range(45, 51), 6)
    e.hang("exhaust_fan", (40, 64), 6, state="off")
    e.hang("exhaust_fan", 56, 6, state="broken")
    e.hang("wall_vent", 63, 4)
    e.hang("ac_outdoor_unit", (77, 78), 1)
    e.hang("electric_meter", 70, 2)
    e.hang("bunker_wall_pipes", range(53, 59), 4)
    # West: the alley
    w.door(58, 1, "heavy_bunker_door")
    w.hang("concrete_canopy", (57, 58, 59), 3)
    w.hang("exhaust_fan", (42, 65), 6, state="off")
    w.hang("wall_vent", (49, 80), 5)
    w.hang("bunker_wall_pipes", range(45, 51), 4)
    w.hang("factory_safety_sign", 56, 2, symbol="corrosive")
    # North: the strong room is behind it; a ladder to the roof
    n.hang("caged_ladder", 102, (1, 12))
    p.air(102, 13, 36, 102, 13, 36)
    n.hang("exhaust_fan", (107, 119), 6, state="off")
    n.hang("vent_grate", (112, 113), 5)
    n.hang("downpipe", (105, 121), (1, 11))
    n.hang("bunker_wall_pipes", range(98, 102), 4)
    n.hang("factory_safety_sign", 109, 3, symbol="flammable")
    # South: the docks, one shutter up and one bent on something behind it, the office's window
    s.gate(99, 102, 4, 1)
    s.gate(105, 108, 4, 4, "bent")
    for a in (100, 106):  # what the lamps hang on
        s.set(QUAY, a, 6, 1)
    for a in range(98, 110):
        for out in (1, 2):
            if s.w.get(*s.at(a, 6, out))[0] == AIR:
                s.set("concrete_canopy", a, 6, out, facing="south")
    for a, k in ((101, 1), (107, 2)):
        s.hang("wall_number", a, 7, face="wall", number=k)
    s.windows(112, 114, 2, 3, "window_sliding", broken=.5)
    s.windows(118, 120, 2, 3, "window_sliding", broken=.3, boarded=.3)
    s.hang("window_box_ac", 119, 1)
    s.hang("exhaust_fan", 112, 7, state="off")
    s.hang("downpipe", (111, 121), (1, 11))
    s.hang("electric_breaker", 103, 2, state="off")
    s.hang("industrial_lamp", 106, 5, state="on")
    s.hang("industrial_lamp", 100, 5, state="broken")
    for face, places in ((e, (38, 45, 54, 66, 80)), (w, (39, 53, 71, 79)), (n, (99, 115, 118))):
        for a in places:
            face.ivy(a, 1, 2 + a % 6)
    big(p.w, "rooftop_ac_unit", 101, 13, 48, "west")
    for x, z in ((117, 46), (117, 58), (117, 70), (101, 66)):
        p.set("roof_vent", x, 13, z, "north")


def sky_bridge(p: Plant) -> None:
    """From the hall's east gallery to the warehouse's loft, over the alley: tin all round, a window each side."""
    p.fill(BLUE, 93, 6, 71, 96, 10, 74)
    p.air(92, 7, 72, 97, 9, 73)
    p.fill(GRATE, 92, 6, 72, 97, 6, 73, "east")
    for x, how in ((94, "whole"), (95, "broken")):
        p.set("window_ribbon", x, 8, 71, "north", condition=how)
        p.set("window_ribbon", x, 8, 74, "south", condition="whole")
    p.fill(TIN + "_slab", 93, 11, 71, 96, 11, 74, type="bottom")
    for x in (93, 96):
        for y in (4, 5):
            for z in (71, 74):
                if p.is_air(x, y, z):
                    p.set(TRUSS, x, y, z)


# ----------------------------------------------------------------------------------------------------------------- the boiler house

def boiler_house(p: Plant) -> None:
    """The boiler and power house (X101..122, Z8..31): brown brick, tall windows, louvres, its flue to the chimney."""
    x0, z0, x1, z1 = 101, 8, 122, 31
    brick = "town_tile_brown"
    p.fill(QUAY, x0, 0, z0, x1, 0, z1)
    p.ring(brick, x0, 1, z0, x1, 10, z1)
    p.ring(QUAY, x0, 1, z0, x1, 1, z1)
    p.air(x0 + 1, 1, z0 + 1, x1 - 1, 8, z1 - 1)
    p.fill("town_roof_felt", x0 + 1, 9, z0 + 1, x1 - 1, 9, z1 - 1)
    p.air(x0 + 1, 10, z0 + 1, x1 - 1, 12, z1 - 1)
    for x in range(x0, x1 + 1):
        p.set("parapet_cap", x, 11, z0, "north")
        p.set("parapet_cap", x, 11, z1, "south")
    for z in range(z0 + 1, z1):
        p.set("parapet_cap", x0, 11, z, "west")
        p.set("parapet_cap", x1, 11, z, "east")
    e, w = Face(p.f, "east", x1, "boilers east"), Face(p.f, "west", x0, "boilers west")
    n, s = Face(p.f, "north", z0, "boilers north"), Face(p.f, "south", z1, "boilers south")
    for face, piers in ((n, (101, 106, 111, 117, 122)), (s, (101, 106, 111, 117, 122)), (e, (8, 14, 20, 26, 31)), (w, (8, 14, 20, 26, 31))):
        lo, hi = piers[0], piers[-1]
        face.fill(QUAY, lo, hi, 9, 9)
        for a in piers:
            face.pier(a, 1, 10, foot=1)
        for a, b in zip(piers, piers[1:]):
            face.windows(a + 2, b - 2, 3, 6, "window_ribbon", broken=.4, boarded=.15)
    # North: the ducts that feed the fires; south: the way in from the yard; west: towards the transformers
    s.fill(brick, 112, 116, 3, 6)
    s.gate(112, 115, 4, 2, "half")
    s.hang("factory_safety_sign", 110, 2, symbol="high_voltage")
    s.hang("downpipe", (105, 118), (1, 9))
    s.hang("electric_meter", 107, 2)
    w.fill(brick, 21, 25, 3, 6)
    w.door(25, 1, "heavy_bunker_door")
    w.hang("concrete_canopy", (24, 25), 3)
    w.hang("exhaust_fan", (17, 29), 8, state="off")
    w.hang("factory_safety_sign", 22, 2, symbol="high_voltage")
    n.hang("exhaust_fan", (103, 119), 8, state="off")
    n.hang("exhaust_fan", 114, 8, state="broken")
    n.hang("downpipe", (107, 116), (1, 9))
    for a in (108, 109, 113, 114):
        n.fill(brick, a, a, 3, 6)
        n.set("vent_grate", a, 4, 1, facing="north")
        n.set("vent_grate", a, 5, 1, facing="north")
    e.hang("exhaust_fan", (11, 23), 8, state="off")
    e.hang("wall_vent", (17, 28), 8)
    e.hang("downpipe", (13, 27), (1, 9))
    e.hang("ac_outdoor_unit", 24, 1)
    e.hang("bunker_wall_pipes", range(15, 20), 2)
    for face, places in ((n, (104, 105, 120)), (e, (9, 10, 21, 30)), (s, (102, 121)), (w, (9, 27))):
        for a in places:
            face.ivy(a, 1, 3 + a % 6)
    # On the roof: the boilers' pipes, a tank of water
    for x in (105, 112):
        p.fill("pipe_large", x, 10, 13, x, 15, 13, axis="y")
        p.set("roof_vent", x, 16, 13, "north")
    big(p.w, "rooftop_water_tank", 118, 10, 28, "south")
    for x, z in ((108, 25), (114, 20), (119, 12)):
        p.set("roof_vent", x, 10, z, "north")
    p.set("tv_antenna", 104, 10, 28, "south")
    # The flue, across to the chimney
    for x in range(98, 101):
        for y in (6, 7):
            for z in (9, 10):
                p.set("vent_duct", x, y, z, "east")
    p.fill(TRUSS, 100, 1, 11, 100, 7, 11)
    p.fill(TRUSS, 100, 5, 9, 100, 5, 10)


def transformers(p: Plant) -> None:
    """The transformer yard (X92..99, Z16..31): three bays between fire walls, the bus over them on its frames. Over the middle one its
    insulators went."""
    p.fill(QUAY, 92, 0, 16, 99, 0, 31)
    for z in (16, 21, 26, 31):
        p.fill(CONCRETE, 94, 1, z, 98, 4, z)
        p.set("parapet_cap", 94, 5, z, "south")
        for x in range(95, 99):
            p.set("parapet_cap", x, 5, z, "south")
    for z, gone in ((18, ()), (23, (96, 97)), (28, ())):
        big(p.w, "transformer_unit", 97, 1, z, "west")
        p.fill(TRUSS, 99, 1, z + 1, 99, 5, z + 1)
        for x in range(94, 100):
            p.set("insulator_frame", x, 6, z + 1, "north", variant=int(x in gone))
        p.fill(TRUSS, 94, 5, z + 1, 99, 5, z + 1)
    for z in range(17, 31):
        if z not in (21, 26):
            p.set("cable_trench_grate", 93, 0, z, "east", variant=1 if z == 24 else 0)
        if z not in (22, 23, 24):
            p.set("wire_mesh_fence", 92, 1, z)
            p.set("wire_mesh_fence", 92, 2, z)


# ------------------------------------------------------------------------------------------------------------------ the front office

def office(p: Plant) -> None:
    """The office and laboratory (X10..42, Z96..116): two floors of white plaster, a stair tower in its north-east corner."""
    x0, z0, x1, z1 = 10, 96, 42, 116
    white, worn = "town_plaster_white", "town_plaster_white_worn"
    p.fill(CONCRETE, x0, 0, z0, x1, 0, z1)
    p.ring(white, x0, 1, z0, x1, 12, z1)
    p.air(x0 + 1, 1, z0 + 1, x1 - 1, 10, z1 - 1)
    p.fill(CONCRETE, x0 + 1, 6, z0 + 1, x1 - 1, 6, z1 - 1)
    p.fill("town_roof_felt", x0 + 1, 11, z0 + 1, x1 - 1, 11, z1 - 1)
    # The tower: over the stairs, three more blocks and a clock on it
    p.ring(white, 33, 12, 96, 42, 16, 104)
    p.air(34, 12, 97, 41, 15, 103)
    p.fill("town_roof_felt", 33, 16, 96, 42, 16, 104)
    for x in range(x0, x1 + 1):
        p.set("parapet_cap", x, 13, z1, "south")
        if x < 33:
            p.set("parapet_cap", x, 13, z0, "north")
        if x >= 33:
            p.set("parapet_cap", x, 17, z0, "north")
            p.set("parapet_cap", x, 17, 104, "south")
    for z in range(z0 + 1, z1):
        p.set("parapet_cap", x0, 13, z, "west")
        if z > 104:
            p.set("parapet_cap", x1, 13, z, "east")
        if z < 104:
            p.set("parapet_cap", x1, 17, z, "east")
            p.set("parapet_cap", 33, 17, z, "west")
    n, s = Face(p.f, "north", z0, "office north"), Face(p.f, "south", z1, "office south")
    e, w = Face(p.f, "east", x1, "office east"), Face(p.f, "west", x0, "office west")
    ns, we = (10, 18, 26, 34, 42), (96, 103, 110, 116)
    for face, lo, hi, n_worn in ((n, 10, 42, 5), (s, 10, 42, 5), (e, 96, 116, 4), (w, 96, 116, 4)):
        face.patches(white, worn, lo + 1, hi - 1, 1, 11, n_worn, (3, 6))
        face.fill("mall_cladding_blue", lo, hi, 6, 6)
    for face, piers in ((n, ns), (s, ns), (e, we), (w, we)):
        for a in piers:
            face.pier(a, 1, 12, foot=1)
    for face, lo, hi in ((n, 33, 42), (e, 96, 104)):
        face.fill("mall_cladding_blue", lo, hi, 12, 12)
        for a in (lo, hi):
            for y in range(13, 17):
                if p.is_air(*face.at(a, y, 1)):
                    face.set("concrete_pilaster", a, y, 1, facing=face.facing)
    for y in (2, 8):
        for a, b in ((12, 16), (20, 24), (28, 32), (36, 40)):
            if (a, y) == (28, 8):  # the cold room
                s.hang("exhaust_fan", 29, 9, state="broken")
                s.hang("vent_grate", 32, 9)
                continue
            s.windows(a, b, y, y + 1, "window_sliding", broken=.35, boarded=1 if (a, y) == (12, 2) else .2 if y == 2 else .05)
        for a, b in ((12, 16), (20, 24), (28, 31)):
            blind = (a, y) == (12, 8)  # the samples' keep is behind it
            n.windows(a, b, y, y + 1, "window_sliding", broken=0 if blind else .4, boarded=.6 if blind else .15 if y == 2 else 0)
        for a, b in ((98, 101), (112, 114)) if y == 8 else ((98, 101),):
            e.windows(a, b, y, y + 1, "window_sliding", broken=.3, boarded=.2)
        for a, b in ((98, 101), (105, 108), (112, 114)):
            blind = y == 8 and a < 110
            w.windows(a, b, y, y + 1, "window_sliding", broken=0 if blind else .45, boarded=.6 if blind else .15)
    e.windows(105, 108, 8, 9, "window_sliding", broken=.3)
    n.windows(36, 39, 13, 14, "window_ribbon", broken=.5)
    e.windows(98, 101, 13, 14, "window_ribbon", broken=.3)
    # The door, to the yard: two leaves of glass under a canopy, a step, lamps
    p.w.place_double_swing_door(42, 1, 106, "east", A + "heavy_bunker_door")
    for out in (1, 2, 3):
        for a in range(104, 110):
            if e.w.get(*e.at(a, 4, out))[0] == AIR:
                e.set("concrete_canopy", a, 4, out, facing="east")
    for a in (104, 109):
        e.fill("steel_post", a, a, 1, 3, out=3, axis="y")
        e.set("planter", a, 1, 2, facing="east")
    e.fill("sidewalk_paver", 103, 110, 0, 0, out=1)
    e.fill("sidewalk_paver", 103, 110, 0, 0, out=2)
    e.fill("sidewalk_paver", 103, 110, 0, 0, out=3)
    e.hang("bunker_wall_clock", 104, 10, state="broken")
    e.hang("downpipe", 97, (1, 15))
    e.hang("downpipe", 111, (1, 11))
    e.hang("window_box_ac", 102, 7)
    e.hang("wall_vent", (98, 102), 4)
    e.hang("bunker_wall_pipes", range(98, 103), 5)
    e.hang("exhaust_fan", 102, 14, state="off")
    e.hang("window_box_ac", 113, 7)
    e.hang("exhaust_fan", 112, 4, state="off")
    # The back: a door to the lane, the outside stair's landing at 7
    n.door(35, 1, "apartment_door")
    n.hang("concrete_canopy", (35, 36), 3)
    n.windows(39, 41, 8, 9, "window_sliding", broken=.4)
    n.windows(38, 41, 2, 3, "window_frosted", broken=.4, boarded=0)
    n.hang("exhaust_fan", 35, 14, state="off")
    n.hang("bunker_wall_pipes", (38, 39, 40, 41), 5)
    n.hang("wall_vent", (35, 41), 11)
    p.air(36, 7, 96, 37, 8, 96)
    n.hang("ac_outdoor_unit", (13, 15, 21), 1)
    n.hang("window_box_ac", (17, 25), 7)
    n.hang("downpipe", 19, (1, 11))
    n.hang("downpipe", 33, (1, 11))
    n.hang("electric_meter", 27, 2)
    n.hang("gas_meter", 28, 1)
    n.hang("wall_vent", (17, 25), 4)
    s.hang("window_box_ac", (15, 31), 7)
    s.hang("downpipe", (11, 27, 41), (1, 11))
    s.hang("ac_outdoor_unit", (21, 23), 1)
    s.hang("wall_vent", 35, 4)
    w.hang("downpipe", (102, 111), (1, 11))
    w.hang("ac_outdoor_unit", (99, 101), 1)
    w.hang("window_box_ac", 107, 7)
    w.hang("exhaust_fan", 104, 9, state="off")
    for face, places in ((s, (13, 14, 25, 37)), (n, (11, 29, 30)), (w, (97, 98, 113, 114, 115)), (e, (114, 115))):
        for a in places:
            face.ivy(a, 1, 4 + a % 7)
    # The roof
    big(p.w, "rooftop_ac_unit", 18, 12, 106, "south")
    big(p.w, "rooftop_ac_unit", 27, 12, 112, "south")
    big(p.w, "rooftop_water_tank", 38, 17, 101, "south")
    p.set("tv_antenna", 35, 17, 98, "south")
    p.set("satellite_dish", 14, 12, 112, "south")
    for x, z in ((14, 100), (24, 100), (30, 108)):
        p.set("roof_vent", x, 12, z, "north")
    p.air(33, 12, 101, 33, 13, 101)
    p.w.place_door(33, 12, 101, A + "heavy_bunker_door", "west")


def office_bridge(p: Plant) -> None:
    """From the office's upper floor to the first deck of the columns, over the back lane."""
    p.deck(35, 6, 89, 38, 95, "north", "ew")
    p.air(36, 7, 88, 37, 9, 95)
    for z in (89, 95):
        p.set(TRUSS, 35, 5, z)
        p.set(TRUSS, 38, 5, z)
    p.fill(TRUSS, 35, 1, 92, 35, 5, 92)
    p.fill(TRUSS, 38, 1, 92, 38, 5, 92)
    p.fill(TRUSS, 36, 5, 92, 37, 5, 92)


# ------------------------------------------------------------------------------------------------------------------------ the south

def docks(p: Plant) -> None:
    """The court before the warehouse (X97..110, Z83..101): the lorries stood a block lower, so that their beds came level."""
    p.fill(QUAY, 97, 0, 83, 111, 0, 103)
    p.fill(CONCRETE, 98, -1, 85, 109, -1, 99)
    p.air(98, 0, 86, 109, 0, 99)
    p.fill(QUAY, 98, 0, 84, 109, 0, 85)
    for x in range(98, 110):
        p.set("quay_hazard_curb", x, 0, 85, "south")
        p.set("quay_concrete_slab", x, 0, 99, type="bottom")
    for x in (100, 101, 106, 107):
        p.set("dock_rubber_fender", x, 0, 86, "south")
    # The parking for those who worked here: six bays with their lines
    p.fill("asphalt_road", 97, 0, 104, 122, 0, 117)
    for x in range(98, 123, 4):
        for z in range(110, 117):
            p.set("road_line_white", x, 0, z, "north")


def stages(p: Plant) -> list:
    return [ground, fence, railway, tank_farm, columns, flare, pipe_rack, cooling_tower, chimney, hall, warehouse, sky_bridge, boiler_house,
            transformers, office, office_bridge, docks]
