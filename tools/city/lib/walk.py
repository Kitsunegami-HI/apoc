"""Walks a canvas as the game would let one walk it: on a lattice of quarter blocks, with a body, steps, jumps and drops.

Every column of the lattice is one number whose bits are the solid eighths of a block from the ground up."""
from collections import deque
from . import blocks as B

SUB, UP = 4, 8                      # quarters across, eighths up
ENEMY, PLAYER = 16, 15              # how tall, in eighths: two blocks less a hair; 1.8
JUMP, DROP = 10, 24                 # up in one go, down in one go


def _covers(a, b):
    got = [i for i in range(4) if min(b, 4 * i + 4) - max(a, 4 * i) >= 2]
    return got or [min(3, int((a + b) / 2 // 4))]


_memo = {}


def _stamp(state):
    """What a state adds to each of the sixteen columns of its cell."""
    if state not in _memo:
        out = {}
        for x0, y0, z0, x1, y1, z1 in B.boxes(state):
            y0 = max(0, y0)         # a hoist's chain hangs below its own cell
            lo, hi = round(y0 / 2), max(round(y1 / 2), round(y0 / 2) + (1 if y1 - y0 >= 1.5 else 0))
            if hi <= lo: continue
            bits = ((1 << (hi - lo)) - 1) << lo
            if not bits: continue
            for i in _covers(x0, x1):
                for j in _covers(z0, z1): out[i, j] = out.get((i, j), 0) | bits
        _memo[state] = tuple(out.items())
    return _memo[state]


class Ground:
    """The solid parts of a scene, `cells` {(x, y, z): state}, over w by d blocks, with `apron` blocks of flat street before the front."""

    def __init__(self, cells, w, d, apron=0):
        self.w, self.d, self.apron = w * SUB, (d + apron) * SUB, apron
        self.cells = cells
        cols = [[0] * self.d for _ in range(self.w)]
        for (x, y, z), s in cells.items():
            for (i, j), bits in _stamp(s): cols[x * SUB + i][z * SUB + j] |= bits << (UP * y)
        for z in range(d * SUB, self.d):
            for x in range(self.w): cols[x][z] = 255
        self.cols = cols
        self.top = max([y for _, y, _ in cells] + [0]) + 4
        self.mask = (1 << (UP * (self.top + 4))) - 1

    def body(self, foot=3):
        """For a body `foot` quarters wide: what is in its way in each place, by its north-west quarter."""
        n, m = self.w - foot + 1, self.d - foot + 1
        rows = [[0] * m for _ in range(self.w)]
        for x in range(self.w):
            c = self.cols[x]
            for z in range(m):
                v = 0
                for k in range(foot): v |= c[z + k]
                rows[x][z] = v
        out = [[0] * m for _ in range(n)]
        for x in range(n):
            for z in range(m):
                v = 0
                for k in range(foot): v |= rows[x + k][z]
                out[x][z] = v
        return out


def standing(block, tall, mask):
    """The heights at which one can stand in a column: something underfoot, `tall` eighths of air above it."""
    free = ~block & mask
    run, k = free, 1
    while k < tall:
        s = min(k, tall - k)
        run &= run >> s
        k += s
    bits = run & (block << 1)
    out = []
    while bits:
        low = bits & -bits
        out.append(low.bit_length() - 1)
        bits ^= low
    return out


class Walk:
    def __init__(self, ground, tall=ENEMY, foot=3, ladders=False, drop=DROP):
        self.g, self.tall, self.foot, self.drop = ground, tall, foot, drop
        self.block = ground.body(foot)
        self.stand = [[standing(v, tall, ground.mask) for v in row] for row in self.block]
        self.n, self.m = len(self.block), len(self.block[0])
        self.jumps = {}
        if ladders: self._ladders()

    def _ladders(self):
        """A ladder joins every place beside it from its foot to a block above its head."""
        runs = {}
        for (x, y, z), s in self.g.cells.items():
            if B.short(s) in ("caged_ladder", "ladder"): runs.setdefault((x, z), []).append(y)
        for (x, z), ys in runs.items():
            ys.sort()
            while ys:
                y0 = y = ys.pop(0)
                while ys and ys[0] == y + 1: y = ys.pop(0)
                near = [(i, j, h) for i in range(max(0, (x - 1) * SUB), min(self.n, (x + 2) * SUB)) for j in range(max(0, (z - 1) * SUB), min(self.m, (z + 2) * SUB))
                        for h in self.stand[i][j] if y0 * UP - 4 <= h <= (y + 1) * UP + 8]
                for a in near: self.jumps.setdefault(a, []).extend(near)

    def go(self, a):
        """The places one step on from a place."""
        x, z, h = a
        here = self.block[x][z]
        for nx, nz in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
            if not (0 <= nx < self.n and 0 <= nz < self.m): continue
            there = self.block[nx][nz]
            for k in self.stand[nx][nz]:
                if k > h:
                    if k - h <= JUMP and not (here >> h) & ((1 << (k - h + self.tall)) - 1): yield nx, nz, k
                elif h - k <= self.drop and not (there >> k) & ((1 << (h - k + self.tall)) - 1): yield nx, nz, k
        yield from self.jumps.get(a, ())

    def reach(self, starts):
        seen = set(starts)
        q = deque(seen)
        while q:
            for b in self.go(q.popleft()):
                if b not in seen: seen.add(b); q.append(b)
        return seen

    def back(self, seen, starts):
        """Of the places reached, those one can also come back from."""
        into = {}
        for a in seen:
            for b in self.go(a): into.setdefault(b, []).append(a)
        ok = set(s for s in starts if s in seen)
        q = deque(ok)
        while q:
            for a in into.get(q.popleft(), ()):
                if a not in ok: ok.add(a); q.append(a)
        return ok

    def all(self):
        return {(x, z, h) for x in range(self.n) for z in range(self.m) for h in self.stand[x][z]}


def groups(places):
    """Places that lie side by side at much the same height, as lists."""
    left, out = set(places), []
    while left:
        a = left.pop(); one = [a]; q = [a]
        while q:
            x, z, h = q.pop()
            for nx, nz in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
                for k in range(h - 5, h + 6):
                    if (nx, nz, k) in left:
                        left.discard((nx, nz, k)); one.append((nx, nz, k)); q.append((nx, nz, k))
        out.append(one)
    return out
