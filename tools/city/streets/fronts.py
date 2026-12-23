"""What houses hang out over the pavement: tin roofs, blade signs, a gallery. The engine picks one for a building and sets it along
every street the building stands on, three deep from the wall (y 1 here is one over the ground).

It makes a street narrow without taking its ground: nothing hangs lower than y 4 over the wall's own row, for a door may be anywhere,
and the pole's place (z 15) and the lamp's (z 6, two out) stay free. The wall is at x 0 and one looks east from it."""
from lib.canvas import E, N, S, W, Canvas

FRONTS = []


def front(weight=1, towns=("shops", "centre", "homes")):
    def take(f):
        FRONTS.append((f.__name__, weight, towns, f)); return f
    return take


def fronts():
    """[(weight, kinds of town, Canvas)]"""
    out = []
    for name, weight, towns, f in FRONTS:
        c = Canvas(4, 16, name)
        c.id = f"front/{name}"
        f(c)
        out.append((weight, towns, c))
    return out


def tin(c, z0, z1, y, deep, gone=(), tile="roof_tin_red"):
    """A roof of sheets on the wall: high at the wall, half a block lower at its edge; `gone` are rows that have come off."""
    for z in range(z0, z1 + 1):
        for x in range(deep):
            if z in gone or (z + 1 in gone or z - 1 in gone) and x == deep - 1 or x == 2 and z == 6: continue
            c.put(x, y, z, f"{tile}_slab[type={'top' if x < deep - 1 else 'bottom'}]")


@front(3, ("shops", "centre"))
def arcade(c):
    """The roof of a shopping street, six up: it hides the upper storeys and keeps the pavement in shade. Signs hang under it."""
    tin(c, 0, 14, 6, 3, gone=(9, 10))
    c.big(1, 3, 2, "blade_sign_snack", E); c.big(1, 3, 13, "blade_sign_hotel", E)
    c.put(1, 5, 5, "lantern_red[facing=east]"); c.put(1, 5, 7, "lantern_red[facing=east]")


@front(2, ("shops", "centre"))
def blade_signs(c):
    c.big(0, 6, 2, "blade_sign_clinic", E); c.big(0, 7, 8, "blade_sign_snack", E); c.big(0, 5, 13, "blade_sign_pachinko", E)
    tin(c, 4, 7, 6, 2)


@front(2)
def eaves(c):
    tin(c, 1, 14, 6, 2, gone=(5, 12), tile="roof_tile_grey")


@front(2)
def gallery(c):
    """A steel gallery someone built along the upper floor, the washing still out."""
    for z in range(2, 14):
        for x in (0, 1): c.put(x, 6, z, "metal_catwalk")
        if z != 8: c.put(1, 7, z, "balcony_railing[facing=east]")
    c.put(0, 7, 4, "laundry_rack[facing=east]"); c.put(0, 7, 10, "ac_outdoor_unit[facing=east]"); c.put(0, 7, 12, "planter[facing=east]")


@front(1)
def scaffold(c):
    """Work that was never finished: a scaffold before the wall, one passes under and behind it."""
    for z in (3, 7, 11):
        c.fill(1, 1, z, 1, 11, z, "steel_scaffolding")
    for y in (5, 9):
        for z in range(3, 12):
            for x in (0, 1):
                if (x, y, z) not in c.cells and not (y == 9 and z > 8): c.put(x, y, z, "metal_catwalk")
