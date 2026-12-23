"""The ground of the land: here the banks, earth that slid down against a step of one, so that a hillside is a slope and no flight of stairs.

They lie on every slope there is, so they are cheap and are not to be noticed: a skin of one to four faces with the sheet of the ground they are of,
seen from above as it is on the ground at their foot and at their top, so that it runs on over the world from one to the next without a break. The game's
own shade is off (it knows six sides, and each facet would be another grey); what light there is lies in the sheet, as on the ground's fringe.

What makes them join is that each is made by its four corners alone: a corner is as high as the step or as low as the ground, and every border runs straight
from corner to corner. So any two that stand side by side, one above the other or round a corner meet to the sixteenth, and so do they and the steps.

Which one goes where: see each corner of a column as high if one of the three other columns that meet there is one higher. One corner high is
{@code outer}, two along a side {@code straight}, three {@code inner}; four is a pit, which the ground itself fills best. Going by the sides alone comes
to nearly the same (one bank in two hundred is another). Where a hillside falls aslant so steeply that a corner has its neighbours one, one and two higher,
no bank can close it: there a border stands open, and shows a side of the same ground.
"""
from __future__ import annotations

import numpy as np

from ..solid import num
from . import FACINGS, makes

#: How far a bank's foot goes out under its neighbour's edge. By as much its slope is flatter than 45 degrees, and so the game takes it for a floor: the sheet
#: lies on it as on the ground above and below, seen from above, and runs on without a break.
UNDER = .06
#: of which ground
GROUNDS = {'turf': 'town_turf', 'soil': 'town_soil', 'mud': 'cracked_mud_up', 'ash': 'ash_ground_up', 'burnt': 'burnt_soil'}


def face(points: list, out, **more) -> dict:
    p = [np.array(q, float) for q in points]
    if np.cross(p[1] - p[0], p[2] - p[0]) @ np.array(out, float) < 0: p = p[::-1]
    return {'texture': '#up', 'points': [[*(num(c) for c in q), 0, 0] for q in [*p, p[-1]][:4]], 'shade': False, 'ambientocclusion': False, **more}


UP, E = (0, 1, 0), -UNDER


def straight() -> list[dict]:
    """Facing north: it leans on the south."""
    return [face([(0, 0, E), (16, 0, E), (16, 16, 16), (0, 16, 16)], UP)]


def inner() -> list[dict]:
    """On the south and on the east. It is cut across, not folded: where a step runs aslant, corner after corner, inner and outer ones make one even slope of it."""
    return [face([(E, 0, E), (16, 16, E), (E, 16, 16)], UP), face([(16, 16, E), (16, 16, 16), (E, 16, 16)], UP)]


def outer() -> list[dict]:
    """On what stands at the south-east alone. Before the cut lies a skin over the ground, a hair above it: the ground itself is darker there, for the game
    shades it from the step that stands across the corner."""
    y = .12
    return [face([(16, 0, E), (16, 16, 16), (E, 0, 16)], UP), face([(0, y, 0), (16, y, 0), (0, y, 16)], UP)]


def side(at: str) -> list[dict]:
    """Where it ends, under the border's line: its own ground too, for that has long grown over."""
    fix, out = {'west': (0, (-1, 0, 0)), 'east': (16, (1, 0, 0)), 'north': (0, (0, 0, -1)), 'south': (16, (0, 0, 1))}[at]
    return [face([(fix, 0, 0), (fix, 16, 16), (fix, 0, 16)] if out[0] else [(0, 0, fix), (16, 16, fix), (16, 0, fix)], out)]


def against(*sides: str) -> list[dict]:
    """Its underside, and what it leans with against a step: nobody sees them and no chunk keeps them ({@code cullface}), but it is closed in a hand, too."""
    all_ = {'down': ([(0, 0, 0), (16, 0, 0), (16, 0, 16), (0, 0, 16)], (0, -1, 0)), 'south': ([(0, 0, 16), (16, 0, 16), (16, 16, 16), (0, 16, 16)], (0, 0, 1)),
            'east': ([(16, 0, 0), (16, 0, 16), (16, 16, 16), (16, 16, 0)], (1, 0, 0))}
    return [face(*all_[s], cullface=s) for s in ('down', *sides)]


def bank(k, kind: str) -> None:
    id, up = f'{kind}_bank', f'{k.ns}:block/{GROUNDS[kind]}'
    base = {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': {'particle': up, 'up': up}, 'sheets': {'up': [8, 8]}}
    # What a bank goes on in faces the same way, on a straight one's sides and an inner one's west; round a corner it faces another way, and there the end is
    # always drawn (it lies hidden against the next one's).
    end = lambda s: {'when': {s: False}, 'quads': side(s)}
    for shape, quads, parts in (('straight', straight() + against('south'), [end('west'), end('east')]), ('inner', inner() + against('south', 'east') + side('north'), [end('west')]),
                                ('outer', outer() + against() + side('east') + side('south'), [])):
        k.json(f'models/block/{id}_{shape}.json', {**base, 'quads': quads, **({'parts': parts} if parts else {})})
    k.raw_state(id, {'variants': {f'facing={f},shape={shape}': k._variant(f'{id}_{shape}', turn) for f, turn in FACINGS.items() for shape in ('straight', 'inner', 'outer')}})
    k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{id}_straight'})


@makes('turf_bank')
def turf_bank(k):
    bank(k, 'turf')


@makes('soil_bank')
def soil_bank(k):
    bank(k, 'soil')


@makes('mud_bank')
def mud_bank(k):
    bank(k, 'mud')


@makes('ash_bank')
def ash_bank(k):
    bank(k, 'ash')


@makes('burnt_bank')
def burnt_bank(k):
    bank(k, 'burnt')
