"""What bars a way: barriers, wire, tank traps, sandbags, tarps, tents, nets."""
from __future__ import annotations

import math

from ..marks import *
from ..marks import runs as weep
from ..materials import tone
from ..solid import Solid
from ..surface import step
from . import makes


@makes('jersey_barrier')
def jersey_barrier(k):
    s = Solid('jersey_barrier', along='x')
    s.box((0, 0, 2.5), (16, 2, 13.5), 'concrete')
    s.box((0, 2, 4), (16, 5, 12), 'concrete')
    s.box((0, 5, 5.5), (16, 15, 10.5), 'concrete', on={'north': lambda p: (chevrons(p, 0, 5, 32, 15, 'orange', 'white', 16), weep(p, (5, 21, 27), 0, (6, 18), strength=.35)), 'south': lambda p: chevrons(p, 0, 5, 32, 15, 'orange', 'white', 16)})
    for x in (4, 12):
        s.tube([(x - 1.2, 15, 8), (x - 1.2, 16.2, 8), (x + 1.2, 16.2, 8), (x + 1.2, 15, 8)], .35, 'rust')
    k.prop('jersey_barrier', s)


@makes('razor_wire')
def razor_wire(k):
    s = Solid('razor_wire', dirt=.5, along='x')
    n = 13
    # three rings of coil to a block, each a tilted octagon, joined into a helix
    pts = []
    for i in range(3 * n + 1):
        a = 2 * math.pi * i / n
        pts.append((i / (3 * n) * 16, 7.6 + 6.6 * math.sin(a), 8 + 6.6 * math.cos(a)))
    s.tube(pts, .28, 'zinc', sides=3, ends=False)
    for i in range(0, 3 * n):
        a = 2 * math.pi * (i + .5) / n
        x, y, z = (i + .5) / (3 * n) * 16, 7.6 + 6.42 * math.sin(a), 8 + 6.42 * math.cos(a)
        ty, tz = math.cos(a), -math.sin(a)
        s.quad([(x - .9, y + ty * .6, z + tz * .6), (x - .9, y - ty * .6, z - tz * .6), (x + .9, y - ty * .6, z - tz * .6), (x + .9, y + ty * .6, z + tz * .6)], 'zinc', both=True)
    k.prop('razor_wire', s)


@makes('czech_hedgehog')
def czech_hedgehog(k):
    s = Solid('czech_hedgehog')
    for turn in ((('z', 45, (8, 8, 8)), ('y', 30, (8, 8, 8))), (('z', -45, (8, 8, 8)), ('y', 150, (8, 8, 8))), (('x', 45, (8, 8, 8)), ('y', 0, (8, 8, 8)))):
        with s.turned(*turn, move=(0, 2.6, 0)):
            s.box((6.4, -7, 7.5), (9.6, 23, 8.5), 'paint:olive' if turn[0][1] > 0 else 'rust')
            s.box((5.6, -7, 6), (6.4, 23, 10), 'rust', on=lambda p: bolts(p, 1.5, 12))
            s.box((9.6, -7, 6), (10.4, 23, 10), 'rust')
    s.box((5, 7.6, 5), (11, 13.4, 11), 'steel', on=lambda p: bolts(p, 2, r=1))
    k.prop('czech_hedgehog', s)
