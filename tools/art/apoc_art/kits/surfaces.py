"""Whole blocks: walls, floors, ceilings, roads, with their stairs and slabs."""
from __future__ import annotations

import numpy as np

from ..marks import *
from ..materials import *
from ..solid import Solid
from ..surface import Paint, Tone, step
from . import makes


@makes('weathered_concrete', 'weathered_concrete_stairs', 'weathered_concrete_slab')
def weathered_concrete(k):
    """The wall of half the world: quiet, its marks far apart, so that eight blocks go by before it comes again."""
    k.cube('weathered_concrete', concrete(8, 8, 'weathered', age=0.7), (8, 8), stairs=True, slab=True)
