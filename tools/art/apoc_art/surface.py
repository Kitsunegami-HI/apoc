"""Materials painted the way a background painter would: soft mottling, stains that run, cracks, worn edges. Used for the
building blocks (apoc-facility's kits and the city), where a wall is many blocks wide and any repeated speckle shows.

A {@link Paint} is a sheet of whole blocks (say 4x4) that wraps round, worked on at four times its size and brought down
at the end, so lines come out soft where they should and the colours settle on a small palette. Every layer takes a mask
in 0..1; the noise is seeded by name, so a sheet comes out the same on every machine.
"""
from __future__ import annotations

import hashlib
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from .stuff import STUFFS, maps, relief

SS = 4                                  # how much finer than the final texels the painting is done


def seed_of(*key) -> int:
    return int.from_bytes(hashlib.blake2b(repr(key).encode(), digest_size=8).digest(), 'big')


def hexes(*colours: str) -> np.ndarray:
    return np.array([[int(c.lstrip('#')[i:i + 2], 16) for i in (0, 2, 4)] for c in colours], float) / 255


def _lin(c):
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def _srgb(c):
    c = np.clip(c, 0, 1)
    return np.where(c <= 0.0031308, c * 12.92, 1.055 * c ** (1 / 2.4) - 0.055)


_M1 = np.array([[0.4122214708, 0.5363325363, 0.0514459929], [0.2119034982, 0.6806995451, 0.1073969566], [0.0883024619, 0.2817188376, 0.6299787005]])
_M2 = np.array([[0.2104542553, 0.7936177850, -0.0040720468], [1.9779984951, -2.4285922050, 0.4505937099], [0.0259040371, 0.4619190846, -0.4828230655]])


def to_lab(rgb: np.ndarray) -> np.ndarray:
    return np.cbrt(_lin(rgb) @ _M1.T) @ _M2.T


def from_lab(lab: np.ndarray) -> np.ndarray:
    return _srgb(((lab @ np.linalg.inv(_M2).T) ** 3) @ np.linalg.inv(_M1).T)


class Tone:
    """A material's colours from dark to light, blended evenly to the eye; asked for by a number in 0..1. {@code of}: the stuff
    it is ({@link stuff}), laid down with it."""

    def __init__(self, *colours: str, of: str | None = None):
        self.lab, self.of = to_lab(hexes(*colours)), of

    def __call__(self, t) -> np.ndarray:
        t = np.clip(np.asarray(t, float), 0, 1) * (len(self.lab) - 1)
        i = np.minimum(t.astype(int), len(self.lab) - 2)
        f = (t - i)[..., None]
        return self.lab[i] * (1 - f) + self.lab[i + 1] * f


def noise(h: int, w: int, cell: float, *key, octaves: int = 4, rough: float = 0.5, stretch: float = 1.0) -> np.ndarray:
    """Smooth noise in 0..1 that wraps round. {@code cell}: the size of its largest blobs in texels; {@code stretch}
    above 1 draws them out downwards."""
    total, amp, out = 0.0, 1.0, np.zeros((h, w))
    for o in range(octaves):
        cw, ch = max(1, round(w / (cell / 2 ** o))), max(1, round(h / (cell * stretch / 2 ** o)))
        if cw > w or ch > h:
            break
        g = np.random.default_rng(seed_of('noise', o, *key)).random((ch, cw))
        ys, xs = np.arange(h) * ch / h, np.arange(w) * cw / w
        y0, x0 = ys.astype(int), xs.astype(int)
        fy, fx = ys - y0, xs - x0
        fy, fx = (fy * fy * (3 - 2 * fy))[:, None], (fx * fx * (3 - 2 * fx))[None, :]
        a, b = g[y0 % ch][:, x0 % cw], g[y0 % ch][:, (x0 + 1) % cw]
        c, d = g[(y0 + 1) % ch][:, x0 % cw], g[(y0 + 1) % ch][:, (x0 + 1) % cw]
        out += amp * ((a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy)
        total += amp
        amp *= rough
    out /= total
    lo, hi = np.quantile(out, 0.01), np.quantile(out, 0.99)
    return np.clip((out - lo) / max(1e-6, hi - lo), 0, 1)


def step(x, a: float, b: float):
    """0 below a, 1 above b, smooth between (either way round)."""
    t = np.clip((np.asarray(x, float) - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


HIGH, STROKES, STUFF = 3, 4, slice(5, 10)      # in a Paint's layers, after its colour: heights said, strokes made, what it is


class Paint:
    """A sheet {@code bw} by {@code bh} blocks at {@code res} texels to a block. Coordinates are final texels, y down.
    {@code lab}: H x W x 10, the colour (Oklab) and with it the height in sixteenths, all lifts so far and the stuff, so that who
    copies or turns it takes them along; setting only colours leaves the others as they are."""

    def __init__(self, bw: float, bh: float, *key, res: int = 32, wrap: bool = True):
        self.res, self.key, self.wrap = res, key, wrap
        self.w, self.h = round(bw * res), round(bh * res)
        self.W, self.H = self.w * SS, self.h * SS
        self._lab = np.zeros((self.H, self.W, 10), 'float32')
        self._lab[..., STUFF] = STUFFS['plain']
        self.alpha = np.ones((self.H, self.W))
        self.y, self.x = np.mgrid[0:self.H, 0:self.W].astype(float)
        self.x, self.y = (self.x + .5) / SS, (self.y + .5) / SS
        self.n = 0

    @property
    def lab(self) -> np.ndarray:
        return self._lab

    @lab.setter
    def lab(self, to: np.ndarray) -> None:
        if to.shape[-1] == 3 and self._lab.shape[:2] == to.shape[:2]:
            self._lab[..., :3] = to
        else:
            self._lab = to.astype('float32', copy=False)

    # -- layers ---------------------------------------------------------------------------------------------------
    def fill(self, tone: Tone | str, t=0.5, of: str | None = None) -> 'Paint':
        self.lab[..., :3] = tone(np.broadcast_to(t, (self.H, self.W))) if isinstance(tone, Tone) else to_lab(hexes(tone))[0]
        return self.be(of or getattr(tone, 'of', None))

    def lay(self, tone: Tone | str, mask, t=0.5, of: str | None = None, up: float = 0) -> 'Paint':
        """Paints over with a colour (or a tone at t) through a mask; where that is thick it is what the tone is of, or
        {@code of}, and lies {@code up} sixteenths higher."""
        c = tone(np.broadcast_to(t, (self.H, self.W))) if isinstance(tone, Tone) else to_lab(hexes(tone))[0]
        m = np.clip(np.broadcast_to(mask, (self.H, self.W)), 0, 1)
        self.lab[..., :3] = self.lab[..., :3] * (1 - m[..., None]) + c * m[..., None]
        of = of or getattr(tone, 'of', None)
        if not of:                                                      # a colour nobody named: on metal and paint a rusty one is rust, on bare metal a thick one is paint
            smooth, metal, porous = (self.lab[..., STUFF][..., i] for i in (0, 1, 2))
            light, a, b = c.reshape(-1, 3).mean(0)
            if .028 < a < .062 and b > .024 and light < .68:
                of, m = 'rust', np.where((metal > .5) | (smooth > .42) & (porous < .1), m, 0)
            else:
                of, m = 'paint', np.where(metal > .5, m * 1.2 - .42, 0)
        return self.be(of, m).raise_(np.clip(np.broadcast_to(mask, (self.H, self.W)), 0, 1) * up if up else 0)

    def be(self, of: str | None, mask=None) -> 'Paint':
        """Says what it is made of, through a mask."""
        if of:
            m = 1 if mask is None else step(mask, .3, .6)[..., None]
            self.lab[..., STUFF] = self.lab[..., STUFF] * (1 - m) + np.array(STUFFS[of]) * m
        return self

    def unless_said(self, of: str) -> 'Paint':
        """What it is made of where no stroke said so."""
        plain = self.lab[..., STUFF][..., 1] < -.99
        self.lab[..., STUFF] = np.where(plain[..., None], np.array(STUFFS[of]), self.lab[..., STUFF])
        return self

    def raise_(self, by) -> 'Paint':
        """Higher (or lower, below 0) by so many sixteenths, for shaders; its colour stays."""
        self.lab[..., HIGH] += by
        return self

    def lift(self, amount, flat: bool = False) -> 'Paint':
        """Lighter (above 0) or darker by an amount of lightness; darks lean cool and lights warm. A thin stroke is a ridge or a
        groove as well, unless {@code flat}: only light and shade."""
        a = np.broadcast_to(amount, (self.H, self.W))
        if not flat:
            self.lab[..., STROKES] += a
        self.lab[..., 0] += a
        self.lab[..., 2] += a * 0.06
        self.lab[..., 0] = np.clip(self.lab[..., 0], 0.02, 1)
        return self

    def joint(self, mask, dark, deep: float = .65) -> 'Paint':
        """Joints between pieces: darker by so much, and all of them as deep, {@code deep} sixteenths where the mask is full. Draw them
        in the middle of a texel (at .5, not at 0), or a line lies on two texels and half fades away."""
        return self.lift(-np.asarray(mask) * dark, flat=True).raise_(-np.asarray(mask) * deep)

    def cut(self, mask) -> 'Paint':
        """Makes holes."""
        self.alpha = self.alpha * (1 - np.clip(mask, 0, 1))
        return self

    # -- masks ----------------------------------------------------------------------------------------------------
    def cloud(self, cell: float, *key, **kw) -> np.ndarray:
        self.n += 1
        return noise(self.H, self.W, cell * SS, *self.key, *(key or (self.n,)), **kw)

    def rng(self, *key):
        self.n += 1
        return np.random.default_rng(seed_of(*self.key, *(key or (self.n,))))

    def box(self, x0, y0, x1, y1, soft: float = 0.0) -> np.ndarray:
        s = max(soft, 0.01)
        return step(self.x, x0 - s / 2, x0 + s / 2) * step(self.x, x1 + s / 2, x1 - s / 2) * step(self.y, y0 - s / 2, y0 + s / 2) * step(self.y, y1 + s / 2, y1 - s / 2)

    def disc(self, cx, cy, r, soft: float = 0.5) -> np.ndarray:
        return step(np.hypot(self.x - cx, self.y - cy), r + soft / 2, r - soft / 2)

    def crop(self, x: float, y: float, w: int, h: int, *key) -> 'Paint':
        """A piece of a sheet that wraps, {@code w} by {@code h} texels from (x, y), to paint on by itself."""
        out = Paint.__new__(Paint)
        out.res, out.key, out.wrap = self.res, key or self.key, False
        out.w, out.h, out.W, out.H, out.n = w, h, w * SS, h * SS, 0
        ys, xs = (np.arange(out.H) + round(y * SS)) % self.H, (np.arange(out.W) + round(x * SS)) % self.W
        out._lab, out.alpha = self.lab[ys][:, xs].copy(), self.alpha[ys][:, xs].copy()
        out.y, out.x = np.mgrid[0:out.H, 0:out.W].astype(float)
        out.x, out.y = (out.x + .5) / SS, (out.y + .5) / SS
        return out

    def mirror(self) -> 'Paint':
        self.lab, self.alpha = self.lab[:, ::-1].copy(), self.alpha[:, ::-1].copy()
        return self

    def every(self, step_: float, width: float, axis: str = 'x', at: float = 0.0, soft: float = 0.3) -> np.ndarray:
        """Lines {@code width} wide, one every {@code step_} texels, the first centred on {@code at}."""
        p = self.x if axis == 'x' else self.y
        d = np.abs((p - at + step_ / 2) % step_ - step_ / 2)
        return step(d, width / 2 + soft / 2, width / 2 - soft / 2)

    def draw(self, fn, blur: float = 0.0) -> np.ndarray:
        """A mask from drawing on a PIL canvas in final texels times SS; drawn nine times over so that it wraps."""
        im = Image.new('L', (self.W, self.H), 0)
        d = ImageDraw.Draw(im)
        shifts = [(i * self.W, j * self.H) for i in (-1, 0, 1) for j in (-1, 0, 1)] if self.wrap else [(0, 0)]
        for sx, sy in shifts:
            fn(d, lambda x, y, sx=sx, sy=sy: (x * SS + sx, y * SS + sy))
        if blur:
            im = im.filter(ImageFilter.GaussianBlur(blur * SS))
        return np.asarray(im, float) / 255

    def crack(self, x: float, y: float, length: float, angle: float, *key, width: float = 0.7, wander: float = 0.35, fork: float = 0.12) -> np.ndarray:
        """A crack from a point, going {@code angle} degrees (0 right, 90 down), that wanders and forks."""
        r = np.random.default_rng(seed_of(*self.key, 'crack', *key, x, y))
        lines: list[tuple[list, float]] = []

        def walk(px, py, a, left, wd, depth):
            pts, line = [(px, py)], a
            while left > 0:
                s = 1.2 + r.random() * 2.6
                a = line + (a - line) * 0.55 + r.normal(0, wander)
                px, py = px + np.cos(a) * s, py + np.sin(a) * s
                pts.append((px, py))
                left -= s
                if depth < 2 and r.random() < fork:
                    walk(px, py, a + r.choice([-1, 1]) * (0.5 + r.random() * 0.7), left * 0.55, wd * 0.7, depth + 1)
            lines.append((pts, wd))

        walk(x, y, np.radians(angle), length, width, 0)

        def fn(d, at):
            for pts, wd in lines:
                d.line([at(*p) for p in pts], fill=255, width=max(1, round(wd * SS)), joint='curve')
        return self.draw(fn, 0.12)

    def runs(self, *key, count: int = 8, top=None, length=(8, 40), width=(0.8, 3.0), soft: float = 0.35, xs=None) -> np.ndarray:
        """Streaks that run down: strongest just below where they start, thinning and fading below. {@code top}: where they
        start (a number or a list), anywhere if not said; {@code xs}: at which columns."""
        r = self.rng('runs', *key)
        out = np.zeros((self.H, self.W))
        wob = (self.cloud(7, 'runs', *key, 'wob', octaves=2, stretch=3) - 0.5) * 1.6
        for k in range(count if xs is None else len(xs)):
            cx = r.random() * self.w if xs is None else xs[k]
            t = r.random() * self.h if top is None else top if np.isscalar(top) else top[k % len(top)]
            ln, wd, power = r.uniform(*length), r.uniform(*width), 0.55 + 0.45 * r.random()
            c0, c1 = int((cx - wd / 2 - soft - 2) * SS), int((cx + wd / 2 + soft + 2) * SS) + 1
            cols = np.arange(c0, c1) % self.W if self.wrap else np.arange(max(0, c0), min(self.W, c1))
            if not len(cols):
                continue
            dy = self.y[:, :1] - t
            dx = self.x[:1, cols] - cx + wob[:, cols]
            if self.wrap:
                dy, dx = dy % self.h, (dx + self.w / 2) % self.w - self.w / 2
            f = np.clip(dy / ln, 0, 1)
            # A streak that starts nowhere in particular comes up softly; one from a joint or a bolt starts at once.
            rise = step(dy / ln, 0, 0.3) if top is None else step(dy, 0, 0.6)
            m = np.where(dy >= 0, (1 - f) ** 1.3, 0) * rise * step(np.abs(dx), wd / 2 * (1.15 - 0.5 * f) + soft, wd / 2 * 0.4)
            out[:, cols] = np.maximum(out[:, cols], m * power)
        return out

    def spots(self, *key, count: int = 20, size=(0.5, 1.4), soft: float = 0.12) -> np.ndarray:
        r = self.rng('spots', *key)
        at = [(r.random() * self.w, r.random() * self.h, r.uniform(*size), r.uniform(*size)) for _ in range(count)]

        def fn(d, to):
            for cx, cy, a, b in at:
                d.ellipse([*to(cx - a, cy - b), *to(cx + a, cy + b)], fill=255)
        return self.draw(fn, soft)

    def patches(self, amount: float, cell: float, *key, edge: float = 0.05, octaves: int = 5) -> np.ndarray:
        """Ragged patches that cover about {@code amount} of the sheet (peeled paint, moss, damp)."""
        n = self.cloud(cell, 'patch', *key, octaves=octaves, rough=0.55)
        q = np.quantile(n, 1 - amount)
        return step(n, q - edge / 2, q + edge / 2)

    @staticmethod
    def shift(mask: np.ndarray, dx: float, dy: float) -> np.ndarray:
        return np.roll(mask, (round(dy * SS), round(dx * SS)), (0, 1))

    def emboss(self, mask: np.ndarray, light: float, dark: float, by: float = 0.8) -> 'Paint':
        """Gives a raised shape a lit upper left edge and a shaded lower right one."""
        self.lift(np.clip(mask - self.shift(mask, by, by), 0, 1) * light, flat=True)
        self.lift(-np.clip(self.shift(mask, by, by) - mask, 0, 1) * dark, flat=True)
        return self.raise_(np.clip(mask, 0, 1) * .5)

    # -- out ------------------------------------------------------------------------------------------------------
    def image(self, colours: int = 40, sharpen: float = 0.35, hard: bool = True) -> Image.Image:
        """Down to the final size, a little sharpened, on a palette of so many colours. {@code hard}: no half-clear edges."""
        rgb = np.clip(from_lab(self.lab[..., :3]), 0, 1)
        a = self.alpha[..., None]
        box = lambda m: m.reshape(self.h, SS, self.w, SS, -1).mean((1, 3))
        al = box(a)
        c = box(rgb * a) / np.maximum(al, 1e-6)
        if sharpen:
            soft = sum(np.roll(c, s, ax) for s in (-1, 1) for ax in (0, 1)) / 4
            c = np.clip(c + (c - soft) * sharpen, 0, 1)
        al = al[..., 0]
        if hard:
            al = (al > 0.5).astype(float)
        im = Image.fromarray((np.clip(c, 0, 1) * 255 + .5).astype('uint8'), 'RGB')
        if colours:
            im = im.quantize(colours, Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE).convert('RGB')
        im = im.convert('RGBA')
        im.putalpha(Image.fromarray((al * 255 + .5).astype('uint8'), 'L'))
        return im

    def maps(self, dark: np.ndarray | None = None) -> tuple[Image.Image, Image.Image]:
        """The two pictures shaders read ({@link stuff}), texel for texel with {@link image}. {@code dark}: how much light its
        corners keep out, H x W."""
        box = lambda m: m.reshape(self.h, SS, self.w, SS, -1).mean((1, 3))
        a = self.alpha[..., None]
        al = box(a)
        x = box(self.lab[..., HIGH:] * a) / np.maximum(al, 1e-6)
        h = relief(x[..., 0], x[..., 1], self.wrap)
        return maps(h, x[..., 2:], None if dark is None else box(dark[..., None])[..., 0], al[..., 0], getattr(self, 'k', self.res / 16), self.wrap)
