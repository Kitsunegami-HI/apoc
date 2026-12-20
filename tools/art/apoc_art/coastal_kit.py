"""apoc-facility Phase-4 art generator:
  1. Non-military architectural indestructible vault suite (5 blocks: panoramic security glass, wall, panel, floor, ceiling)
  2. Cross-facility industrial / port passes (3 items: blue worker card, purple customs card, gold master card)
  3. Coastal, port, fishing-village & reusable factory kit (36 blocks, incl. forklift_wreck & fishing_skiff_wreck)
"""
from __future__ import annotations

import math
from pathlib import Path

from . import palette as P
from .blocks import bevel, metal, rivet
from .commercial_kit import (
    GOSHAN_RED,
    IDEA_BLUE,
    IDEA_YELLOW,
    OLI_GREEN,
    SAFETY_ORANGE,
    _draw_cladding,
)
from .facility import (
    BLK,
    CONCRETE,
    HAZARD,
    ITM,
    LED_GREEN,
    LED_RED,
    asset_writers,
    block_model,
    box_el,
    full_cube_el,
    horizontal_y,
    item_block,
    item_generated,
    ramp_at,
    soft_stone,
    soft_weather,
)
from .medical_facility_kit import (
    BRUSHED_ALU,
    GALV_STEEL,
    _export_slab,
    _export_stairs,
)
from .palette import ramp
from .px import Canvas, h01, mix
from .vehicle import Atlas, Box, export_vehicle

SLATE_ARCH = ramp('slate_arch', '#232830', '#323942', '#444c57', '#586270', '#707b8a', '#8c97a6')
PANEL_WARM = ramp('panel_warm', '#9b968d', '#b5b0a6', '#ccc8be', '#dedad2', '#eeebe4', '#f8f6f2')
CARD_PURPLE = ramp('card_purple', '#260d40', '#3c1566', '#56208f', '#7430bd', '#9452d9', '#b885ed', '#dfc4fa')
CARD_GOLD = ramp('card_gold', '#4d3206', '#78500b', '#a87212', '#d69920', '#f0bf3c', '#fae078', '#fff3b8')
CARD_BLUE_IND = ramp('card_blue_ind', '#0c2440', '#143c6b', '#1e589c', '#2b77cc', '#4e9af0', '#84bef7', '#bddcfc')
PIER_WOOD = ramp('pier_wood', '#2e241b', '#403226', '#544233', '#695441', '#806852', '#997f66')
PILING_WOOD = ramp('piling_wood', '#211a14', '#30261d', '#403328', '#524234', '#665343')
ROPE_TAN = ramp('rope_tan', '#5e4b2c', '#7a633b', '#997e4d', '#b89a64', '#d4b883')
NET_GREEN = ramp('net_green', '#183324', '#234a34', '#306346', '#407d5a', '#599973')
RUST_CONT = ramp('rust_cont', '#471513', '#661f1c', '#872b27', '#a83c36', '#c75750')
SKIFF_BLUE = ramp('skiff_blue', '#1e394a', '#2b5066', '#3a6a85', '#4f86a3', '#6fa4bf')
SEC_GLASS_FILL = (118, 178, 206, 98)
SEC_GLASS_EDGE = (182, 224, 240, 210)
SEC_GLASS_FRAME = (74, 86, 98, 255)


def _draw_corrugated(r, seed: str, rust: bool = True) -> Canvas:
    """Deep vertical corrugated shipping-container steel with corner castings & subtle sea-salt weathering."""
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            rib = x % 4
            t = 1.6 if rib == 0 else (3.9 if rib == 1 else (3.1 if rib == 2 else 2.2))
            t += (h01(seed, x, y) - 0.5) * 0.35
            c.put(x, y, ramp_at(r, t))
    # Top and bottom steel rails
    c.hline(0, 15, 0, r[1])
    c.hline(0, 15, 1, r[2])
    c.hline(0, 15, 14, r[1])
    c.hline(0, 15, 15, r[0])
    # Corner twist-lock castings
    for cx in (0, 15):
        for cy in (0, 15):
            c.put(cx, cy, P.IRON[2])
    if rust:
        soft_weather(c, 0, 12, 15, 15, RUST_CONT[1], 0.14, 0.25, seed + '-r', from_top=False)
    return c


def _draw_keycard_badge(r, stripe_col, seed: str) -> Canvas:
    """Industrial RFID lanyard badge icon clearly distinct from military solid keycards."""
    c = Canvas(16, 16)
    # Dark lanyard loop peeking from top
    c.vline(6, 0, 2, P.CHARCOAL[1])
    c.vline(9, 0, 2, P.CHARCOAL[1])
    c.hline(6, 9, 0, P.CHARCOAL[2])
    # Card shell (vertical badge 3..12 x 2..14)
    c.rect(3, 2, 12, 14, r[2])
    bevel(c, r, 3, 2, 12, 14, 5, 1)
    # Slot punch hole
    c.hline(6, 9, 3, (0, 0, 0, 0))
    # High-visibility industrial header bar
    c.hline(4, 11, 5, stripe_col)
    c.hline(4, 11, 6, mix(stripe_col, r[5], 0.35))
    # White RFID chip & ID strip
    c.rect(5, 8, 7, 10, CARD_GOLD[6] if r is CARD_GOLD else (235, 240, 245, 255))
    c.hline(9, 10, 8, r[5])
    c.hline(9, 10, 10, r[5])
    c.hline(4, 11, 12, r[1])
    # Subtle sheen pixel
    c.put(4, 3, r[6])
    return c


def _draw_port_sign(sym: str) -> Canvas:
    c = Canvas(16, 16)
    bg_map = {
        'anchor': IDEA_BLUE[1],
        'customs': CARD_PURPLE[1],
        'crane': P.CHARCOAL[1],
        'cargo': RUST_CONT[1],
        'hazard': HAZARD[1],
        'pier': SKIFF_BLUE[1],
    }
    border_map = {
        'anchor': CARD_BLUE_IND,
        'customs': CARD_PURPLE,
        'crane': SAFETY_ORANGE,
        'cargo': IDEA_YELLOW,
        'hazard': HAZARD,
        'pier': PANEL_WARM,
    }
    c.rect(0, 0, 15, 15, bg_map[sym])
    bevel(c, border_map[sym], 0, 0, 15, 15, 4, 1)
    fg = (242, 245, 248, 255)
    if sym == 'anchor':
        c.rect(7, 3, 8, 12, fg)
        c.hline(5, 10, 5, fg)
        c.hline(4, 11, 11, fg)
        c.put(4, 10, fg)
        c.put(11, 10, fg)
        c.put(7, 2, IDEA_YELLOW[4])
    elif sym == 'customs':
        # Shield / checkpoint emblem
        c.rect(5, 3, 10, 10, fg)
        c.rect(6, 4, 9, 9, CARD_PURPLE[2])
        c.hline(6, 9, 11, fg)
        c.hline(7, 8, 12, fg)
        c.put(7, 6, CARD_GOLD[4])
        c.put(8, 6, CARD_GOLD[4])
    elif sym == 'crane':
        # Gantry jib silhouette
        c.vline(4, 3, 12, SAFETY_ORANGE[4])
        c.hline(3, 12, 4, SAFETY_ORANGE[4])
        c.vline(10, 5, 8, fg)
        c.rect(9, 9, 11, 11, IDEA_YELLOW[4])
    elif sym == 'cargo':
        # Stacked shipping containers
        c.rect(3, 9, 7, 12, RUST_CONT[4])
        c.rect(8, 9, 12, 12, IDEA_BLUE[4])
        c.rect(5, 4, 10, 8, OLI_GREEN[4])
    elif sym == 'hazard':
        # Industrial warning triangle
        for row in range(9):
            y = 3 + row
            x0 = max(3, 7 - row // 2)
            x1 = min(12, 8 + row // 2)
            c.hline(x0, x1, y, IDEA_YELLOW[4])
        c.vline(7, 6, 8, P.CHARCOAL[0])
        c.vline(8, 6, 8, P.CHARCOAL[0])
        c.put(7, 10, P.CHARCOAL[0])
        c.put(8, 10, P.CHARCOAL[0])
    else:  # pier
        # Pier piling + wave line
        c.hline(3, 12, 5, PIER_WOOD[4])
        c.vline(4, 6, 9, PIER_WOOD[3])
        c.vline(11, 6, 9, PIER_WOOD[3])
        for x in range(2, 14):
            wy = 11 if (x % 4) < 2 else 12
            c.put(x, wy, CARD_BLUE_IND[5])
    return c


class _VehicleView:
    """Paints one side of a multi-cell vehicle in vehicle pixel coordinates (a, b)."""

    def __init__(self, w: int, h: int, col, row, fill=(0, 0, 0, 0)):
        self.c = Canvas(w, h, fill=fill)
        self.col, self.row = col, row

    def put(self, a: int, b: int, colour) -> None:
        self.c.put(self.col(a), self.row(b), colour)

    def rect(self, a0: int, a1: int, b0: int, b1: int, colour) -> None:
        for a in range(a0, a1 + 1):
            for b in range(b0, b1 + 1):
                self.put(a, b, colour)

    def hline(self, a0: int, a1: int, b: int, colour) -> None:
        self.rect(a0, a1, b, b, colour)

    def vline(self, a: int, b0: int, b1: int, colour) -> None:
        self.rect(a, a, b0, b1, colour)


def _draw_wheel_decal(size: int, rim_r: float, hub_r: float, hub_col) -> Canvas:
    c = Canvas(size, size)
    mid = (size - 1) * 0.5
    outer_r = size * 0.5 - 0.15
    for y in range(size):
        for x in range(size):
            r = math.hypot(x - mid, y - mid)
            if r <= outer_r:
                if r > rim_r:
                    tread = P.CHARCOAL[0] if (x + y) % 2 == 0 or r > outer_r - 1.0 else P.CHARCOAL[1]
                    c.put(x, y, tread)
                elif r > hub_r:
                    c.put(x, y, GALV_STEEL[4 if (x - mid) + (y - mid) < 0 else 2])
                else:
                    c.put(x, y, hub_col)
    # Four dark lug bolts around the center hub
    off = max(1, round(hub_r))
    ci, cj = round(mid), round(mid)
    for dx, dy in ((off, 0), (-off, 0), (0, off), (0, -off)):
        if 0 <= ci + dx < size and 0 <= cj + dy < size:
            c.put(ci + dx, cj + dy, P.CHARCOAL[1])
    return c


def _draw_painted_sheet(v: _VehicleView, a0: int, a1: int, b0: int, b1: int, r, seed: str, base: float = 3.2) -> None:
    for a in range(a0, a1 + 1):
        for b in range(b0, b1 + 1):
            n = (h01(seed, a, b) - 0.5) * 0.55
            t = base + n
            if b <= b0 + 2:
                t -= 0.45
            v.put(a, b, ramp_at(r, t))


def _export_forklift(write_tex, write_json) -> None:
    """2x2x3 (12-cell) weathered yellow industrial forklift wreck with mast hydraulics, ROPS cage & cab details."""
    W, H, L = 32, 32, 48

    def side(right: bool) -> Canvas:
        v = _VehicleView(L, H, (lambda z: L - 1 - z) if right else (lambda z: z), lambda y: H - 1 - y)
        seed = f'fk-s-{int(right)}'
        # Generous opaque coverage for chassis (z=20..37, y=3..9), cowl (z=20..25, y=9..14), hood (z=28..37, y=9..14), counterweight (z=37..47, y=3..17)
        _draw_painted_sheet(v, 19, 47, 2, 18, IDEA_YELLOW, seed, base=3.4)
        # Upper counterweight bevel & dark trim seam
        v.hline(36, 47, 16, IDEA_YELLOW[5])
        v.hline(36, 47, 17, IDEA_YELLOW[5])
        v.hline(20, 36, 9, IDEA_YELLOW[2])
        v.vline(36, 3, 17, IDEA_YELLOW[1])
        # Lower skirt hazard chevron stripe (y=3..4)
        for z in range(20, 47):
            v.put(z, 3, P.CHARCOAL[0] if ((z + 0) // 2) % 2 == 0 else IDEA_YELLOW[4])
            v.put(z, 4, P.CHARCOAL[0] if ((z + 1) // 2) % 2 == 0 else IDEA_YELLOW[4])
        # Side engine louver vents (z=29..35, y=10..12)
        for z in (29, 31, 33, 35):
            v.vline(z, 10, 12, P.CHARCOAL[1])
            v.vline(z + 1, 10, 12, IDEA_YELLOW[2])
        # Anti-slip footstep plate cutout & wheel-arch shadow
        v.rect(25, 28, 7, 9, P.CHARCOAL[1])
        v.rect(20, 30, 3, 6, P.CHARCOAL[1])
        v.rect(38, 45, 3, 6, P.CHARCOAL[1])
        # Side reflector & subtle rust grime
        v.rect(44, 45, 11, 12, GOSHAN_RED[4])
        v.rect(21, 22, 12, 13, SAFETY_ORANGE[4])
        soft_weather(v.c, 0, H - 10, L - 1, H - 2, P.RUST[2], 0.14, 0.25, seed + '-w', from_top=False)
        return v.c

    def front() -> Canvas:
        v = _VehicleView(W, H, lambda x: W - 1 - x, lambda y: H - 1 - y)
        _draw_painted_sheet(v, 3, 29, 2, 18, IDEA_YELLOW, 'fk-f', base=3.4)
        v.hline(4, 28, 13, IDEA_YELLOW[5])
        v.rect(7, 24, 9, 12, P.CHARCOAL[1])
        v.hline(8, 23, 10, P.CHARCOAL[3])
        for x in range(4, 28):
            v.put(x, 3, P.CHARCOAL[0] if (x // 2) % 2 == 0 else IDEA_YELLOW[4])
            v.put(x, 4, P.CHARCOAL[0] if ((x + 1) // 2) % 2 == 0 else IDEA_YELLOW[4])
        return v.c

    def back() -> Canvas:
        v = _VehicleView(W, H, lambda x: x, lambda y: H - 1 - y)
        _draw_painted_sheet(v, 3, 29, 2, 18, IDEA_YELLOW, 'fk-b', base=3.3)
        # Beveled counterweight face + recessed radiator grille
        v.hline(5, 26, 16, IDEA_YELLOW[5])
        v.hline(5, 26, 15, IDEA_YELLOW[4])
        v.rect(9, 22, 8, 13, P.CHARCOAL[0])
        for ry in (9, 11, 13):
            v.hline(10, 21, ry, P.CHARCOAL[2])
        # Tail / reverse / amber indicator clusters
        for x0 in (5, 23):
            v.rect(x0, x0 + 3, 12, 14, P.CHARCOAL[1])
            v.rect(x0, x0 + 1, 13, 13, GOSHAN_RED[4])
            v.put(x0 + 2, 13, SAFETY_ORANGE[4])
            v.put(x0 + 3, 13, (240, 242, 245, 255))
        # Tow pin recess & hazard rear bumper chevron
        v.rect(14, 17, 5, 7, P.CHARCOAL[0])
        for x in range(4, 28):
            v.put(x, 3, P.CHARCOAL[0] if (x // 2) % 2 == 0 else IDEA_YELLOW[4])
            v.put(x, 4, P.CHARCOAL[0] if ((x + 1) // 2) % 2 == 0 else IDEA_YELLOW[4])
        soft_weather(v.c, 3, H - 10, 29, H - 2, P.RUST[2], 0.16, 0.25, 'fk-bw', from_top=False)
        return v.c

    def top() -> Canvas:
        v = _VehicleView(W, L, lambda x: x, lambda z: z)
        _draw_painted_sheet(v, 3, 29, 19, 47, IDEA_YELLOW, 'fk-t', base=3.6)
        # Dashboard dark cowl trim & operator footwell anti-slip mat
        v.rect(6, 25, 21, 24, P.CHARCOAL[1])
        v.rect(5, 26, 25, 28, P.CHARCOAL[0])
        for z in (25, 27):
            v.hline(6, 25, z, P.CHARCOAL[2])
        # Engine hood seam & counterweight top deck
        v.rect(6, 25, 29, 36, IDEA_YELLOW[3])
        v.hline(6, 25, 36, IDEA_YELLOW[1])
        v.rect(6, 25, 38, 45, IDEA_YELLOW[4])
        v.rect(10, 21, 40, 44, IDEA_YELLOW[2])
        v.hline(11, 20, 42, P.CHARCOAL[1])
        soft_weather(v.c, 4, 20, 28, 46, P.RUST[1], 0.12, 0.22, 'fk-tw')
        return v.c

    fork_steel = Canvas(24, 24)
    metal(fork_steel, GALV_STEEL, 0, 0, 23, 23, 'fk-fs', base=3, scratches=0.10)
    soft_weather(fork_steel, 0, 14, 23, 23, P.RUST[2], 0.14, 0.24, 'fk-fsr', from_top=False)

    mast_iron = Canvas(24, 32)
    metal(mast_iron, P.CHARCOAL, 0, 0, 23, 31, 'fk-mi', base=2, scratches=0.07)
    for y in range(2, 30, 5):
        mast_iron.hline(0, 23, y, P.CHARCOAL[2])
    soft_weather(mast_iron, 0, 20, 23, 31, P.RUST[1], 0.12, 0.20, 'fk-mir', from_top=False)

    seat_vinyl = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            rib = 1.6 if (y % 4 == 0) else 2.2
            seat_vinyl.put(x, y, ramp_at(P.CHARCOAL, rib + (h01('fk-sv', x, y) - 0.5) * 0.25))
    bevel(seat_vinyl, P.CHARCOAL, 0, 0, 15, 15, 2, 0)

    chrome = Canvas(8, 16)
    for y in range(16):
        for x in range(8):
            hi = 4.6 if x in (2, 3) else (3.4 if x in (1, 4) else 2.2)
            chrome.put(x, y, ramp_at(GALV_STEEL, hi + (h01('fk-ch', x, y) - 0.5) * 0.2))

    atlas = Atlas()
    atlas.place('left', side(False))
    atlas.place('right', side(True))
    atlas.place('front', front())
    atlas.place('back', back())
    atlas.place('mast_iron', mast_iron)
    atlas.place('fork_steel', fork_steel)
    atlas.place('top', top())
    atlas.place('seat_vinyl', seat_vinyl)
    atlas.place('chrome', chrome)
    atlas.place('wheel_front', _draw_wheel_decal(10, 3.0, 1.5, IDEA_YELLOW[4]))
    atlas.place('wheel_rear', _draw_wheel_decal(8, 2.3, 1.2, IDEA_YELLOW[4]))
    for name, col in (('underside', P.CHARCOAL[0]), ('tyre', P.CHARCOAL[0]), ('dark_iron', P.CHARCOAL[1]),
                      ('amber_beacon', SAFETY_ORANGE[4]), ('lamp_lens', (255, 240, 178, 255)),
                      ('red_knob', GOSHAN_RED[4])):
        atlas.place(name, Canvas(4, 4, fill=col))
    write_tex('block/forklift_wreck', atlas.canvas)
    part = Canvas(16, 16)
    metal(part, IDEA_YELLOW, 0, 0, 15, 15, 'fk-p', base=3, scratches=0.05)
    write_tex('block/forklift_wreck_particle', part)

    boxes = [
        # Front steel forks & carriage (z = 0..16.75; strictly separated to avoid coplanar overlap)
        Box((6.8, 0.55, 0.0), (10.2, 1.35, 1.18), 'panel:fork_steel', 'nweud'),
        Box((21.8, 0.55, 0.0), (25.2, 1.35, 1.18), 'panel:fork_steel', 'nweud'),
        Box((6.5, 0.5, 1.2), (10.5, 2.0, 15.8), 'panel:fork_steel'),
        Box((21.5, 0.5, 1.2), (25.5, 2.0, 15.8), 'panel:fork_steel'),
        Box((6.6, 2.05, 14.5), (10.4, 11.4, 15.75), 'panel:fork_steel'),
        Box((21.6, 2.05, 14.5), (25.4, 11.4, 15.75), 'panel:fork_steel'),
        Box((5.0, 2.6, 15.85), (27.0, 4.4, 16.75), 'panel:fork_steel'),
        Box((5.0, 8.6, 15.85), (27.0, 10.4, 16.75), 'panel:fork_steel'),
        Box((5.4, 10.45, 16.0), (6.4, 17.4, 16.6), 'panel:fork_steel'),
        Box((11.4, 10.45, 16.0), (12.4, 17.4, 16.6), 'panel:fork_steel'),
        Box((19.6, 10.45, 16.0), (20.6, 17.4, 16.6), 'panel:fork_steel'),
        Box((25.6, 10.45, 16.0), (26.6, 17.4, 16.6), 'panel:fork_steel'),
        Box((5.0, 17.45, 15.9), (27.0, 18.5, 16.7), 'panel:fork_steel'),
        # Twin-stage mast, hydraulics, chains & work headlights (z = 16.82..20.0)
        Box((5.0, 2.0, 17.0), (7.8, 30.5, 19.8), 'panel:mast_iron'),
        Box((24.2, 2.0, 17.0), (27.0, 30.5, 19.8), 'panel:mast_iron'),
        Box((7.85, 3.0, 17.3), (24.15, 4.8, 19.5), 'panel:mast_iron'),
        Box((7.85, 15.5, 17.3), (24.15, 17.2, 19.5), 'panel:mast_iron'),
        Box((7.85, 28.5, 17.3), (24.15, 30.2, 19.5), 'panel:mast_iron'),
        Box((14.5, 4.85, 17.6), (17.5, 18.0, 19.2), 'panel:mast_iron'),
        Box((15.1, 18.05, 17.9), (16.9, 28.45, 18.9), 'panel:chrome'),
        Box((12.2, 4.85, 16.82), (13.0, 28.45, 17.22), 'panel:fork_steel'),
        Box((19.0, 4.85, 16.82), (19.8, 28.45, 17.22), 'panel:fork_steel'),
        Box((8.3, 6.4, 18.6), (9.9, 8.0, 22.6), 'panel:chrome', rotation=('x', 22.5, (9.1, 7.2, 20.6))),
        Box((22.1, 6.4, 18.6), (23.7, 8.0, 22.6), 'panel:chrome', rotation=('x', 22.5, (22.9, 7.2, 20.6))),
        Box((3.3, 18.0, 17.4), (4.95, 20.5, 19.6), 'dark_iron'),
        Box((3.5, 18.2, 17.1), (4.75, 20.3, 17.35), 'lamp_lens'),
        Box((27.05, 18.0, 17.4), (28.7, 20.5, 19.6), 'dark_iron'),
        Box((27.25, 18.2, 17.1), (28.5, 20.3, 17.35), 'lamp_lens'),
        # Partitioned yellow body & counterweight (z = 20.0..47.0; zero overlapping body boxes)
        Box((4.0, 3.0, 20.0), (28.0, 9.0, 36.95), 'body', 'nweud'),
        Box((4.5, 9.05, 20.4), (27.5, 14.0, 24.8), 'body', 'nsweu'),
        Box((5.2, 9.05, 28.2), (26.8, 13.5, 36.95), 'body', 'nweu'),
        Box((4.0, 3.0, 37.0), (28.0, 17.0, 46.0), 'body', 'nsweud'),
        Box((5.5, 4.0, 46.05), (26.5, 16.0, 47.0), 'body', 'sweud'),
        Box((6.5, 2.0, 21.0), (25.5, 2.95, 44.5), 'underside', 'nsewd'),
        # Operator cab seat, steering column/wheel & control levers
        Box((11.0, 13.55, 29.5), (21.0, 15.5, 35.5), 'panel:seat_vinyl', 'nsewu'),
        Box((11.3, 15.3, 34.2), (20.7, 21.5, 35.9), 'panel:seat_vinyl', rotation=('x', 22.5, (16.0, 15.5, 35.0))),
        Box((9.7, 16.2, 30.0), (10.8, 17.3, 35.0), 'dark_iron'),
        Box((21.2, 16.2, 30.0), (22.3, 17.3, 35.0), 'dark_iron'),
        Box((14.9, 13.5, 22.8), (17.1, 19.1, 24.4), 'dark_iron', rotation=('x', 22.5, (16.0, 14.0, 23.6))),
        Box((13.2, 19.2, 21.2), (18.8, 20.1, 26.0), 'dark_iron', rotation=('x', 22.5, (16.0, 14.0, 23.6))),
        Box((19.8, 14.05, 22.4), (20.5, 17.6, 23.1), 'dark_iron'),
        Box((19.65, 17.65, 22.25), (20.65, 18.5, 23.25), 'red_knob'),
        Box((21.3, 14.05, 22.4), (22.0, 17.6, 23.1), 'dark_iron'),
        Box((21.15, 17.65, 22.25), (22.15, 18.5, 23.25), 'amber_beacon'),
        # Slotted ROPS / FOPS overhead guard cage, exhaust & roof amber beacon
        Box((5.3, 14.05, 21.2), (6.9, 29.45, 22.8), 'panel:mast_iron'),
        Box((25.1, 14.05, 21.2), (26.7, 29.45, 22.8), 'panel:mast_iron'),
        Box((5.3, 17.05, 41.5), (6.9, 29.45, 43.1), 'panel:mast_iron'),
        Box((25.1, 17.05, 41.5), (26.7, 29.45, 43.1), 'panel:mast_iron'),
        Box((5.0, 29.5, 20.8), (6.9, 30.8, 43.5), 'panel:mast_iron'),
        Box((25.1, 29.5, 20.8), (27.0, 30.8, 43.5), 'panel:mast_iron'),
        Box((6.95, 29.5, 20.8), (25.05, 30.8, 22.6), 'panel:mast_iron'),
        Box((6.95, 29.5, 41.7), (25.05, 30.8, 43.5), 'panel:mast_iron'),
        Box((9.2, 29.7, 22.65), (10.5, 30.5, 41.65), 'panel:mast_iron'),
        Box((13.3, 29.7, 22.65), (14.6, 30.5, 41.65), 'panel:mast_iron'),
        Box((17.4, 29.7, 22.65), (18.7, 30.5, 41.65), 'panel:mast_iron'),
        Box((21.5, 29.7, 22.65), (22.8, 30.5, 41.65), 'panel:mast_iron'),
        Box((6.2, 17.05, 43.3), (7.9, 23.8, 45.0), 'panel:mast_iron'),
        Box((14.6, 30.85, 41.75), (17.4, 31.35, 43.45), 'dark_iron'),
        Box((14.9, 31.4, 41.95), (17.1, 32.0, 43.25), 'amber_beacon'),
        # 4 Wheels (all 6 faces opaque on tyre; 1:1 circular hub decals on west/east)
        Box((0.8, 0.0, 20.5), (3.95, 10.0, 30.5), 'decal:wheel_front', 'nsewud'),
        Box((28.05, 0.0, 20.5), (31.2, 10.0, 30.5), 'decal:wheel_front', 'nsewud'),
        Box((1.2, 0.0, 37.8), (3.95, 8.0, 45.8), 'decal:wheel_rear', 'nsewud'),
        Box((28.05, 0.0, 37.8), (30.8, 8.0, 45.8), 'decal:wheel_rear', 'nsewud'),
    ]
    export_vehicle(write_json, 'forklift_wreck', (2, 2, 3), boxes, atlas,
                   f'{BLK}forklift_wreck', f'{BLK}forklift_wreck_particle', horizontal_y)

    icon = Canvas(16, 16)
    icon.hline(0, 4, 13, GALV_STEEL[4])
    icon.vline(4, 2, 13, P.CHARCOAL[1])
    icon.vline(5, 3, 12, GALV_STEEL[3])
    icon.rect(6, 9, 14, 12, IDEA_YELLOW[4])
    icon.rect(11, 6, 14, 9, IDEA_YELLOW[4])
    icon.hline(6, 14, 11, P.CHARCOAL[0])
    icon.vline(6, 3, 9, P.CHARCOAL[1])
    icon.vline(13, 3, 6, P.CHARCOAL[1])
    icon.hline(6, 13, 3, P.CHARCOAL[1])
    icon.put(12, 2, SAFETY_ORANGE[4])
    icon.rect(6, 12, 8, 14, P.CHARCOAL[0])
    icon.put(7, 13, IDEA_YELLOW[4])
    icon.rect(11, 13, 13, 14, P.CHARCOAL[0])
    icon.put(12, 13, IDEA_YELLOW[4])
    write_tex('item/forklift_wreck', icon)
    write_json('models/item/forklift_wreck.json', item_generated(f'{ITM}forklift_wreck'))


def _export_fishing_skiff(write_tex, write_json) -> None:
    """2x2x4 (16-cell) weathered blue-and-timber coastal fishing skiff wreck with outboard motor & props."""
    W, H, L = 32, 32, 64

    def paint_clinker_hull(v: _VehicleView, a0: int, a1: int, b0: int, b1: int, seed: str) -> None:
        for b in range(b0, b1 + 1):
            for a in range(a0, a1 + 1):
                n = (h01(seed, a, b) - 0.5) * 0.45
                if b < 15:
                    # Oxide-red anti-fouling underwater hull below 14.22px water surface
                    t = 2.6 + n - (0.35 if b % 3 == 0 else 0.0)
                    v.put(a, b, ramp_at(GOSHAN_RED, t))
                elif b == 15:
                    # Crisp cream waterline boot-stripe lapping directly at water surface
                    v.put(a, b, PANEL_WARM[4])
                elif b >= 22:
                    # Warm cream sheer band near gunwale
                    t = 3.7 + n - (0.3 if b % 3 == 0 else 0.0)
                    v.put(a, b, ramp_at(PANEL_WARM, t))
                else:
                    # Lapstrake clinker sea-blue planks
                    t = 3.1 + n - (0.55 if b % 3 == 0 else 0.0)
                    v.put(a, b, ramp_at(SKIFF_BLUE, t))

    def side(right: bool) -> Canvas:
        v = _VehicleView(L, H, (lambda z: L - 1 - z) if right else (lambda z: z), lambda y: H - 1 - y)
        seed = f'sk-s-{int(right)}'
        paint_clinker_hull(v, 2, 60, 9, 27, seed)
        # Painted draft/registration stripe & bow badge
        v.hline(10, 56, 20, SKIFF_BLUE[4])
        v.rect(12, 16, 17, 19, PANEL_WARM[5])
        v.hline(13, 15, 18, SKIFF_BLUE[1])
        # Algae/sea-moss weathering along waterline
        soft_weather(v.c, 2, H - 17, 60, H - 10, NET_GREEN[0], 0.22, 0.30, seed + '-m', from_top=False)
        return v.c

    def front() -> Canvas:
        v = _VehicleView(W, H, lambda x: W - 1 - x, lambda y: H - 1 - y)
        paint_clinker_hull(v, 1, 30, 9, 27, 'sk-f')
        soft_weather(v.c, 1, H - 17, 30, H - 10, NET_GREEN[0], 0.20, 0.28, 'sk-fm', from_top=False)
        return v.c

    def back() -> Canvas:
        v = _VehicleView(W, H, lambda x: x, lambda y: H - 1 - y)
        paint_clinker_hull(v, 1, 30, 9, 27, 'sk-b')
        # Painted transom nameplate stripe
        v.hline(7, 24, 22, SKIFF_BLUE[2])
        v.hline(8, 23, 19, PANEL_WARM[4])
        soft_weather(v.c, 1, H - 17, 30, H - 10, NET_GREEN[0], 0.22, 0.28, 'sk-bm', from_top=False)
        return v.c

    def top() -> Canvas:
        v = _VehicleView(W, L, lambda x: x, lambda z: z)
        for z in range(2, 61):
            for x in range(1, 31):
                t = 2.8 + (h01('sk-t', x, z) - 0.5) * 0.4
                v.put(x, z, ramp_at(PIER_WOOD, t))
        return v.c

    hull_inner = Canvas(48, 16)
    for y in range(16):
        for x in range(48):
            plank = 3.2 - (0.55 if y % 3 == 0 else 0.0) - (0.5 if y >= 12 else 0.0)
            hull_inner.put(x, y, ramp_at(PIER_WOOD, plank + (h01('sk-in', x, y) - 0.5) * 0.38))

    deck_planks = Canvas(40, 44)
    for y in range(44):
        for x in range(40):
            seam = x % 4 == 0
            nail = (x % 4 == 2) and (y % 11 == 2)
            if seam:
                deck_planks.put(x, y, PIER_WOOD[1])
            elif nail:
                deck_planks.put(x, y, P.CHARCOAL[1])
            else:
                deck_planks.put(x, y, ramp_at(PIER_WOOD, 3.5 + (h01('sk-dp', x // 4, y) - 0.5) * 0.55))

    gunwale_wood = Canvas(48, 40)
    for y in range(40):
        for x in range(48):
            grain = 3.3 + (h01('sk-gw', x // 3, y) - 0.5) * 0.5 - (0.4 if y % 5 == 0 else 0.0)
            gunwale_wood.put(x, y, ramp_at(ROPE_TAN if y % 2 == 0 else PIER_WOOD, grain))

    motor_cowl = Canvas(16, 16)
    metal(motor_cowl, PANEL_WARM, 0, 0, 15, 15, 'sk-mc', base=4, scratches=0.05)
    motor_cowl.rect(0, 0, 15, 4, SKIFF_BLUE[2])
    motor_cowl.hline(0, 15, 5, GOSHAN_RED[3])
    for ly in (8, 10, 12):
        motor_cowl.hline(3, 12, ly, P.CHARCOAL[1])

    fish_crate = Canvas(12, 12)
    fish_crate.rect(0, 0, 11, 11, SAFETY_ORANGE[3])
    bevel(fish_crate, SAFETY_ORANGE, 0, 0, 11, 11, 4, 1)
    for y in (3, 6, 9):
        fish_crate.hline(2, 9, y, SAFETY_ORANGE[1])

    dark_metal = Canvas(16, 24)
    metal(dark_metal, P.CHARCOAL, 0, 0, 15, 23, 'sk-dm', base=2, scratches=0.06)

    atlas = Atlas()
    atlas.place('left', side(False))
    atlas.place('right', side(True))
    atlas.place('front', front())
    atlas.place('back', back())
    atlas.place('hull_inner', hull_inner)
    atlas.place('top', top())
    atlas.place('deck_planks', deck_planks)
    atlas.place('gunwale_wood', gunwale_wood)
    atlas.place('motor_cowl', motor_cowl)
    atlas.place('fish_crate', fish_crate)
    atlas.place('dark_metal', dark_metal)
    for name, col in (('underside', GOSHAN_RED[1]), ('keel_dark', PILING_WOOD[1]),
                      ('prop_brass', CARD_GOLD[4]), ('rope_tan', ROPE_TAN[3])):
        atlas.place(name, Canvas(4, 4, fill=col))
    write_tex('block/fishing_skiff_wreck', atlas.canvas)
    part = Canvas(16, 16)
    metal(part, SKIFF_BLUE, 0, 0, 15, 15, 'sk-p', base=2, scratches=0.05)
    write_tex('block/fishing_skiff_wreck_particle', part)

    boxes = [
        # Submerged keel spine & hull bottom below 14.22px water surface; dry cockpit duckboards at Y=14.6..15.35
        Box((14.2, 3.5, 5.5), (17.8, 11.45, 55.5), 'keel_dark'),
        Box((3.5, 11.5, 18.0), (28.5, 14.55, 54.95), 'body', 'nswed'),
        Box((4.85, 14.6, 18.05), (27.15, 15.35, 54.9), 'panel:deck_planks', 'nsewu'),
        # Midship port/starboard outer clinker hull & separate interior timber planking
        Box((2.0, 10.5, 18.0), (3.45, 24.5, 54.95), 'body', 'nswed'),
        Box((3.5, 15.4, 18.05), (4.8, 24.5, 54.9), 'panel:hull_inner', 'e'),
        Box((28.55, 10.5, 18.0), (30.0, 24.5, 54.95), 'body', 'nsed'),
        Box((27.2, 15.4, 18.05), (28.5, 24.5, 54.9), 'panel:hull_inner', 'w'),
        # Overhanging wooden gunwale cap rails
        Box((1.6, 24.55, 17.85), (5.1, 26.0, 55.1), 'panel:gunwale_wood'),
        Box((26.9, 24.55, 17.85), (30.4, 26.0, 55.1), 'panel:gunwale_wood'),
        # Tapered Bow Section B, cockpit bulkhead, foredeck planks & trim caps
        Box((5.0, 10.8, 10.0), (27.0, 24.9, 17.95), 'body', 'nwed'),
        Box((5.05, 15.4, 17.88), (26.95, 24.9, 17.94), 'panel:hull_inner', 's'),
        Box((7.65, 24.95, 10.05), (24.35, 25.4, 17.85), 'panel:deck_planks', 'nsu'),
        Box((4.6, 24.95, 9.9), (7.6, 26.3, 17.8), 'panel:gunwale_wood'),
        Box((24.4, 24.95, 9.9), (27.4, 26.3, 17.8), 'panel:gunwale_wood'),
        # Tapered Bow Section A / prow & overhanging foredeck cap
        Box((9.0, 11.5, 4.2), (23.0, 25.5, 9.95), 'body', 'nwed'),
        Box((8.6, 25.55, 4.0), (23.4, 26.7, 9.85), 'panel:gunwale_wood'),
        # Raked wooden bow stem post, mooring bitt & coiled bow line
        Box((14.5, 11.2, 2.3), (17.5, 28.0, 4.8), 'panel:gunwale_wood', rotation=('x', -22.5, (16.0, 20.0, 4.0))),
        Box((14.8, 26.75, 6.4), (17.2, 29.4, 8.6), 'panel:gunwale_wood'),
        Box((13.5, 27.8, 7.1), (14.75, 28.6, 7.9), 'panel:dark_metal'),
        Box((17.25, 27.8, 7.1), (18.5, 28.6, 7.9), 'panel:dark_metal'),
        Box((10.5, 25.45, 11.8), (16.5, 26.7, 16.8), 'rope_tan'),
        # 4 pairs of interior vertical hull framing ribs
        Box((4.85, 15.4, 20.5), (5.65, 24.45, 21.9), 'panel:gunwale_wood'),
        Box((26.35, 15.4, 20.5), (27.15, 24.45, 21.9), 'panel:gunwale_wood'),
        Box((4.85, 15.4, 31.5), (5.65, 24.45, 32.9), 'panel:gunwale_wood'),
        Box((26.35, 15.4, 31.5), (27.15, 24.45, 32.9), 'panel:gunwale_wood'),
        Box((4.85, 15.4, 43.2), (5.65, 24.45, 44.6), 'panel:gunwale_wood'),
        Box((26.35, 15.4, 43.2), (27.15, 24.45, 44.6), 'panel:gunwale_wood'),
        Box((4.85, 15.4, 51.2), (5.65, 24.45, 52.6), 'panel:gunwale_wood'),
        Box((26.35, 15.4, 51.2), (27.15, 24.45, 52.6), 'panel:gunwale_wood'),
        # 2 thwart rowing benches & center support knees
        Box((4.9, 19.6, 24.0), (27.1, 20.9, 29.0), 'panel:gunwale_wood'),
        Box((15.0, 15.4, 25.5), (17.0, 19.55, 27.5), 'panel:gunwale_wood'),
        Box((4.9, 19.6, 35.8), (27.1, 20.9, 40.8), 'panel:gunwale_wood'),
        Box((15.0, 15.4, 37.3), (17.0, 19.55, 39.3), 'panel:gunwale_wood'),
        # Iron oarlocks, stowed wooden oar & orange tackle/buoy crate
        Box((2.7, 26.05, 31.8), (4.0, 27.8, 33.2), 'panel:dark_metal'),
        Box((28.0, 26.05, 31.8), (29.3, 27.8, 33.2), 'panel:dark_metal'),
        Box((21.6, 20.95, 20.5), (22.8, 21.95, 43.5), 'panel:gunwale_wood'),
        Box((20.8, 21.05, 43.55), (23.6, 21.85, 52.5), 'panel:gunwale_wood'),
        Box((6.4, 15.4, 44.5), (13.4, 19.45, 52.5), 'panel:fish_crate'),
        # Stern transom outer hull, inner planking & notched wooden caps
        Box((2.4, 10.8, 55.0), (29.6, 25.5, 57.6), 'body', 'sweud'),
        Box((4.85, 15.4, 54.92), (27.15, 25.3, 54.98), 'panel:hull_inner', 'n'),
        Box((2.1, 25.55, 54.8), (12.6, 26.7, 57.8), 'panel:gunwale_wood'),
        Box((19.4, 25.55, 54.8), (29.9, 26.7, 57.8), 'panel:gunwale_wood'),
        # Detailed outboard motor: clamp saddle, cowling, starter cap, tiller, submerged drive leg & brass prop
        Box((13.0, 23.1, 54.1), (19.0, 25.45, 54.85), 'panel:dark_metal'),
        Box((13.0, 25.55, 54.1), (19.0, 26.6, 57.65), 'panel:dark_metal'),
        Box((12.2, 25.8, 57.7), (19.8, 31.1, 63.2), 'panel:motor_cowl'),
        Box((13.2, 31.15, 58.4), (18.8, 31.9, 62.5), 'panel:dark_metal'),
        Box((10.9, 26.3, 48.8), (12.1, 27.5, 57.4), 'panel:dark_metal', rotation=('x', 22.5, (11.6, 26.9, 57.5))),
        Box((14.6, 10.85, 58.8), (17.4, 25.75, 61.6), 'panel:dark_metal'),
        Box((13.4, 10.2, 58.3), (18.6, 10.8, 62.6), 'panel:dark_metal'),
        Box((14.8, 7.4, 58.2), (17.2, 10.15, 62.5), 'panel:dark_metal'),
        Box((15.6, 5.9, 59.0), (16.4, 7.35, 61.8), 'panel:dark_metal'),
        Box((15.3, 8.1, 62.55), (16.7, 9.5, 63.4), 'prop_brass'),
        Box((15.7, 9.55, 62.75), (16.3, 10.15, 63.2), 'prop_brass'),
        Box((15.7, 7.45, 62.75), (16.3, 8.05, 63.2), 'prop_brass'),
        Box((13.7, 8.5, 62.75), (15.25, 9.1, 63.2), 'prop_brass'),
        Box((16.75, 8.5, 62.75), (18.3, 9.1, 63.2), 'prop_brass'),
    ]
    export_vehicle(write_json, 'fishing_skiff_wreck', (2, 2, 4), boxes, atlas,
                   f'{BLK}fishing_skiff_wreck', f'{BLK}fishing_skiff_wreck_particle', horizontal_y)

    icon = Canvas(16, 16)
    icon.rect(1, 9, 12, 12, SKIFF_BLUE[3])
    icon.hline(2, 12, 12, GOSHAN_RED[3])
    icon.hline(1, 12, 8, PANEL_WARM[4])
    icon.vline(1, 7, 8, PIER_WOOD[4])
    icon.rect(4, 7, 5, 7, PIER_WOOD[4])
    icon.rect(8, 7, 9, 7, PIER_WOOD[4])
    icon.rect(12, 5, 14, 8, PANEL_WARM[4])
    icon.hline(12, 14, 5, SKIFF_BLUE[2])
    icon.vline(13, 8, 12, P.CHARCOAL[1])
    icon.put(14, 11, CARD_GOLD[4])
    write_tex('item/fishing_skiff_wreck', icon)
    write_json('models/item/fishing_skiff_wreck.json', item_generated(f'{ITM}fishing_skiff_wreck'))


def export(root: Path) -> list[Path]:
    _, written, write_tex, write_json, write_horizontal_bs, write_cube_bs = asset_writers(root)

    def write_state_bs(name: str, prop_name: str, values: tuple[str, ...]) -> None:
        write_json(f'blockstates/{name}.json', {
            'variants': {
                f'facing={f},{prop_name}={v}': {'model': f'{BLK}{name}_{v}', 'y': horizontal_y(f)}
                for f in ('north', 'east', 'south', 'west')
                for v in values
            }
        })

    def write_hblock(name: str, textures: dict[str, str], elements: list[dict], render_type: str | None = None) -> None:
        write_json(f'models/block/{name}.json', block_model(textures, elements, render_type=render_type))
        write_horizontal_bs(name)
        write_json(f'models/item/{name}.json', item_block(f'{BLK}{name}'))

    def write_cube(name: str, tex: Canvas) -> None:
        write_tex(f'block/{name}', tex)
        write_json(f'models/block/{name}.json', {
            'parent': 'minecraft:block/cube_all',
            'textures': {'all': f'{BLK}{name}'},
        })
        write_cube_bs(name)
        write_json(f'models/item/{name}.json', item_block(f'{BLK}{name}'))

    # --- 1. Non-military architectural indestructible vault suite (5 blocks) ----------------------------------------
    sec_g = Canvas(16, 16, fill=SEC_GLASS_FILL)
    for i in range(16):
        sec_g.put(i, 0, SEC_GLASS_FRAME)
        sec_g.put(i, 15, SEC_GLASS_FRAME)
        sec_g.put(0, i, SEC_GLASS_FRAME)
        sec_g.put(15, i, SEC_GLASS_FRAME)
    # Subtle laminated rim glint without obstructing panoramic views
    for k in range(2, 6):
        sec_g.put(k, 7 - k, SEC_GLASS_EDGE)
        if k < 5:
            sec_g.put(k + 8, 14 - k, SEC_GLASS_EDGE)
    write_tex('block/reinforced_security_glass', sec_g)
    write_json('models/block/reinforced_security_glass.json', {
        'parent': 'minecraft:block/cube_all',
        'render_type': 'minecraft:translucent',
        'textures': {'all': f'{BLK}reinforced_security_glass'},
    })
    write_cube_bs('reinforced_security_glass')
    write_json('models/item/reinforced_security_glass.json', item_block(f'{BLK}reinforced_security_glass'))

    arch_wall = Canvas(16, 16)
    soft_stone(arch_wall, SLATE_ARCH, 0, 0, 15, 15, 'arch-w', base=2.8, contrast=0.22)
    arch_wall.hline(0, 15, 0, SLATE_ARCH[4])
    arch_wall.hline(0, 15, 7, SLATE_ARCH[1])
    arch_wall.hline(0, 15, 8, SLATE_ARCH[4])
    arch_wall.hline(0, 15, 15, SLATE_ARCH[1])
    arch_wall.vline(0, 0, 15, SLATE_ARCH[3])
    arch_wall.vline(15, 0, 15, SLATE_ARCH[1])
    write_cube('reinforced_architectural_wall', arch_wall)

    arch_panel = Canvas(16, 16)
    soft_stone(arch_panel, PANEL_WARM, 0, 0, 15, 15, 'arch-p', base=3.6, contrast=0.16)
    bevel(arch_panel, SLATE_ARCH, 0, 0, 15, 15, 4, 2)
    arch_panel.hline(1, 14, 1, PANEL_WARM[5])
    arch_panel.hline(1, 14, 14, PANEL_WARM[1])
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
        rivet(arch_panel, SLATE_ARCH, rx, ry)
    write_cube('reinforced_architectural_panel', arch_panel)

    arch_floor = Canvas(16, 16)
    soft_stone(arch_floor, SLATE_ARCH, 0, 0, 15, 15, 'arch-f', base=1.8, contrast=0.26)
    arch_floor.hline(0, 15, 0, SLATE_ARCH[0])
    arch_floor.vline(0, 0, 15, SLATE_ARCH[0])
    arch_floor.hline(0, 15, 8, SLATE_ARCH[1])
    arch_floor.vline(8, 0, 15, SLATE_ARCH[1])
    arch_floor.put(3, 3, SLATE_ARCH[4])
    arch_floor.put(11, 11, SLATE_ARCH[4])
    write_cube('reinforced_architectural_floor', arch_floor)

    arch_ceil = Canvas(16, 16)
    soft_stone(arch_ceil, PANEL_WARM, 0, 0, 15, 15, 'arch-c', base=4.0, contrast=0.15)
    for g in (0, 7, 8, 15):
        arch_ceil.hline(0, 15, g, SLATE_ARCH[4])
        arch_ceil.vline(g, 0, 15, SLATE_ARCH[4])
    write_cube('reinforced_architectural_ceiling', arch_ceil)

    # --- 2. Cross-facility industrial / port passes (blue, purple, gold) --------------------------------------------
    for name, r, stripe in (
        ('industrial_worker_card', CARD_BLUE_IND, IDEA_YELLOW[4]),
        ('industrial_customs_card', CARD_PURPLE, CARD_BLUE_IND[5]),
        ('industrial_master_card', CARD_GOLD, (255, 250, 210, 255)),
    ):
        write_tex(f'item/{name}', _draw_keycard_badge(r, stripe, name))
        write_json(f'models/item/{name}.json', item_generated(f'{ITM}{name}'))

    # --- 3. Shipping containers, pier & industrial structure (14 blocks) --------------------------------------------
    write_cube('shipping_container_red', _draw_corrugated(RUST_CONT, 'sc-red'))
    write_cube('shipping_container_blue', _draw_corrugated(IDEA_BLUE, 'sc-blue'))
    write_cube('shipping_container_green', _draw_corrugated(OLI_GREEN, 'sc-green'))
    write_cube('shipping_container_yellow', _draw_corrugated(IDEA_YELLOW, 'sc-yellow'))
    cont_roof = Canvas(16, 16)
    metal(cont_roof, P.IRON, 0, 0, 15, 15, 'sc-roof', base=2, scratches=0.06)
    for y in range(0, 16, 4):
        cont_roof.hline(0, 15, y, P.IRON[1])
        cont_roof.hline(0, 15, y + 1, P.IRON[3])
    soft_weather(cont_roof, 0, 0, 15, 15, RUST_CONT[1], 0.14, 0.22, 'sc-roof-r', from_top=True)
    write_cube('shipping_container_roof', cont_roof)

    # Heavy corrugated shipping container cargo door (HeavyBunkerDoorBlock)
    sc_door_panel = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            rib = x % 4
            sc_door_panel.put(x, y, ramp_at(RUST_CONT, 1.8 if rib == 0 else (3.6 if rib == 1 else 2.8)))
    # Twin vertical chrome locking bars
    for bx in (4, 11):
        sc_door_panel.vline(bx, 1, 14, GALV_STEEL[4])
        sc_door_panel.put(bx, 4, P.IRON[1])
        sc_door_panel.put(bx, 11, P.IRON[1])
    bevel(sc_door_panel, P.IRON, 0, 0, 15, 15, 2, 0)
    write_tex('block/shipping_container_door_tex', sc_door_panel)
    sc_tex = {'p': f'{BLK}shipping_container_door_tex', 'd': f'{BLK}dark_iron'}
    # HeavyBunkerDoorBlock base (facing=east, open=false, y=0) uses EAST_THICK [0,0,0]..[4,16,16]
    door_base = [
        box_el((0, 0, 0), (4.0, 16, 16), 'd', 'p', 'd', 'd', uv_side=(0, 0, 16, 16)),
        box_el((-0.35, 0.4, 3.6), (4.35, 15.6, 4.7), 'd', 'd', 'd', 'd'),
        box_el((-0.35, 0.4, 11.3), (4.35, 15.6, 12.4), 'd', 'd', 'd', 'd'),
    ]
    for suf in ('bottom_left', 'bottom_left_open', 'bottom_right', 'bottom_right_open',
                'top_left', 'top_left_open', 'top_right', 'top_right_open'):
        els = list(door_base)
        if suf.startswith('bottom_left'):
            els.append(box_el((-0.65, 11.0, 10.5), (4.65, 12.4, 13.5), 'd', 'd', 'd', 'd'))
        elif suf.startswith('bottom_right'):
            els.append(box_el((-0.65, 11.0, 2.5), (4.65, 12.4, 5.5), 'd', 'd', 'd', 'd'))
        write_json(f'models/block/shipping_container_door_{suf}.json', block_model(sc_tex, els))
    rot_table = {
        ('east', 'left', 'false'): ('left', 0), ('east', 'left', 'true'): ('left_open', 90),
        ('east', 'right', 'false'): ('right', 0), ('east', 'right', 'true'): ('right_open', 270),
        ('south', 'left', 'false'): ('left', 90), ('south', 'left', 'true'): ('left_open', 180),
        ('south', 'right', 'false'): ('right', 90), ('south', 'right', 'true'): ('right_open', 0),
        ('west', 'left', 'false'): ('left', 180), ('west', 'left', 'true'): ('left_open', 270),
        ('west', 'right', 'false'): ('right', 180), ('west', 'right', 'true'): ('right_open', 90),
        ('north', 'left', 'false'): ('left', 270), ('north', 'left', 'true'): ('left_open', 0),
        ('north', 'right', 'false'): ('right', 270), ('north', 'right', 'true'): ('right_open', 180),
    }
    write_json('blockstates/shipping_container_door.json', {
        'variants': {
            f'facing={f},half={h},hinge={hg},open={op}': {
                'model': f'{BLK}shipping_container_door_' + ('bottom' if h == 'lower' else 'top') + f'_{sub}',
                **({'y': yrot} if yrot else {}),
            }
            for (f, hg, op), (sub, yrot) in rot_table.items()
            for h in ('lower', 'upper')
        }
    })
    write_tex('item/shipping_container_door', sc_door_panel)
    write_json('models/item/shipping_container_door.json', item_generated(f'{ITM}shipping_container_door'))

    quay = Canvas(16, 16)
    soft_stone(quay, CONCRETE, 0, 0, 15, 15, 'quay-c', base=3.1, contrast=0.38)
    for y in (0, 8):
        quay.hline(0, 15, y, CONCRETE[2])
    soft_weather(quay, 0, 11, 15, 15, P.CHARCOAL[1], 0.22, 0.28, 'quay-s', from_top=False)
    write_cube('quay_concrete', quay)
    _export_stairs(write_json, 'quay_concrete_stairs', {'bottom': f'{BLK}quay_concrete', 'top': f'{BLK}quay_concrete', 'side': f'{BLK}quay_concrete'})
    _export_slab(write_json, 'quay_concrete_slab', 'quay_concrete', {'bottom': f'{BLK}quay_concrete', 'top': f'{BLK}quay_concrete', 'side': f'{BLK}quay_concrete'})

    curb_top = Canvas(16, 16)
    soft_stone(curb_top, CONCRETE, 0, 0, 15, 15, 'qhc-t', base=3.0, contrast=0.32)
    for x in range(16):
        stripe = IDEA_YELLOW[4] if ((x // 3) % 2 == 0) else P.CHARCOAL[1]
        for y in range(0, 3):
            curb_top.put(x, y, stripe)
    write_tex('block/quay_hazard_curb_top', curb_top)
    write_json('models/block/quay_hazard_curb.json', block_model(
        {'t': f'{BLK}quay_hazard_curb_top', 's': f'{BLK}quay_concrete', 'h': f'{BLK}hazard'},
        [full_cube_el('h', 's', 't', 's')]))
    write_horizontal_bs('quay_hazard_curb')
    write_json('models/item/quay_hazard_curb.json', item_block(f'{BLK}quay_hazard_curb'))

    plank = Canvas(16, 16)
    for y in range(16):
        band = y % 4
        t = 1.2 if band == 0 else (3.4 if band == 1 else (2.7 if band == 2 else 2.0))
        for x in range(16):
            plank.put(x, y, ramp_at(PIER_WOOD, t + (h01('pp', x // 2, y) - 0.5) * 0.45))
        if band == 2:
            plank.put((y * 3 + 2) % 16, y, P.CHARCOAL[1])
            plank.put((y * 3 + 10) % 16, y, P.CHARCOAL[1])
    write_cube('pier_timber_planks', plank)
    _export_slab(write_json, 'pier_timber_slab', 'pier_timber_planks',
                 {'bottom': f'{BLK}pier_timber_planks', 'top': f'{BLK}pier_timber_planks', 'side': f'{BLK}pier_timber_planks'})

    pil_side = Canvas(16, 16)
    for x in range(16):
        for y in range(16):
            pil_side.put(x, y, ramp_at(PILING_WOOD, 2.2 + (h01('pil', x, y // 2) - 0.5) * 0.7))
    soft_weather(pil_side, 0, 10, 15, 15, NET_GREEN[0], 0.25, 0.30, 'pil-m', from_top=False)
    pil_top = Canvas(16, 16)
    soft_stone(pil_top, PILING_WOOD, 0, 0, 15, 15, 'pil-t', base=2.6, contrast=0.35)
    bevel(pil_top, PILING_WOOD, 0, 0, 15, 15, 1, 1)
    write_tex('block/pier_piling_side', pil_side)
    write_tex('block/pier_piling_top', pil_top)
    write_json('models/block/pier_piling.json', {
        'parent': 'minecraft:block/cube_column',
        'textures': {'end': f'{BLK}pier_piling_top', 'side': f'{BLK}pier_piling_side'},
    })
    write_json('models/block/pier_piling_horizontal.json', {
        'parent': 'minecraft:block/cube_column_horizontal',
        'textures': {'end': f'{BLK}pier_piling_top', 'side': f'{BLK}pier_piling_side'},
    })
    write_json('blockstates/pier_piling.json', {
        'variants': {
            'axis=x': {'model': f'{BLK}pier_piling_horizontal', 'x': 90, 'y': 90},
            'axis=y': {'model': f'{BLK}pier_piling'},
            'axis=z': {'model': f'{BLK}pier_piling_horizontal', 'x': 90},
        }
    })
    write_json('models/item/pier_piling.json', item_block(f'{BLK}pier_piling'))

    truss = Canvas(16, 16, fill=(0, 0, 0, 0))
    for i in range(16):
        truss.put(i, 0, SAFETY_ORANGE[3]); truss.put(i, 1, SAFETY_ORANGE[2])
        truss.put(i, 14, SAFETY_ORANGE[2]); truss.put(i, 15, SAFETY_ORANGE[1])
        truss.put(0, i, SAFETY_ORANGE[3]); truss.put(1, i, SAFETY_ORANGE[2])
        truss.put(14, i, SAFETY_ORANGE[2]); truss.put(15, i, SAFETY_ORANGE[1])
        # Diagonal X brace
        truss.put(i, i, SAFETY_ORANGE[4])
        if i + 1 < 16:
            truss.put(i, i + 1, SAFETY_ORANGE[2])
        truss.put(i, 15 - i, SAFETY_ORANGE[3])
    write_tex('block/gantry_steel_truss', truss)
    write_json('models/block/gantry_steel_truss.json', {
        'parent': 'minecraft:block/cube_all',
        'render_type': 'minecraft:cutout',
        'textures': {'all': f'{BLK}gantry_steel_truss'},
    })
    write_cube_bs('gantry_steel_truss')
    write_json('models/item/gantry_steel_truss.json', item_block(f'{BLK}gantry_steel_truss'))

    # --- 4. Maritime, fishing-village & industrial props (11 blocks) ------------------------------------------------
    bollard = Canvas(16, 16)
    metal(bollard, P.CHARCOAL, 0, 0, 15, 15, 'bol', base=2)
    bollard.hline(0, 15, 2, IDEA_YELLOW[4])
    bollard.hline(0, 15, 3, IDEA_YELLOW[3])
    write_tex('block/mooring_bollard', bollard)
    write_hblock('mooring_bollard', {'m': f'{BLK}mooring_bollard', 'd': f'{BLK}dark_iron'},
                 [box_el((2, 0, 2), (14, 3, 14), 'd', 'd', 'd', 'd'),
                  box_el((5, 3, 5), (11, 12, 11), 'm', 'm', 'm', 'd'),
                  box_el((3, 12, 3), (13, 14, 13), 'm', 'm', 'm', 'd'),
                  box_el((1, 8, 6.5), (15, 10.5, 9.5), 'd', 'd', 'd', 'd')])

    fender = Canvas(16, 16)
    metal(fender, P.CHARCOAL, 0, 0, 15, 15, 'fend', base=1, scratches=0.06)
    fender.hline(2, 13, 4, P.CHARCOAL[2])
    fender.hline(2, 13, 11, P.CHARCOAL[2])
    write_tex('block/dock_rubber_fender', fender)
    write_hblock('dock_rubber_fender', {'f': f'{BLK}dock_rubber_fender', 'd': f'{BLK}dark_iron'},
                 [box_el((1, 2, 12), (15, 14, 16), 'f', 'f', 'f', 'f'),
                  box_el((2, 1, 14), (14, 2, 16), 'd', 'd', 'd', 'd'),
                  box_el((2, 14, 14), (14, 15, 16), 'd', 'd', 'd', 'd')])

    rope = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            ring = (x - 7.5) ** 2 + (y - 7.5) ** 2
            rope.put(x, y, ramp_at(ROPE_TAN, 2.0 + (ring % 3.0) * 0.7))
    write_tex('block/coiled_mooring_rope', rope)
    write_hblock('coiled_mooring_rope', {'r': f'{BLK}coiled_mooring_rope'},
                 [box_el((2, 0, 2), (14, 4, 14), 'r', 'r', 'r', 'r'),
                  box_el((3, 4, 3), (13, 6.5, 13), 'r', 'r', 'r', 'r')])

    lring = Canvas(16, 16)
    lring.rect(0, 0, 15, 15, PANEL_WARM[3])
    bevel(lring, SAFETY_ORANGE, 0, 0, 15, 15, 4, 1)
    # Orange & white circular lifebuoy inside cabinet
    lring.rect(4, 3, 11, 12, SAFETY_ORANGE[4])
    lring.rect(6, 5, 9, 10, PANEL_WARM[2])
    lring.hline(4, 5, 7, (250, 250, 250, 255))
    lring.hline(10, 11, 7, (250, 250, 250, 255))
    lring.vline(7, 3, 4, (250, 250, 250, 255))
    lring.vline(7, 11, 12, (250, 250, 250, 255))
    write_tex('block/life_ring_cabinet', lring)
    write_hblock('life_ring_cabinet', {'f': f'{BLK}life_ring_cabinet', 's': f'{BLK}quay_concrete'},
                 [box_el((1, 1, 13), (15, 15, 16), 'f', 's', 's', 's', uv=(0, 0, 16, 16))])

    fish_r = Canvas(16, 16, fill=(0, 0, 0, 0))
    fish_r.hline(0, 15, 2, PIER_WOOD[4])
    for fx in (3, 7, 11):
        fish_r.vline(fx, 3, 4, ROPE_TAN[3])
        fish_r.rect(fx - 1, 5, fx + 1, 11, GALV_STEEL[4])
        fish_r.put(fx, 12, GALV_STEEL[2])
        fish_r.put(fx - 1, 13, GALV_STEEL[3])
        fish_r.put(fx + 1, 13, GALV_STEEL[3])
    write_tex('block/fish_drying_rack', fish_r)
    write_hblock('fish_drying_rack', {'f': f'{BLK}fish_drying_rack', 'w': f'{BLK}pier_timber_planks'},
                 [box_el((1, 0, 7), (3, 16, 9), 'w', 'w', 'w', 'w'),
                  box_el((13, 0, 7), (15, 16, 9), 'w', 'w', 'w', 'w'),
                  box_el((1, 13, 7.2), (15, 15, 8.8), 'w', 'w', 'w', 'w'),
                  box_el((2, 2, 7.9), (14, 13, 8.1), 'f', 'f', 'f', 'f', uv=(2, 3, 14, 14))],
                 render_type='minecraft:cutout')

    net = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            net.put(x, y, NET_GREEN[4 if (x + y) % 2 == 0 else 1])
    for fx, fy in ((3, 3), (12, 4), (5, 12), (11, 11)):
        net.rect(fx, fy, fx + 1, fy + 1, SAFETY_ORANGE[4])
    write_tex('block/fishing_net_pile', net)
    write_hblock('fishing_net_pile', {'n': f'{BLK}fishing_net_pile'},
                 [box_el((1, 0, 1), (15, 5, 15), 'n', 'n', 'n', 'n'),
                  box_el((3, 5, 3), (13, 8, 12), 'n', 'n', 'n', 'n')])

    for st in ('on', 'off', 'broken'):
        lb = Canvas(16, 16)
        metal(lb, BRUSHED_ALU, 0, 0, 15, 15, f'lhb-{st}', base=2)
        pane = (255, 240, 170, 255) if st == 'on' else (P.CHARCOAL[2] if st == 'off' else (150, 138, 110, 255))
        lb.rect(2, 2, 13, 13, pane)
        for y in (5, 8, 11):
            lb.hline(2, 13, y, (255, 252, 224, 255) if st == 'on' else BRUSHED_ALU[2])
        if st == 'broken':
            lb.rect(4, 3, 9, 10, P.CHARCOAL[0])
        write_tex(f'block/lighthouse_beacon_lamp_{st}', lb)
        write_json(f'models/block/lighthouse_beacon_lamp_{st}.json', block_model(
            {'l': f'{BLK}lighthouse_beacon_lamp_{st}', 'm': f'{BLK}dark_iron'},
            [box_el((0, 0, 0), (16, 2, 16), 'm', 'm', 'm', 'm'),
             box_el((0, 14, 0), (16, 16, 16), 'm', 'm', 'm', 'm'),
             box_el((1, 2, 1), (15, 14, 15), 'l', 'l', 'm', 'm', uv=(0, 0, 16, 16))]))
    write_state_bs('lighthouse_beacon_lamp', 'state', ('on', 'off', 'broken'))
    write_json('models/item/lighthouse_beacon_lamp.json', item_block(f'{BLK}lighthouse_beacon_lamp_on'))

    for st in ('on', 'off', 'broken'):
        ps = Canvas(16, 16)
        col = SAFETY_ORANGE[4] if st == 'on' else (SAFETY_ORANGE[1] if st == 'off' else P.CHARCOAL[1])
        ps.rect(0, 0, 15, 15, col)
        if st == 'on':
            ps.rect(4, 4, 11, 11, IDEA_YELLOW[5])
        write_tex(f'block/port_warning_strobe_{st}', ps)
        write_json(f'models/block/port_warning_strobe_{st}.json', block_model(
            {'l': f'{BLK}port_warning_strobe_{st}', 'd': f'{BLK}dark_iron'},
            [box_el((5, 5, 13), (11, 11, 16), 'd', 'd', 'd', 'd'),
             box_el((6, 6, 9), (10, 10, 13), 'l', 'l', 'l', 'l')]))
    write_state_bs('port_warning_strobe', 'state', ('on', 'off', 'broken'))
    write_json('models/item/port_warning_strobe.json', item_block(f'{BLK}port_warning_strobe_on'))

    winch = Canvas(16, 16)
    metal(winch, IDEA_BLUE, 0, 0, 15, 15, 'win', base=2)
    bevel(winch, IDEA_BLUE, 0, 0, 15, 15, 4, 0)
    write_tex('block/dock_cargo_winch', winch)
    write_hblock('dock_cargo_winch', {'b': f'{BLK}dock_cargo_winch', 'r': f'{BLK}coiled_mooring_rope', 'd': f'{BLK}dark_iron'},
                 [box_el((1, 0, 2), (15, 3, 14), 'd', 'd', 'd', 'd'),
                  box_el((2, 3, 4), (5, 13, 12), 'b', 'b', 'b', 'b'),
                  box_el((11, 3, 4), (14, 13, 12), 'b', 'b', 'b', 'b'),
                  box_el((5, 5, 5), (11, 11, 11), 'r', 'r', 'r', 'r')])

    mani = Canvas(16, 16)
    metal(mani, SAFETY_ORANGE, 0, 0, 15, 15, 'man', base=3)
    mani.hline(0, 15, 4, P.IRON[1])
    mani.hline(0, 15, 11, P.IRON[1])
    write_tex('block/fuel_pipe_manifold', mani)
    write_hblock('fuel_pipe_manifold', {'p': f'{BLK}fuel_pipe_manifold', 'd': f'{BLK}dark_iron', 'r': f'{BLK}led_red_off'},
                 [box_el((1, 0, 3), (15, 2, 13), 'd', 'd', 'd', 'd'),
                  box_el((2, 2, 4), (6, 14, 8), 'p', 'p', 'd', 'd'),
                  box_el((10, 2, 8), (14, 14, 12), 'p', 'p', 'd', 'd'),
                  box_el((1, 8, 5), (15, 11, 10), 'd', 'd', 'd', 'd')])

    for sym in ('anchor', 'customs', 'crane', 'cargo', 'hazard', 'pier'):
        write_tex(f'block/port_sign_{sym}', _draw_port_sign(sym))
        write_json(f'models/block/port_wayfinding_sign_{sym}.json', block_model(
            {'f': f'{BLK}port_sign_{sym}', 'd': f'{BLK}dark_iron'},
            [box_el((1, 2, 15), (15, 14, 16), 'f', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('port_wayfinding_sign', 'symbol', ('anchor', 'customs', 'crane', 'cargo', 'hazard', 'pier'))
    write_json('models/item/port_wayfinding_sign.json', item_block(f'{BLK}port_wayfinding_sign_anchor'))

    # --- 5. Industrial & mixed-cargo searchable containers (9 blocks) -----------------------------------------------
    tbox = Canvas(16, 16)
    metal(tbox, GOSHAN_RED, 0, 0, 15, 15, 'tbox', base=3)
    for dy in (4, 8, 12):
        tbox.hline(2, 13, dy, P.CHARCOAL[0])
        tbox.hline(5, 10, dy - 1, GALV_STEEL[4])
    bevel(tbox, GOSHAN_RED, 0, 0, 15, 15, 4, 1)
    write_tex('block/industrial_toolbox', tbox)
    write_hblock('industrial_toolbox', {'f': f'{BLK}industrial_toolbox', 'd': f'{BLK}dark_iron', 'r': f'{BLK}shipping_container_red'},
                 [box_el((1, 0, 2), (15, 11, 14), 'f', 'r', 'd', 'd', uv=(0, 0, 16, 16))])

    mpc = Canvas(16, 16)
    metal(mpc, P.IRON, 0, 0, 15, 15, 'mpc', base=2)
    bevel(mpc, SLATE_ARCH, 0, 0, 15, 15, 4, 1)
    mpc.hline(2, 13, 4, IDEA_YELLOW[4])
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
        rivet(mpc, GALV_STEEL, rx, ry)
    write_tex('block/mechanical_parts_crate', mpc)
    write_hblock('mechanical_parts_crate', {'f': f'{BLK}mechanical_parts_crate', 's': f'{BLK}dark_iron'},
                 [box_el((1, 0, 2), (15, 12, 14), 'f', 'f', 's', 's', uv=(0, 0, 16, 16))])

    mjc = Canvas(16, 16)
    metal(mjc, GALV_STEEL, 0, 0, 15, 15, 'mjc', base=3)
    bevel(mjc, GALV_STEEL, 0, 0, 15, 15, 4, 1)
    mjc.rect(5, 4, 10, 8, IDEA_YELLOW[4])
    mjc.vline(7, 5, 7, P.CHARCOAL[0])
    mjc.put(12, 9, LED_GREEN[3])
    mjc.put(12, 11, LED_RED[3])
    write_tex('block/marine_junction_cabinet', mjc)
    write_hblock('marine_junction_cabinet', {'f': f'{BLK}marine_junction_cabinet', 's': f'{BLK}dark_iron'},
                 [box_el((1, 0, 2), (15, 16, 16), 'f', 's', 's', 's', uv=(0, 0, 16, 16))])

    scrate = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            scrate.put(x, y, ramp_at(PIER_WOOD, 3.3 + (h01('scrt', x, y // 2) - 0.5) * 0.45))
    bevel(scrate, ROPE_TAN, 0, 0, 15, 15, 4, 1)
    for i in range(2, 14):
        scrate.put(i, i, PIER_WOOD[2])
        scrate.put(i, 15 - i, PIER_WOOD[2])
    # Red export seal stamp
    scrate.rect(10, 2, 13, 4, RUST_CONT[4])
    write_tex('block/shipping_crate', scrate)
    write_hblock('shipping_crate', {'c': f'{BLK}shipping_crate'}, [full_cube_el('c', 'c', 'c', 'c')])

    espal = Canvas(16, 16)
    espal.rect(0, 0, 15, 15, IDEA_BLUE[3])
    espal.hline(0, 15, 0, PIER_WOOD[3])
    espal.hline(0, 15, 14, PIER_WOOD[2])
    espal.hline(0, 15, 15, PIER_WOOD[1])
    for x in (3, 12):
        espal.vline(x, 1, 13, (220, 236, 248, 255))
    espal.rect(5, 4, 10, 9, IDEA_YELLOW[4])
    write_tex('block/export_supply_pallet', espal)
    write_hblock('export_supply_pallet', {'p': f'{BLK}export_supply_pallet', 'w': f'{BLK}pier_timber_planks'},
                 [full_cube_el('p', 'p', 'p', 'w')])

    # cargo_rack (IndustrialShelfBlock: stocked/empty/collapsed)
    def _export_cargo_rack() -> None:
        stocked = Canvas(16, 16)
        stocked.rect(0, 0, 15, 15, P.CHARCOAL[1])
        cols = (RUST_CONT[4], IDEA_BLUE[4], IDEA_YELLOW[4], GALV_STEEL[4])
        for sy in (2, 7, 12):
            stocked.hline(1, 14, sy + 2, SAFETY_ORANGE[4])
            for idx, bx in enumerate((2, 6, 10)):
                stocked.rect(bx, sy, bx + 2, sy + 1, cols[(idx + sy) % len(cols)])
        bevel(stocked, SAFETY_ORANGE, 0, 0, 15, 15, 4, 1)
        write_tex('block/cargo_rack_stocked', stocked)
        empty = Canvas(16, 16)
        empty.rect(0, 0, 15, 15, P.CHARCOAL[1])
        for sy in (2, 7, 12):
            empty.hline(1, 14, sy + 2, SAFETY_ORANGE[2])
        bevel(empty, SAFETY_ORANGE, 0, 0, 15, 15, 3, 1)
        write_tex('block/cargo_rack_empty', empty)
        for cond in ('empty', 'stocked', 'collapsed'):
            tf = f'{BLK}cargo_rack_stocked' if cond == 'stocked' else f'{BLK}cargo_rack_empty'
            els = ([box_el((0, 0, 0), (16, 8, 16), 'f', 'w', 'w', 'w', uv=(0, 0, 16, 16))]
                   if cond == 'collapsed'
                   else [box_el((0, 0, 1), (16, 16, 16), 'f', 'w', 'w', 'w', uv=(0, 0, 16, 16))])
            write_json(f'models/block/cargo_rack_{cond}.json', block_model({'f': tf, 'w': f'{BLK}dark_iron'}, els))
        write_state_bs('cargo_rack', 'condition', ('empty', 'stocked', 'collapsed'))
        write_json('models/item/cargo_rack.json', item_block(f'{BLK}cargo_rack_stocked'))

    _export_cargo_rack()

    clocker = Canvas(16, 16)
    metal(clocker, SKIFF_BLUE, 0, 0, 15, 15, 'clk', base=2)
    bevel(clocker, SKIFF_BLUE, 0, 0, 15, 15, 4, 0)
    for y in (3, 5, 7):
        clocker.hline(4, 11, y, P.CHARCOAL[0])
    clocker.vline(12, 9, 11, GALV_STEEL[5])
    write_tex('block/crew_locker', clocker)
    write_hblock('crew_locker', {'f': f'{BLK}crew_locker', 's': f'{BLK}dark_iron'},
                 [box_el((1, 0, 2), (15, 16, 16), 'f', 's', 's', 's', uv=(0, 0, 16, 16))])

    cfcab = Canvas(16, 16)
    metal(cfcab, SLATE_ARCH, 0, 0, 15, 15, 'cfcab', base=3)
    for dy in (2, 7, 12):
        cfcab.rect(2, dy, 13, dy + 3, SLATE_ARCH[4])
        cfcab.hline(6, 9, dy + 1, GALV_STEEL[5])
        cfcab.put(12, dy + 1, CARD_PURPLE[4])
    write_tex('block/customs_file_cabinet', cfcab)
    write_hblock('customs_file_cabinet', {'f': f'{BLK}customs_file_cabinet', 's': f'{BLK}dark_iron'},
                 [box_el((1, 0, 2), (15, 16, 16), 'f', 's', 's', 's', uv=(0, 0, 16, 16))])

    ccase = Canvas(16, 16)
    metal(ccase, P.CHARCOAL, 0, 0, 15, 15, 'ccase', base=1)
    bevel(ccase, SLATE_ARCH, 0, 0, 15, 15, 3, 0)
    ccase.hline(3, 12, 7, CARD_PURPLE[4])
    ccase.rect(4, 5, 5, 9, CARD_GOLD[4])
    ccase.rect(10, 5, 11, 9, CARD_GOLD[4])
    write_tex('block/contraband_case', ccase)
    write_hblock('contraband_case', {'f': f'{BLK}contraband_case', 'd': f'{BLK}dark_iron'},
                 [box_el((2, 0, 4), (14, 7, 12), 'f', 'd', 'f', 'd', uv=(0, 0, 16, 16))])

    # --- 6. Multi-cell wrecked vehicles (2) -------------------------------------------------------------------------
    _export_forklift(write_tex, write_json)
    _export_fishing_skiff(write_tex, write_json)

    return written
