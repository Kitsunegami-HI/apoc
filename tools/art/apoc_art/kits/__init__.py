"""apoc-facility's blocks as drawn with {@code Solid} and the big sheets: one file a family, and the hands that write them.

A family is a module of this package; each of its blocks is a function named after what it draws, marked with the ids it
makes, that puts them out through the {@link Kit} it is given:

    @makes('razor_wire')
    def razor_wire(k):
        s = Solid('razor_wire', along='x')
        ...
        k.prop('razor_wire', s)

Run from tools/art, once with everything of a family or for some of its functions:

    python -m apoc_art.kits barriers [razor_wire sandbag]

It writes the models, textures, blockstates and item models, says how big each came out, and draws them with tools/preview
(each block by itself, from the front and from behind) if {@code --look} is given.
"""
from __future__ import annotations

import copy
import json
import linecache
import math
import os
import re
from graphlib import TopologicalSorter
from pathlib import Path
from traceback import walk_tb
from typing import Callable, Iterable

import numpy as np

from ..few import flat as in_few, fresh, save
from ..solid import Patch, Solid, num
from ..stuff import name_tones
from ..stuff import write as write_maps
from ..surface import Paint

FACINGS = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
FULL = {f: {'texture': '#all', 'cullface': f} for f in ('north', 'south', 'east', 'west', 'up', 'down')}


def makes(*ids: str):
    """Marks a function that draws these blocks."""
    def mark(fn: Callable) -> Callable:
        fn.makes = ids
        return fn
    return mark


def dump(obj: dict) -> str:
    """A model or blockstate with one element, face or variant a line."""
    def line(v) -> str:
        return json.dumps(v, ensure_ascii=False)

    def show(v, pad: str) -> str:
        if isinstance(v, dict) and v and len(line(v)) > 110:
            return '{\n' + ',\n'.join(f'{pad}  {line(k)}: {show(x, pad + "  ")}' for k, x in v.items()) + f'\n{pad}}}'
        if isinstance(v, list) and v and isinstance(v[0], dict):
            return '[\n' + ',\n'.join(f'{pad}  {show(x, pad + "  ") if "elements" in x or "quads" in x else line(x)}' for x in v) + f'\n{pad}]'
        return line(v)
    return show(obj, '') + '\n'


class Kit:
    """Writes blocks into a mod's assets. {@code k.made} has the paths written so far."""

    def __init__(self, root: Path, module: str = 'facility', namespace: str = 'apoc_facility'):
        self.assets, self.ns = root / f'apoc-{module}/src/main/resources/assets' / namespace, namespace
        self.made: list[Path] = []
        self.guessed: list[str] = []                    # textures of which a good part was not said what it is of: by their names
        self.shows: list[dict] = []                     # what to look at: groups of blocks as they stand in the world

    def show(self, name: str, *blocks) -> None:
        """Also draw this group of blocks when the family is looked at: {@code ('id[facing=north]', x, y, z), ...}."""
        self.shows.append({'name': name, 'blocks': [[f'{self.ns}:{b[0]}' if ':' not in b[0] else b[0], *b[1:]] for b in blocks]})

    # -- whole things ---------------------------------------------------------------------------------------------
    def prop(self, id: str, s: Solid, facing: bool = True, item: Solid | bool = True, model: str | None = None, shape: list | None = None) -> None:
        """A block with one look. {@code facing}: it has a horizontal facing (the front faces north). {@code shape}: see
        {@link #shape}; new blocks give it, old ones have theirs in Java."""
        model = model or id
        if shape is not None:
            self.shape(id, shape)
        self.solid(model, s)
        self.state(id, {'': model}, facing)
        self._row(id, '', facing, s)
        if item:
            self.item(id, s if item is True else item, model if item is True else None, None if item is True else f'{id}_item')
            if item is not True:
                self._png(f'textures/block/{id}_item.png', item)

    def states(self, id: str, looks: dict[str, Solid], facing: bool = True, item: str | None = None, models: dict[str, str] | None = None,
               shape: list | dict | None = None) -> None:
        """A block whose look changes with its state: {@code {'condition=empty': solid, ...}}; the first is the item's unless
        {@code item} names another. Models are called id_value unless {@code models} says otherwise."""
        if shape is not None:
            self.shape(id, shape)
        names = {key: (models or {}).get(key) or '_'.join([id] + [p.split('=')[1] for p in key.split(',')]) for key in looks}
        for key, s in looks.items():
            if (s.name, names[key]) not in self._done:
                self.solid(names[key], s)
        self.state(id, names, facing)
        for key, s in looks.items():
            self._row(id, key, facing, s)
        key = item or next(iter(looks))
        self.item(id, looks[key], names[key])

    def _row(self, id: str, key: str, facing: bool, s: Solid) -> None:
        state = ','.join((['facing=north'] if facing else []) + ([key] if key else []))
        full = f'{id}[{state}]' if state else id
        self.show(full, *[(full, x, y, 0) for x in range(4 if 'x' in s.along else 1) for y in range(3 if 'y' in s.along else 1)])

    def big(self, id: str, size: tuple[int, int, int], s: Solid, model: Callable[[int], str] | None = None, states: dict[str, Solid] | None = None,
            shape: list | None = None, hollow: bool = False, texture: str | None = None) -> None:
        """A thing of several blocks (wide, high, deep), front to the north: a model a cell, {@code id/part_n} unless said,
        part = x + wide * (y + high * z). {@code states}: other looks by state ({@code s} may be None then), their models under
        id_value/. It has one {@code shape}, whatever its state.
        {@code hollow}: only the cells with a face or a box of the shape in them, each with its mirror image, are there; in the
        others stands what likes (a road under a gate). All looks have the same cells, and each keeps its number in the whole box.
        {@code texture}: the sheet's name, where it is not the id and all looks and other things are on one: bake them first
        with {@code solid.together(a, b, ...)}."""
        if isinstance(shape, dict):
            raise ValueError(f'{id}: the shape of a thing of several blocks is a list, the same in every state')
        name = model or (lambda n: f'{id}/part_{n}')
        w, h, d = size
        index = lambda x, y, z: x + w * (y + h * z)
        looks = states or {'': s}
        value = lambda key: '_'.join(p.split('=')[1] for p in key.split(','))
        sheet = lambda key: texture or (id if not key else f'{id}_{value(key)}')
        made = {}
        for key, one in looks.items():
            self._bake(one)
            made[key] = one.models(f'{self.ns}:block/{sheet(key)}', size)
        there = [(x, y, z) for z in range(d) for y in range(h) for x in range(w)]
        if hollow:
            if shape is None:
                raise ValueError(f'{id}: a hollow thing needs its shape')
            has = {c for cells in made.values() for c in cells} | {c for b in shape for c in there if all(16 * c[i] < b[i + 3] and b[i] < 16 * c[i] + 16 for i in range(3))}
            there = [c for c in there if c in has or (w - 1 - c[0], *c[1:]) in has]
        if shape is not None:
            self.shape(id, shape, *((size, [index(*c) for c in there]) if len(there) < w * h * d else ()))
        variants = {}
        for key, one in looks.items():
            to = name if not key else (lambda n, v=value(key): f'{id}_{v}/part_{n}')
            tex, cells = sheet(key), made[key]
            self._png(f'textures/block/{tex}.png', one)
            for c in there:
                self._json(f'models/block/{to(index(*c))}.json', cells.get(c) or {'textures': {'particle': f'{self.ns}:block/{tex}'}, 'elements': []})
            for old in (self.assets / f'models/block/{to(0)}.json').parent.glob('part_*.json') if model is None else ():
                if old not in self.made:                # of a cell it had once
                    old.unlink()
            for f, turn in FACINGS.items():
                for c in there:
                    variants[','.join(sorted([f'facing={f}', f'part={index(*c)}'] + ([key] if key else [])))] = self._variant(to(index(*c)), turn)
            self.show(f'{id}[{key}]' if key else id, *[(f'{id}[{",".join(sorted(["facing=north", f"part={index(*c)}"] + ([key] if key else [])))}]', *c) for c in there])
        self._json(f'blockstates/{id}.json', {'variants': variants})
        if s is None:                                   # {@code states} alone: in a slot it is the first of them
            key, s = next(iter(states.items()))
            return self.item(id, s, texture=sheet(key))
        self.item(id, s, texture=texture)

    # -- full blocks ----------------------------------------------------------------------------------------------
    def cube(self, id: str, sheet: Paint | dict[str, Paint], blocks: tuple[int, int] = (4, 4), item: bool = True, facing: bool = False, stairs: bool | str = False,
             slab: bool | str = False, frame: Paint | None = None, model: str | None = None) -> None:
        """A full block painted with a sheet {@code blocks} wide and high that goes on over the world; or sheets by face
        ('side', 'up', 'down', 'north', ..., 'all' for the rest). {@code frame}: a joined set (4 x 4 pictures with holes, see
        apoc_fx:kit) laid over it, so that a panel has its border where the wall ends. {@code stairs}, {@code slab}: also
        makes id_stairs and id_slab (or the ids given)."""
        sheets = sheet if isinstance(sheet, dict) else {'all': sheet}
        model = model or id
        textures, laid = {}, {}
        for key, p in sheets.items():
            name = model if key in ('all', 'side') else f'{model}_{key}'
            textures[key] = f'{self.ns}:block/{name}'
            laid[key] = list(blocks) if not isinstance(blocks, dict) else list(blocks.get(key, (4, 4)))
            self._image(f'textures/block/{name}.png', p)
        pick = lambda f: '#' + (f if f in sheets else 'side' if f in ('north', 'south', 'east', 'west') and 'side' in sheets else 'all' if 'all' in sheets else 'side')
        textures['particle'] = textures.get('side') or textures.get('all') or next(iter(textures.values()))
        base = {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'textures': textures, 'sheets': laid}

        def box(lo, hi):
            at = {'north': (2, 0), 'south': (2, 16), 'west': (0, 0), 'east': (0, 16), 'down': (1, 0), 'up': (1, 16)}
            faces = {f: {'texture': pick(f), **({'cullface': f} if (lo, hi)[at[f][1] > 0][at[f][0]] == at[f][1] else {})} for f in FULL}
            return {'from': list(lo), 'to': list(hi), 'faces': faces}
        elements = [box((0, 0, 0), (16, 16, 16))]
        whole = copy.deepcopy(base)
        if frame is not None:
            self._image(f'textures/block/{model}_frame.png', frame)
            whole['textures']['frame'] = f'{self.ns}:block/{model}_frame'
            whole['sheets']['frame'] = 'joined'
            whole['render_type'] = 'minecraft:cutout_mipped'
            e = 0.02
            elements.append({'from': [-e, -e, -e], 'to': [16 + e] * 3, 'faces': {f: {'texture': '#frame', 'cullface': f} for f in FULL}})
        self._json(f'models/block/{model}.json', {**whole, 'elements': elements})
        self.state(id, {'': model}, facing)
        one = f'{id}[facing=north]' if facing else id
        self.show(id, *[(one, x, y, z) for x in range(4) for y in range(4) for z in range(3) if z == 0 or x == 0 or x == 3 or y == 3])
        if item:
            self._json(f'models/item/{id}.json', {'parent': f'{self.ns}:block/{model}'})
        if stairs:
            sid = stairs if isinstance(stairs, str) else f'{id}_stairs'
            low, up = box((0, 0, 0), (16, 8, 16)), lambda x, z: box((x, 8, z), (16, 16, 16))
            back = lambda bx: (bx['faces'].pop('down'), bx)[1]
            for kind, els in (('', [low, back(up(8, 0))]), ('_inner', [low, back(up(8, 0)), self._inner(box)]), ('_outer', [low, back(up(8, 8))])):
                self._json(f'models/block/{sid}{kind}.json', {**base, 'elements': els})
            self._json(f'blockstates/{sid}.json', {'variants': self._stairs(sid)})
            self._json(f'models/item/{sid}.json', {'parent': f'{self.ns}:block/{sid}'})
        if slab:
            sid = slab if isinstance(slab, str) else f'{id}_slab'
            self._json(f'models/block/{sid}.json', {**base, 'elements': [box((0, 0, 0), (16, 8, 16))]})
            self._json(f'models/block/{sid}_top.json', {**base, 'elements': [box((0, 8, 0), (16, 16, 16))]})
            self._json(f'blockstates/{sid}.json', {'variants': {'type=bottom': {'model': f'{self.ns}:block/{sid}'}, 'type=top': {'model': f'{self.ns}:block/{sid}_top'},
                                                                'type=double': {'model': f'{self.ns}:block/{model}'}}})
            self._json(f'models/item/{sid}.json', {'parent': f'{self.ns}:block/{sid}'})

    @staticmethod
    def _inner(box) -> dict:
        el = box((0, 8, 8), (8, 16, 16))
        el['faces'].pop('down'), el['faces'].pop('east')
        return el

    def _stairs(self, id: str) -> dict:
        out = {}
        turn = {'east': 0, 'south': 90, 'west': 180, 'north': 270}
        for f, y in turn.items():
            for half in ('bottom', 'top'):
                for shape in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                    kind, _, side = shape.partition('_')
                    a = y + ((0 if side == 'right' else -90) if half == 'bottom' else (90 if side == 'right' else 0)) * bool(side)
                    v = {'model': f'{self.ns}:block/{id}{"" if kind == "straight" else "_" + kind}'}
                    if half == 'top':
                        v['x'] = 180
                    if a % 360:
                        v['y'] = a % 360
                    out[f'facing={f},half={half},shape={shape}'] = v
        return out

    # -- what is bumped into --------------------------------------------------------------------------------------
    def shape(self, id: str, boxes: list | dict, size: tuple[int, int, int] | None = None, cells: list[int] | None = None) -> None:
        """What one bumps into and aims at: a few boxes (x0, y0, z0, x1, y1, z1) in the drawing's own sixteenths, front to the
        north, over all of a big thing's blocks ([] : walked through, aimed at as a whole). By state if a thing of one block has several:
        {@code {'state=open': [...], '': [...]}}. Few, plain and whole numbers: the body, not each knob. The game reads them
        from {@code assets/<ns>/shapes/<id>.json} (dev.apoc.facility.kit.Shapes). {@code size}, {@code cells}: of a hollow big
        thing (see {@link #big}), which of its cells there are."""
        by = boxes if isinstance(boxes, dict) else {'': boxes}
        if any(len(b) != 6 or any(b[i] >= b[i + 3] for i in range(3)) for v in by.values() for b in v):
            raise ValueError(f'{id}: a shape is a list of (x0, y0, z0, x1, y1, z1)')
        self._json(f'shapes/{id}.json', {**({'size': list(size), 'cells': cells} if cells else {}), **{k: [[num(c) for c in b] for b in v] for k, v in by.items()}})

    # -- pieces ---------------------------------------------------------------------------------------------------
    @property
    def _done(self) -> set:
        return self.__dict__.setdefault('_solids', set())

    def _bake(self, s: Solid) -> None:
        if s.sheet is None:
            s.bake()

    def solid(self, model: str, s: Solid, texture: str | None = None) -> None:
        """Only a block model (no blockstate, no item) and its texture."""
        self._bake(s)
        self._done.add((s.name, model))
        self._png(f'textures/block/{texture or model}.png', s)
        self._json(f'models/block/{model}.json', s.models(f'{self.ns}:block/{texture or model}')[0, 0, 0])

    def state(self, id: str, models: dict[str, str | list[str]], facing: bool = True) -> None:
        """A blockstate file: {@code {'open=true': 'door_open', ...}} ('' for a block with no other state), turned by facing
        if it has one. A list of models: one of them at random."""
        out = {}
        for key, name in models.items():
            for f, turn in (FACINGS.items() if facing else ((None, 0),)):
                k = ','.join(sorted(([f'facing={f}'] if f else []) + ([key] if key else [])))
                out[k] = [self._variant(n, turn) for n in name] if isinstance(name, list) else self._variant(name, turn)
        self._json(f'blockstates/{id}.json', {'variants': out})

    def raw_state(self, id: str, json_: dict) -> None:
        """A blockstate file as given (multipart, odd properties); models are 'ns:block/...'."""
        self._json(f'blockstates/{id}.json', json_)

    def _variant(self, model: str, turn: int = 0) -> dict:
        return {'model': f'{self.ns}:block/{model}', **({'y': turn} if turn else {})}

    def item(self, id: str, s: Solid, model: str | None = None, texture: str | None = None) -> None:
        """The item's model: the block's own if it is given and no bigger than a block and a bit, else the whole thing made
        small; it fills its slot either way."""
        self._bake(s)
        lo, hi = s.bounds()
        if model and max(hi - lo) <= 33 and min(lo) >= -16 and max(hi) <= 32:
            self._json(f'models/item/{id}.json', {'parent': f'{self.ns}:block/{model}', 'display': s.view()})
            return
        tex = texture or model or id
        cell = s.models(f'{self.ns}:block/{tex}', free=True)[0, 0, 0]
        k, mid = 16 / max(hi - lo), (lo + hi) / 2
        fit = lambda p: [num(8 + (c - m) * k) for c, m in zip(p, mid)]
        quads = cell.get('quads', []) + [q for part in cell.get('parts', []) if not any((part.get('when') or {}).values()) for q in part.get('quads', [])]
        for q in quads:
            q['points'] = [fit(p[:3]) + p[3:] for p in q['points']]
        self._json(f'models/item/{id}.json', {**{a: b for a, b in cell.items() if a not in ('elements', 'quads', 'parts')}, 'quads': quads,
                                             'display': {'gui': {'rotation': [30, 225, 0], 'scale': [0.62] * 3}, 'ground': {'translation': [0, 3, 0], 'scale': [0.3] * 3},
                                                         'fixed': {'scale': [0.6] * 3}, 'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375] * 3},
                                                         'firstperson_righthand': {'rotation': [0, 45, 0], 'scale': [0.4] * 3}}})

    def flat_item(self, id: str, texture: str) -> None:
        """An item drawn flat: of one of the block's own textures (a decal, a plant)."""
        self._json(f'models/item/{id}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{self.ns}:{texture}'}})

    def json(self, path: str, obj: dict) -> None:
        """Any other file under the assets folder."""
        self._json(path, obj)

    def picture(self, path: str, paint: Paint) -> None:
        """Any other texture: {@code textures/block/x.png}."""
        self._image(path, paint)

    def _json(self, path: str, obj: dict) -> None:
        self._write(path, dump(obj).encode())

    def _png(self, path: str, s: Solid) -> None:
        to = self.assets / path
        to.parent.mkdir(parents=True, exist_ok=True)
        save(s.sheet, to)
        self.made.append(to)
        self.maps(path, s.maps)

    def _image(self, path: str, p: Paint) -> None:
        to = self.assets / path
        to.parent.mkdir(parents=True, exist_ok=True)
        wrap = getattr(p, 'wrap', None)                                 # what stands for a Paint (a strip of one, a clear one) goes on as it does
        wrap = p.p.wrap if wrap is None else wrap
        save(in_few([p.image(colours=0)], of='sheet', wrap=wrap if isinstance(wrap, tuple) else (wrap, wrap))[0], to)
        self.made.append(to)
        self.maps(path, p.maps())

    def maps(self, path: str, two) -> None:
        """What shaders read of a texture (stuff.py), beside it."""
        self.made += write_maps(self.assets / path, two, self.guessed)

    def film(self, path: str, frames: list[Solid], timing: dict) -> None:
        """A texture that moves: the sheets of these, each {@link Solid#square}, one under another."""
        from PIL import Image
        n = frames[0].sheet.width

        def strip(images):
            out = Image.new('RGBA', (n, n * len(images)))
            for i, im in enumerate(images):
                out.paste(im, (0, i * n))
            return out
        save(strip([s.sheet for s in frames]), self.assets / path)
        self.json(f'{path}.mcmeta', {'animation': timing})
        self.maps(path, [strip([s.maps[i] for s in frames]) for i in (0, 1)])
        for kind in 'ns':
            self.json(f'{path[:-4]}_{kind}.png.mcmeta', {'animation': timing})

    def _write(self, path: str, data: bytes) -> None:
        to = self.assets / path
        to.parent.mkdir(parents=True, exist_ok=True)
        to.write_bytes(data)
        self.made.append(to)


def borrowed(within: str = r'[ \t]*') -> dict[str, dict[str, list[str]]]:
    """What each family takes from which others, by its imports: {borrower: {lender: names}}. {@code within}: how far in they
    stand; '': only those at the head of a file."""
    out: dict[str, dict[str, list[str]]] = {n: {} for n in families()}
    for n, by in out.items():
        for lender, names in re.findall(rf'^{within}from \.(\w+) import (\([^)]*\)|.+)$', (Path(__file__).parent / f'{n}.py').read_text(encoding='utf-8'), re.M):
            by.setdefault(lender, []).extend(a.split(' as ')[0].strip() for a in re.sub(r'#.*|[()]', '', names).split(',') if a.strip())
    return out


def family(name: str) -> dict[str, Callable]:
    """The drawing functions of a family, by name."""
    from importlib import import_module
    # All are read, by name, for they borrow from each other and the first to register a material has it; then all know their
    # tones, the lender before the borrower, so that a tone is told by its name at home.
    read, by = {n: import_module(f'{__name__}.{n}') for n in families()}, borrowed('')
    for n in TopologicalSorter({n: [x for x in lenders if x in by] for n, lenders in by.items()}).static_order():
        name_tones(read[n])
    m = read[name]
    return {n: f for n, f in vars(m).items() if callable(f) and hasattr(f, 'makes') and f.__module__ == m.__name__}


def families() -> list[str]:
    return sorted(p.stem for p in Path(__file__).parent.glob('*.py') if not p.stem.startswith('_'))


def run(root: Path, name: str, only: Iterable[str] = ()) -> list[tuple[str, list[Path], str, list[dict]]]:
    """Draws a family, several blocks at once; a block that fails says why and leaves the others be."""
    from concurrent.futures import ProcessPoolExecutor
    todo = [n for n, f in family(name).items() if not only or n in only or set(f.makes) & set(only)]
    with ProcessPoolExecutor(min(int(os.environ.get("APOC_ART_JOBS", 8)), max(1, len(todo)))) as pool:
        return list(pool.map(_one, [root] * len(todo), [name] * len(todo), todo))


def _one(root: Path, name: str, fn: str) -> tuple[str, list[Path], str, list[dict]]:
    import time
    k, t = Kit(root), time.time()
    fresh()
    try:
        family(name)[fn](k)
        faces = sum(p.read_text(encoding='utf-8').count('"texture": "#') for p in k.made if '/models/block/' in p.as_posix())
        more = f', by name: {", ".join(k.guessed)}' if k.guessed else ''
        return fn, k.made, f'{len(k.made)} files, {faces} faces, {time.time() - t:.1f} s{more}', k.shows
    except Exception as e:
        return fn, [], _why(name, e), []


FLAT = 'a face without a width: a tube turns back or bends more sharply than it is thick, a point is there twice, or a triangle has both=True'
MEANS = {'no material': 'misspelt, or in the OWN of another file, which only the Solid of that file knows',
         "no attribute 'corners'": 'body, loft, prism and bag want a Solid that puts corners back: barriers.Solid for one block, medical.Solid for any size',
         'too many indices': FLAT, 'SVD did not converge': FLAT, 'float NaN': FLAT}


def _why(name: str, e: Exception) -> str:
    """What went wrong: the line of the family's own file, the thing and the face in hand, and where it came up if that is in another file."""
    walk = [(f, n, Path(f.f_code.co_filename)) for f, n in walk_tb(e.__traceback__)]
    mine = next((w for w in reversed(walk) if w[2] == Path(__file__).with_name(f'{name}.py')), walk[-1])
    deep = next((w for w in reversed(walk) if 'apoc_art' in w[2].parts), mine)
    at = lambda w: f'{w[2].parent.name}/{w[2].name} line {w[1]}'
    out = [f'FAILED at {at(mine)}: {type(e).__name__}: {e}', linecache.getline(str(mine[2]), mine[1]).strip()[:160]]
    held = lambda key, of: next((v for f, _, _ in reversed(walk) if isinstance(v := f.f_locals.get(key), of)), None)
    s, pa = held('self', Solid), held('pa', Patch)
    if s is not None and pa is not None and not str(e).startswith(f'{s.name}:'):      # what the solid itself says names its faces
        out.append(f'in {s.name}: the face "{pa.name}" of {pa.mat} about ({", ".join(f"{c:.1f}" for c in pa.p + (pa.u + pa.v) / 2)})')
    if deep[2] != mine[2]:
        out.append(f'came up in {at(deep)}')
    out += [f'likely {why}' for words, why in MEANS.items() if words in str(e)]
    return '\n    '.join(out)
