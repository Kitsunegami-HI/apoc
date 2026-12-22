"""apoc-ark's ferry (渡舟, #222; design decision 53): the ark's shuttle, a whole-model entity.

A roofed hull with the bulk of a heavy transport helicopter's body and none of its machinery: a boat's belly and stem, a
glazed nose with an amber lantern under it, a short thick wing on each side with a downward thruster at its tip (a level
ivory ring round a floating crystal), the reactor's spine along the roof, side doors, a stern ramp and four legs.
Ivory panels, champagne-gold leaves, a pale stone keel and sea-glass windows tie it to the ark's garden.

The hull is a low-poly solid: cross-sections ("stations") along its length, joined by flat plates, with a frame along
every edge. Everything is in "up" space (see partmodel): x to its left, h above the ground, z to its stern, 16 to a block.
"""
from __future__ import annotations

import math
from dataclasses import dataclass

from .ark_palette import CHAMPAGNE, GRAPHITE, IVORY, JADE, MILK, STONE
from .palette import ramp
from .partmodel import BOTTOM, TOP, Lit, Model, Part, Texel, add, cross, dot, mul, sub, unit
from .px import Colour, h01, mix

SIZE = 512
AMBER = ramp('amber', '#5a2a0a', '#8f4a12', '#cf7a1e', '#f0a534', '#ffcf66', '#fff0b8')
WHITE_COPPER = ramp('white_copper', '#4f4a46', '#6f6963', '#918a82', '#b2aaa0', '#cdc5ba', '#e2dbd0', '#f2ede4')


# --- Surfaces ----------------------------------------------------------------------------------------------------------

def enamel(tx: Texel, at: tuple | None = None) -> Colour:
    """Staggered stone joints following the hull, with a fine highlight along the upper lip."""
    a, b = at or (tx.z, tx.up + abs(tx.x) * 0.5)
    a += 12 * (math.floor(b / 16) % 2)
    if a % 24 < 1 or b % 16 < 1:
        return IVORY[4]
    return IVORY[6 if b % 16 > 15 or (a % 24 < 2 and b % 16 < 5) else 5]


def keel(tx: Texel) -> Colour:
    a, b = tx.z, tx.up + abs(tx.x) * 0.5
    if 19 <= b < 20:
        return CHAMPAGNE[4]
    if (a + 8 * math.floor(b / 10)) % 24 < 1 or b % 10 < 1:
        return STONE[3]
    return STONE[5 if b >= 16 else 4]


def white(tx: Texel, base: int = 5) -> Colour:
    """Gilded edges along the window frames and the leading edges of longer spars."""
    along, across, n = (tx.j, tx.i, tx.w) if tx.h >= tx.w else (tx.i, tx.j, tx.h)
    if n >= 3 and across == 1 and along > 1:
        return CHAMPAGNE[4 + (along % 11 in (2, 3))]
    return IVORY[base + (across == 0) - (across == n - 1 and n > 1)]


def iron(tx: Texel, base: int = 3) -> Colour:
    return GRAPHITE[base + (tx.j == 0) - (tx.j == tx.h - 1)]


def pipe(tx: Texel, base: int = 4) -> Colour:
    along, across, n = (tx.j, tx.i, tx.w) if tx.h >= tx.w else (tx.i, tx.j, tx.h)
    if along % 16 == 3:
        return CHAMPAGNE[4]
    return STONE[base + (across == n // 2) - (across == n - 1)]


def lip(tx: Texel) -> Colour:
    return CHAMPAGNE[5 - (tx.i > 0) - (tx.j % 12 > 8)]


def ribbon(tx: Texel) -> Colour:
    return JADE[2 if tx.up % 4 < 1 else 1]


def planks(tx: Texel) -> Colour:
    """Pale parquet with a narrow centre aisle."""
    x = abs(tx.x)
    if 8 <= x < 9:
        return CHAMPAGNE[4]
    if x % 6 < 1 or (tx.z + 12 * int(x / 6)) % 24 < 1:
        return STONE[4]
    return IVORY[5 if x < 9 else 4]


def lining(tx: Texel, bulkhead: bool = False) -> Colour | Lit:
    """Stone wainscot, gilt rail and a warm line of light under the eaves."""
    if 43 <= tx.up < 44 and -34 < tx.z < 30 and not bulkhead:
        return Lit(MILK[4], MILK[2])
    if 26 <= tx.up < 27 or 41 <= tx.up < 42:
        return CHAMPAGNE[4]
    cross = abs(tx.x) if bulkhead else tx.z
    if tx.up < 26:
        return STONE[4 + (cross % 4 >= 1)]
    if bulkhead:
        # A pair of gold sprigs framing the entrance to the flight deck.
        x, y = math.floor(abs(tx.x)) - 15, math.floor(tx.up) - 33
        if abs(x) + abs(y) <= 2:
            return JADE[3] if abs(x) + abs(y) < 2 else CHAMPAGNE[4]
        if (abs(x), y) in ((1, -2), (2, -3), (3, -4), (4, -4), (3, 0), (4, 1),
                           (5, 1), (3, 2), (2, 3), (2, 4), (1, 4), (0, 5)):
            return CHAMPAGNE[4]
        return IVORY[4 if abs(x) == 6 else 5]
    return IVORY[4 if tx.z % 14 < 1 else 5]


def glass(tx: Texel) -> Colour:
    """Tinted glass, with a slant of light across each pane. Drawn see-through, in its own pass."""
    k = (tx.i + tx.j) % 17
    if k in (3, 4, 5):
        return 220, 248, 243, 150
    if k == 7:
        return 220, 248, 243, 90
    t = min(1.0, max(0.0, (tx.up - 18) / 26))
    r, g, b = (round(a + (c - a) * t) for a, c in zip((36, 83, 88), (128, 202, 196)))
    return r, g, b, 118


def pane(tx: Texel) -> Colour:
    """The same glass from inside, where one looks out through it: a fainter tint."""
    r, g, b, a = glass(tx)
    return r, g, b, {118: 54, 90: 48, 150: 72}[a]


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
    """Jade light, brighter with {@code level} from 0 to 1."""
    i = max(1, min(5, round(1 + 4 * level)))
    return Lit(JADE[i], mix((0, 0, 0, 255), JADE[max(1, i - 1)], 0.2 + 0.4 * level))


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
LINING = 0.88                           # how far the cabin's lining lies behind the hull's outside


def across(up: float, z: float) -> float:
    """Half the hull's width at a height and a place along it: where what hangs on it, or stands in it, has to end."""
    a, b = next((a, b) for a, b in zip(STATIONS, STATIONS[1:]) if z <= b.z or b is STERN)
    t = (z - a.z) / (b.z - a.z)
    kx, kh, cx, ch, sh = (getattr(a, k) + (getattr(b, k) - getattr(a, k)) * t for k in ('kx', 'kh', 'cx', 'ch', 'sh'))
    return cx - (up - sh) if up > sh else cx if up > ch else kx + (up - kh) / 0.75


DOOR = (-31, -11, 18, 41)               # from, to (z), sill, lintel (h)
PORTHOLES = (0, 12, 24)                # along the cabin
WING = 4                                # where the wing and the thrusters sit along the hull
REACH, LIFT = 60, 46.5                  # the rings' middles: out from the keel line, above the ground


def band(tx: Texel) -> Colour | None:
    """A row of winged lozenges just below the portholes, repeated on each sliding door."""
    u = abs(int((tx.z + 9) % 24) - 12)
    v = math.floor(tx.up) - 25
    if u + abs(v) <= 3:
        return CHAMPAGNE[4] if u + abs(v) == 3 else JADE[5 - u - abs(v)]
    if (4 <= u <= 9 and v == u - 5) or (u, v) in ((4, 1), (5, 2), (6, 3), (7, 1), (8, 2)):
        return CHAMPAGNE[5]
    if v == 0:
        return ribbon(tx)
    if v == -2:
        return CHAMPAGNE[4]
    return None


def side(tx: Texel) -> Colour:
    """The hull's side: enamel, the painted line, and on the tail two slashes of the same paint."""
    slash = tx.z - 34 - (tx.up - 29) * 0.55
    if tx.up >= 29 and (0 <= slash < 3 or 5 <= slash < 8):
        return ribbon(tx)
    if tx.up >= 29 and (3 <= slash < 4 or 8 <= slash < 9):
        return CHAMPAGNE[4]
    return band(tx) or enamel(tx)


def porthole(z: float, up: float, at: float, r: float = 4.2) -> bool:
    return (z - at) ** 2 + (up - 35) ** 2 < r * r


def in_door(z: float, up: float) -> bool:
    return DOOR[0] < z < DOOR[1] and DOOR[2] < up < DOOR[3]


def hull(m: Model) -> Part:
    body = m.group('hull')
    glazing, panes = m.group('glass'), m.group('panes')
    inside = m.group('cabin')
    middle = (0, 28, 0)

    def skin(pts, outside, hole=None, both=False, lined=True):
        """A plate of the hull, and its lining, which belongs to the cabin: that is lit by its own lamps. The lining lies
        a little behind the frames' inner faces, not in one plane with them."""
        m.plate(body, pts, middle, outside, hole=hole, both=both)
        if lined:
            m.plate(inside, pts, middle, None, lining, hole=hole, both=both, proud=1 - LINING)

    def glaze(pts, hole=None, both=False):
        m.plate(glazing, pts, middle, glass, thick=0, hole=hole, both=both)
        m.plate(panes, pts, middle, None, pane, thick=0, hole=hole, both=both)
    for a, b in zip(STATIONS, STATIONS[1:]):
        nose, cockpit, cabin, tail = b is NOSE, b is FORE, b is AFT, b in (TAIL, STERN)
        # Below: the keel (the tail's is the ramp's hole) and the chines, armoured.
        if not tail:
            skin([a.keel(), b.keel(), b.keel(-1), a.keel(-1)], keel, lined=False)
            skin([a.keel(), a.chine(), b.chine(), b.keel()], keel, both=True)
        # The sides.
        wall = [a.chine(), a.shoulder(), b.shoulder(), b.chine()]
        if cabin:
            def hole(x, up, z):
                return in_door(z, up) or any(porthole(z, up, at) for at in PORTHOLES)
            skin(wall, side, hole=hole, both=True)
        elif nose or cockpit:
            sill = 23 if nose else 29
            skin(wall, side, hole=lambda x, up, z, sill=sill: up > sill, both=True)
            glaze(wall, hole=lambda x, up, z, sill=sill: up <= sill, both=True)
        else:
            skin(wall, side, both=True)
        # The shoulders and the roof.
        shoulder = [a.shoulder(), a.roof(), b.roof(), b.shoulder()]
        top = [a.roof(), b.roof(), b.roof(-1), a.roof(-1)]
        if nose or cockpit:
            glaze(shoulder, both=True)
        else:
            skin(shoulder, lambda tx: enamel(tx), both=True)
        if nose:
            glaze(top)
        else:
            skin(top, lambda tx: enamel(tx))
    # The tail's chines lie in one plane: a plate each side, from end to end.
    skin([AFT.keel(), AFT.chine(), TAIL.chine(), STERN.chine(), STERN.keel()], keel, both=True)
    # The ends: a glazed nose over an ivory bow plate, a stern over the ramp's mouth, the transom below it.
    skin(TIP.outline(), side, hole=lambda x, up, z: up > 22.5)
    glaze(TIP.outline(), hole=lambda x, up, z: up <= 22.5)
    skin(STERN.outline(), stern)
    m.box(body, (-10, 10), (36, 37), (STERN.z - 1, STERN.z), solid(STONE[4]), faces=(BOTTOM,))      # its lower edge, over the ramp
    skin([(-12, 8, 30), (12, 8, 30), (20, 14, 30), (-20, 14, 30)], keel, lined=False)
    frames(m, body)
    return body


def stern(tx: Texel) -> Colour | Lit:
    """The stern plate: the painted line carried across, a bar of amber lamps under it."""
    if 44 <= tx.up < 48:
        return ribbon(tx)
    if 43 <= tx.up < 44 or 48 <= tx.up < 49:
        return CHAMPAGNE[4]
    if 40 <= tx.up < 41 and abs(tx.x) < 12:
        return Lit(AMBER[4 if int(tx.x + 40) % 4 < 3 else 2], AMBER[1])
    return enamel(tx, at=(tx.x, tx.up))


ASIDE = 0.3


def frames(m: Model, body: Part) -> None:
    """Gilt rails along the hull's edges. Where two of a size meet, one is set off by ASIDE, so that no two sides lie in
    one plane (they would flicker)."""
    bar = dict(share='bar3', ends=True)
    for s in STATIONS:
        m.beam(body, s.chine(), s.shoulder(), 3, 2, white, (1, 0, 0), both=True, over=0.6, **bar)
        m.beam(body, add(s.shoulder(), (0, 0, ASIDE)), add(s.roof(), (0, 0, ASIDE)), 3, 2, white, (1, 1, 0), both=True, over=0.6, **bar)
        m.beam(body, s.roof(), s.roof(-1), 3, 2, white, (0, 1, 0), over=0.6, **bar)
        if s not in (TAIL, STERN):
            m.beam(body, s.keel(), s.chine(), 2, 2, lambda tx: STONE[4 - (tx.i > 0)], (1, -1, 0), both=True, over=0.6, share='rib',
                   ends=True)

    def rail(k, p, q, w, d, painter, to, share):
        """The k-th length of a rail that runs along the hull. The next turns from it by a degree or so, too little to part
        their sides where they overlap: every other one stands out by ASIDE, both ways across."""
        if k % 2:
            e = unit(sub(q, p))
            n = unit(sub(to, mul(e, dot(to, e))))
            off = mul(add(n, cross(n, e)), ASIDE)
            p, q = add(p, off), add(q, off)
        m.beam(body, p, q, w, d, painter, to, both=True, over=0.5, share=share, ends=True)
    for k, (a, b) in enumerate(zip(STATIONS, STATIONS[1:])):
        front = b in (NOSE, FORE)
        w = 2 if front else 3
        rail(k, a.shoulder(), b.shoulder(), w, 2, white, (1, 0.4, 0), f'rail{w}')
        rail(k, a.roof(), b.roof(), 2, 2, white if front else lip, (0.4, 1, 0), 'rail2' if front else 'lip')
        low = (0.2, -0.9, 0)                                # a rubbing strake, just under the side's edge
        rail(k, add(a.chine(), low), add(b.chine(), low), 2, 2, lambda tx: iron(tx, 3), (1, -0.3, 0), 'rubbing')
        if b not in (TAIL, STERN):
            rail(k, a.keel(), b.keel(), 2, 1, lambda tx: iron(tx, 2), (0.6, -1, 0), 'keelson')
        else:
            rail(k, a.keel(), b.keel(), 2, 2, white, (0.6, -1, 0), 'rail2')

    def thin(p, q, to, both=False, over=0.5):
        m.beam(body, p, q, 2, 2, white, to, both=both, over=over, share='rail2', ends=True)
    # The glazing bars: one down the middle of the windscreen and the bow, sills under the glass, one abreast the pilots.
    thin((0, TIP.rh, TIP.z), (0, NOSE.rh, NOSE.z), (0, 1, -1))
    thin((ASIDE, 22, TIP.z), (ASIDE, TIP.rh, TIP.z), (0, 0, -1))
    thin((TIP.cx, 23, TIP.z + ASIDE), (-TIP.cx, 23, TIP.z + ASIDE), (0, 0, -1), over=0.8)
    thin((TIP.cx, 23 + ASIDE, TIP.z), (NOSE.cx, 23 + ASIDE, NOSE.z), (1, 0, -0.5), True)
    thin((NOSE.cx, 29, NOSE.z), (FORE.cx, 29, FORE.z), (1, 0, -0.3), True)
    mid = -41.5
    t = (mid - NOSE.z) / (FORE.z - NOSE.z)
    mx, msh, mrx = (getattr(NOSE, k) + (getattr(FORE, k) - getattr(NOSE, k)) * t for k in ('cx', 'sh', 'rx'))
    thin((mx, 29, mid), (mx, msh, mid), (1, 0, 0), True)
    thin((mx, msh, mid + ASIDE), (mrx, msh + mx - mrx, mid + ASIDE), (1, 1, 0), True)
    # The stem and the keel: a boat's backbone under it all.
    line = [(0, 7.5, 30), (0, 7.5, FORE.z), (0, 10.5, NOSE.z), (0, 15.5, TIP.z - 0.5), (0, 22, TIP.z - 1)]
    for k, (p, q) in enumerate(zip(line, line[1:])):
        aside = (ASIDE * (k % 2 - 0.5), 0, 0)
        m.beam(body, add(p, aside), add(q, aside), 4, 3, white, (0, -1, -0.4), over=0.8, share='keel', ends=True)


# --- What hangs on the hull -------------------------------------------------------------------------------------------------

def rim(m: Model, part: Part, x: float, z: float, both: bool = False, r: float = 4.7) -> None:
    """A porthole's rim: small bars set round a circle of radius {@code r}, every other one standing out a little."""
    for k in range(8):
        a = math.tau * k / 8
        m.turned(part, (x + ASIDE * (k % 2), 35 + r * math.sin(a), z + r * math.cos(a)), (2, 4, 2), (a, 0, 0), white, share='rim',
                 both=both)


def m_glass(m: Model, side: str = 'glass') -> Part:
    return next(p for p in m.root.walk() if p.name == side)


def portholes(m: Model, body: Part) -> None:
    for at in PORTHOLES:
        rim(m, body, 24.45, at, True)
        for side, out, back in (('glass', glass, None), ('panes', None, pane)):
            m.plate(m_glass(m, side), [(23.6, 30, at - 5), (23.6, 40, at - 5), (23.6, 40, at + 5), (23.6, 30, at + 5)], (0, 35, at), out, back,
                    thick=0, hole=lambda x, up, z, at=at: not porthole(z, up, at, 4.8), both=True)


def doors(m: Model, body: Part) -> None:
    z0, z1, h0, h1 = DOOR
    mid = (z0 + z1) / 2
    # The door's frame, and the rails it slides along, aft under the wing.
    for h in (h0 + 0.2, h1 + 0.5):
        m.beam(body, (24.4, h, z0 - 1), (24.4, h, z1 + 1), 2, 2, white, (1, 0, 0), both=True, share='rail2', ends=True)
    for z in (z0 - 0.5, z1 + 0.5):
        m.beam(body, (24.6, h0 - ASIDE, z), (24.6, h1 + ASIDE, z), 2, 2, white, (1, 0, 0), both=True, share='rail2', ends=True)
    for h in (h0 - 0.6, h1 + 1.9):
        m.beam(body, (25.7, h, z0 - 2), (25.7, h, z1 + 23), 1, 1, lambda tx: iron(tx, 4), (1, 0, 0), both=True, share='runner', ends=True)
    # A step below it.
    m.box(body, (21, 28), (13, 14), (z0 + 3, z1 - 3), lambda tx: GRAPHITE[2 if tx.face == TOP and (tx.i + tx.j) % 2 else 4], both=True)
    left = m.group('door_left', (25.5, (h0 + h1) / 2, mid))

    def leaf(tx: Texel):
        if (tx.z - mid) ** 2 + (tx.up - 35) ** 2 < 4.2 ** 2:
            return None
        if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1):
            return white(tx)
        if tx.face == 'EAST' and abs(tx.z - z1 + 3.5) < 1 and 24 < tx.up < 31:
            return CHAMPAGNE[5 if tx.z < z1 - 3.5 else 3]        # the handle
        if tx.face == 'WEST':
            return lining(tx)
        return band(tx) or enamel(tx)
    m.box(left, (25, 26), (h0, h1), (z0, z1), leaf)
    rim(m, left, 26.3, mid, r=4.4)           # not the hull's own size: slid open, it lies over one of those
    m.mirrored(left, lambda n: n.replace('left', 'right'))


def cabin(m: Model) -> None:
    inside = next(p for p in m.root.walk() if p.name == 'cabin')
    walls = ('WEST', 'EAST', 'NORTH', 'SOUTH')

    def deck(tx: Texel):
        return planks(tx) if tx.face == TOP else STONE[2]
    # Its end stands a little out of the plate under the stern; from the bulkhead on it narrows with the hull.
    step = -33.7
    m.box(inside, (-21, 21), (FLOOR - 2, FLOOR), (step, step + 64), deck, faces=(TOP, 'SOUTH'))
    m.plate(inside, [(-20.6, FLOOR, step), (20.6, FLOOR, step), (14.8, FLOOR, step - 16), (-14.8, FLOOR, step - 16)], (0, 0, -40), planks,
            hole=lambda x, up, z: not step - 16 < z < step)
    # The bulkhead behind the pilots, with its doorway.
    def partition(tx: Texel):
        return lining(tx, bulkhead=True)
    at = -34.7
    m.plate(inside, [(8, FLOOR, at), (22, FLOOR, at), (23.4, 17, at), (23.4, 43.7, at), (15.7, 51.4, at), (8, 51.4, at)], (0, 30, 0),
            partition, partition, both=True)
    m.box(inside, (7.2, 8.2), (FLOOR, 46), (at, at + 1), partition, faces=('WEST',), both=True)
    m.box(inside, (-8, 8), (46, 52), (-36, -34), lining, faces=(BOTTOM, *walls))

    def cushion(tx: Texel):
        k = (tx.z + 8) % 9
        if k < 1:
            return STONE[3]
        if 28 <= tx.up < 29:
            return CHAMPAGNE[5]
        return JADE[(3 if tx.face == TOP else 2) - (k < 2 or k > 8)]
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
        return STONE[4 if tx.face == TOP else 3] if tx.j else CHAMPAGNE[4]
    # Its foot is not as deep: the bow's plates close in under it.
    m.box(inside, (-15, 15), (19, 26), (-53, -48), desk, faces=(TOP, 'SOUTH', 'WEST', 'EAST'))
    m.box(inside, (-15, 15), (FLOOR, 19), (-50, -48), solid(STONE[3]), faces=('SOUTH', 'WEST', 'EAST'))

    # The panel between the pilots, leaning back on the desk: a lit chart of the way down, keys under it.
    def panel(tx: Texel):
        if tx.face != 'SOUTH':
            return CHAMPAGNE[4 if tx.face == TOP else 3]
        i, j = tx.i, tx.j
        if i in (0, 13) or j in (0, 9):
            return CHAMPAGNE[5 if j == 0 else 4]
        if j == 8:
            return Lit(AMBER[3], AMBER[1]) if i in (3, 6, 7, 10) else STONE[2]
        if (i, j) in ((3, 2), (10, 6)):
            return Lit(AMBER[4], AMBER[2])
        if (i, j) in ((4, 3), (6, 4), (8, 5)):
            return Lit(MILK[5], MILK[2])
        return mana(tx, 0.42 if i % 4 == 1 or j % 3 == 1 else 0.22)
    m.turned(inside, (0, 30.4, -50.2), (14, 10, 1), (-0.35, 0, 0), panel)

    # The wheel: a rim of eight bars, four spokes through it that end in handles, a hub.
    hub, lean = (9, 31, -46.5), 0.35
    up, face = (0, math.cos(lean), math.sin(lean)), (0, -math.sin(lean), math.cos(lean))

    def wheel(r: float, a: float, out: float = 0.0):
        return add(hub, add(add((r * math.cos(a), 0, 0), mul(up, r * math.sin(a))), mul(face, out)))
    for k in range(8):
        a, half = math.tau * k / 8, math.tau / 16
        m.beam(inside, wheel(4, a - half), wheel(4, a + half), 1, 1, solid(CHAMPAGNE[5]), face, over=0.2, share='wheel_rim', ends=True)
        if k < 4:
            m.beam(inside, wheel(-5, a, -0.25), wheel(5, a, -0.25), 1, 1, solid(CHAMPAGNE[4]), face, share='wheel_spoke', ends=True)
    m.beam(inside, wheel(0, 0, -1.1), wheel(0, 0, 0.9), 3, 3, solid(CHAMPAGNE[5]), up, share='wheel_hub', ends=True)
    # Lamps on the ceiling.
    for z in (-22, 4):
        m.box(inside, (-3, 3), (49.5, 51.5), (z, z + 4),
              lambda tx: Lit(MILK[4], MILK[2]) if tx.face == BOTTOM else STONE[3], faces=(BOTTOM, *walls), share='lamp')


def spine(m: Model, body: Part) -> None:
    """The reactor, laid along the roof: a lit core in an iron trough, cooling fins across it, pipes either side."""
    walls = ('WEST', 'EAST', 'NORTH', 'SOUTH')
    m.box(body, (-8, 8), (51.5, 53.3), (-28, 50), lambda tx: iron(tx, 2) if tx.face != TOP else GRAPHITE[2 - (tx.i % 4 == 0)],
          faces=(TOP, *walls))

    def core(tx: Texel):
        wave = 0.62 + 0.38 * math.sin(tx.z * 0.55) * (1 if tx.face == TOP else 0.6)
        return mana(tx, wave - 0.25 * (h01('ferry', 'core', tx.i, tx.j) < 0.25))
    m.box(body, (-3, 3), (53, 57), (-25.4, 46.6), core, faces=(TOP, *walls))

    def fin(tx: Texel):
        if tx.face in ('NORTH', 'SOUTH'):
            return STONE[5] if tx.j == 0 else GRAPHITE[4 - (tx.i % 3 == 0)]
        return STONE[5 if tx.face == TOP else 4]
    def vent(tx: Texel):
        if tx.face in ('NORTH', 'SOUTH') and 1 < tx.i < tx.w - 2 and tx.j % 2 and tx.j < tx.h - 1:
            return GRAPHITE[0]
        return white(tx)
    for z in range(-27, 50, 8):
        m.box(body, (-9, 9), (51.5, 58.5), (z, z + 2), fin, share='fin')
    # Caps at either end.
    for z0 in (-32, 50):
        m.box(body, (-6, 6), (51.6, 57), (z0, z0 + 4), vent, share='cap')
    # Pipes along the roof, and over the shoulders into the wings.
    m.box(body, (11, 14), (52, 55), (-26, 48), pipe, faces=(TOP, *walls), both=True)
    for dz in (-4, 6):
        m.beam(body, (12.5, 54, WING + dz), (25, 49.5, WING + dz), 3, 3, pipe, (0, 1, 0), both=True, share='pipe3', ends=True)
        m.beam(body, (8, 55, WING + dz + ASIDE), (13, 54, WING + dz + ASIDE), 3, 3, pipe, (0, 1, 0), both=True, share='pipe3', ends=True)


def wings(m: Model) -> None:
    wing = m.group('wings')
    x0, x1 = 15, 41
    prof = [(WING - 18, LIFT), (WING - 10, LIFT + 3.5), (WING + 10, LIFT + 3.5),
            (WING + 18, LIFT), (WING + 10, LIFT - 3.5), (WING - 10, LIFT - 3.5)]
    edges = list(zip(prof, prof[1:] + prof[:1]))

    def skin(tx: Texel):
        if 34 <= abs(tx.x) < 37:
            return ribbon(tx)
        if int(abs(tx.x)) in (33, 37):
            return CHAMPAGNE[4]
        return enamel(tx, at=(tx.x, tx.z))
    tip = x1 - 0.2                          # its end plate; the rails round it stand out of that, by turns
    for k, ((za, ha), (zb, hb)) in enumerate(edges):
        m.plate(wing, [(x0, ha, za), (x1, ha, za), (x1, hb, zb), (x0, hb, zb)], (30, LIFT, WING), skin, both=True,
                hole=lambda x, up, z: not across(up, z) - 0.45 < abs(x) < tip)      # it starts in the hull's side, not in the cabin
        x = 40.2 + ASIDE * (k % 2)
        m.beam(wing, (x, ha, za), (x, hb, zb), 2, 2, white, (0, (ha + hb) / 2 - LIFT, (za + zb) / 2 - WING), both=True,
               over=0.6, share='rail2', ends=True)
    m.plate(wing, [(tip, h, z) for z, h in prof], (30, LIFT, WING), lambda tx: white(tx, 3), both=True)
    for z, h in (prof[0], prof[3]):
        m.beam(wing, (21.3, h, z), (tip - 0.3, h, z), 2, 2, lip, (0, 0.2, z - WING), both=True, share='lip', ends=True)
    # A brace from the hull up to the wing, forked, aft of where the door slides.
    for z in (-2, 18):
        m.beam(wing, (23.5, 24, 18), (37, LIFT - 3, z), 3, 3, pipe, (1, -1, 0), both=True, share='pipe3',
               ends=True)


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
    for w, lo, hi in ((5, -3, 2.7), (4, -6, 4), (3, -7.5, 5.6), (2, -11, 7), (1, -12.5, 9)):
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
    # Heights and places differ a little all through here, so that no two faces lie in one plane.
    for a, x in ((0, 43.3), (math.pi / 4, 42.9)):
        m.turned(th, (x, ch, cz), (6, 9.5, 9), (a, 0, 0),
                 lambda tx: CHAMPAGNE[4 - (tx.i + tx.j) % 2] if tx.face in ('EAST', 'WEST') else white(tx, 3), share='drum')
    for n in range(-2, 3):
        a = math.pi + math.radians(31) * n
        x, h, z = at(16.4, a, ch + ASIDE * (n % 2))
        m.turned(th, (x, h, z + ASIDE * (n == 0)), (3, 5, 9), (0, -a, 0), white, share='cradle')
        if abs(n) == 2:                                        # the one behind the hinge would only stick out of it
            m.turned(th, at(15.3, a), (4, 10, 4), (0, -a, 0), lambda tx: iron(tx, 4), share='roller')

    # The ring: twelve runed lengths of enamel and the couplings between them. It turns about the crystal.
    ring = m.group('ring_left', (cx, ch, cz), th)

    def tube(tx: Texel):
        if tx.face in ('EAST', 'WEST'):                       # its outer and inner faces
            if tx.j in (0, tx.h - 1):
                return CHAMPAGNE[5 if tx.j == 0 else 3]
            if rune(tx, 'ring' + tx.face):
                return mana(tx, 0.95 if tx.face == 'WEST' else 0.7)
            return GRAPHITE[3] if tx.face == 'WEST' else JADE[0]
        if tx.face == BOTTOM:                                  # the mouth it thrusts from
            return mana(tx, 0.9 if tx.i in (1, 2) else 0.5) if 0 < tx.i < tx.w - 1 else STONE[2]
        i = 4 + (tx.i == tx.w - 1) - (tx.i == 0)
        return IVORY[i + 1]

    def coupling(tx: Texel, big: bool):
        if not big:
            return STONE[5 if tx.j == 0 else 3]
        if tx.face in ('EAST', 'WEST') and tx.i in (1, 2) and 3 <= tx.j <= 5:
            return mana(tx, 0.85)
        return white(tx)
    for n in range(12):
        a = math.tau * n / 12
        m.turned(ring, at(11.8, a), (4, 7 - 2 * ASIDE * (n % 2), 8), (0, -a, 0), tube, share='tube')
        a = math.tau * (n + 0.5) / 12
        big = n % 3 == 0
        m.turned(ring, at(12.2, a), (6, 9, 4) if big else (5, 8, 2), (0, -a, 0), lambda tx, big=big: coupling(tx, big),
                 share='big' if big else 'small')
    # Four vanes under it, drawn in, so it plainly points down.
    for n in range(4):
        a = math.tau * (n + 0.5) / 4 + math.tau / 24
        m.beam(ring, at(11.8, a, ch - 3), at(8, a, ch - 10), 5, 2,
               lambda tx: STONE[4 - (tx.j > 4)] if tx.i not in (0, tx.w - 1) else CHAMPAGNE[3],
               (math.cos(a), 0, math.sin(a)), share='vane', ends=True)

    # The crystal, hanging in the middle of it on nothing.
    crystal(m, m.group('crystal_left', (cx, ch, cz), th), (cx, ch, cz))
    m.mirrored(th, lambda n: n.replace('left', 'right'))


def lantern(m: Model, body: Part) -> None:
    z = TIP.z - 5
    m.beam(body, (0, 21, TIP.z), (0, 22, z - 1), 2, 2, lambda tx: iron(tx, 4), (0, 1, 0), share='arm', ends=True)
    m.beam(body, (0, 16, TIP.z), (0, 21, z + 1), 1, 1, lambda tx: iron(tx, 4), (0, 1, 0), share='runner', ends=True)
    lamp = m.group('lantern', (0, 21, z))

    def light(tx: Texel):
        if tx.face in (TOP, BOTTOM):
            return CHAMPAGNE[3]
        if tx.i in (0, tx.w - 1):
            return CHAMPAGNE[4]
        hot = 1 - abs(tx.i + 0.5 - tx.w / 2) / tx.w - abs(tx.j + 0.5 - tx.h / 2) / tx.h
        k = 2 + (hot > 0.35) + (hot > 0.7)
        return Lit(AMBER[k], mix((0, 0, 0, 255), AMBER[k], 0.55))
    m.box(lamp, (-1.5, 1.5), (19, 21), (z - 1, z + 1), lambda tx: iron(tx, 4))
    m.box(lamp, (-3, 3), (17, 19), (z - 3, z + 3), lambda tx: CHAMPAGNE[4 if tx.face == TOP else 3], share='hood')
    m.box(lamp, (-2, 2), (11, 17), (z - 2, z + 2), light)
    m.box(lamp, (-3, 3), (10, 11), (z - 3, z + 3), solid(CHAMPAGNE[3]), share='base')


def legs(m: Model) -> None:
    for name, z in (('front', -24), ('back', 23)):
        leg = m.group(f'leg_{name}_left', (19, 14, z))
        m.beam(leg, (18, 15, z), (27, 2, z), 4, 4, lambda tx: iron(tx, 3), (1, 1, 0), share='strut')
        m.beam(leg, (19.8, 12.4, z), (24.93, 4.99, z), 5, 5, white, (1, 1, 0), share='sleeve', ends=True)      # about the strut
        for dz in (-4, 4):
            m.beam(leg, (18, 13, z + dz), (26, 3, z + dz * 0.4), 1, 1, lambda tx: iron(tx, 4), (1, 1, 0), share='runner', ends=True)
        m.box(leg, (24, 32), (0, 2), (z - 4, z + 4), lambda tx: keel(tx) if tx.face == TOP else white(tx, 3), share='foot')
        m.box(leg, (26, 30), (2, 4), (z - 2.5, z + 2.5), lambda tx: iron(tx, 4), share='ankle')
        m.mirrored(leg, lambda n: n.replace('left', 'right'))


def ramp_(m: Model) -> None:
    """The stern ramp, shut: from its hinge on the transom up to the stern plate."""
    a, b = (14, 31), (STERN.kh + 0.5, STERN.z)
    part = m.group('ramp', (0, a[0], a[1]))

    def side(tx: Texel):
        if tx.face == 'NORTH':
            return tread(tx)
        if tx.face != 'SOUTH':
            return white(tx, 3)
        return white(tx, 3) if tx.i in (0, 1, tx.w - 1, tx.w - 2) or tx.j in (0, tx.h - 1) else enamel(tx)

    def tread(tx: Texel):
        if tx.i in (0, 1, tx.w - 1, tx.w - 2):
            return CHAMPAGNE[3]
        return GRAPHITE[5] if tx.j % 5 == 2 else planks(tx)
    # A slab two thick, its outer face from hinge to stern plate.
    up, back = b[0] - a[0], b[1] - a[1]
    long = math.hypot(up, back)
    m.turned(part, (0, (a[0] + b[0]) / 2 + back / long, (a[1] + b[1]) / 2 - up / long), (20, math.ceil(long), 2),
             (-math.atan2(back, up), 0, 0), side)


def fins(m: Model, body: Part) -> None:
    """Two short rudders, canted out, off the stern."""
    root = [(13, 48.5, 42), (11.5, 48.5, 61)]
    tip = [(23, 55, 53), (22, 55, 65)]

    def blade(tx: Texel):
        if abs(tx.x) > 18:                                     # its tip, of which the rail covers a texel
            return ribbon(tx)
        if abs(tx.x) > 17:
            return CHAMPAGNE[4]
        return enamel(tx)
    m.plate(body, [root[0], tip[0], tip[1], root[1]], (0, 50, 50), blade, blade, thick=2, grow=0.3, both=True,
            hole=lambda x, up, z: abs(x) < across(up, z) - 0.5)
    # Rails round its edges, about the middle of its thickness, from the hull's side on.
    n = unit(cross(sub(root[1], root[0]), sub(tip[0], root[0])))

    def from_hull(p, q):
        t = next(t for t in (k / 200 for k in range(200)) if p[0] + (q[0] - p[0]) * t > across(*(p[i] + (q[i] - p[i]) * t for i in (1, 2))))
        return add(p, mul(sub(q, p), t))
    for p, q, deep in ((from_hull(root[0], tip[0]), tip[0], 0.85), (tip[0], tip[1], 0.85 + ASIDE), (from_hull(root[1], tip[1]), tip[1], 0.85)):
        m.beam(body, add(p, mul(n, deep)), add(q, mul(n, deep)), 2, 3, white, n, both=True, over=0.7, share='rail23', ends=True)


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
    for glazing in (m_glass(m), m_glass(m, 'panes')):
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
 *   <li>{@code glass}: see-through, so it needs a translucent render type, after the rest; {@code panes}: the same glass
 *       from inside.</li>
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
