"""What a block looks like, read from its models and textures as the game does: the points of its faces with their colours. For `measure` alone: it wants numpy and Pillow."""
import functools, json, math
import numpy as np
from PIL import Image
from . import blocks as B


def lab(rgb):
    c = np.asarray(rgb, float) / 255
    c = np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4) @ np.array([[.4124, .2126, .0193], [.3576, .7152, .1192], [.1805, .0722, .9505]]) / (.95047, 1, 1.08883)
    f = np.where(c > .008856, np.cbrt(c), 7.787 * c + 16 / 116)
    return np.stack([116 * f[..., 1] - 16, 500 * (f[..., 0] - f[..., 1]), 200 * (f[..., 1] - f[..., 2])], -1)


def _read(name, folder, end="json"):
    """A file of the game or of one of our mods by the name others call it; None if it is not there."""
    ns, path = name.split(":") if ":" in name else ("minecraft", name)
    try: f = B._zip().open(f"assets/minecraft/{folder}/{path}.{end}") if ns == "minecraft" else open(f"{B.ASSETS.get(ns, '')}/{folder}/{path}.{end}", "rb")
    except (KeyError, FileNotFoundError): return None
    with f: return Image.open(f).convert("RGBA") if end == "png" else json.load(f)


@functools.lru_cache(None)
def model(name):
    """Textures, boxes and quads of a model with its parents', and those of a joined one that are there whatever is beside it."""
    d = _read(name, "models") or {}
    names, boxes, quads = model(d["parent"]) if d.get("parent") else ({}, [], [])
    names, boxes, quads = {**names, **d.get("textures", {})}, list(d.get("elements", boxes)), list(d.get("quads", quads))
    for q in d.get("parts", ()):
        if not any((q.get("when") or {}).get(s) is True for s in B.SIDES): boxes += q.get("elements", []); quads += q.get("quads", [])
    for c in (d.get("children") or {}).values():
        n, b, q = model(c.get("model") or c.get("parent") or "")
        boxes += [{**e, "of": n} for e in b]; quads += [{**e, "of": n} for e in q]
    return names, boxes, quads


@functools.lru_cache(None)
def texture(name):
    im = _read(name, "textures", "png")
    if im and "animation" in (_read(name, "textures", "png.mcmeta") or {}): im = im.crop((0, 0, im.width, im.width))
    return im and np.asarray(im, float)


def _models(state):
    """The models of a state, each with its turns."""
    block, props = B.split(state)
    d = _read(block, "blockstates") or {}
    pick = lambda v: (v := v[0] if isinstance(v, list) else v) and (v["model"], v.get("x", 0), v.get("y", 0))
    fits = lambda w: any(map(fits, w["OR"])) if "OR" in w else all(map(fits, w["AND"])) if "AND" in w else all(props.get(k, "false") in str(v).lower().split("|") for k, v in w.items())
    if "variants" not in d: return [pick(c["apply"]) for c in d.get("multipart", ()) if fits(c.get("when") or {})]
    score = lambda key: sum(2 if props.get(a) == b else -9 if a in props else 0 for a, b in (e.split("=") for e in key.split(",") if e))
    return [pick(d["variants"][max(d["variants"], key=score)])]


@functools.lru_cache(None)
def _lattice(across, down):
    """For points spread over a face, how much of each of its corners there is in them."""
    a, b = (v.ravel() for v in np.meshgrid((np.arange(across) + .5) / across, (np.arange(down) + .5) / down))
    return np.stack([(1 - a) * (1 - b), (1 - a) * b, a * b, a * (1 - b)], 1)


FACES = {"north": "110 100 000 010", "south": "011 001 101 111", "west": "010 000 001 011", "east": "111 101 100 110", "up": "010 011 111 110", "down": "001 000 100 101"}


@functools.lru_cache(None)
def surface(state):
    """Points of all faces of a block, about one to a sixteenth: where, what colour, how much of a face each stands for (what looks up or down counts for less)."""
    out = []
    for name, rx, ry in _models(state):
        names, boxes, quads = model(name)
        faces = [(np.array(q["points"], float)[:, :3], np.array(q["points"], float)[:, 3:5], q["texture"], q.get("of", names)) for q in quads]
        for e in boxes:
            a, b = e.get("from", (0, 0, 0)), e.get("to", (16, 16, 16))
            for side, f in e.get("faces", {}).items():
                u = f.get("uv") or {"north": (16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]), "south": (a[0], 16 - b[1], b[0], 16 - a[1]), "west": (a[2], 16 - b[1], b[2], 16 - a[1]),
                                    "east": (16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1])}.get(side, (a[0], a[2], b[0], b[2]))
                faces.append((np.array([[(a, b)[int(k)][i] for i, k in enumerate(c)] for c in FACES[side].split()], float), np.array([(u[0], u[1]), (u[0], u[3]), (u[2], u[3]), (u[2], u[1])], float), f["texture"], e.get("of", names)))
        turn = np.linalg.matrix_power([[1, 0, 0], [0, 0, -1], [0, 1, 0]], int(rx) // 90 % 4) @ np.linalg.matrix_power([[0, 0, 1], [0, 1, 0], [-1, 0, 0]], int(ry) // 90 % 4)
        for p, uv, t, of in faces:
            while isinstance(t, str) and t.startswith("#"): t = of.get(t[1:])
            t = texture(t["sprite"] if isinstance(t, dict) else t) if t else None
            p = (p - 8) @ turn + 8
            e, f = (p[1] - p[0]).tolist(), (p[3] - p[0]).tolist()
            n = e[1] * f[2] - e[2] * f[1], e[2] * f[0] - e[0] * f[2], e[0] * f[1] - e[1] * f[0]
            if t is None or not (area := math.hypot(*n)): continue
            at = _lattice(math.ceil(math.hypot(*f) / .8), math.ceil(math.hypot(*e) / .8))
            size = np.array(t.shape[1::-1]); x, y = np.clip((at @ uv / 16 * size).astype(int), 0, size - 1).T
            c = t[y, x]; on = c[:, 3] > 110
            out.append((at[on] @ p, c[on, :3], np.full(on.sum(), area / len(c) * (1 - .7 * abs(n[1]) / area))))
    return tuple(map(np.concatenate, zip(*out))) if sum(len(w) for *_, w in out) else None


@functools.lru_cache(None)
def strong(state):
    """How much of a block is of a strong colour (C* over 25), 0 to 1; None for what is not to be seen."""
    got = surface(state)
    return got and float((got[2] * (np.hypot(*lab(got[1])[:, 1:].T) > 25)).sum() / got[2].sum())


@functools.lru_cache(None)
def shape(state):
    """The sixteenths of its cell a block fills, as it is drawn."""
    out = np.full((16, 16, 16), B.is_full(state))
    if not B.is_full(state) and (got := surface(state)):
        c = np.floor(got[0] - 1e-4).astype(int)
        out[tuple(c[((c >= 0) & (c < 16)).all(1)].T)] = True
    return out
