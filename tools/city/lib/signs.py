"""What is written in the towns, and whose word it is.

A player goes by the signs: one that says くすり over a shop of wirelesses is worse than none. So every place knows who is in it (`Place.trades`, a list of
`Tenant`), every sign is asked for by the trade and not by its block (`front`, `blade`), and the checker holds what is written (`says`) against who is there.
A new trade: a line in TRADES, its house in OF_HOUSE, its room in OF_ROOM or its place in OF_PLACE."""
import functools
from typing import NamedTuple

from . import blocks as B

STREET = "blade_sign_trade[of=street]"          # the shopkeepers of the street, whichever it is: a plate that is true before any house


def _of(trade): return f"blade_sign_trade[of={trade}]"
def _board(house): return f"name_board[of={house}]"


# trade: the board over its door, the blade that stands out from its wall; None where there is none
TRADES = {
    "izakaya": ("shop_sign_izakaya", "blade_sign_izakaya"), "ramen": ("shop_sign_ramen", _of("ramen")), "cafe": ("shop_sign_cafe", _of("cafe")),
    "snack": (None, "blade_sign_snack"), "bar": (None, _of("bar")),
    "liquor": ("shop_sign_liquor", _of("liquor")), "tobacco": (_board("tobacco"), _of("tobacco")), "sweets": (_board("sweets"), _of("sweets")),
    "greengrocer": ("shop_sign_greengrocer", _of("greengrocer")), "butcher": ("shop_sign_butcher", _of("butcher")), "market": (_board("market"), None), "conbini": ("shop_sign_conbini", None),
    "clothes": ("shop_sign_clothes", _of("clothes")), "books": ("shop_sign_books", "blade_sign_books"), "electric": ("shop_sign_electric", _of("electric")), "ironmonger": ("shop_sign_ironmonger", _of("ironmonger")),
    "pharmacy": ("shop_sign_pharmacy", "blade_sign_pharmacy"), "dentist": (None, "blade_sign_clinic"), "doctor": (None, _of("doctor")),
    "cleaning": ("shop_sign_cleaning", "blade_sign_cleaning"), "barber": ("shop_sign_barber", _of("barber")), "bath": ("shop_sign_bath", None),
    "hotel": (None, "blade_sign_hotel"), "business_hotel": (None, _of("business_hotel")), "pachinko": (None, "blade_sign_pachinko"),
    "gas": ("shop_sign_gas", None), "garage": (_board("garage"), None), "parking": (None, _of("parking")),
    "office": (None, _of("office")), "cram_school": (None, _of("school")), "to_let": (None, _of("to_let")),
    "post": (_board("post"), None), "town_hall": (_board("town_hall"), None), "school": (_board("school"), None), "bank": (_board("bank"), None), "koban": ("koban_sign", None),
    "timber": (_board("timber"), None), "bus": (_board("bus"), None), "freight": (_board("freight"), None), "army": ("checkpoint_sign", None),
}
DRINKS, EATS = {"izakaya", "snack", "bar"}, {"izakaya", "ramen", "cafe"}
SELLS = {"liquor", "tobacco", "sweets", "greengrocer", "butcher", "market", "conbini", "clothes", "books", "electric", "ironmonger", "pharmacy"}
SHOPS = DRINKS | EATS | SELLS | {"cleaning", "barber", "bath", "hotel", "business_hotel", "pachinko", "gas"}
PUBLIC = {"post", "town_hall", "school", "bank", "koban", "doctor", "timber", "bus", "freight", "garage"}
# what a state says beside the signs themselves: the trades it is true of
SAYS = {
    "standing_board": {"0": EATS, "2": SHOPS}, "lantern_red": {"0": DRINKS, "2": {"ramen"}}, "noren": {"0": {"izakaya", "ramen"}, "2": {"bath"}, "3": {"bath"}},
    "nobori": {"0": SHOPS, "1": SELLS, "2": {"ramen"}},
    "barber_pole": {"barber"}, "price_sign": {"gas"}, "mall_neon_sign": {"cafe"}, "mall_wayfinding_sign": set(),
}
_ASKED = {"standing_board": "text", "lantern_red": "text", "noren": "text", "nobori": "text"}


def front(trade): return TRADES[trade][0]
def blade(trade): return TRADES[trade][1] if trade in TRADES else None
def lantern(trade): return f"lantern_red[text={0 if trade in DRINKS else 2 if trade == 'ramen' else 1}]"
def curtain(trade): return f"noren[text={0 if trade in ('izakaya', 'ramen') else 1}]"


@functools.lru_cache(None)
def _names(): return {(B.short(s), B.split(s)[1].get("of")): t for t, two in TRADES.items() for s in two if s}


@functools.lru_cache(None)
def named(state):
    """The trade whose name a sign is; None for all else, and for the plate of the street."""
    name, p = B.short(state), B.split(state)[1]
    return _names().get((name, p.get("of")))


@functools.lru_cache(None)
def says(state):
    """The trades of which it is true what a block says, None if it says nothing of any."""
    if trade := named(state): return frozenset({trade})
    name, p = B.short(state), B.split(state)[1]
    got = SAYS.get(name)
    if name in _ASKED: got = got.get(p.get(_ASKED[name], "0"))
    return None if got is None else frozenset(got)


# ---- who is where ------------------------------------------------------------------------------------------------------------------------------------
class Tenant(NamedTuple):
    """Who has which part of a place: its columns, its storeys, how deep it reaches from the back of the lot."""
    trade: str
    x0: int
    x1: int
    y0: int = 1
    y1: int = 99
    z0: int = 0
    z1: int = 99

    def has(self, x, z): return self.x0 <= x <= self.x1 and self.z0 <= z <= self.z1


# the houses of kits/shops.py by their names: who is on which storey. Upstairs of all others lived the family
OF_HOUSE = {
    "cafe": {0: "cafe"}, "tobacco": {0: "tobacco"}, "drinks": {0: "izakaya", 1: "snack"}, "ramen": {0: "ramen"}, "books": {0: "books"}, "snacks": {0: "snack", 1: "snack", 2: "bar"},
    "barber": {0: "barber"}, "mansion": {0: "clothes"}, "inn": {0: "hotel"}, "butcher": {0: "butcher"}, "broken": {1: "cram_school"}, "sweets": {0: "sweets"}, "liquor": {0: "liquor"},
    "chemist": {0: "pharmacy", 1: "dentist"}, "greengrocer": {0: "greengrocer"}, "ironmonger": {0: "ironmonger"}, "electrician": {0: "electric"},
}
# the rooms of kits/offices.py
OF_ROOM = {"islands": "office", "booths": "office", "meeting": "office", "archive": "office", "head": "office", "seminar": "cram_school", "dentist": "dentist", "snack": "snack", "stripped": "to_let"}
# places that are one thing from end to end, by the beginning of their names
OF_PLACE = {
    "shops_market": "market", "shops_konbini": "conbini", "shops_petrol": "gas", "shops_pachinko": "pachinko", "shops_clinic": "doctor", "homes_bath": "bath",
    "offices_post": "post", "offices_townhall": "town_hall", "offices_school": "school", "offices_bank": "bank", "offices_koban": "koban", "offices_hotel": "business_hotel", "offices_carpark": "parking",
    "offices_curtain": "office", "outskirts_petrol": "gas", "outskirts_timber": "timber", "outskirts_depot": "bus", "outskirts_warehouse": "freight", "outskirts_deck": "parking",
    "outskirts_camp": "army", "outskirts_checkpoint": "army",
}


def tenants(h, x0, x1, z0=0, z1=99):
    """Those of a house of kits/shops.py that stands on these columns, or of any canvas with `trades` and `floors` like one."""
    return [Tenant(t, x0, x1, h.floors[k] + 1, h.floors[k + 1], z0, z1) for k, t in sorted(h.trades.items())]


def upstairs(rooms, x0, x1, high=6, first=1):
    """Those of an office house: `rooms` are the names of its rooms from the storey `first` up. A trade is there once, on its lowest storey."""
    got = {}
    for k, room in enumerate(rooms, first):
        if t := OF_ROOM.get(room): got.setdefault(t, Tenant(t, x0, x1, high * k + 1, high * (k + 1)))
    return list(got.values())


def of(p):
    """Everyone in a place."""
    return p.trades or [Tenant(t, 0, p.w - 1) for name, t in OF_PLACE.items() if p.id.startswith(name)]


def untrue(cells, here):
    """The words among some cells that are true of nobody there: (cell, block, the trades it speaks of). `here(x, z)` gives the trades at a spot."""
    for (x, y, z), l in sorted(cells.items()):
        for _, s in l.options:
            if (of_ := says(s)) is not None and B.split(s)[1].get("part", "0") == "0" and not of_ & here(x, z): yield (x, y, z), B.short(s), of_
