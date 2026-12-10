"""apoc-raid's pickup beacon (呼叫台): the block in the middle of a landing pad, flush with its floor.

Only its top shows, and from across a pad only a sliver of that, so what finds it is light: a green lens on a dark plate,
a ring of light running round it, and a column of green light standing a block tall over it. Green is
what is safe and working everywhere else: the column apoc-raid shows over it, the safehouse's flag.
"""
from __future__ import annotations

import math

from . import palette as P
from .arkkit import GREEN
from .blockmodel import Block, Tx
from .px import Colour, h01

FRAMES = 8
TICKS = 3


def plate(tx: Tx) -> Colour:
    """The top: an iron plate in a pale frame, dark in the middle so that the light stands out."""
    if tx.edge == 0:
        corner = min(tx.i, 15 - tx.i) < 3 and min(tx.j, 15 - tx.j) < 3
        return P.CALCITE[5] if corner else P.IRON[5 if tx.j == 0 or tx.i == 0 else 4]
    if tx.edge == 1:
        return P.IRON[1]
    r = ((tx.i - 7.5) ** 2 + (tx.j - 7.5) ** 2) ** 0.5
    if 2.9 < r < 4.0:
        return P.IRON[5 if tx.i + tx.j < 15 else 3]                 # the lens's collar
    return P.IRON[2 - (h01('pad', tx.i, tx.j) < 0.15)]


def side(tx: Tx) -> Colour:
    if tx.j == 0:
        return P.IRON[5]
    return P.IRON[3 - (tx.j > 12) - (h01('pad', 'side', tx.i, tx.j) < 0.1) + (tx.i in (0, 5, 10) and tx.j > 1)]


def ring(tx: Tx) -> Colour | None:
    """Four arcs of light round the lens; a brighter patch runs round them."""
    dx, dz = tx.i - 7.5, tx.j - 7.5
    r = math.hypot(dx, dz)
    if not 4.6 < r < 6.6 or abs(abs(dx) - abs(dz)) < 1:
        return None
    behind = (tx.frame / FRAMES - math.atan2(dz, dx) / math.tau) % 1
    return GREEN[5 if behind < 0.12 else 4 if behind < 0.4 else 3]


def lens(tx: Tx) -> Colour:
    on = (tx.frame - 4) % FRAMES
    bright = {0: 2, 1: 2, 7: 1, 2: 1}.get(on, 0)
    core = tx.face == 'up' and tx.edge >= 1
    return GREEN[min(5, (4 if core else 3) + (bright > 0) + (bright > 1 and core))]


def light(tx: Tx) -> Colour:
    """The column: green, thinning out upwards, with brighter chevrons climbing it."""
    up = (tx.h - 1 - tx.j) / (tx.h - 1)
    rise = (tx.j + abs(tx.i - (tx.w - 1) / 2) + tx.frame) % 8
    c = GREEN[5 if up < 0.4 else 4] if rise < 2 else GREEN[4]
    a = (205 if rise < 2 else 120) * (1 - up) ** 0.9
    return c[0], c[1], c[2], round(a)


def pickup_beacon() -> Block:
    b = Block('apoc_raid:block/pickup_beacon')
    b.box((0, 0, 0), (16, 16, 16), {'up': plate, 'side': side, 'down': side})
    b.sheet('light', frames=FRAMES, ticks=TICKS, blend=True)
    b.plane((0, 16, 0), (16, 16.1, 16), 'up', ring, sheet='light', lit=True)
    b.box((6, 16, 6), (10, 17, 10), lens, sheet='light', lit=True, skip=('down',))
    # The column: four sheets of light, seen from both sides.
    b.sheet('beam', frames=FRAMES, ticks=TICKS, layer='minecraft:translucent')
    lo, hi = 5, 11
    for at in (lo, hi):
        for face in ('north', 'south'):
            b.plane((lo, 16.2, at), (hi, 32, at), face, light, sheet='beam', lit=True)
        for face in ('west', 'east'):
            b.plane((at, 16.2, lo), (at, 32, hi), face, light, sheet='beam', lit=True)
    return b


def export(root) -> list:
    from .export import assets, model_json
    a = assets(root, 'raid', 'apoc_raid')
    out = pickup_beacon().write(a, 'pickup_beacon')
    # Its item without the column, which would stand out of the slot.
    out.append(a / 'models/item/pickup_beacon.json')
    out[-1].write_text(model_json({'parent': 'apoc_raid:block/pickup_beacon', 'visibility': {'beam': False}}), encoding='utf-8')
    return out
