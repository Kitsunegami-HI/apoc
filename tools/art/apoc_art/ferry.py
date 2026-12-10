"""apoc-ark's ferry (渡舟, #222; design decision 53): the ark's shuttle, a whole-model entity.

A roofed hull with the bulk of a heavy transport helicopter's body and none of its machinery: a boat's belly and stem, a
glazed nose with an amber lantern under it, a short thick wing on each side with a downward thruster at its tip (a level
copper ring round a floating crystal), the reactor's spine along the roof, side doors, a stern ramp and four legs. It is
the landing pod's and the quartermaster's kin: riveted copper going green, white-copper frames, tuff armour below, one
band of the office's navy.

The hull is a low-poly solid: cross-sections ("stations") along its length, joined by flat plates, with a frame along
every edge. Everything is in "up" space (see partmodel): x to its left, h above the ground, z to its stern, 16 to a block.
"""
from __future__ import annotations

import math
from dataclasses import dataclass

from . import palette as P
from .merchants import BRASS, MARINE
from .palette import ramp
from .partmodel import BOTTOM, TOP, Lit, Model, Part, Texel, add
from .px import Colour, h01, mix

SIZE = 512
AMBER = ramp('amber', '#5a2a0a', '#8f4a12', '#cf7a1e', '#f0a534', '#ffcf66', '#fff0b8')
WHITE_COPPER = ramp('white_copper', '#4f4a46', '#6f6963', '#918a82', '#b2aaa0', '#cdc5ba', '#e2dbd0', '#f2ede4')


# --- Surfaces ----------------------------------------------------------------------------------------------------------

def noise(seed: str, x: float, y: float, scale: float) -> float:
    """Smooth value noise in [0, 1)."""
    x, y = x / scale, y / scale
    x0, y0 = math.floor(x), math.floor(y)
    fx, fy = x - x0, y - y0
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    a, b, c, d = (h01('ferry', seed, x0 + dx, y0 + dy) for dy in (0, 1) for dx in (0, 1))
    return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy


def flat(tx: Texel) -> tuple[float, float]:
    """A place on the skin as two numbers, so seams and stains run on from plate to plate: along the hull, and round it."""
    return tx.z, tx.up + abs(tx.x) * 0.5


def copper(tx: Texel, seed: str = 'skin', base: int = 4, green: float = 0.3, at: tuple | None = None) -> Colour:
    """Riveted copper sheet, going green along the seams and where the rain runs."""
    a, b = at or flat(tx)
    pa, pb = math.floor(a / 16), math.floor(b / 12)
    ia, ib = int(a - 16 * pa), int(b - 12 * pb)
    i = base - (h01('ferry', seed, pa, pb) < 0.3)
    if ia == 0 or ib == 0:
        i -= 1
    elif (ia in (2, 14) and ib in (2, 10)) or (ib in (2, 10) and ia == 8):
        i += 1                                              # rivets
    elif ib == 11 and h01('ferry', seed, 'lip', pa, pb) < 0.6:
        i += 1
    i -= h01('ferry', seed, tx.i, tx.j, tx.face) > 0.975
    stain = noise(seed + 'g', a, b, 8) * 0.6 + noise(seed + 'h', a, b * 0.45, 3) * 0.4
    stain += 0.12 if ia in (0, 15) or ib in (0, 1) else 0.0
    if stain > 1.1 - green:
        return P.VERDIGRIS[min(6, i)]
    if stain > 1.02 - green:
        return mix(P.COPPER[i], P.VERDIGRIS[i], 0.5)
    return P.COPPER[i]


def tuff(tx: Texel, seed: str = 'armour', base: int = 6) -> Colour:
    """Tuff armour below the waterline: big plates lapped like a boat's, iron bolts at their corners."""
    a, b = flat(tx)
    row = math.floor(b / 8)
    a += 10 * (row % 2)
    pa = math.floor(a / 20)
    ia, ib = int(a - 20 * pa), int(b - 8 * row)
    i = base - (h01('ferry', seed, pa, row) < 0.35)
    if ia == 0 or ib == 0:
        i -= 2
    elif ib == 7:
        i += 1
    elif ia in (3, 17) and ib == 4:
        return P.IRON[6]
    n = noise(seed, a, b, 4)
    i += (n > 0.8) - (n < 0.15)
    return P.TUFF[i]


def white(tx: Texel, base: int = 4) -> Colour:
    """White copper: a frame's bar, lit along one edge, a rivet now and then."""
    along, across, n = (tx.j, tx.i, tx.w) if tx.h >= tx.w else (tx.i, tx.j, tx.h)
    i = base + (across == 0) - (across == n - 1 and n > 1)
    if along % 12 == 5 and across == n // 2:
        i -= 2
    return WHITE_COPPER[i - (h01('ferry', 'white', tx.face, along // 2, across) < 0.05)]


def iron(tx: Texel, base: int = 3) -> Colour:
    return P.IRON[base + (tx.j == 0) - (tx.j == tx.h - 1) - (h01('ferry', 'iron', tx.face, tx.i, tx.j) < 0.1)]


def pipe(tx: Texel, base: int = 4) -> Colour:
    """A copper tube: a light down its middle, a clamp now and then."""
    along, across, n = (tx.j, tx.i, tx.w) if tx.h >= tx.w else (tx.i, tx.j, tx.h)
    if along % 11 in (4, 5):
        return WHITE_COPPER[4 if along % 11 == 4 else 3]
    i = base + (across == n // 2) - (across == n - 1)
    return P.VERDIGRIS[i] if h01('ferry', 'pipe', tx.face, along // 3) < 0.15 else P.COPPER[i]


def lip(tx: Texel) -> Colour:
    """A rolled copper edge."""
    return P.COPPER[5 - (tx.i > 0) - (h01('ferry', 'lip', tx.face, tx.j // 3) < 0.2)]


def navy(tx: Texel) -> Colour:
    """The office's band of navy, its paint chipped back to copper here and there."""
    if h01('ferry', 'chip', math.floor(tx.z / 2), math.floor(tx.up)) < 0.02:
        return P.COPPER[3]
    return MARINE[4 if noise('navy', tx.z, tx.up, 7) > 0.65 else 3]


def planks(tx: Texel) -> Colour:
    """Deck boards, running fore and aft."""
    k = math.floor(tx.x / 4)
    i = 3 + (h01('ferry', 'plank', k) > 0.6) - (h01('ferry', 'plank2', k) < 0.25)
    if tx.x - 4 * k < 1:
        i = 1
    elif h01('ferry', 'grain', k, int(tx.x), int(tx.z // 5)) < 0.25:
        i -= 1
    if (tx.z + 64 + 9 * (k % 3)) % 27 < 1:
        i = 1
    return P.WOOD[i]


def lining(tx: Texel) -> Colour | Lit:
    """Inside the hull: dark copper ribs over boarded walls."""
    if tx.z % 14 < 2:
        return P.COPPER[3 if tx.z % 14 < 1 else 2]
    if tx.up < 26:
        return P.WOOD[(2 if tx.up % 4 < 1 else 4) - (h01('ferry', 'board', int(tx.up // 4), int(tx.z // 7)) < 0.3)]
    if tx.up < 27:
        return P.COPPER[4]
    if 43 <= tx.up < 44 and -34 < tx.z < 30:
        return Lit(AMBER[3], AMBER[1])                      # a lit cord under the eaves
    return P.IRON[3 - (tx.up % 8 < 1) - (h01('ferry', 'lining', tx.i, tx.j) < 0.08)]


def glass(tx: Texel) -> Colour:
    """Tinted glass, with a slant of light across each pane. Drawn see-through, in its own pass."""
    k = (tx.i + tx.j) % 17
    if k in (3, 4, 5):
        return 214, 232, 255, 150
    if k == 7:
        return 214, 232, 255, 90
    t = min(1.0, max(0.0, (tx.up - 18) / 26))
    r, g, b = (round(a + (c - a) * t) for a, c in zip((34, 44, 78), (96, 128, 176)))
    return r, g, b, 118


def rune(tx: Texel, seed: str) -> bool:
    """Whether a texel is part of a rune: made-up glyphs, five texels wide, one after another."""
    k, gx = tx.i // 6, tx.i % 6
    gy = tx.j - (tx.h - 5) // 2
    if gx == 5 or not 0 <= gy < 5:
        return False
    stroke = int(h01('ferry', seed, k) * 16)
    return bool(gx == 0 and stroke & 1 or gx == 4 and stroke & 2 or gy == 0 and gx < 4
                or gy == 4 and gx > 1 and stroke & 4 or gy == 2 and 1 < gx < 4 and stroke & 8 or (gx, gy) == (2, 2))


def mana(tx: Texel, level: float) -> Lit:
    """Blue-violet light, brighter with {@code level} from 0 to 1."""
    i = max(1, min(5, round(1 + 4 * level)))
    return Lit(P.MANA[i], mix((0, 0, 0, 255), P.MANA[max(1, i - 1)], 0.2 + 0.4 * level))


def solid(c: Colour):
    return lambda tx: c


# --- The hull's shape -----------------------------------------------------------------------------------------------------

@dataclass(frozen=True)
class Station:
    """A cross-section: half-widths and heights of the keel, the chine, the shoulder and the roof. Every station's chine
    and shoulder have the same slope, so the plates between two stations are flat."""
    z: float
    kx: float
    kh: float
    cx: float
    sh: float
    rx: float

    @property
    def ch(self) -> float:
        return self.kh + (self.cx - self.kx) * 0.75

    @property
    def rh(self) -> float:
        return self.sh + (self.cx - self.rx)

    def keel(self, s=1):
        return s * self.kx, self.kh, self.z

    def chine(self, s=1):
        return s * self.cx, self.ch, self.z

    def shoulder(self, s=1):
        return s * self.cx, self.sh, self.z

    def roof(self, s=1):
        return s * self.rx, self.rh, self.z

    def outline(self):
        return [self.keel(), self.chine(), self.shoulder(), self.roof(),
                self.roof(-1), self.shoulder(-1), self.chine(-1), self.keel(-1)]


TIP = Station(-60, 7, 16, 13, 30, 8)
NOSE = Station(-49, 10, 11, 20, 38, 13)
FORE = Station(-34, 12, 8, 24, 44, 16)
AFT = Station(30, 12, 8, 24, 44, 16)
TAIL = Station(46, 11, 22.5, 22, 45, 15)
STERN = Station(62, 10, 37, 16, 46, 11)
STATIONS = (TIP, NOSE, FORE, AFT, TAIL, STERN)

FLOOR = 16
DOOR = (-31, -11, 18, 41)               # from, to (z), sill, lintel (h)
PORTHOLES = (0, 12, 24)                # along the cabin
WING = 4                                # where the wing and the thrusters sit along the hull
REACH, LIFT = 60, 46.5                  # the rings' middles: out from the keel line, above the ground


def band(tx: Texel) -> Colour | None:
    """The painted line along the hull: white, navy, white."""
    if 22 <= tx.up < 23 or 28 <= tx.up < 29:
        return WHITE_COPPER[4]
    return navy(tx) if 23 <= tx.up < 28 else None


def side(tx: Texel) -> Colour:
    """The hull's side: copper, the painted line, and on the tail two slashes of the same paint."""
    slash = tx.z - 34 - (tx.up - 29) * 0.55
    if tx.up >= 29 and (0 <= slash < 3 or 5 <= slash < 8):
        return navy(tx)
    if tx.up >= 29 and (3 <= slash < 4 or 8 <= slash < 9):
        return WHITE_COPPER[4]
    return band(tx) or copper(tx)


def porthole(z: float, up: float, at: float, r: float = 4.2) -> bool:
    return (z - at) ** 2 + (up - 35) ** 2 < r * r


def in_door(z: float, up: float) -> bool:
    return DOOR[0] < z < DOOR[1] and DOOR[2] < up < DOOR[3]


def hull(m: Model) -> Part:
    body = m.group('hull')
    glazing = m.group('glass')
    inside = m.group('cabin')
    middle = (0, 28, 0)

    def skin(pts, outside, hole=None, both=False, lined=True):
        """A plate of the hull, and its lining, which belongs to the cabin: that is lit by its own lamps."""
        m.plate(body, pts, middle, outside, hole=hole, both=both)
        if lined:
            m.plate(inside, pts, middle, None, lining, hole=hole, both=both)
    for a, b in zip(STATIONS, STATIONS[1:]):
        nose, cockpit, cabin, tail = b is NOSE, b is FORE, b is AFT, b in (TAIL, STERN)
        # Below: the keel (the tail's is the ramp's hole) and the chines, armoured.
        if not tail:
            skin([a.keel(), b.keel(), b.keel(-1), a.keel(-1)], tuff, lined=False)
        skin([a.keel(), a.chine(), b.chine(), b.keel()], tuff, both=True)
        # The sides.
        wall = [a.chine(), a.shoulder(), b.shoulder(), b.chine()]
        if cabin:
            def hole(x, up, z):
                return in_door(z, up) or any(porthole(z, up, at) for at in PORTHOLES)
            skin(wall, side, hole=hole, both=True)
        elif nose or cockpit:
            sill = 23 if nose else 29
            skin(wall, side, hole=lambda x, up, z, sill=sill: up > sill, both=True)
            m.plate(glazing, wall, middle, glass, hole=lambda x, up, z, sill=sill: up < sill, both=True)
        else:
            skin(wall, side, both=True)
        # The shoulders and the roof.
        shoulder = [a.shoulder(), a.roof(), b.roof(), b.shoulder()]
        top = [a.roof(), b.roof(), b.roof(-1), a.roof(-1)]
        if nose or cockpit:
            m.plate(glazing, shoulder, middle, glass, both=True)
        else:
            skin(shoulder, lambda tx: copper(tx, 'roof', 4, 0.36), both=True)
        if nose:
            m.plate(glazing, top, middle, glass)
        else:
            skin(top, lambda tx: copper(tx, 'roof', 3, 0.4))
    # The ends: a glazed nose over a copper bow plate, a stern over the ramp's mouth, the transom below it.
    skin(TIP.outline(), side, hole=lambda x, up, z: up > 22.5)
    m.plate(glazing, TIP.outline(), middle, glass, hole=lambda x, up, z: up < 22.5)
    skin(STERN.outline(), stern)
    skin([(-12, 8, 30), (12, 8, 30), (20, 14, 30), (-20, 14, 30)], tuff, lined=False)
    frames(m, body)
    return body


def stern(tx: Texel) -> Colour | Lit:
    """The stern plate: the painted line carried across, a bar of amber lamps under it."""
    if 44 <= tx.up < 48:
        return navy(tx)
    if 43 <= tx.up < 44 or 48 <= tx.up < 49:
        return WHITE_COPPER[4]
    if 40 <= tx.up < 41 and abs(tx.x) < 12:
        return Lit(AMBER[4 if int(tx.x + 40) % 4 < 3 else 2], AMBER[1])
    return copper(tx, at=(tx.x, tx.up))


def frames(m: Model, body: Part) -> None:
    """White copper along the hull's edges."""
    bar = dict(share='bar3')
    for s in STATIONS:
        for p, q, to in ((s.chine(), s.shoulder(), (1, 0, 0)), (s.shoulder(), s.roof(), (1, 1, 0))):
            m.beam(body, p, q, 3, 2, white, to, both=True, over=0.6, **bar)
        m.beam(body, s.roof(), s.roof(-1), 3, 2, white, (0, 1, 0), over=0.6, **bar)
        if s not in (TAIL, STERN):
            m.beam(body, s.keel(), s.chine(), 2, 2, lambda tx: P.TUFF[4 - (tx.i > 0)], (1, -1, 0), both=True, over=0.6, share='rib')
    for a, b in zip(STATIONS, STATIONS[1:]):
        w = 2 if b in (NOSE, FORE) else 3
        key = dict(share=f'rail{w}')
        m.beam(body, a.shoulder(), b.shoulder(), w, 2, white, (1, 0.4, 0), both=True, over=0.5, **key)
        if b in (NOSE, FORE):
            m.beam(body, a.roof(), b.roof(), 2, 2, white, (0.4, 1, 0), both=True, over=0.5, share='rail2')
        else:
            m.beam(body, a.roof(), b.roof(), 2, 2, lip, (0.4, 1, 0), both=True, over=0.5, share='lip')
        low = (0.2, -0.9, 0)                                # a rubbing strake, just under the side's edge
        m.beam(body, add(a.chine(), low), add(b.chine(), low), 2, 2, lambda tx: iron(tx, 3), (1, -0.3, 0), both=True, over=0.5,
               share='rubbing')
        if b not in (TAIL, STERN):
            m.beam(body, a.keel(), b.keel(), 2, 1, lambda tx: iron(tx, 2), (0.6, -1, 0), both=True, over=0.5, share='keelson')
        else:
            m.beam(body, a.keel(), b.keel(), 2, 2, white, (0.6, -1, 0), both=True, over=0.5, share='rail2')

    def thin(p, q, to, both=False, over=0.5):
        m.beam(body, p, q, 2, 2, white, to, both=both, over=over, share='rail2')
    # The glazing bars: one down the middle of the windscreen and the bow, sills under the glass, one abreast the pilots.
    thin((0, TIP.rh, TIP.z), (0, NOSE.rh, NOSE.z), (0, 1, -1))
    thin((0, 22, TIP.z), (0, TIP.rh, TIP.z), (0, 0, -1))
    thin((TIP.cx, 23, TIP.z), (-TIP.cx, 23, TIP.z), (0, 0, -1), over=0.8)
    thin((TIP.cx, 23, TIP.z), (NOSE.cx, 23, NOSE.z), (1, 0, -0.5), True)
    thin((NOSE.cx, 29, NOSE.z), (FORE.cx, 29, FORE.z), (1, 0, -0.3), True)
    mid = -41.5
    t = (mid - NOSE.z) / (FORE.z - NOSE.z)
    mx, msh, mrx = (getattr(NOSE, k) + (getattr(FORE, k) - getattr(NOSE, k)) * t for k in ('cx', 'sh', 'rx'))
    thin((mx, 29, mid), (mx, msh, mid), (1, 0, 0), True)
    thin((mx, msh, mid), (mrx, msh + mx - mrx, mid), (1, 1, 0), True)
    # The stem and the keel: a boat's backbone under it all.
    line = [(0, 7.5, 30), (0, 7.5, FORE.z), (0, 10.5, NOSE.z), (0, 15.5, TIP.z - 0.5), (0, 22, TIP.z - 1)]
    for p, q in zip(line, line[1:]):
        m.beam(body, p, q, 4, 3, white, (0, -1, -0.4), over=0.8, share='keel')


# --- What hangs on the hull -------------------------------------------------------------------------------------------------

def rim(m: Model, part: Part, x: float, z: float, both: bool = False) -> None:
    """A porthole's rim: small bars set round a circle."""
    for k in range(8):
        a = math.tau * k / 8
        m.turned(part, (x, 35 + 4.7 * math.sin(a), z + 4.7 * math.cos(a)), (2, 4, 2), (a, 0, 0), white, share='rim', both=both)


def m_glass(m: Model) -> Part:
    return next(p for p in m.root.walk() if p.name == 'glass')


def portholes(m: Model, body: Part) -> None:
    for at in PORTHOLES:
        rim(m, body, 24.6, at, True)
        m.plate(m_glass(m), [(23.5, 30, at - 5), (23.5, 40, at - 5), (23.5, 40, at + 5), (23.5, 30, at + 5)], (0, 35, at), glass,
                hole=lambda x, up, z, at=at: not porthole(z, up, at, 4.8), both=True)


def doors(m: Model, body: Part) -> None:
    z0, z1, h0, h1 = DOOR
    mid = (z0 + z1) / 2
    # The door's frame, and the rails it slides along, aft under the wing.
    for h in (h0 - 0.1, h1 + 0.5):
        m.beam(body, (24.4, h, z0 - 1), (24.4, h, z1 + 1), 2, 2, white, (1, 0, 0), both=True, share='rail2')
    for z in (z0 - 0.5, z1 + 0.5):
        m.beam(body, (24.4, h0, z), (24.4, h1, z), 2, 2, white, (1, 0, 0), both=True, share='rail2')
    for h in (h0 - 0.6, h1 + 1.9):
        m.beam(body, (25.7, h, z0 - 2), (25.7, h, z1 + 23), 1, 1, lambda tx: iron(tx, 4), (1, 0, 0), both=True, share='runner')
    # A step below it.
    m.box(body, (21, 28), (13, 14), (z0 + 3, z1 - 3), lambda tx: P.IRON[2 if tx.face == TOP and (tx.i + tx.j) % 2 else 4], both=True)
    left = m.group('door_left', (25.5, (h0 + h1) / 2, mid))

    def leaf(tx: Texel):
        if (tx.z - mid) ** 2 + (tx.up - 35) ** 2 < 4.2 ** 2:
            return None
        if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1):
            return white(tx)
        if tx.face == 'EAST' and abs(tx.z - z1 + 3.5) < 1 and 24 < tx.up < 31:
            return BRASS[5 if tx.z < z1 - 3.5 else 3]        # the handle
        if tx.face == 'WEST':
            return lining(tx)
        return band(tx) or copper(tx, 'door', 4, 0.25)
    m.box(left, (25, 26), (h0, h1), (z0, z1), leaf)
    rim(m, left, 26, mid)
    m.mirrored(left, lambda n: n.replace('left', 'right'))


def cabin(m: Model) -> None:
    inside = next(p for p in m.root.walk() if p.name == 'cabin')
    walls = ('WEST', 'EAST', 'NORTH', 'SOUTH')

    def deck(tx: Texel):
        return planks(tx) if tx.face == TOP else P.COPPER[2]
    m.box(inside, (-21, 21), (FLOOR - 2, FLOOR), (-50, 30), deck, faces=(TOP, 'NORTH', 'SOUTH'))
    # The bulkhead behind the pilots, with its doorway.
    m.plate(inside, [(8, FLOOR, -35), (22.5, FLOOR, -35), (24, 17, -35), (24, 44, -35), (16, 52, -35), (8, 52, -35)], (0, 30, 0),
            lining, lining, both=True)
    m.box(inside, (-8, 8), (46, 52), (-36, -35), lining, faces=('NORTH', 'SOUTH'))

    def cushion(tx: Texel):
        k = (tx.z + 8) % 9
        if k < 1:
            return P.COPPER[3]
        return MARINE[(4 if tx.face == TOP else 3) - (k < 2 or k > 8) - (h01('ferry', 'seat', tx.i, tx.j) < 0.06)]
    # Benches down both sides behind the doors.
    m.box(inside, (14, 22), (20, 23), (-8, 28), cushion, faces=(TOP, BOTTOM, 'WEST', 'NORTH', 'SOUTH'), both=True)
    m.box(inside, (21, 23), (23, 30), (-8, 28), cushion, faces=(TOP, 'WEST', 'NORTH', 'SOUTH'), both=True)
    for z in (-7, 9, 26):
        m.box(inside, (15, 17), (FLOOR, 20), (z, z + 2), lambda tx: pipe(tx, 3), faces=walls, share='post', both=True)

    # The helm: two pilots' seats, a desk of lit dials, a ship's wheel.
    m.box(inside, (5, 13), (20, 23), (-44, -37), cushion, faces=(TOP, *walls), both=True)
    m.box(inside, (5, 13), (23, 36), (-38, -36), cushion, both=True)

    def desk(tx: Texel):
        if tx.face == TOP and tx.i % 7 in (2, 3, 4) and tx.j % 4 in (1, 2):
            return mana(tx, 0.55) if h01('ferry', 'dial', tx.i // 7, tx.j // 4) < 0.6 else Lit(AMBER[3], AMBER[1])
        return P.COPPER[4 if tx.face == TOP else 3] if tx.j else WHITE_COPPER[4]
    m.box(inside, (-15, 15), (FLOOR, 26), (-53, -48), desk, faces=(TOP, 'SOUTH', 'WEST', 'EAST'))

    def wheel(tx: Texel):
        x, y = tx.i + 0.5 - 5, tx.j + 0.5 - 5
        r = math.hypot(x, y)
        if 3 < r < 4.4:
            return P.WOOD[5]
        if r < 1.2:
            return BRASS[5]
        if r < 5 and (abs(x) < 0.8 or abs(y) < 0.8 or abs(abs(x) - abs(y)) < 0.5):
            return P.WOOD[4]
        return None
    m.turned(inside, (9, 31, -46.5), (10, 10, 1), (-0.35, 0, 0), wheel, faces=('NORTH', 'SOUTH'))
    # Lamps on the ceiling.
    for z in (-22, 4):
        m.box(inside, (-3, 3), (49.5, 51.5), (z, z + 4),
              lambda tx: Lit(AMBER[4], AMBER[2]) if tx.face == BOTTOM else P.COPPER[3], faces=(BOTTOM, *walls), share='lamp')


def spine(m: Model, body: Part) -> None:
    """The reactor, laid along the roof: a lit core in an iron trough, cooling fins across it, pipes either side."""
    walls = ('WEST', 'EAST', 'NORTH', 'SOUTH')
    m.box(body, (-8, 8), (51.5, 53), (-28, 50), lambda tx: iron(tx, 2) if tx.face != TOP else P.IRON[2 - (tx.i % 4 == 0)],
          faces=(TOP, *walls))

    def core(tx: Texel):
        wave = 0.62 + 0.38 * math.sin(tx.z * 0.55) * (1 if tx.face == TOP else 0.6)
        return mana(tx, wave - 0.25 * (h01('ferry', 'core', tx.i, tx.j) < 0.25))
    m.box(body, (-3, 3), (53, 57), (-25, 47), core, faces=(TOP, *walls))

    def fin(tx: Texel):
        if tx.face in ('NORTH', 'SOUTH'):
            if tx.j < 3 and (tx.i < 3 - tx.j or tx.i >= tx.w - 3 + tx.j):
                return None
            return P.COPPER[5] if tx.j == 0 else P.IRON[4 - (tx.i % 3 == 0)]
        return P.COPPER[5 if tx.face == TOP else 4]
    def vent(tx: Texel):
        if tx.face in ('NORTH', 'SOUTH') and 1 < tx.i < tx.w - 2 and tx.j % 2 and tx.j < tx.h - 1:
            return P.IRON[0]
        return white(tx)
    for z in range(-27, 50, 8):
        m.box(body, (-9, 9), (51.5, 58.5), (z, z + 2), fin, share='fin')
    # Caps at either end.
    for z0 in (-32, 50):
        m.box(body, (-6, 6), (51, 57), (z0, z0 + 4), vent, share='cap')
    # Pipes along the roof, and over the shoulders into the wings.
    m.box(body, (11, 14), (52, 55), (-26, 48), pipe, faces=(TOP, *walls), both=True)
    for dz in (-4, 6):
        m.beam(body, (12.5, 54, WING + dz), (25, 49.5, WING + dz), 3, 3, pipe, (0, 1, 0), both=True, share='pipe3')
        m.beam(body, (8, 55, WING + dz), (13, 54, WING + dz), 3, 3, pipe, (0, 1, 0), both=True, share='pipe3')


def wings(m: Model) -> None:
    wing = m.group('wings')
    x0, x1 = 15, 41
    prof = [(WING - 18, LIFT), (WING - 10, LIFT + 3.5), (WING + 10, LIFT + 3.5),
            (WING + 18, LIFT), (WING + 10, LIFT - 3.5), (WING - 10, LIFT - 3.5)]
    edges = list(zip(prof, prof[1:] + prof[:1]))

    def skin(tx: Texel):
        if 34 <= abs(tx.x) < 37:
            return navy(tx)
        if int(abs(tx.x)) in (33, 37):
            return WHITE_COPPER[4]
        return copper(tx, 'wing', 4, 0.36 if tx.up > LIFT else 0.2, at=(tx.x, tx.z))
    for (za, ha), (zb, hb) in edges:
        m.plate(wing, [(x0, ha, za), (x1, ha, za), (x1, hb, zb), (x0, hb, zb)], (30, LIFT, WING), skin, both=True)
        m.beam(wing, (40, ha, za), (40, hb, zb), 2, 2, white, (0, (ha + hb) / 2 - LIFT, (za + zb) / 2 - WING), both=True,
               over=0.6, share='rail2')
    m.plate(wing, [(x1, h, z) for z, h in prof], (30, LIFT, WING), lambda tx: white(tx, 3), both=True)
    for z, h in (prof[0], prof[3]):
        m.beam(wing, (20, h, z), (x1, h, z), 2, 2, lip, (0, 0.2, z - WING), both=True, share='lip')
    # A brace from the hull up to the wing, forked, aft of where the door slides.
    for z in (-2, 18):
        m.beam(wing, (23.5, 24, 18), (37, LIFT - 3, z), 3, 3, pipe, (1, -1, 0), both=True, share='pipe3')


def crystal(m: Model, part: Part, centre: tuple) -> None:
    """The float crystal: six long facets drawn to a point above and a longer one below, each its own shade, over a core
    that fills the steps along their edges."""
    x, h, z = centre
    r, waist, up, down = 4.5, 2, 8, 12
    ring = [(x + r * math.cos(math.tau * n / 6), z + r * math.sin(math.tau * n / 6)) for n in range(6)]

    def light(level: float, tx: Texel) -> Lit:
        t = (tx.up - (h - waist - down)) / (2 * waist + up + down)
        return mana(tx, max(0.2, min(0.95, level + 0.3 * t)))
    for n in range(6):
        (xa, za), (xb, zb) = ring[n], ring[(n + 1) % 6]
        level = (0.3, 0.55, 0.4)[n % 3]
        for pts in ([(xa, h + waist, za), (xb, h + waist, zb), (x, h + waist + up, z)],
                    [(xa, h + waist, za), (xb, h + waist, zb), (xb, h - waist, zb), (xa, h - waist, za)],
                    [(xa, h - waist, za), (xb, h - waist, zb), (x, h - waist - down, z)]):
            m.plate(part, pts, (x, h, z), lambda tx, level=level: light(level, tx), grow=0.1)
    for w, lo, hi in ((4, -6, 4), (2, -11, 7)):
        m.turned(part, (x, h + (lo + hi) / 2, z), (w, hi - lo, w), (0, 0.3, 0), lambda tx: light(0.35, tx),
                 share=f'core{w}')


def thrusters(m: Model) -> None:
    cx, ch, cz = REACH, LIFT, WING
    # It tips fore and aft about the wing's tip. Where along that line its pivot lies makes no odds to that; at the
    # ring's middle it also says where the thrust comes from.
    th = m.group('thruster_left', (cx, ch, cz))

    def at(r: float, a: float, h: float = ch):
        return cx + r * math.cos(a), h, cz + r * math.sin(a)

    # The hinge, a drum on the wing's tip; a cradle that holds the ring by its inner half.
    for a in (0, math.pi / 4):
        m.turned(th, (43, ch, cz), (6, 9, 9), (a, 0, 0),
                 lambda tx: BRASS[4 - (tx.i + tx.j) % 2] if tx.face in ('EAST', 'WEST') else white(tx, 3), share='drum')
    for n in range(-2, 3):
        a = math.pi + math.radians(31) * n
        m.turned(th, at(16.4, a), (3, 5, 9), (0, -a, 0), white, share='cradle')
        if n % 2 == 0:
            m.turned(th, at(15.6, a), (4, 9, 4), (0, -a, 0), lambda tx: iron(tx, 4), share='roller')

    # The ring: twelve runed lengths of copper tube and the couplings between them. It turns about the crystal.
    ring = m.group('ring_left', (cx, ch, cz), th)

    def tube(tx: Texel):
        if tx.face in ('EAST', 'WEST'):                       # its outer and inner faces
            if tx.j in (0, tx.h - 1):
                return P.COPPER[5 if tx.j == 0 else 2]
            if rune(tx, 'ring' + tx.face):
                return mana(tx, 0.95 if tx.face == 'WEST' else 0.7)
            return P.COPPER[2] if tx.face == 'WEST' else P.COPPER[3 + (noise('tube', tx.i, tx.j, 3) > 0.6)]
        if tx.face == BOTTOM:                                  # the mouth it thrusts from
            return mana(tx, 0.9 if tx.i in (1, 2) else 0.5) if 0 < tx.i < tx.w - 1 else P.COPPER[2]
        i = 4 + (tx.i == tx.w - 1) - (tx.i == 0)
        return P.VERDIGRIS[i] if noise('tubetop', tx.x, tx.z, 4) > 0.62 else P.COPPER[i]

    def coupling(tx: Texel, big: bool):
        if not big:
            return P.COPPER[5 if tx.j == 0 else 3]
        if tx.face in ('EAST', 'WEST') and tx.i in (1, 2) and 3 <= tx.j <= 5:
            return mana(tx, 0.85)
        return white(tx)
    for n in range(12):
        a = math.tau * n / 12
        m.turned(ring, at(11.8, a), (4, 7, 8), (0, -a, 0), tube, share='tube')
        a = math.tau * (n + 0.5) / 12
        big = n % 3 == 0
        m.turned(ring, at(12.2, a), (6, 9, 4) if big else (5, 8, 2), (0, -a, 0), lambda tx, big=big: coupling(tx, big),
                 share='big' if big else 'small')
    # Four vanes under it, drawn in, so it plainly points down.
    for n in range(4):
        a = math.tau * (n + 0.5) / 4 + math.tau / 24
        m.beam(ring, at(11.8, a, ch - 3), at(8, a, ch - 10), 5, 2,
               lambda tx: P.COPPER[4 - (tx.j > 4)] if tx.i not in (0, tx.w - 1) else WHITE_COPPER[3],
               (math.cos(a), 0, math.sin(a)), share='vane', ends=True)

    # The crystal, hanging in the middle of it on nothing.
    crystal(m, m.group('crystal_left', (cx, ch, cz), th), (cx, ch, cz))
    m.mirrored(th, lambda n: n.replace('left', 'right'))


def lantern(m: Model, body: Part) -> None:
    z = TIP.z - 5
    m.beam(body, (0, 21, TIP.z), (0, 22, z - 1), 2, 2, lambda tx: iron(tx, 4), (0, 1, 0), share='arm')
    m.beam(body, (0, 16, TIP.z), (0, 21, z + 1), 1, 1, lambda tx: iron(tx, 4), (0, 1, 0), share='runner')
    lamp = m.group('lantern', (0, 21, z))

    def pane(tx: Texel):
        if tx.face in (TOP, BOTTOM):
            return BRASS[3]
        if tx.i in (0, tx.w - 1):
            return BRASS[4]
        hot = 1 - abs(tx.i + 0.5 - tx.w / 2) / tx.w - abs(tx.j + 0.5 - tx.h / 2) / tx.h
        k = 2 + (hot > 0.35) + (hot > 0.7)
        return Lit(AMBER[k], mix((0, 0, 0, 255), AMBER[k], 0.55))
    m.box(lamp, (-1, 1), (19, 21), (z - 1, z + 1), lambda tx: iron(tx, 4))
    m.box(lamp, (-3, 3), (17, 19), (z - 3, z + 3), lambda tx: BRASS[4 if tx.face == TOP else 3], share='hood')
    m.box(lamp, (-2, 2), (11, 17), (z - 2, z + 2), pane)
    m.box(lamp, (-3, 3), (10, 11), (z - 3, z + 3), solid(BRASS[3]), share='base')


def legs(m: Model) -> None:
    for name, z in (('front', -24), ('back', 23)):
        leg = m.group(f'leg_{name}_left', (19, 14, z))
        m.beam(leg, (18, 15, z), (27, 2, z), 4, 4, lambda tx: iron(tx, 3), (1, 1, 0), share='strut')
        m.beam(leg, (20, 12.5, z), (25, 5, z), 5, 5, white, (1, 1, 0), share='sleeve', ends=True)
        for dz in (-4, 4):
            m.beam(leg, (18, 13, z + dz), (26, 3, z + dz * 0.4), 1, 1, lambda tx: iron(tx, 4), (1, 1, 0), share='runner')
        m.box(leg, (24, 32), (0, 2), (z - 4, z + 4), lambda tx: tuff(tx, 'foot', 5) if tx.face == TOP else white(tx, 3), share='foot')
        m.box(leg, (26, 30), (2, 4), (z - 2, z + 2), lambda tx: iron(tx, 4), share='ankle')
        m.mirrored(leg, lambda n: n.replace('left', 'right'))


def ramp_(m: Model) -> None:
    """The stern ramp, shut: from its hinge on the transom up to the stern plate."""
    a, b = (14, 31), (STERN.kh + 0.5, STERN.z)
    part = m.group('ramp', (0, a[0], a[1]))

    def outer(tx: Texel):
        return white(tx, 3) if tx.i in (0, 1, tx.w - 1, tx.w - 2) or tx.j in (0, tx.h - 1) else copper(tx, 'ramp', 3, 0.3)

    def tread(tx: Texel):
        if tx.i in (0, 1, tx.w - 1, tx.w - 2):
            return WHITE_COPPER[3]
        return P.IRON[5] if tx.j % 5 == 2 else planks(tx)
    m.plate(part, [(-10, a[0], a[1]), (10, a[0], a[1]), (10, b[0], b[1]), (-10, b[0], b[1])], (0, 50, 35), outer, tread,
            thick=2, grow=0)


def fins(m: Model, body: Part) -> None:
    """Two short rudders, canted out, off the stern."""
    root = [(13, 48.5, 42), (11.5, 48.5, 61)]
    tip = [(23, 55, 53), (22, 55, 65)]

    def blade(tx: Texel):
        if abs(tx.x) > 19:
            return navy(tx)
        if abs(tx.x) > 18:
            return WHITE_COPPER[4]
        return copper(tx, 'fin', 4, 0.35)
    m.plate(body, [root[0], tip[0], tip[1], root[1]], (0, 50, 50), blade, blade, thick=2, both=True)
    for p, q in ((root[0], tip[0]), (tip[0], tip[1]), (tip[1], root[1])):
        m.beam(body, p, q, 2, 3, white, (1, 0, 0), both=True, over=0.7, share='rail23')


def build() -> Model:
    m = Model()
    body = hull(m)
    portholes(m, body)
    doors(m, body)
    cabin(m)
    spine(m, body)
    wings(m)
    thrusters(m)
    lantern(m, body)
    legs(m)
    ramp_(m)
    fins(m, body)
    # See-through, so it comes last.
    glazing = m_glass(m)
    m.root.children.remove(glazing)
    m.root.children.append(glazing)
    return m


JAVA = '''package dev.apoc.ark.client.ferry;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;

/**
 * The ferry's shape (#222). Written by tools/art (ferry.py): change that, not this.
 *
 * <p>As vanilla's entity models are: its nose towards -z, its left towards +x, the ground at y = 24, the origin over the
 * middle of the pad. It is modelled standing, its doors and ramp shut. {@link FerryRenderer} moves its parts by name:
 * <ul>
 *   <li>{@code thruster_left}, {@code thruster_right}: {@code xRot} tips one. It holds {@code ring_*}, which {@code yRot}
 *       spins, and {@code crystal_*}, which {@code y} bobs; all three pivot on the ring's middle, where the thrust is.</li>
 *   <li>{@code door_left}, {@code door_right}: slide 21 back (+z), on the rails along the hull.</li>
 *   <li>{@code ramp}: an {@code xRot} of -59 degrees puts its end on the ground.</li>
 *   <li>{@code leg_front_left} and the other three: drawn in by scaling, {@code xScale} to 0.45 and {@code yScale} to 0.2.</li>
 *   <li>{@code lantern}: hung by its top, to swing.</li>
 *   <li>{@code glass}: see-through, so it needs a translucent render type, after the rest.</li>
 *   <li>{@code cabin}: the inside, which may be lit by its own lamps.</li>
 * </ul>
 */
public final class FerryModel {
    private static final Set<Direction> SIDES = EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH);
    private static final Set<Direction> FRONT = EnumSet.of(Direction.NORTH);
    private static final Set<Direction> BACK = EnumSet.of(Direction.SOUTH);

    private FerryModel() {}

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
@BODY@
        return LayerDefinition.create(mesh, @SIZE@, @SIZE@);
    }
}
'''


def export(root) -> list:
    """The ferry's texture, its glow layer, and the Java that builds its parts."""
    from .export import assets
    m = build()
    texture, glow = m.paint(SIZE)
    out = assets(root, 'ark', 'apoc_ark') / 'textures/entity'
    java = root / 'apoc-ark/src/main/java/dev/apoc/ark/client/ferry/FerryModel.java'
    java.parent.mkdir(parents=True, exist_ok=True)
    body = '\n'.join('        ' + line for line in m.java())
    java.write_text(JAVA.replace('@BODY@', body).replace('@SIZE@', str(SIZE)), encoding='utf-8', newline='\n')
    return [texture.save(out / 'ferry.png'), glow.save(out / 'ferry_glow.png'), java]
