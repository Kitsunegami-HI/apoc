"""The palettes every asset draws from (design doc, art: ash for blood, the magitech city's tuff, copper, amethyst and
calcite, and the blue-violet of a spell core).

Each ramp runs dark to light and shifts hue as it goes: shadows lean cool (blue, violet), lights lean warm, the way
pixel art keeps a few colours from looking flat. Assets pick indices from these ramps instead of inventing colours, so
a whole set stays in one palette and a resource pack can swap a ramp to recolour it.
"""
from __future__ import annotations

from dataclasses import dataclass


def rgb(hex_colour: str) -> tuple[int, int, int, int]:
    h = hex_colour.lstrip('#')
    return int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255


@dataclass(frozen=True)
class Ramp:
    """Colours from dark to light. Indexing clamps, so shading can push past either end safely."""
    name: str
    hexes: tuple[str, ...]

    def __getitem__(self, i: int) -> tuple[int, int, int, int]:
        return rgb(self.hexes[max(0, min(len(self.hexes) - 1, i))])

    def __len__(self) -> int:
        return len(self.hexes)


def ramp(name: str, *hexes: str) -> Ramp:
    return Ramp(name, hexes)


# --- Flesh of the infected --------------------------------------------------------------------------------------
# Cool ash: grey-white with a dead blue-green cast; the default skin.
ASH = ramp('ash', '#1b1c21', '#2f3137', '#474a50', '#62666a', '#7f8483', '#9da19d', '#bbbdb5', '#d8d8ce')
# Warm ash: beige-grey, more like burnt flesh than a corpse.
ASH_WARM = ramp('ash_warm', '#211d1d', '#383231', '#524a46', '#6d645d', '#8a8078', '#a69c91', '#c2b9ad', '#dad3c7')
# Corpse blue: an infection further along, cold and bloodless.
ASH_BLUE = ramp('ash_blue', '#181b28', '#282d40', '#3d465b', '#566175', '#717c8f', '#8e98a9', '#adb5c2', '#cdd3dc')

# --- The spell core and its cracks -------------------------------------------------------------------------------
# Blue-violet: what glows (core, cracks, mana).
MANA = ramp('mana', '#1f1650', '#33288a', '#4f44c8', '#6f6ef5', '#98a3ff', '#c3ceff', '#eef2ff')
# The dark of a crack where it does not glow: a violet-black fissure.
FISSURE = ramp('fissure', '#120d1f', '#1f1736', '#2f2450', '#43376b')
# The core crystal's own (unlit) colour.
CRYSTAL = ramp('crystal', '#1a1238', '#2b1f5c', '#40308a', '#5a47b5', '#7e6ad8', '#a898ef')

# --- Blood, replaced -----------------------------------------------------------------------------------------------
# Ash grime: dried ash where blood would be.
GRIME = ramp('grime', '#191615', '#2a2523', '#3c3532', '#514945', '#685f59')
# Mana blood: the alternative, blue where blood would be.
MANA_BLOOD = ramp('mana_blood', '#141a40', '#212c68', '#304298', '#4a62c4', '#7090e4')

# --- The magitech city -------------------------------------------------------------------------------------------
TUFF = ramp('tuff', '#262826', '#363935', '#4a4e48', '#60645c', '#777c71', '#909588', '#aaae9f')
COPPER = ramp('copper', '#33190f', '#522818', '#783c22', '#a0532f', '#c46f40', '#dd9361', '#efbb8e')
VERDIGRIS = ramp('verdigris', '#16272a', '#203a39', '#2e544e', '#3f7165', '#56917f', '#78b29b', '#a2d0bb')
AMETHYST = ramp('amethyst', '#1e1230', '#311f4e', '#4a2e72', '#674199', '#8659bf', '#a77ddc', '#cba8f0', '#ead8fc')
CALCITE = ramp('calcite', '#5f5f5b', '#7b7b76', '#999993', '#b4b4ad', '#cbcbc4', '#dfdfd8', '#efefe9')
IRON = ramp('iron', '#17181b', '#25272b', '#363a3f', '#4b5056', '#63696f', '#7e848a', '#9fa4a9')
WOOD = ramp('wood', '#1f1510', '#33231a', '#4a3324', '#634630', '#7c5a3d', '#957152', '#ae8a6a')

# --- Cloth: old work and everyday clothes, faded ------------------------------------------------------------------
NAVY = ramp('navy', '#14161f', '#1e2230', '#2a3043', '#394158', '#4c5570', '#636c87', '#7e869d')
RUST = ramp('rust', '#25150f', '#3b2116', '#57311e', '#744528', '#915a33', '#ab7346', '#c38f62')
# Work orange, sun-faded and filthy: a coverall's orange that has gone most of the way to brown.
WORK = ramp('work', '#1e1611', '#30231a', '#463225', '#5e4331', '#77553d', '#906a4d', '#a9845f')
OLIVE = ramp('olive', '#1a1c15', '#282b20', '#3a3e2e', '#4e533e', '#646a50', '#7d8366', '#989e80')
LINEN = ramp('linen', '#4c4b44', '#67655b', '#848174', '#a29e8e', '#bcb8a5', '#d2cdb9', '#e3dfcc')
TEAL = ramp('teal', '#11201f', '#1a302e', '#264440', '#345a54', '#47746c', '#5f8f86', '#7eaaa0')
CHARCOAL = ramp('charcoal', '#111113', '#1a1b1e', '#25262a', '#313237', '#3f4046', '#505158', '#64656c')
DENIM = ramp('denim', '#151b28', '#202a3e', '#2d3a53', '#3e4d69', '#53637f', '#6d7c96', '#8b98ad')
LEATHER = ramp('leather', '#18110d', '#261b14', '#38281d', '#4d3828', '#634a36', '#7c5e46', '#957659')
HAIR_DARK = ramp('hair_dark', '#0f0f11', '#19191c', '#242427', '#303034', '#3e3e43', '#4f4f55')
HAIR_DUST = ramp('hair_dust', '#1d1a17', '#2c2722', '#3d362f', '#50473e', '#655a4f', '#7c7062')
HAIR_GREY = ramp('hair_grey', '#2a2a2c', '#3c3c3f', '#515155', '#68686c', '#828286', '#9d9da0')

# --- Interface -----------------------------------------------------------------------------------------------------
PANEL = ramp('panel', '#0b0c0f', '#121318', '#1a1c22', '#24272e', '#30343c')

# Health on the body HUD, three schemes the owner picks from (worst to best; dark grey = disabled, last = lethal).
HEALTH_SCHEMES = {
    'A': {'name': '常规', 'ramp': ('#b8322a', '#d0722c', '#d8b23a', '#a6c04a', '#5fae4e'),
          'disabled': '#2c2d31', 'lethal': '#6e1414'},
    'B': {'name': '灰烬', 'ramp': ('#8c3a26', '#b5642e', '#cf9a4c', '#c9c2a8', '#e2e0d6'),
          'disabled': '#25262a', 'lethal': '#5a1e12'},
    'C': {'name': '魔力', 'ramp': ('#7a2f9e', '#9550c4', '#8c80e8', '#9fb6f2', '#d8e6ff'),
          'disabled': '#22222c', 'lethal': '#4a1460'},
}

# The ramps the sample sheet shows, in groups.
SHEET_GROUPS = [
    ('感染体皮肤', [ASH, ASH_WARM, ASH_BLUE]),
    ('术式核与裂纹', [MANA, CRYSTAL, FISSURE]),
    ('血 → 灰', [GRIME, MANA_BLOOD]),
    ('魔导城市', [TUFF, COPPER, VERDIGRIS, AMETHYST, CALCITE, IRON, WOOD]),
    ('旧职业服装', [WORK, NAVY, RUST, OLIVE, LINEN, TEAL, CHARCOAL, DENIM, LEATHER]),
    ('发色', [HAIR_DARK, HAIR_DUST, HAIR_GREY]),
]
