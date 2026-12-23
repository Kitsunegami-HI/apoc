"""Few colours, as Minecraft's own blocks have (4 to 11 to a face, where ours had hundreds): what a kit paints is brought down
to flat steps. A thing gets a few tints, one for each stuff on it (concrete, rust, moss, a tail light), and every tint its
ramp from dark to light, the same steps of lightness for all our blocks, turning to the hue its light parts were painted in. Cracks, seams, bolts and letters keep their lines; the texels stay as
small as they were.
"""
from __future__ import annotations

import numpy as np
from PIL import Image, ImageFilter

from .surface import from_lab, to_lab

STEP = 0.034                               # from one lightness to the next, in Oklab
TINTS = 0.011                              # how far apart two tints of one thing lie at least
DEEP = 0.05                                # so much of a difference in lightness counts as one of tint: white letters are not the wall
LINE = 0.028                               # what is so much lighter or darker than round it is a line, not a stain
OWN = 0.036                                # what is so far from all tints in hue is one, however small
FAINT = 0.45                               # and so is what goes on from it with so much of that
STAIN = 0.06                               # up to so far from what is round it a patch is a stain
SHADE = 0.07                               # the steps in which a corner gets darker
BROAD = 0.15                               # and stands out by so much more than it was painted: a flat step has to be seen
MARGIN = 24                                # texels round a texel that have a say in it, at most


def _filter(a: np.ndarray, lo: float, hi: float, f) -> np.ndarray:
    im = Image.fromarray((np.clip((a - lo) / (hi - lo), 0, 1) * 255 + .5).astype('uint8'), 'L')
    return np.asarray(im.filter(f), float) / 255 * (hi - lo) + lo


def _wash(a: np.ndarray, r: int = 20) -> np.ndarray:
    """The mean over the 2r + 1 texels round each, each way."""
    for ax in (0, 1):
        k = min(r, a.shape[ax] // 2)
        c = np.cumsum(np.pad(a, [(k + 1, k) if i == ax else (0, 0) for i in (0, 1)], mode='symmetric'), ax)
        n = 2 * k + 1
        a = (np.take(c, range(n, c.shape[ax]), ax) - np.take(c, range(0, c.shape[ax] - n), ax)) / n
    return a


def _most(a: np.ndarray, r: int) -> np.ndarray:
    """The commonest number of the 2r + 1 texels round each, each way; its own unless another is commoner."""
    big = np.pad(a, r, mode='edge')
    h, w = a.shape
    near = np.stack([big[y:y + h, x:x + w] for y in range(2 * r + 1) for x in range(2 * r + 1)])
    count = np.stack([(near == n).sum(0) for n in near])
    own = count[len(near) // 2]
    best = count.argmax(0)
    return np.where(np.take_along_axis(count, best[None], 0)[0] > own, np.take_along_axis(near, best[None], 0)[0], a)


_kept: dict = {}


def fresh() -> None:
    """Before the next block: the looks of one block (open and shut, on and off) have the same tints, those of two do not."""
    _kept.clear()


def _tints(stuff: np.ndarray, of=None) -> tuple[np.ndarray, np.ndarray, np.ndarray, np.ndarray]:
    """The tints of a thing, how each goes on with lightness and down to where, and which one each texel has. {@code of}: under
    what name they are kept; a colour that its next look has too gets the same tint, and those it has not had get their own."""
    cell = TINTS / 4
    key, back = np.unique(np.round(stuff / cell).astype(int), axis=0, return_inverse=True)
    back = back.ravel()
    out, had = _kept.get(of, (None, {}))
    new = np.array([tuple(k) not in had for k in key])
    if new.any():
        more = _find(stuff[new[back]])
        out = more if out is None else tuple(np.concatenate(p) for p in zip(out, more))
        near = ((key[new][:, None] * cell - out[0]) ** 2).sum(-1).argmin(1)
        had = {**had, **{tuple(k): int(i) for k, i in zip(key[new], near)}}
        if of is not None:
            _kept[of] = out, had
    return *out, np.array([had[tuple(k)] for k in key])[back]


def _find(stuff: np.ndarray) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """The commonest first, each no nearer to another than TINTS, then the middle of what they stand for. A colour of few texels
    counts if it is like nothing else there: a lamp."""
    cell = TINTS / 4
    key, back = np.unique(np.round(stuff / cell).astype(int), axis=0, return_inverse=True)
    back = back.ravel()
    w = np.bincount(back, None, len(key)).astype(float)
    at = np.stack([np.bincount(back, stuff[:, j], len(key)) for j in (0, 1, 2)], 1) / w[:, None]    # what lies there, not the middle of its square
    left, apart, out = np.full(len(key), np.inf), np.full(len(key), np.inf), []
    least = max(3.0, len(stuff) * 1e-4)
    for i in np.argsort(-w, kind='stable'):
        d = (at - at[i]) ** 2
        near = d.sum(1)
        if left[i] >= TINTS ** 2 and w[near < TINTS ** 2].sum() >= least or apart[i] > OWN ** 2:
            out.append(i)
            left, apart = np.minimum(left, near), np.minimum(apart, d[:, :2].sum(1))
    c = at[out]
    of = lambda: ((at[:, None] - c) ** 2).sum(-1).argmin(1)
    for _ in range(4):
        near = of()
        n = np.bincount(near, w, len(c))
        c = np.where(n[:, None] > 0, np.stack([np.bincount(near, w * at[:, j], len(c)) for j in (0, 1, 2)], 1) / np.maximum(n, 1e-9)[:, None], c)
    near = of()
    d = at - c[near]
    n = np.bincount(near, w, len(c))
    way = np.stack([np.bincount(near, w * d[:, 2] * d[:, j], len(c)) for j in (0, 1)], 1) / (np.bincount(near, w * d[:, 2] ** 2, len(c)) + n * 4e-6 + 1e-12)[:, None]
    low = c[:, 2] - 1.5 * np.sqrt(np.bincount(near, w * d[:, 2] ** 2, len(c)) / np.maximum(n, 1e-9))
    return c, way * DEEP, np.maximum(low / DEEP, STEP)


def _prepared(rgb: np.ndarray, solid: np.ndarray):
    lab = to_lab(np.where(solid[..., None], rgb, rgb[solid].mean(0)))
    wide = min(solid.shape) >= 24
    low = _filter(lab[..., 0], 0, 1, ImageFilter.MedianFilter(5 if wide else 3))
    d = np.abs(lab[..., 0] - low)
    line, faint = d > LINE, d > LINE * FAINT
    for _ in range(16):                                             # a seam that fades is one seam, not dashes
        near = np.pad(line, 1)
        near = near[1:-1] | near[2:] | near[:-2]
        line = line | (near[:, 1:-1] | near[:, 2:] | near[:, :-2]) & faint
    # Lightness: stains as flat shapes a step apart; what lies further off than a stain (letters, rust) stays where it was.
    off = low - _wash(low)
    low = low + off * BROAD * np.clip(2 - np.abs(off) / STAIN, 0, 1)
    light = np.where(line, lab[..., 0], low)
    ab = np.dstack([_filter(lab[..., i], -.35, .35, ImageFilter.MedianFilter(3)) for i in (1, 2)])
    sharp = ((ab - lab[..., 1:]) ** 2).sum(-1) > TINTS ** 2            # a thin thing of its own colour
    ab = np.where(sharp[..., None], lab[..., 1:], ab)
    return light, line, sharp, np.dstack([ab, light * DEEP]), wide


def few(pictures: list[tuple[np.ndarray, np.ndarray]], shades=None, of=None) -> list[np.ndarray]:
    """The pictures of one thing (each h x w x 3, 0 to 1, and its alpha, h x w) in few colours, the same for all of them and for
    what is reduced later under the same name {@code of}. {@code shades}: how much darker each texel is for lying in a corner
    (h x w, or None), which takes it down its own ramp."""
    out = [rgb for rgb, _ in pictures]
    todo = [(i, _prepared(rgb, alpha > 0), alpha > 0) for i, (rgb, alpha) in enumerate(pictures) if (alpha > 0).any()]
    if not todo:
        return out
    c, way, low, near = _tints(np.concatenate([p[3][solid] for _, p, solid in todo]), of)
    start = 0
    for i, (light, line, sharp, stuff, wide), solid in todo:
        n = int(solid.sum())
        tint = np.full(solid.shape, np.bincount(near[start:start + n]).argmax())
        tint[solid] = near[start:start + n]
        start += n
        if wide and len(c) > 1:                                     # in whole patches, but no light metal in the colour of rust
            for _ in range(2):
                most = _most(tint, 2)
                tint = np.where(~sharp & (((stuff - c[most]) ** 2).sum(-1) < (.8 * TINTS) ** 2), most, tint)
        step = np.round(light / STEP)
        calm = _most(step, 1)                                       # single texels go along with those round them, by a step: no edge moves
        step = np.where(line | (np.abs(calm - step) > 1), step, calm)
        if shades is not None and shades[i] is not None:
            step = np.round(step * (1 - np.round(shades[i] / SHADE) * SHADE))
        light = step * STEP
        lit = np.maximum(light, low[tint])                          # darker than it was ever painted: the same hue with less light on it
        less = (light / lit)[..., None]
        out[i] = np.clip(from_lab(np.dstack([light, (c[tint, :2] + way[tint] * (lit - c[tint, 2] / DEEP)[..., None]) * less ** .5 - (1 - less) * (0, .003)])), 0, 1)
    return out


def flat(images: list[Image.Image], shades=None, of=None, wrap=(False, False)) -> list[Image.Image]:
    """The pictures of one thing, in few colours. {@code wrap}: whether they go on at their ends, up and down and across."""
    m = [MARGIN * bool(w) for w in wrap]
    around = lambda a: np.pad(a, [(k, k) for k in m] + [(0, 0)] * (a.ndim - 2), mode='wrap') if any(m) else a
    a = [around(np.asarray(im.convert('RGBA'), float) / 255) for im in images]
    out = []
    for im, rgb in zip(images, few([(p[..., :3], p[..., 3]) for p in a], shades, of)):
        rgb = rgb[m[0]:m[0] + im.height, m[1]:m[1] + im.width]
        new = Image.fromarray((rgb * 255 + .5).astype('uint8'), 'RGB').convert('RGBA')
        new.putalpha(im.convert('RGBA').getchannel('A'))
        out.append(new)
    return out


def save(im: Image.Image, path) -> None:
    """Written with a palette if it has no more than 256 colours: a quarter of the size, and the same picture."""
    a = np.asarray(im.convert('RGBA'))
    colours, at = np.unique(a.reshape(-1, 4).view(np.uint32), return_inverse=True)
    if len(colours) > 256:
        im.save(path, 'PNG', optimize=True)
        return
    table = colours.view(np.uint8).reshape(-1, 4)
    p = Image.fromarray(at.reshape(a.shape[:2]).astype('uint8'), 'P')
    p.putpalette(table[:, :3].tobytes())
    p.save(path, 'PNG', optimize=True, **({} if (table[:, 3] == 255).all() else {'transparency': table[:, 3].tobytes()}))
