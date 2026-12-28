"""What the prologue's street is written in: the template as tools/structures/wild has one (trees, crags, who gets where), with the houses,
the street things and the words of tools/city laid into it. Nothing there is changed by this: both are only read.

x runs from west to east, the way one walks; z from north to south; y 0 is the ground of the street, so one stands there at 1, as in tools/city.
"""
from __future__ import annotations

import json
import random
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
sys.dont_write_bytecode = True
sys.path[:0] = [str(ROOT), str(ROOT / "tools/city"), str(ROOT / "tools/structures")]

from kits import flank  # noqa: E402
from lib import blocks as B  # noqa: E402
from lib.canvas import E, N, S, W, Canvas, turned_xz  # noqa: E402
from nbt_writer import nbt_string  # noqa: E402
from streets.kit import stone, weed  # noqa: E402,F401
from tools.structures.wild.wild_kit import AIR, VOID, Feet, Wild, waves  # noqa: E402,F401

WIDE, DEEP, LOW, TOP = 116, 96, -10, 46
RAID = "apoc_raid:"
GLIMMER = {"display_cooler", "industrial_lamp", "mall_ceiling_light", "high_bay_lamp", "exit_sign", "surgical_lamp", "vending_machine", "barber_pole", "atm_kiosk"}
SOFT = {"weeds", "leaf_litter", "moss_carpet_patch", "fern", "scattered_papers", "broken_glass_debris", "silver_grass", "twigs"}


class Scene(Wild):
    LARGEST = 160

    def __init__(self):
        super().__init__(WIDE, DEEP, TOP, LOW, dice=7)
        self.rng = random.Random("the prologue's street")
        self.marks: dict[str, tuple[int, int, int]] = {}
        self.road: set[tuple[int, int]] = set()

    # ---- the words of tools/city
    def put(self, x, y, z, what, over=True):
        """A block as tools/city writes it, `None` for nothing."""
        if what is None:
            return self.set(x, y, z, VOID)
        if not over and self.get(x, y, z)[0] not in (VOID, AIR):
            return
        name, props = B.split(B.clean(what))
        self.set(x, y, z, name, props)
        if isinstance(what, str) and (top := B.upper(what)):
            self.put(x, y + 1, z, top, over)

    def name(self, x, y, z) -> str | None:
        """What is there, by its short name; None for nothing."""
        got = self.get(x, y, z)[0]
        return None if got in (VOID, AIR) else got.split(":")[1]

    def big(self, x, y, z, name, facing=S, over=True):
        """A thing of several cells by the north-west corner of its place, whichever way it looks."""
        c = Canvas(12, 12, f"{x}/{y}/{z}")
        c.id = "street"
        c.big(0, 0, 0, name, facing)
        self.lay(c, x, y, z, over=over)

    def lay(self, canvas, x, y, z, turn=0, over=True, keep=()):
        """A canvas with its north-west corner here, turned clockwise by `turn` quarters. Where monsters would stand up in a town nobody does: raid's marks stay out.
        `keep`: short names of what may not be laid over."""
        for (cx, cy, cz), look in sorted(canvas.cells.items()):
            nx, nz = turned_xz(cx, cz, canvas.w, canvas.d, turn)
            at = x + nx, y + cy, z + nz
            state = B.turned(look.one((cx, cy, cz)), turn)
            if state.startswith(RAID + "spawn_marker"):
                continue
            if state in B.NOTHING:
                self.set(*at, VOID)
                continue
            if not (self.inside(at[0], at[2]) and self.low <= at[1] <= self.top) or not over and self.name(*at) not in (None, *SOFT) or self.name(*at) in keep:
                continue
            block, props = B.split(state)
            if props.get("state") == "broken" and block.split(":")[1] in GLIMMER:      # a broken one still shines: here nothing does but what leads on
                props = {**props, "state": "off"}
            self.set(*at, block, props, None if look.tag is None else {k: v for k, v in json.loads(look.tag).items()})

    def place(self, p, x, z, turn=0):
        """A lot of tools/city as it stands in a town: with what hangs on its flanks, and the blades of who is in it."""
        p.done()
        flank.dress(p)
        flank.signs(p)
        self.lay(p, x, 0, z, turn)
        for (cx, cy, cz), state in flank.outside(p).items():        # beyond its own edges: only where nobody else is
            nx, nz = turned_xz(cx, cz, p.w, p.d, turn)
            at = x + nx, cy, z + nz
            if self.inside(at[0], at[2]) and self.name(*at) is None:
                self.put(*at, B.turned(state, turn))

    # ---- things of the story
    def mark(self, x, y, z, name, facing=""):
        """A place with a name (docs/instance-content.md); one's feet are at y."""
        assert name not in self.marks, name
        assert self.name(x, y, z) in (None, *SOFT), f"{name}: {self.name(x, y, z)} is at {(x, y, z)}"
        self.set(x, y, z, "minecraft:structure_block", {"mode": "data"},
                 {"id": nbt_string("minecraft:structure_block"), "mode": nbt_string("DATA"), "metadata": nbt_string(f"{name} {facing}".strip())})
        self.marks[name] = (x, y, z)

    # ---- ground
    def blot(self, x, z, size, what, of=("asphalt_road",), on=None, y=None):
        """One patch of so many cells in one shape round (x, z), of what may be replaced; `on` puts something on some of them."""
        grow, done, r = [(x, z)], [], self.rng
        while grow and len(done) < size:
            c = grow.pop(r.randrange(len(grow)))
            if c in done or not self.inside(*c):
                continue
            h = self.floor(*c, 12) if y is None else y
            if self.name(c[0], h, c[1]) not in of:
                continue
            done.append(c)
            self.put(c[0], h, c[1], what)
            if on and self.name(c[0], h + 1, c[1]) is None and (t := on(r)):
                self.put(c[0], h + 1, c[1], t)
            grow += [(c[0] + 1, c[1]), (c[0] - 1, c[1]), (c[0], c[1] + 1), (c[0], c[1] - 1)]
        return done

    def heap(self, x, z, r=2, big=.3, y=1):
        """Rubble one has to walk round."""
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                far = (dx * dx + dz * dz) ** .5
                if far <= r + .3 and self.name(x + dx, y, z + dz) in (None, *SOFT) and self.name(x + dx, y - 1, z + dz) and self.rng.random() < 1.15 - far / (r + 1):
                    self.put(x + dx, y, z + dz, stone(self.rng, big if far < r * .7 else .05))

    # ---- poles and wires; the wires sag between poles sixteen apart, at multiples of sixteen
    def pole(self, x, z, along=E, y=1, high=10, transformer=False, arms=True, sheet=0, band=False):
        self.put(x, y, z, f"utility_pole_base[band={'true' if band else 'false'}]")
        for k in range(y + 1, y + high - 1):
            self.put(x, k, z, f"utility_pole[facing={along},sheet=0]")
        if sheet:
            self.put(x, y + 2, z, f"utility_pole[facing={W if along == E else S},sheet={sheet}]")
        if arms:
            self.put(x, y + high - 1, z, f"utility_pole_arms[facing={along}]")
        if transformer:
            self.put(x, y + high - 3, z, f"utility_pole_transformer[facing={along}]")

    def wires(self, x0, x1, z, y):
        for x in range(x0, x1 + 1):
            if self.name(x, y, z) is None:
                self.put(x, y, z, f"overhead_wires[facing={E}]")


def strewn(r, what):
    return f"{r.choice(what)}[facing={r.choice(B.SIDES)}]"
