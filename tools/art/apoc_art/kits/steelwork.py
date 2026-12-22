"""Steel: containers, trusses, catwalks and their rails, fences, ducts, pipes, the wharf's ironware."""
from __future__ import annotations

import math

from ..marks import *
from ..marks import runs as weep
from ..materials import tone
from ..solid import Solid
from ..surface import step
from . import makes


@makes('catwalk_railing')
def catwalk_railing(k):
    s = Solid('catwalk_railing', along='x')
    s.cyl('x', (14.6, 8), .7, 0, 16, 'paint:yellow', sides=8, caps=(False, False))
    s.cyl('x', (8, 8), .5, 0, 16, 'steel', sides=6, caps=(False, False))
    s.box((0, 0, 7.6), (16, 3, 8.4), 'paint:yellow')
    def post(x):
        s.box((x - .8, 0, 7.2), (x + .8, 14.2, 8.8), 'paint:yellow')
        s.box((x - 1.6, 0, 6.4), (x + 1.6, .8, 9.6), 'steel', on=lambda p: bolts(p, 1))
    with s.only(west=False): post(1.8)
    with s.only(east=False): post(14.2)
    with s.only(west=True, east=True, every=('x', 3)): post(8)
    k.prop('catwalk_railing', s)
