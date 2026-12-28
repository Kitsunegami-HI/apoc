import random
from collections import defaultdict
from math import ceil, cos, floor, hypot, pi, sin, sqrt

mesh = defaultdict(list)
blocks = {}
R = random.Random(187)


def origin(x=0, z=0, k=0):
    global cx, cz, turn
    cx, cz, turn = x, z, k


origin()


def vec(v):
    x, y, z = v
    return [(x, z, -x, -z)[turn], y, (z, -x, -z, x)[turn]]


def pos(v):
    x, y, z = vec(v)
    return [round(x + cx, 5), round(y, 5), round(z + cz, 5)]


def blk(x, y, z, n):
    i, j, k = pos((x + 0.5, y + 0.5, z + 0.5))
    blocks[floor(i), floor(j), floor(k)] = n if ":" in n else "apoc_facility:" + n


def plus(p, v):
    return tuple(a + b for a, b in zip(p, v))


def neg(v):
    return tuple(-a for a in v)


def quad(t, p, u, v, stretch=1):
    l = min(0.9999, hypot(*u) / 16 / stretch)
    h = min(0.9999, hypot(*v) / 16 / stretch)
    a = R.randrange(max(1, int(16 - 16 * l))) / 16
    b = R.randrange(max(1, int(16 - 16 * h))) / 16
    mesh[t].append(
        {
            "p": pos(p),
            "u": [round(x, 5) for x in vec(u)],
            "v": [round(x, 5) for x in vec(v)],
            "uv": [round(k, 6) for k in (a, b, a + l, b + h)],
        }
    )


def cuboid(t, p, u, v, d):
    # top left front corner; depth points away
    pu, pv, pd = plus(p, u), plus(p, v), plus(p, d)
    quad(t, p, u, v)
    quad(t, plus(pu, d), neg(u), v)
    quad(t, pd, u, neg(d))
    quad(t, pv, u, d)
    quad(t, pu, d, v)
    quad(t, pd, neg(d), v)


def box(t, x, y, z, X, Y, Z):
    assert X > x and Y > y and Z > z, (t, x, y, z, X, Y, Z)
    cuboid(t, (x, Y, Z), (X - x, 0, 0), (0, y - Y, 0), (0, 0, z - Z))


def bar(t, x, y, X, Y, z, th=0.19, dep=0.14):
    dx, dy = X - x, Y - y
    L = hypot(dx, dy)
    vx, vy = dy / L * th, -dx / L * th
    cuboid(t, (x - vx / 2, y - vy / 2, z), (dx, dy, 0), (vx, vy, 0), (0, 0, -dep))


def lean(t, x, X, y, z, Y, Z, h):
    L = hypot(Y - y, Z - z)
    cuboid(t, (x, y, z), (X - x, 0, 0), (0, Y - y, Z - z), (0, (z - Z) * h / L, (Y - y) * h / L))


def rod(t, x, z, y, Y, r):
    box(t, x - r, y, z - r, x + r, Y, z + r)


def lamp(x, y, z):
    blk(x, y, z, "minecraft:lantern[hanging=true]")


def tree(x, z, h, r):
    for i in range(1, h + 1):
        blk(x, i, z, "town_trunk[axis=y]")
    for u in range(-r, r + 1):
        for v in range(-r, r + 1):
            for j in range(-r + 1, r + 2):
                if u * u + v * v + (j - 0.4) ** 2 < R.uniform(0.86, 1.12) * r * r:
                    blk(x + u, h + j, z + v, "town_leaves")


def flowerbox(x, y, z, width=1.7):
    box("chestnut", x - width / 2, y, z, x + width / 2, y + 0.35, z + 0.46)
    for d in (0.04, 0.28):
        box("trim", x - width / 2 - 0.04, y + d, z - 0.03, x + width / 2 + 0.04, y + d + 0.067, z + 0.5)
    for i in range(int(5 * width)):
        a = R.uniform(-width / 2 + 0.08, width / 2 - 0.08) + x
        h = y + R.uniform(0.44, 0.76)
        box("leaf", a - 0.095, y + 0.33, z + 0.14, a + 0.09, h, z + 0.38)
        if i % 3:
            box(R.choice(["bloom", "wheat", "linen"]), a - 0.075, h - 0.02, z + 0.25, a + 0.08, h + 0.11, z + 0.39)


def window(x, y, z, col, shutter=True, wid=1.48, h=1.9, flowers=False):
    x0 = x - wid / 2
    x1 = x + wid / 2
    pane = R.choice(["glass", "warm", "amber", "glass"])
    box("shade", x0 - 0.09, y - 0.1, z, x1 + 0.09, y + h + 0.1, z + 0.08)
    box(pane, x0, y, z + 0.08, x1, y + h, z + 0.11)
    for u in [x0, x, x1]:
        a = 0.072 if u != x else 0.038
        box("beam", u - a, y, z + 0.09, u + a, y + h, z + 0.21)
    for v in [y, y + h * 0.68, y + h]:
        box("oak", x0 - 0.09, v - 0.049, z + 0.12, x1 + 0.09, v + 0.05, z + 0.235)
    box("trim", x0 - 0.16, y - 0.15, z + 0.04, x1 + 0.16, y, z + 0.36)
    box("beam", x0 - 0.16, y + h + 0.04, z + 0.02, x1 + 0.16, y + h + 0.19, z + 0.275)
    if shutter:
        for s in (-1, 1):
            a = x + s * (wid / 2 + 0.34)
            for d in (-0.14, 0, 0.14):
                box(col, a + d - 0.066, y, z + 0.02, a + d + 0.065, y + h, z + 0.115)
            for v in [0.19, h - 0.21]:
                box("iron", a - 0.23, y + v, z + 0.116, a + 0.23, y + v + 0.065, z + 0.16)
    if flowers:
        flowerbox(x, y - 0.27, z + 0.21, wid + 0.17)


def door(x, z, col):
    box("stone", x - 1.1, 1, z, x + 1.1, 3.48, z + 0.17)
    box("oak", x - 0.82, 1, z + 0.17, x + 0.82, 3.52, z + 0.2)
    for i in range(9):
        u = (i - 4) * 0.17
        box(col, x + u - 0.08, 1.05, z + 0.2, x + u + 0.08, 3.32 + sqrt(0.61 - u * u), z + 0.25)
    for u in (x - 0.87, x + 0.87):
        box("beam", u - 0.11, 1, z + 0.1, u + 0.11, 3.35, z + 0.35)
    for i in range(11):
        a, b = i * pi / 11, (i + 1) * pi / 11
        bar(
            "curb" if i != 5 else "linen",
            x + cos(a),
            3.32 + sin(a),
            x + cos(b),
            3.32 + sin(b),
            z + 0.32,
            0.29 if i != 5 else 0.42,
            0.33,
        )
    for y in (1.42, 2.96):
        box("iron", x - 0.78, y, z + 0.25, x + 0.18, y + 0.095, z + 0.31)
        box("brass", x + 0.1, y - 0.04, z + 0.31, x + 0.23, y + 0.14, z + 0.34)
    box("brass", x + 0.5, 2.01, z + 0.25, x + 0.64, 2.17, z + 0.44)
    box("curb", x - 1.1, 1, z, x + 1.1, 1.14, z + 0.64)


def sign(x, y, z, col, kind):
    box("iron", x - 0.1, y, z, x + 0.1, y + 0.13, z + 2.12)
    for v in (0.54, 1.74):
        rod("iron", x, z + v, y - 0.49, y, 0.04)
    box("beam", x - 0.14, y - 1.83, z + 0.36, x + 0.14, y - 0.42, z + 1.94)
    for s in (-1, 1):
        X = x + s * 0.155
        box(col, X - 0.02, y - 1.71, z + 0.47, X + 0.02, y - 0.53, z + 1.83)
        X += s * 0.04
        pattern = {
            "herb": ["   **", "** * ", " **  ", "  *  ", "  *  "],
            "inn": ["***  ", " *** ", " *** ", "  *  ", " *** "],
            "bread": ["   **", "  * *", " * * ", "* *  ", "**   "],
            "weave": [" * * ", "*****", " *** ", "*****", " * * "],
        }[kind]
        for i, line in enumerate(pattern):
            for k, p in enumerate(line):
                if p == "*":
                    box(
                        "linen",
                        X - 0.024,
                        y - 0.83 - i * 0.176,
                        z + 0.7 + k * 0.18,
                        X + 0.024,
                        y - 0.65 - i * 0.176,
                        z + 0.88 + k * 0.18,
                    )
    for v in (y - 0.53, y - 1.79):
        box("brass", x - 0.173, v, z + 0.35, x + 0.173, v + 0.057, z + 1.95)


def stall(x, z, col, kind):
    for j in range(10):
        left = x - 2 + j * 0.4
        c = col if j % 2 == 0 else "linen"
        lean(c, left, left + 0.4, 4.82, z + 0.05, 4.1, z + 1.71, 0.054)
        box(c, left, 3.88 + 0.025 * (j % 2), z + 1.67, left + 0.4, 4.12, z + 1.73)
        box(c, left + 0.05, 3.795, z + 1.68, left + 0.35, 3.9, z + 1.735)
    for u in (x - 1.9, x + 1.9):
        rod("oak", u, z + 1.57, 1, 4.14, 0.07)
    box("beam", x - 2, 3.99, z + 1.5, x + 2, 4.11, z + 1.63)
    box("oak", x - 1.79, 1, z + 0.21, x + 1.79, 1.96, z + 1.32)
    for y in (1.14, 1.87):
        box("trim", x - 1.85, y, z + 0.21, x + 1.85, y + 0.11, z + 1.36)
    box("honey", x - 1.9, 1.98, z + 0.16, x + 1.9, 2.1, z + 1.4)
    for i in range(7):
        a = x + (i - 3) * 0.47
        if kind == "herb":
            h = R.uniform(2.36, 2.68)
            r = 0.138
            box(R.choice(["bottle", "green", "plum", "blue"]), a - r, 2.1, z + 0.68, a + r, h, z + 0.98)
            rod("mint", a, z + 0.83, h, h + 0.11, 0.074)
            rod("honey", a, z + 0.83, h + 0.11, h + 0.18, 0.08)
            box("linen", a - 0.085, 2.177, z + 0.981, a + 0.084, 2.276, z + 0.992)
            box("mint", a - 0.11, 2.17, z + 0.987, a - 0.083, h - 0.03, z + 0.994)
        elif kind == "bread":
            for v in (0.41, 0.96):
                box("trim", a - 0.186, 2.11, z + v, a + 0.19, 2.23, z + v + 0.38)
                box("wheat", a - 0.14, 2.23, z + v + 0.035, a + 0.14, 2.35, z + v + 0.31)
                for b in [-0.07, 0.045]:
                    box("linen", a + b, 2.35, z + v + 0.082, a + b + 0.031, 2.363, z + v + 0.25)
        else:
            box(
                R.choice(["honey", "blue", "sea", "red", "ochre"]),
                a - 0.2,
                2.1,
                z + 0.48,
                a + 0.2,
                R.uniform(2.32, 2.54),
                z + 1.14,
            )


def roof(x, z, W, D, y, t, pitch=1.04):
    # paired pitched roofs, thin overlapping courses, carved barge boards
    m = x + W / 2
    H = y + W / 2 * pitch
    for s in (-1, 1):
        a = m + s * (W / 2 + 0.46)
        b = y - 0.46 * pitch
        for k in range(ceil(W / 2) + 1):
            lo = min(k, W / 2 + 0.46)
            hi = min(k + 1, W / 2 + 0.46)
            if hi <= lo:
                continue
            l = m + s * lo
            r = m + s * hi
            bar(t, l, H - lo * pitch, r, H - hi * pitch, z + 0.96, 0.29, D + 1.73)
            bar("trim", l, H - lo * pitch - 0.2, r, H - hi * pitch - 0.2, z + 1.02, 0.25, 0.25)
            bar("beam", l, H - lo * pitch - 0.39, r, H - hi * pitch - 0.39, z + 0.97, 0.15, 0.22)
        box("beam", a - 0.13, b - 0.32, z - D - 0.69, a + 0.13, b - 0.01, z + 1.06)
    box(t, m - 0.21, H - 0.04, z - D - 0.88, m + 0.21, H + 0.29, z + 1.14)
    box("oak", m - 0.126, H - 0.47, z + 0.94, m + 0.126, H + 0.61, z + 1.24)
    box("brass", m - 0.1, H + 0.6, z + 0.98, m + 0.10, H + 0.84, z + 1.21)


def bal(W, y):
    box("beam", 0.48, y - 0.24, 0.5, W - 0.48, y, 1.82)
    box("trim", 0.39, y - 0.04, 0.47, W - 0.39, y + 0.07, 1.87)
    for v in [y + 0.18, y + 1.11]:
        box("oak", 0.41, v, 1.68, W - 0.41, v + 0.11, 1.82)
        for i in (0.47, W - 0.47):
            box("beam", i - 0.065, v, 0.5, i + 0.065, v + 0.11, 1.71)
    for i in range((W - 1) * 4 + 1):
        x = 0.5 + i * 0.25
        rod("beam", x, 1.756, y, y + 1.14, 0.044)
        if i % 8 == 0:
            rod("oak", x, 1.75, y - 0.15, y + 1.29, 0.099)
            rod("brass", x, 1.75, y + 1.26, y + 1.34, 0.116)
            lean("beam", x - 0.1, x + 0.1, y - 1.1, 0.19, y - 0.23, 1.54, 0.14)
    for x in [1.75, W - 1.75]:
        flowerbox(x, y + 0.78, 1.77, 1.76)


def ring(x, y, z, r, t="brass", d=0.065, num=16):
    for j in range(num):
        a = j * 2 * pi / num
        b = (j + 1) * 2 * pi / num
        bar(t, x + r * cos(a), y + r * sin(a), x + r * cos(b), y + r * sin(b), z, d, d)


def medallion(x, y, z, s):
    ring(x, y, z, s, "brass", 0.078)
    for k in range(8):
        a = pi * k / 4
        bar(
            "brass",
            x + 0.16 * cos(a),
            y + 0.16 * sin(a),
            x + s * (0.98 if k % 2 == 0 else 0.65) * cos(a),
            y + s * (0.98 if k % 2 == 0 else 0.65) * sin(a),
            z,
            0.067,
            0.056,
        )
    box("bottle", x - 0.12, y - 0.12, z - 0.04, x + 0.12, y + 0.12, z + 0.09)


def herbs(x, y, z):
    for i in range(5):
        u = x + i * 0.147
        h = R.uniform(0.3, 0.75)
        for j in range(3):
            v = R.uniform(-0.13, 0.13)
            box("leaf", u + v - 0.06, y + j * h / 3, z, u + v + 0.06, y + (j + 1) * h / 3 + 0.04, z + 0.17)
        if i % 2 == 0:
            box("plum", u - 0.057, y + h - 0.13, z + 0.06, u + 0.057, y + h + 0.16, z + 0.19)


def vase(x, z):
    for r, y, h, t in [
        (0.24, 1, 0.16, "brick"),
        (0.32, 1.16, 0.27, "terra"),
        (0.27, 1.43, 0.13, "terra"),
        (0.31, 1.56, 0.09, "brick"),
    ]:
        rod(t, x, z, y, y + h, r)
    herbs(x - 0.31, 1.64, z - 0.12)


def lamp_post(x, z):
    rod("stone", x, z, 1, 1.4, 0.34)
    rod("beam", x, z, 1.38, 5.32, 0.144)
    for y in (1.41, 1.75, 4.63, 5.26):
        rod("brass", x, z, y, y + 0.1, 0.178)
    box("oak", x - 0.24, 4.98, z - 0.1, x + 1.37, 5.12, z + 0.1)
    bar("beam", x, 4.1, x + 0.79, 5, z + 0.046, 0.11, 0.13)
    rod("iron", x + 1, z, 4.72, 5, 0.045)
    lamp(floor(x) + 1, 4, floor(z))


def seat(x, z):
    for v in [-0.8, 0.8]:
        box("beam", x + v - 0.12, 1, z, x + v + 0.12, 1.51, z + 0.66)
    for k in range(3):
        box("trim", x - 1.15, 1.5, z + 0.24 * k, x + 1.15, 1.6, z + 0.24 * k + 0.216)


def civic():
    origin(35, 4.5, 3)
    # narrow bell house with a two-storey public hall
    box("stone", 0, 1, -8, 8, 17, 0)
    box("cream", -0.03, 6, -8.03, 8.03, 16.8, 0.03)
    for x in (0, 8):
        box("curb", x - 0.34, 1, -0.3, x + 0.34, 17, 0.3)
        box("curb", x - 0.5, 1, -0.45, x + 0.5, 2.4, 0.45)
    for y in [5.8, 11.1, 16.82]:
        box("curb", -0.54, y, -8.54, 8.54, y + 0.31, 0.51)
        box("beam", -0.53, y + 0.31, -8.53, 8.53, y + 0.46, 0.49)
    door(4, 0, "chestnut")
    for x in (1.45, 4, 6.55):
        window(x, 7.18, 0.036, "blue", False, 1.28, 2.8)
    for x in (1.46, 6.54):
        box("sea", x - 0.44, 2.78, 0.05, x + 0.44, 5.73, 0.21)
        box("brass", x - 0.49, 2.65, 0.045, x + 0.49, 2.8, 0.23)
        medallion(x, 4.33, 0.28, 0.34)
    # dial and orbiting sun hands
    for i in range(-15, 16):
        L = sqrt(2.24**2 - (i * 0.14) ** 2)
        box("shade", 4 - L, 14 + i * 0.14 - 0.072, 0.1, 4 + L, 14 + i * 0.14 + 0.072, 0.31)
    for r in (2.18, 1.86):
        ring(4, 14, 0.43, r, "brass", 0.095, 32)
    for i in range(12):
        u, v = cos(i * pi / 6), sin(i * pi / 6)
        bar("linen", 4 + u * 1.47, 14 + v * 1.47, 4 + u * 1.77, 14 + v * 1.77, 0.51, 0.109, 0.123)
    bar("wheat", 4, 14, 5.29, 14.84, 0.54, 0.089, 0.12)
    bar("wheat", 4, 14, 3.42, 14.8, 0.55, 0.142, 0.11)
    medallion(4, 14, 0.65, 0.4)
    for x in (0.17, 7.83):
        box("beam", x - 0.121, 6.22, 0.1, x + 0.121, 16.82, 0.405)
        for v in [6.5, 10.92, 11.58, 16.61]:
            rod("brass", x, 0.29, v, v + 0.105, 0.163)
    for i in range(4):
        m = 0.35 * i
        box("shale", m - 0.53, 17.29 + i * 0.35, -8.52 + m, 8.52 - m, 17.65 + i * 0.35, 0.53 - m)
    for x in (1.42, 6.58):
        for z in (-1.37, -6.63):
            rod("beam", x, z, 18.6, 22.8, 0.199)
    box("oak", 1, 22.21, -7, 7, 22.67, -1)
    for i in range(7):
        r = 1.08 - i * 0.095
        rod("brass", 4, -4, 19.13 + 0.33 * i, 19.49 + 0.33 * i, r)
    rod("beam", 4, -4, 21.3, 22.37, 0.128)
    rod("brass", 4, -4, 18.88, 19.18, 0.184)
    for i in range(16):
        r = 3.63 - i * 0.225
        rod("shale", 4, -4, 22.58 + i * 0.443, 23.05 + i * 0.443, r)
    rod("brass", 4, -4, 29.39, 31.08, 0.094)
    box("red", 4, 30.18, -4.05, 5.86, 30.95, -3.95)
    origin()


def well(x, z):
    origin(x, z, 0)
    for i in range(4):
        a = i * pi / 2
        u, v = sin(a), cos(a)
        for y, r, t, d in [(1, 1.41, "curb", 0.25), (1.22, 1.28, "stone", 0.67), (1.89, 1.39, "curb", 0.18)]:
            if i % 2:
                box(t, u * (r - 0.16) - 0.175, y, -r + 0.01, u * (r - 0.16) + 0.175, y + d, r - 0.01)
            else:
                box(t, -r, y + 0.01, v * (r - 0.16) - 0.175, r, y + d + 0.01, v * (r - 0.16) + 0.175)
    box("water", -1.06, 1.58, -1.06, 1.06, 1.6, 1.06)
    for side in (-1, 1):
        rod("oak", side * 1.33, 0, 1.01, 5, 0.133)
        for y in (2.12, 4.55):
            rod("brass", side * 1.33, 0, y, y + 0.12, 0.155)
        bar("trim", side * 1.31, 4.3, side * 0.33, 5.1, 0.1, 0.14, 0.17)
        bar("moss", side * 2, 4.38, 0, 6.04, 1.41, 0.25, 2.82)
        bar("oak", side * 2, 4.26, 0, 5.92, 1.46, 0.19, 0.16)
        bar("beam", side * 2, 4.24, 0, 5.91, -1.33, 0.13, 0.12)
    box("oak", -1.7, 3.54, -0.12, 1.68, 3.79, 0.12)
    for q in range(6):
        rod("honey", q * 0.088 - 0.31, 0, 3.48, 3.85, 0.082)
    rod("brass", 0, 0, 2.1, 3.51, 0.035)
    rod("oak", 0, 0, 1.97, 2.41, 0.24)
    for y in (1.99, 2.29):
        rod("iron", 0, 0, y, y + 0.067, 0.251)
    medallion(0, 4.97, 1.4, 0.39)
    bar("beam", -1.6, 4.47, 1.6, 4.47, 1.38, 0.16, 0.16)
    for zz in (-1.25, 1.25):
        for k in (-1, 1):
            box("beam", k * 1.28 - 0.07, 4.53, min(zz, 0) - 0.05, k * 1.28 + 0.07, 4.67, max(zz, 0) + 0.05)
    box("oak", -0.1, 5.01, -1.41, 0.1, 5.98, 1.39)
    origin()


def pennant(x, start, end, height):
    def sag(k):
        return height - 1.75 * (1 - (k * 2 - 1) ** 2)

    for k in range(28):
        y = sag(k / 28)
        Y = sag((k + 1) / 28)
        z = start + (end - start) * k / 28
        Z = start + (end - start) * (k + 1) / 28
        lean("beam", x - 0.026, x + 0.026, y, z, Y, Z, 0.037)
        if k % 2 and 2 < k < 26:
            for j in range(4):
                box(
                    ["sea", "red", "linen", "ochre"][(k // 2) % 4],
                    x - 0.03,
                    y - (j + 1) * 0.181,
                    z + j * 0.068,
                    x + 0.033,
                    y - j * 0.18 + 0.016,
                    Z - j * 0.068,
                )


def home(X, Z, k, W, D, h, t, c, col, kind="inn", market=False, tall=False):
    origin(X, Z, k)
    mid = W * 0.5
    # Foundation, main wall and jettied storey
    for x in range(W):
        for z in range(-D, 0):
            if x in (0, W - 1) or z in (-D, -1):
                for y in range(1, h):
                    blk(x, y, z, "town_plaster_white" if y > 1 else "town_block_wall")
    box("stone", -0.03, 1, -D - 0.02, W + 0.03, 2.16, 0.06)
    box(c, -0.04, 2.16, -D - 0.045, W + 0.04, h, 0.02)
    box(c, -0.18, 5.62, -D - 0.19, W + 0.18, h, 0.5)
    for y in [2.13, 5.25, 5.61, h - 0.18] + ([9.6] if tall else []):
        off = 0.6 if y >= 5.6 else 0.17
        box("beam", -0.27, y, -D - 0.26, W + 0.27, y + 0.235, off + 0.085)
        box("trim", -0.28, y + 0.235, -D - 0.27, W + 0.28, y + 0.301, off + 0.1)
    for x in [0, W, mid - 0.18]:
        box("beam", x - 0.15, 1, -0.16, x + 0.14, 5.5, 0.165)
        box("curb", x - 0.218, 1, -0.165, x + 0.21, 1.54, 0.225)
    for side in (0, W):
        for v in range(0, D + 1, 3):
            box("beam", side - 0.25, 1, -v - 0.13, side + 0.25, h, -v + 0.15)
        for u in range(1, D - 1, 3):
            for y in [2.4, 6.74, 10.48] if tall else [2.4, 6.74]:
                if y + 1.7 > h:
                    continue
                x = side + (0.195 if side else -0.195)
                box("beam", x - 0.022, y, -u - 1.3, x + 0.022, y + 1.8, -u)
                box("glass", x - 0.04, y + 0.12, -u - 1.16, x + 0.04, y + 1.66, -u - 0.14)
                box("oak", x - 0.065, y, -u - 0.7, x + 0.065, y + 1.8, -u - 0.6)
    for i in range(1, W, 2):
        box("oak", i - 0.1, 5.32, -0.1, i + 0.1, 5.6, 0.84)
        lean("beam", i - 0.08, i + 0.08, 4.93, 0.04, 5.39, 0.56, 0.13)
    door(1.83, 0, col if kind != "inn" else "chestnut")
    lamp(3, 4, 0)
    rod("iron", 3.5, 0.5, 4.72, 5, 0.041)
    box("iron", 3.4, 4.95, 0.01, 3.6, 5.04, 0.69)
    window(W * 0.69, 2.29, 0.021, col, False, 3.22, 1.95)
    if market:
        stall(W * 0.69, 0.02, col, kind)
    else:
        flowerbox(W * 0.69, 2.01, 0.16, 3.1)
    sign(0.54, 4.88, 0.13, col, kind)
    if tall:
        bal(W, 5.63)
    if market:
        vase(W - 0.27, 0.86)
        for u in (W * 0.69 - 1.81, W * 0.69 + 1.81):
            box("brass", u - 0.06, 2.08, 1.48, u + 0.06, 2.18, 1.69)
        for u in [1, 2]:
            box("brass", u + 0.14, 3.5, 0.28, u + 0.23, 3.57, 0.351)
    for i in range(5):
        v = 2.6 + 0.5 * i
        for u in [0, W]:
            rod("brass", u, 0.177, v, v + 0.067, 0.031)
    for y0 in [5.88, 9.88] if tall else [5.88]:
        H = h if y0 > 9 or not tall else 9.64
        count = 3 if W >= 9 else 2
        for i in range(count + 1):
            x = i * W / count
            box("beam", x - 0.108, y0, 0.45, x + 0.11, H, 0.656)
            if i < count:
                x += W / count / 2
                window(x, y0 + 0.88, 0.505, col, True, 1.34, 1.85, i % 2 == 0 and y0 < 9)
                for s in (-1, 1):
                    bar("oak", x + s * (W / count * 0.5 - 0.03), y0, x + s * 0.36, y0 + 0.78, 0.625, 0.139, 0.11)
        box("oak", -0.11, y0 + 0.71, 0.465, W + 0.11, y0 + 0.846, 0.68)
    pitch = 1.08 if W >= 9 else 1.16
    for i in range(W * 4):
        x = i * 0.25
        top = h + (mid - abs(x + 0.125 - mid)) * pitch
        box(c, x, h - 0.03, -D, x + 0.25, top, 0.5)
    for i in range(1, int(mid)):
        for x in [mid - i, mid + i]:
            if i == 1:
                continue
            box("beam", x - 0.082, h, 0.498, x + 0.082, h + (mid - i) * pitch, 0.632)
    if kind == "herb":
        for x in [1.68, 5, 8.32]:
            box("trim", x - 1.328, 9.29, 0.51, x + 1.328, 9.42, 0.69)
            for side in [-1, 1]:
                bar("beam", x + side * 1.31, 9.42, x + side * 0.4, 10.99, 0.603, 0.102, 0.09)
        medallion(mid, h + 1.32, 0.72, 0.87)
        for u in [mid - 1.29, mid + 1.29]:
            window(u, h + 0.57, 0.505, col, False, 0.55, 1.1)
    else:
        window(mid, h + 0.62, 0.505, col, False, 1.22, 1.44)
    for s in [-1, 1]:
        bar("beam", mid + s * (mid - 0.12), h, mid, h + mid * pitch - 0.16, 0.68, 0.22, 0.18)
        bar("oak", mid + s * (mid * 0.61), h, mid + s * 0.94, h + (mid * 0.61 - 0.94) * pitch, 0.655, 0.151, 0.13)
    box("beam", mid - 0.11, h + 2.2, 0.5, mid + 0.11, h + mid * pitch, 0.66)
    box("beam", mid - 1.99, h + 2.32, 0.5, mid + 1.99, h + 2.52, 0.67)
    roof(0, 0, W, D, h, t, pitch)
    ch = mid + W * 0.26
    box("brick", ch - 0.54, h, -D * 0.69, ch + 0.54, h + mid * pitch + 0.29, -D * 0.69 + 1.06)
    box(
        "curb",
        ch - 0.64,
        h + mid * pitch + 0.14,
        -D * 0.69 - 0.1,
        ch + 0.64,
        h + mid * pitch + 0.46,
        -D * 0.69 + 1.17,
    )
    origin()
