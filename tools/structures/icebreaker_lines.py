"""Yukishiro (ゆきしろ), the icebreaker: every number of her. Her lines, her decks with their rooms and doors, the one source of radiation aboard, what
lies where in the broken plant and on the ice. build_icebreaker.py builds her by it, icebreaker_rooms.py furnishes her, and what is checked is checked by it.

X 0 at the stem, 155 at the stern; Y 0 the layer of the sea ice, one stands on it at 1; Z starboard < 0 < port. So her bow is to the west and her
starboard side to the north: on a plan with the bow at the left starboard is above.
"""
from __future__ import annotations

import math

LONG, KEEL, DECK = 156, -8, 8
# What the template may take up, her and the ice they worked on: x0 x1 z0 z1, and the lowest and the highest layer.
FOOT, LOW, TOP = (-12, 163, -38, 30), -11, 51

# ---- radiation: the port reactor; the dose a second at its middle, quiet and bright; and one round of it, in seconds: four minutes
SOURCE, RADIUS, QUIET, BRIGHT = (94, -5, 5), 17, 8.0, 24.0
ROUND = dict(quiet=165, rise=15, bright=45, fall=15)
# What is seen and heard of its flares (``glow``, dev.apoc.facility.radiation.Glow), from the middle of its block: the middle of the pit's water, how far that goes,
# how high the beam stands (lower, the house hides it from the bow); the way the knocking runs, from amidships to the bow; two corners of the hull it is heard in.
GLOW = dict(pit=(0, 5.4, 0), wide=3.5, high=96, pipes=[(-14, 11, -5), (-34, 11, -5), (-52, 11, -5), (-70, 12, -5), (-88, 14, -5)], hull=[(-94, -4, -20), (62, 38, 10)])


def far(at) -> float:
    """From the source to the feet of who stands in the middle of the cell ``at``: that is where he is asked."""
    return math.dist((at[0], at[1] - 0.5, at[2]), SOURCE)


def dose(at, bright: bool = False) -> float:
    d = far(at)
    return (BRIGHT if bright else QUIET) * (1 - 0.9 * d / RADIUS) if d <= RADIUS else 0.0


def hot(at) -> bool:
    return far(at) <= RADIUS


def worst(at) -> float:
    """The most he takes wherever in the cell he stands."""
    return max(dose((at[0] + a, at[1], at[2] + b)) for a in (-0.45, 0.45) for b in (-0.45, 0.45))


# ---- her lines
_LAST = {-8: 134, -7: 137, -6: 139, -5: 141, -4: 143, -3: 146, -2: 149, -1: 152, 0: 154}
_BEAM = {-8: 9, -7: 11, -6: 12, -5: 13, -4: 13}


def sheer(x: int) -> int:
    """The top layer of her deck."""
    return 10 if x <= 10 else 9 if x <= 22 else DECK


def stem(y: int) -> float:
    return 10 - y if y >= 0 else 10 - 2.4 * y


def half(x: int, y: int) -> int:
    """Half her breadth at ``x`` on the layer ``y``; -1 where there is nothing of her. Sharp at the deck, full below: a wedge over a spoon."""
    s, e = stem(y), _LAST.get(y, 155)
    if x < math.floor(s) or x > e:
        return -1
    beam, h = _BEAM.get(y, 14) + 0.45, min(1, (y - KEEL) / (DECK - KEEL))
    b = beam * (1 - (1 - min(1, (x - s + 1) / (33 + 7 * h))) ** 2) ** (0.86 + 0.16 * h)
    if y >= 1:
        b -= 3.6 * max(0, (x - 139) / 16) ** 2.6
    else:
        b *= (1 - (1 - min(1, (e - x + 1) / (26 + 3 * y / -8))) ** 2) ** 0.62
    if y >= 5 and 28 <= x <= 35:                                # flat for eight blocks: her name goes there
        b = 13.4
    return max(0, math.floor(b))


def solid() -> set[tuple[int, int, int]]:
    """Every cell of her hull, up to her deck."""
    return {(x, y, z) for y in range(KEEL, 11) for x in range(LONG) if y <= sheer(x) for z in range(-half(x, y), half(x, y) + 1)}


# ---- decks. A room: (name, x0, x1, z0, z1, kind, what is told there), its clear inside. kinds: room; hall, more than one deck high; way, a passage or a
# platform; lock, two layers nobody breaks all round; lock1, airtight; wet, under water; void, open to what is below. A door: (x, z, kind) in a wall: door; ice,
# shut in clear ice; gate, the reactor hall's; bolt; purple, gold: a badge; key: her own; open. ``stand``: where one's feet are, ``plate``: the floor's layer.
DECKS = [
    dict(key="D0", name="底舱", stand=-6, high=4, plate=-7, rooms=[
        ("备用柴油机室", 44, 60, -10, 10, "room", "两台机器油表到底"),
        ("压载泵舱", 62, 80, -10, 10, "room", "霜到一半停住，再往后墙是湿的"),
        ("堆舱（灌满海水）", 84, 107, -9, 9, "wet", ""),
        ("主汽轮机舱（两层高）", 111, 132, -10, 10, "hall", "两台机组，表都归零"),
        ("泵房", 111, 117, -10, -3, "lock1", "地上一口水，通到海里")],
        doors=[(61, 0, "door"), (118, -7, "door")]),
    dict(key="D1", name="下层", stand=-1, high=4, plate=-2, rooms=[
        ("前货舱（两层高）", 24, 41, -12, 12, "hall", "给观测站的木箱，没送到"),
        ("米库（连冷库）", 43, 53, 3, 12, "room", "一袋不剩，钩子也空着"),
        ("蓄电池间（连配电）", 43, 56, -12, -3, "room", "架子全空，电瓶搬去带水泵了"),
        ("船员室", 61, 71, -12, -8, "room", "收拾过，柜门都敞着"),
        ("靠堆的船员室", 73, 80, -2, 10, "room", "床垫全搬走了"),
        ("", 43, 59, -1, 1, "way", ""), ("", 58, 60, -6, 1, "way", ""), ("走廊", 60, 77, -6, -4, "way", ""), ("", 64, 66, -4, 7, "way", ""),
        ("堆舱（水面在 0）", 84, 107, -9, 9, "wet", ""),
        ("", 111, 132, -10, 10, "void", ""),
        ("值班室", 118, 125, 4, 10, "room", "隔窗看机舱"),
        ("机舱上空的走道", 111, 132, -2, 2, "way", ""),
        ("推进电机舱", 134, 145, -11, 11, "room", "三台电机，三根轴")],
        doors=[(42, 0, "door"), (48, 2, "door"), (48, -2, "door"), (57, 2, "door"), (65, -7, "door"), (72, 4, "door"), (122, 3, "door"), (133, 0, "door")]),
    dict(key="D2", name="中层", stand=4, high=4, plate=3, rooms=[
        ("水手长库", 14, 22, -9, 9, "room", "缆绳全盘好"),
        ("", 24, 41, -12, 12, "void", ""), ("前货舱上空", 24, 41, -1, 1, "way", ""),
        ("中央操作室", 45, 58, -11, -5, "lock", "左边的表全碎，右边全好"),
        ("大浴场", 43, 53, 3, 12, "room", "一池水冻成透明的冰"),
        ("防护库", 61, 65, 3, 12, "room", "防化服架子大半空了"),
        ("", 43, 60, -1, 1, "way", ""), ("", 61, 63, -8, 1, "way", ""), ("走廊", 63, 71, -8, -6, "way", ""), ("", 65, 71, -13, -10, "way", ""), ("", 63, 71, -1, 1, "way", ""),
        ("卫生通过间", 73, 81, -8, 10, "room", "闸门口堆着袋子，淋浴架一直开着"),
        ("右舷通道", 72, 109, -13, -11, "way", ""), ("左舷通道", 74, 109, 12, 13, "way", ""),
        ("", 84, 107, -9, 9, "void", ""), ("前平台", 84, 88, -9, 9, "way", ""), ("栈桥", 84, 107, -1, 1, "way", ""), ("后平台", 104, 107, -2, 9, "way", ""),
        ("燃料库", 103, 106, -8, -5, "lock", ""),
        ("", 110, 111, -13, 13, "way", ""), ("", 112, 122, -2, 0, "way", ""), ("", 120, 122, -2, 2, "way", ""), ("走廊", 122, 133, 1, 2, "way", ""),
        ("潜水库", 113, 121, -12, -4, "room", "挂架空了一格，地上一摊冰"),
        ("船货库", 125, 129, -9, -5, "lock", "没送出去的物资"),
        ("后船员室", 113, 118, 2, 11, "room", "铺位都在，有人睡着"),
        ("舵机舱", 135, 149, -9, 9, "room", "舵打在正中")],
        doors=[(23, 0, "door"), (42, 0, "door"), (52, -4, "purple"), (52, -3, "purple"), (52, -2, "purple"), (48, 2, "door"), (57, 2, "door"), (62, 2, "door"), (69, 2, "door"),
               (68, -9, "door"), (72, -7, "door"), (83, 0, "gate"), (74, 11, "door"), (110, -12, "bolt"), (104, -4, "gold"), (104, -3, "gold"), (117, -3, "door"), (117, 1, "door"),
               (127, -4, "key"), (127, -3, "key"), (127, -2, "open"), (127, -1, "open"), (127, 0, "open"), (134, 1, "door"),
               (86, -13, "door"), (98, -11, "door"), (86, 12, "door"), (98, 13, "door")]),
    dict(key="M", name="主甲板", stand=9, high=3, plate=8, rooms=[
        ("大食堂", 39, 53, 0, 13, "room", "椅子都收走了，只剩一桌：七把椅子，六只碗"),
        ("厨房", 39, 48, -13, -2, "room", "大锅不在灶上"),
        ("更衣室", 50, 62, -13, -3, "room", "正门。鞋架空了，柜里一只开着的计数器"),
        ("行李间", 64, 75, -13, -6, "room", "一地带不走的东西"),
        ("", 55, 65, -1, 1, "way", ""), ("走廊", 64, 75, -4, -2, "way", ""), ("", 64, 66, -4, 1, "way", ""), ("", 69, 71, -1, 1, "way", ""),
        ("洗手间", 61, 65, 3, 13, "room", "龙头都开着一点"),
        ("机修间（连吊索库）", 113, 125, -10, 10, "room", "车床上夹着做到一半的东西"), ("", 132, 132, 3, 3, "way", "")],
        doors=[(54, 0, "door"), (57, -14, "door"), (49, -8, "door"), (38, -8, "door"), (57, -2, "door"), (70, -5, "door"), (57, 2, "door"), (63, 2, "door"), (69, 2, "door"),
               (76, -3, "door"), (112, -6, "door"), (126, 3, "door"), (133, 3, "door")]),
    dict(key="H2", name="楼二层：医务。尾楼：机库、停机坪", stand=13, high=3, plate=12, rooms=[
        ("手术室", 39, 47, -13, -3, "room", "手术床还能用"), ("录像室", 39, 47, -1, 13, "room", "一角榻榻米，带子停在一半"),
        ("病房", 51, 62, -13, -6, "room", "四张床，四杯水，门外系着绳"), ("药房（连诊室）", 64, 75, -13, -6, "room", "碘片、抗辐射药"),
        ("", 49, 73, -4, -2, "way", ""), ("回廊", 49, 50, -4, 9, "way", ""), ("图书廊", 52, 75, 9, 13, "room", "一排长窗，书一本没掉"), ("", 72, 73, -4, 7, "way", ""),
        ("洗衣间", 61, 65, 0, 7, "room", "工装还晾着"),
        ("机库", 113, 132, -7, 7, "hall", "空的，系留链摆在地上")],
        doors=[(48, -4, "door"), (48, 6, "door"), (62, -3, "door"), (56, -5, "door"), (70, -5, "door"), (51, 9, "door"), (58, 8, "door"), (70, 8, "door"), (63, 8, "door"),
               (73, 8, "door"), (63, -1, "door")]),
    dict(key="H3", name="楼三层：冻住的一层", stand=17, high=3, plate=16, rooms=[
        ("走廊是一条冰河", 40, 54, -1, 1, "way", ""), ("", 53, 55, -4, 1, "way", ""), ("", 54, 72, -4, -2, "way", ""), ("", 55, 57, -1, 2, "way", ""),
        ("没走成的", 40, 46, -10, -3, "room", "箱子捆好了，还在床上"), ("早就空着的", 48, 51, -10, -3, "room", "只有床板"), ("收拾到一半", 56, 63, -10, -6, "room", "柜子倒空，照片还贴着"),
        ("教英语的", 65, 72, -10, -6, "room", "墙上全是生词条"), ("两个人合住的", 40, 53, 3, 10, "room", "一根绳子分成两半"), ("大通铺", 61, 72, 0, 10, "room", "窗破了，雪堆到床沿")],
        doors=[(43, -2, "ice"), (50, -2, "door"), (60, -5, "ice"), (68, -5, "door"), (47, 2, "ice"), (63, -1, "door"), (73, -3, "door")]),
    dict(key="H4", name="楼四层：士官", stand=21, high=3, plate=20, rooms=[
        ("冰情观测室", 40, 52, -10, 10, "room", "冰芯按厚薄排好，最后一根比人高"),
        ("走廊", 54, 68, -1, 1, "way", ""), ("士官室", 54, 60, -10, -3, "room", "制服挂得很正"), ("士官室", 62, 68, -10, -3, "room", "桌上一盘下到一半的棋"),
        ("风机室", 61, 68, 3, 10, "room", "滤网糊满了霜")],
        doors=[(53, 0, "door"), (57, -2, "door"), (65, -2, "door"), (57, 2, "door"), (65, 2, "door"), (69, 0, "door")]),
    dict(key="H5", name="楼五层：船长", stand=25, high=3, plate=24, rooms=[
        ("船长室", 42, 48, -8, -4, "lock", ""), ("通信室", 52, 59, -10, -2, "room", "耳机挂好"), ("大副室", 40, 53, 3, 10, "room", "床没睡过"), ("走廊", 40, 59, 0, 1, "way", "")],
        doors=[(45, -3, "key"), (45, -2, "key"), (45, -1, "open"), (55, -1, "door"), (47, 2, "door"), (57, 2, "door"), (60, 0, "door")]),
    dict(key="B", name="驾驶台", stand=29, high=4, plate=28, rooms=[
        ("驾驶台", 40, 50, -10, 10, "room", "一床铺盖，一只碗，全船唯一一片热的暖气"), ("", 40, 45, -14, -10, "way", ""), ("", 40, 45, 10, 14, "way", ""),
        ("海图室", 52, 59, -10, 0, "room", "航线画到这里为止"), ("", 52, 54, 2, 10, "way", ""), ("", 52, 59, 9, 10, "way", "")],
        doors=[(51, 5, "door"), (51, -5, "door"), (54, 1, "door"), (60, 9, "door")]),
]
# The stairs, each in a well five by five: its north-west corner; and where it stops: how high one stands there, and at which end its landing is (n: to starboard).
STAIRS = {"fore": (55, 3, [(-6, "n"), (-1, "n"), (4, "n"), (9, "n"), (13, "s"), (17, "n"), (21, "n"), (25, "n"), (29, "n")]),
          "mid": (67, 3, [(-6, "n"), (-1, "n"), (4, "n"), (9, "n"), (13, "s")]),
          "aft": (127, 3, [(-6, "n"), (-1, "n"), (4, "n"), (9, "n"), (13, "s")])}

# ---- over her deck. A storey: (deck, x0, x1, half, floor plate, roof plate); flush with her sides below, it steps back only towards the stern.
HOUSE = [("M", 38, 76, 14, 8, 12), ("H2", 38, 76, 14, 12, 16), ("H3", 39, 73, 11, 16, 20), ("H4", 39, 69, 11, 20, 24), ("H5", 39, 60, 11, 24, 28), ("B", 39, 60, 11, 28, 33)]
AFT = [("M", 112, 133, 11, 8, 12), ("H2", 112, 133, 8, 12, 18)]
TOWER = (62, 68, -3, 3, 24, 40)                                 # the vent tower, with the crow's nest on it: x0 x1 z0 z1, the roof it stands on, its top plate
PAD = (134, 154, 13, 12)                                        # the helicopter deck: x0 x1, half, plate
CALL = (144, 12, 0)                                             # its middle: raid's pickup beacon
GAP = range(24, 28)                                             # in the port bulwark, before her name: the ice comes up to it
DOOR, LANDING = 57, (56, 59)                                    # her side door, and the landing before it

# ---- the waist, x 78 to 112: the reactor hall, its hatches, the ice beside it. All of it is in the third tile and in functions of its own (``waist_``), so that
# a second, torn one can be written from the same numbers.
WAIST = (78, 112)
HATCH = {"port": (90, 98, 1, 9), "starboard": (90, 102, -9, -1)}   # of the port one's covers the aftermost still lies there, over the lid
POTS = {"port": (94, 5), "starboard": (94, -5)}                 # the two vessels, seven across
CORE = (-6, -3)                                                 # the lattice in the port one, its layers
FLOOD = (101, 103, -1, 1)                                       # the sea cock he opened, in her bottom amidships
SPILL = [(97, 4), (98, 3), (98, 4), (99, 2), (99, 3), (100, 1), (100, 2), (100, 0)]   # what ran out of the port vessel over the hall's floor to it
STUCK = (92, 6, -2, 1)                                          # x, z, from y to y: a bundle drawn half out and left, its head over the water
STAGE = (99, 100, -1, 1, -10)                                   # the diver's stage on its chains under the sea cock: x0 x1 z0 z1, its layer
LID = {99: 3, 100: 3, 101: 3, 102: 4, 103: 4, 104: 4, 105: 4}   # the port vessel's lid, thrown aft: x -> its layer; round (102, 5)
HORNS = [(65, 41, 0), (39, 34, 0), (122, 19, 0)]                 # on the vent tower, over the bridge, on the after house
PLANK = [(90, 5), (91, 5)]                                      # from where they tipped the ice, over the pit
WELL = (112, 113, -5, -4)                                       # the pump room's, down to the sea
TROUGH = (81, 97, 17, -6)                                       # the port plant's cooling water came out here: x0 x1, out to z, its floor's layer
TONGUE = (100, 104, 30)                                         # clear ice reaches out to there: x0 x1, z
# Where six sunken stand on the bed round the light, however deep that is: a marker each, which the structure type puts there (outlying in her structure's file).
SIX = [(99, -4), (97, 3), (103, 5), (106, 2), (106, -2), (102, -5)]

# ---- on the ice to starboard
BELL = (111, 115, -22, -18, -8, -5)                             # the diving bell: x0 x1 z0 z1 y0 y1
HOLE = (113, 114, -21, -20)
PANES = [(120, -34), (125, -35), (130, -34), (135, -35), (140, -34)]   # clear ice a body long, five of them; the sixth lies across
SIXTH = (111, 112, -32)
FLAGS = 94                                                      # one for each turn at the pump
WAY_OUT = [(-8, -2), (-17, 2), (-26, -2)]                       # and three from the bow into ice nobody broke: those who could walk went there
