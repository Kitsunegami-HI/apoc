"""The live wire of apoc-facility's wire mesh fence: what shows that the safehouse's generator feeds it. Two glowing strands
on porcelain insulators, over the fence that {@code kits} draws.
"""
from __future__ import annotations

from . import palette as P
from .blockmodel import Block, Tx
from .px import Colour, h01


def live_wire() -> Block:
    """One arm of the fence, to the north of its post."""
    b = Block('apoc_facility:block/wire_mesh_fence_live')
    glow = b.sheet('glow', frames=4, ticks=2)

    def wire(tx: Tx) -> Colour:
        return P.MANA[5 if h01('live', tx.i, tx.frame) > 0.25 else 6]
    for y in (4.6, 11.1):
        b.box((7.7, y, 0), (8.3, y + 0.5, 8), wire, skip=('north', 'south'), lit=True, sheet=glow)
        b.box((7.2, y - 0.4, 5.6), (8.8, y + 0.9, 6.6), lambda tx: P.LINEN[5 + (tx.j == 0) - (tx.edge == 0 and tx.j > 0)])
    return b


def export(root) -> list:
    from .export import assets
    return live_wire().write(assets(root, 'facility', 'apoc_facility'), 'wire_mesh_fence_live')
