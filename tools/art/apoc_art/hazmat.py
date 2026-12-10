"""apoc-facility's hazmat suit rack (防化服挂架): a suit the size of the one who would wear it, two blocks tall, hung on a frame.

The block stays one block: its model reaches up into the one above. The frame stands on feet of its own, so the rack looks
right against a wall and a step away from one.
"""
from __future__ import annotations

from . import palette as P
from .arkkit import bevelled, flat
from .blockmodel import Block, Painter, Tx
from .palette import ramp
from .px import Colour, h01, mix

SUIT = ramp('hazmat', '#43300a', '#6d4f10', '#9a761b', '#c79b2a', '#e3bb41', '#f3d873', '#fbecab')
GLASS = ramp('visor', '#0d1416', '#17242a', '#26404a', '#4a7684', '#a9d2da')


def cloth(base: int = 4) -> Painter:
    """Rubbered cloth: soft folds, darker towards its edges."""
    def paint(tx: Tx) -> Colour:
        i = base
        if tx.face not in ('up', 'down') and tx.w > 2:
            i -= tx.i == tx.w - 1
            i += tx.i == 0 and tx.face == 'north'
        fold = h01('haz', 'fold', tx.face, tx.i, (tx.j + tx.i) // 3)
        return SUIT[i - (fold < 0.16) + (fold > 0.93)]
    return paint


def rubber(base: int = 2) -> Painter:
    return lambda tx: P.CHARCOAL[base + bevelled(tx) - (h01('haz', 'rub', tx.face, tx.i, tx.j) < 0.1)]


def steel(base: int = 3) -> Painter:
    return lambda tx: P.IRON[base + bevelled(tx) - (h01('haz', 'fe', tx.face, tx.i, tx.j) < 0.1)]


def tape(tx: Tx) -> Colour:
    """A reflective band, pale between two dark seams."""
    return P.CALCITE[5 if (tx.i + tx.j) % 5 else 4]


def torso(tx: Tx) -> Colour:
    under = cloth()(tx)
    if tx.face in ('up', 'down'):
        return under
    if tx.j in (4, 5):
        return tape(tx)                                             # across the chest
    if tx.j in (3, 6):
        return mix(under, SUIT[1], 0.6)
    if tx.j == tx.h - 2:
        return P.CHARCOAL[2]                                        # the belt
    if tx.face == 'north':
        if tx.j == tx.h - 2 and tx.i in (3, 4):
            return P.IRON[6]
        if tx.i == 4:
            return SUIT[2]                                          # the flap over the zip
        if tx.i == 3:
            return SUIT[5]
    return under


def limb(band: int) -> Painter:
    """An arm or a leg, with a reflective band {@code band} rows down."""
    def paint(tx: Tx) -> Colour:
        under = cloth()(tx)
        if tx.face in ('up', 'down'):
            return under
        if tx.j == band:
            return tape(tx)
        return mix(under, SUIT[1], 0.5) if tx.j == tx.h - 1 else under
    return paint


def visor(tx: Tx) -> Colour:
    if tx.edge == 0:
        return P.CHARCOAL[2 if tx.j == 0 else 1]
    k = tx.i - tx.j
    return GLASS[4 if k == 0 else 3 if k == 1 else 2 if tx.j < 3 else 1]


def hazmat_rack() -> Block:
    b = Block('apoc_facility:block/hazmat_rack')
    # The frame: two posts on feet, a rail across the top, one behind the knees.
    for x in (1, 14):
        b.box((x, 1, 14.6), (x + 1, 30, 15.6), steel(2), skip=('down',))
        b.box((x - 0.3, 0, 10.5), (x + 1.3, 1, 16), steel(3))
    b.box((0.6, 29.4, 14.2), (15.4, 30.6, 15.9), steel(4))
    b.box((2, 6, 14.9), (14, 7, 15.4), steel(2), skip=('west', 'east'))
    b.box((7.5, 28, 13), (8.5, 30, 14.2), steel(5))                 # the hook the hood hangs by
    b.box((7.5, 30, 13), (8.5, 31, 15), steel(5))
    # Boots, legs.
    for x in (4.2, 8.2):
        b.box((x, 0.4, 10.4), (x + 3.6, 1.2, 14.8), rubber(1))
        b.box((x, 1.2, 10.8), (x + 3.6, 4, 14.6), rubber(3), skip=('down',))
        b.box((x + 0.2, 4, 11.4), (x + 3.4, 12, 14.4), limb(4), skip=('up',))
    # Body, arms, gloves.
    b.box((4, 11.5, 11.1), (12, 21.5, 14.6), torso)
    for x in (1.2, 12):
        b.box((x, 10.5, 11.7), (x + 2.8, 21.2, 14.4), limb(6))
        b.box((x - 0.1, 7, 11.5), (x + 2.9, 10.5, 14.55), rubber(3))
    # Hood, visor, mask and its filters.
    b.box((4.7, 21.5, 10.9), (11.3, 28.4, 14.7), cloth(4), skip=('down',))
    b.box((5.5, 23.4, 10.5), (10.5, 27.4, 10.9), {'north': visor, 'all': rubber(1)}, skip=('south',))
    b.box((6.6, 21.6, 9.6), (9.4, 23.4, 10.9), rubber(3), skip=('south',))
    b.plane((7.2, 22, 9.5), (8.8, 23, 9.6), 'north', flat(P.IRON[5]))
    for x in (5, 9.4):
        b.box((x, 21.8, 9.9), (x + 1.6, 23.2, 11), steel(4), skip=('south',))
    # The air hose, round to a bottle on the hip.
    b.box((11.3, 15, 10.4), (12.1, 22.4, 11.1), rubber(4))
    b.box((9.4, 22.4, 10.3), (12.1, 23.1, 11), rubber(4), skip=('west',))
    b.box((10.6, 11.2, 9.4), (13, 15, 11.5), {'side': lambda tx: P.OLIVE[5 if tx.i == 0 else 3] if tx.j else P.IRON[5], 'all': steel(4)})
    return b


def export(root) -> list:
    from .export import assets
    return hazmat_rack().write(assets(root, 'facility', 'apoc_facility'), 'hazmat_rack', item='hazmat_rack')
