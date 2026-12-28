# tools/structures：固定建筑和屋里的陈设

哨塔、医院、地堡、商场、港口这些固定建筑，由这里的 Python 脚本搭好，写成结构模板 `.nbt`。脚本和模板都提交。**不要手改模板**，也不要在游戏里改完再存回来：下次跑脚本就没了。

做成什么样算好、为什么这样摆，见[场景美术规范](../../docs/scene-content.md)的“屋里”“玩法”两节。这里只讲怎么做。看图的工具见 [tools/preview](../preview/README.md)，家具和方块怎么画见 [tools/art/KIT.md](../art/KIT.md)，城镇里的楼见 [tools/city](../city/README.md)，每座建筑的设计见[策划案](../../docs/design/魔导末世%20搜打撤整合包%20策划案%20v0.3.md)的 apoc-facility 一章。

几个词，下面一直用：

- **块**：大建筑切成的一个个模板，每个不超过 48×48×48，生成时用拼图方块（jigsaw）拼回去。
- **模板池**（`template_pool`）：一份 JSON，写这一块用哪个模板、配哪个处理器。
- **处理器**（`processor_list`）：生成时改方块的规则，比如换上别的 mod 的方块、做成废墟。
- **标记**：模板里留空的一格，生成时由处理器换成 raid 的刷怪标记或巢穴标记。

- [跑一遍](#跑一遍)
- [有哪些脚本](#有哪些脚本)
- [做一间屋子](#做一间屋子)
- [摆东西的工具](#摆东西的工具)
- [墙、地、顶、窗](#墙地顶窗)
- [家具的尺寸](#家具的尺寸)
- [密度、灯、直线怎么数](#密度灯直线怎么数)
- [灯和带电的东西](#灯和带电的东西)
- [看图](#看图)
- [箱子](#箱子)
- [锁着的房间](#锁着的房间)
- [怪、武器、辐射](#怪武器辐射)
- [废墟版](#废墟版)
- [海上的：船、筏子、沉船](#海上的船筏子沉船)
- [新加一座建筑](#新加一座建筑)
- [脚本查什么，不查什么](#脚本查什么不查什么)

## 跑一遍

在仓库根目录跑，一座建筑一个脚本，没有参数：

```
uv run --no-project --python 3.14 python -B -X utf8 tools/structures/build_clinic.py
```

- **用 Python 3.14。** Windows 上的 3.14 用另一种压缩库，3.12 写出的模板内容一样、字节不同：固定建筑的 169 个模板里有 167 个会显示成改过。只有千两屋（`build_senryou_ya.py`）入库的那份是 3.12 写的，下次用 3.14 重跑会变一次字节。
- 不装别的库。uv 是 [tools/art](../art/README.md) 也在用的那个。`-B` 是不留 `__pycache__`，`.gitignore` 里没有写它。
- **什么都没改时跑一遍，`git status` 应该是干净的。** 改之前先这样试一次，确认环境对。
- 检查没过就停在那里，报出坐标和原因，模板不写。林地、沙漠两版先后写，第二版才报错时第一版已经写了：修好再跑，或者用 git 还原。
- 商场约半分钟，基地、大港约 10 秒，其余几秒。

## 有哪些脚本

### 固定建筑

都在 `apoc-facility`，脚本是 `build_<建筑>.py`，模板在 `data/apoc_facility/structure/<建筑>/`。“箱子”是没锁的 + 锁着的，“够得着”是有没有逐个查箱子和门都走得到（`assert_all_in_reach`）。

| 建筑 | 大小 | 块数 | 摆设写在 | 工具 | 箱子 | 数目写死在 | 够得着 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `watch_outpost` 哨塔 | 21×15×19 | 1 | 脚本里 | 直接 `b.set` | 6 + 3 | 没有 | 不查 |
| `road_outpost` 路卡 | 31×13×19 | 1 | 脚本里 | room_kit | 6 + 3 | 没有 | 查 |
| `small_camp` 小型营地 | 27×10×25 | 1 | 脚本里 | 直接 `b.set` | 7 + 3 | 脚本 | 不查 |
| `safehouse` 安全屋 | 23×26×21 | 1 | 脚本里 | 直接 `b.set` | 5 + 5 | 没有 | 不查 |
| `strongpoint` 据点 | 47×14×43 | 1 | 脚本里 | room_kit | 14 + 5 | 脚本 | 查 |
| `clinic` 路边诊所 | 33×12×28 | 1 | 脚本里 | room_plans | 10 | 测试 | 不查 |
| `triage_camp` 分诊营地 | 32×10×30 | 1 | 脚本里 | room_plans | 8 | 测试 | 不查 |
| `quarantined_building` 隔离楼 | 36×19×34 | 1 | 脚本里 | room_plans | 11 + 2 | 测试 | 不查 |
| `general_hospital` 综合医院 | 64×28×64 | 4 | `hospital_rooms.py` | room_plans | 30 + 17 | 测试、磁卡测试 | 不查 |
| `bio_lab` 生物研究所 | 64×46×64 | 9 | `bio_lab_rooms.py` | room_plans | 17 + 19 | 测试、磁卡测试 | 不查 |
| `bunker` 地堡 | 64×59×64 | 13 | `bunker_rooms.py` | room_kit | 53 + 20 | 磁卡测试（脚本只要求没锁的不少于 20） | 查 |
| `prepper_bunker` 求生者地堡 | 64×28×64 | 4 | `prepper_rooms.py` | room_kit | 84 + 16 | 测试 | 查 |
| `military_base` 军事基地 | 96×48×96 | 11 | `base_rooms.py` | room_kit | 28 + 17 | 脚本、磁卡测试 | 查 |
| `mega_mall` 购物中心 | 160×32×128 | 20 | `mall_rooms.py` | room_kit | 304 + 20 | 测试、磁卡测试 | 查 |
| `fishing_pier` 渔港栈桥 | 36×22×44 | 1 | `coast_rooms.py` | fitter | 11 | 脚本、测试、磁卡测试 | 不查 |
| `coastal_lighthouse` 灯塔 | 40×38×46 | 1 | `coast_rooms.py` | fitter | 13 + 3 | 脚本、测试、磁卡测试 | 不查 |
| `cargo_wharf` 驳船码头 | 64×28×64 | 4 | `coast_rooms.py` | fitter | 35 + 5 | 脚本、测试、磁卡测试 | 不查 |
| `oyster_raft` 养蚝筏 | 34×13×26 | 1，三种摆法 | 脚本里 | fitter | 4 | 脚本 | 查（会游泳） |
| `icebreaker` 破冰船 | 176×63×69 | 9 | 前楼 `icebreaker_house.py`，主甲板以下、尾楼和甲板上 `icebreaker_below.py`（逐间写在 `WORTH`），堆舱这些 `icebreaker_rooms.py`，炸完的船腰 `icebreaker_torn.py`；数都在 `icebreaker_lines.py` | room_kit | 75 + 17（前楼 29 + 4，下面 33 + 9，堆舱这些 13 + 4） | 脚本 | 查（会游泳） |
| `container_port` 集装箱港 | 160×38×160 | 25 | `port_rooms.py` | fitter | 134 + 18 | 脚本（只查锁着的）、测试、磁卡测试 | 不查 |
| `town_workshop` 郊外铁工所 | 36×16×32 | 1 | 脚本里 | factory_kit + room_kit | 12 | 脚本、测试、磁卡测试 | 查 |
| `relay_substation` 变电中继所 | 44×26×40 | 1 | 脚本里 | factory_kit + room_kit | 17 + 3 | 脚本、测试、磁卡测试 | 查 |
| `chemical_plant` 化工厂 | 128×44×128 | 16 | `chemical_plant_rooms.py`、`chemical_plant_yard.py` | room_kit | 108 + 20 | 脚本、测试、磁卡测试 | 查 |

- “测试”是 `<建筑>GameTests.java`，海岸四座合在 `CoastalStructureGameTests`，铁工所、变电所合在 `FactoryStructureGameTests`；“磁卡测试”是 `KeycardGameTests`，按每种锁后面几个来数。策划案和几个 `*_rooms.py` 开头的说明里也写着总数，一起改。
- 海岸四座、铁工所、变电所、化工厂、养蚝筏只有一版，其余都有林地 `woodland`、沙漠 `desert` 两版。两版的陈设是同一段代码，只换墙和地的材料。
- 每个脚本最后都有一遍 `audit()`（地堡的叫 `_audit_bunker`），查三样：方块和状态对不对；锁着的房间封没封死（`locked_seeds`，每间写里面的一格）；从大门外（`entrance_seed`）走不走得到手写的一串坐标（`unlocked_targets`）。
- 另外还查：基地和据点的武器、探照灯各几件；求生者地堡的吊轨全通电、电机 4 台；安全屋把木门和钉板窗当成空的再走一遍，看怪到不到得了发电机；医疗五座、商场、安全屋的发电机前面和一侧有没有空。
- 化工厂的脚本分五个文件：`build_chemical_plant.py` 定标记、毒气、检查和导出，`chemical_plant_shell.py` 是外壳和外墙，`chemical_plant_floors.py` 是楼板、楼梯、锁房、地下，`_yard.py` 是室外的东西，`_rooms.py` 一间屋一个函数。外墙用 `Face`：告诉它朝哪边、在哪一面，再往上分柱、开窗、挂东西。它另外查：整个盒子写满（写了 `earthwork` 的建筑都要，不然坡地上露出一格厚的土墙）、没有露着的生土、天窗背后通到屋里、多格的东西不跨拼块、不进毒气也走得到总控室。
- 写死的不只是箱子数：测试里还有门扇数（`MedicalBuildingGameTests.LEAVES`）、车占的格数、要走到的点。挪了东西先搜对应的测试。

### 别的结构

| 脚本 | 做什么 | 大小 | 看哪份 |
| --- | --- | --- | --- |
| `build_anomaly_spots.py` | 异象点 13 个 | 13×14×13 到 15×28×15 | [异象内容](../../docs/anomaly-content.md) |
| `build_anomaly_well.py`、`build_anomaly_corridor.py` | 黑井 3 个、回廊 2 个 | 23×48×23、24×48×24 | 同上 |
| `build_anomaly_floating_tower.py`、`build_anomaly_still_street.py` | 浮楼、静止街区各 3 个 | 最大 48×48×48 | 同上 |
| `build_wild_nest.py` | 野外巢穴：肉丘、巢坑各 2 个 | 20×11×21、24×16×24 | 策划案“野外巢穴” |
| `build_sea_tests.py` | GameTest 用的沉船、长船壳、栈桥、浮标 | 最大 160×21×48 | 脚本开头 |
| `build_senryou_ya.py` | 千两屋的货车 | 4×5×7 | 脚本开头；先导出 `tools/art` 的贴图 |

跑法一样。浮楼约一分钟，黑井、回廊、静止街区各约 20 秒。

### 公用的文件

| 文件 | 里面有什么 |
| --- | --- |
| `nbt_writer.py` | 48 格以内的建筑 `StructureBuilder`；方块的各种表（整块的、挂墙的、能搜的、多格的）；审核 `audit_blockstates`；箱子标记 `loot_marks`；写 NBT |
| `jigsaw_writer.py` | 更大的建筑 `VoxelWorld`，和切块、写模板池的 `export_jigsaw_tiles` |
| `room_kit.py` | 摆屋子的工具，新房间用它；查走不走得到的 `assert_all_in_reach`，数密度的 `count` |
| `sea_kit.py`、`water.json` | [船壳、灌水、查漏、会游泳的审核](#海上的船筏子沉船)；水对每种方块怎样 |
| `factory_kit.py` | 48 格以内的工厂：按话写方块的 `Site`（`put`、`box`、`windows`、`frayed`），连成排的摆横了、柱子底下是空的、挂在窗上、灯没写状态都报错的 `check()`，写模板、模板池和处理器的 `export()` |
| `room_plans.py`、`fitter.py` | 另外两套摆屋子的工具，改老建筑时照旧用 |
| `anomaly_parts.py`、`anomaly_dug.py`、`anomaly_shards.py` | 异象结构的 |

### 哪些是脚本写的，哪些是手写的

| | 单块的 8 座 | 基地 | 地堡、灯塔、渔港、铁工所、变电所、养蚝筏、`export_jigsaw_tiles` 的 7 座 |
| --- | --- | --- | --- |
| 模板 `structure/` | 脚本 | 脚本 | 脚本 |
| 模板池 `worldgen/template_pool/` | 手写 | 脚本 | 脚本 |
| 处理器 `worldgen/processor_list/` | 手写 | 手写 | 脚本 |
| 结构、结构集、群系标签 | 手写 | 手写 | 手写 |

脚本写的那些，跑的时候会清空或覆盖，手改的会丢。

**标记的坐标在哪**：处理器由脚本写的，坐标也在脚本里（`SPAWN_MARKERS`、`NEST_MARKERS`、`SURGERY_BEDS`，商场还有 `INFECTED_AT`、`BOSS_AT`）。单块的 8 座和基地在处理器 JSON 里（写的是那一块自己的坐标，从 0 数），摆设代码不知道它们在哪，摆的时候自己避开。

## 做一间屋子

坐标：x 往东，z 往南，y 往上，从建筑的西北角数起；y = 0 是室外地面那层方块（海边是水面），站在上面是 1。下面说的 y 都是脚站的那一格，不是地板。

按这个顺序，前一步没定不做下一步：

1. **写一句话：这是什么屋，最后出了什么事。** 写在这一段代码上面当注释。例子（`bunker_rooms.py` 食堂）：`the range and the hatch, and two long tables they left in the middle of a meal`。后面每摆一样都问它证明了哪半句。
2. **大厅先隔开。** 三四百格的一间没有合理的用途，摆多少都空。隔墙用 `b.fill`、`room_plans.partition` 或 `Fitter.wall`（留门洞写 `doors=`），玻璃用 `room_plans.glaze`；布帘 `ward_curtain`、矮屏风 `cubicle_partition` 也算。样子见 `base_rooms.py` 的 `partition()`：指挥部分成门厅、作战室、指挥官办公室、通讯室。
3. **门、窗、楼梯先放好，标记的坐标先定，再建 `Rooms`**（[room_kit](#room_kit) 里摆东西的那个）。它一建好就记下哪里不能放东西，之后加的门它不知道。
4. **换地面、墙和顶**：`r.floor`、`r.walls`，按用途挑一套，见[墙、地、顶、窗](#墙地顶窗)。
5. **沿墙和墙角摆满。** 能搜的放在它该在的那一排里：文件柜挨着办公桌，药柜在护士站后面。
6. **中间只放几件半人高的**：背靠背的长椅、一排柜台、一托盘货。大厅留 2 格宽的路，屋里留 1 格。
7. **墙上挂东西**，在脸的高度（脚上一格、两格）：公告板、钟、导视牌、开关箱、管线。军队、医院、港口的牌子不写字，用图形：`military_sign`、`hospital_wayfinding_sign`、`port_wayfinding_sign`，画什么写在 [`symbol`](#要自己挑的状态)。
8. **灯**，见[下面](#灯和带电的东西)。
9. **地上的碎屑，每样有出处。** 碎玻璃在破窗下；血迹从门口连到出事的地方；纸在桌子边。都穿得过，可以放在门口。
10. **看图**：门口一张，最远的角一张。改到不看注释也说得出是什么屋。

**走廊、能穿过去的集装箱、上得去的平台也按这十步做。** 样子：

- 走廊：`hospital_rooms.py` 每层的 `The spine` 一段和 `corridor_walls()`。长椅、推床、导视牌、灭火器一段一段放，中间用防火门截断。每层挂不同的东西。
- 集装箱：`port_rooms.py` 的 `through_containers()`。每个写一行来历（“运给没开成的分公司的办公家具”），里面不放能搜的，始终留一条过得去的路。
- 地上不许放东西的走廊（吊轨下面、首领的场地）：只在墙上做，见 `prepper_rooms.py` 的 `corridors()`。

### 从头到尾的例子

一间保安室，不碰任何模板。存成 `build/preview/room.py`（`build/` 不进仓库，没有就先建 `mkdir -p build/preview`）：

```python
"""保安室：一个人守夜，等换班的一直没来。"""
import sys
from pathlib import Path

sys.path.insert(0, "tools/structures")
from nbt_writer import StructureBuilder, loot_marks
from room_kit import SHELF, Rooms, assert_all_in_reach, count

b = StructureBuilder(13, 6, 13)
b.fill(0, 0, 0, 12, 0, 12, "apoc_facility:weathered_concrete")
b.fill(0, 1, 0, 12, 5, 10, "apoc_facility:weathered_concrete")
b.clear_air(2, 1, 2, 10, 4, 8)                                 # 屋里：x 2..10，z 2..8，脚下 y=1
b.clear_air(6, 1, 9, 6, 2, 9)
b.clear_air(0, 1, 11, 12, 5, 12)
b.place_wood_door(6, 1, 10, "minecraft:spruce_door", "south")  # 门、窗和标记先定，再摆东西
b.clear_air(3, 2, 10, 4, 3, 10)
b.fill(3, 2, 9, 4, 3, 9, "apoc_facility:window_sliding", {"facing": "south", "condition": "whole"})

r = Rooms(b, markers=[(8, 1, 6)])
r.walls(2, 1, 2, 10, 8, 1, "bunker_dado_concrete", openings=True)  # 墙裙，一格高
r.plan(2, 1, 2, """
    b F B B . . k k c
    # . . . . . . k .
    . . . . . . . . n
    d . . . . . . . n
    . . . . . . . . .
    w . . . . . . . .
    g . . . . . . . P
""", {"b": "bunk north", "F": ("steel_wardrobe south", loot_marks(base=16)), "B": SHELF.format("south") + " x2",
      "k": "crate_stack north", "c": "paper_box_stack south", "d": "desk east", "n": "waiting_bench west",
      "w": "water_dispenser_military east", "g": "mall_trash_bin east", "P": "planter north"})
r.set("bunker_wall_clock", 2, 3, 5, "east", state="off")
r.set("military_bulletin_board", 10, 2, 5, "west")
for x, z in ((4, 6), (5, 7), (7, 4)):
    r.set("scattered_papers", x, 1, z, "north")
r.lamps(4, [(4, 4), (8, 6)], broken=[(8, 6)])
r.done()                                                       # 放不下的在这里一次报全

b.audit(locked_seeds=[], entrance_seed=(6, 1, 11), unlocked_targets=[(6, 1, 5)])
assert_all_in_reach(b.cells, b.get, [(6, 1, 11)], b._has_support)
b.write_nbt(Path("build/preview/room.nbt"))
print(count(b, 2, 1, 2, 10, 8))                                # 密度、灯、直线
```

再存一份 `build/preview/room.json`，门口一张、远处的角一张：

```json
{"scene": [{"file": "build/preview/room.nbt", "at": [0, 0, 0]}],
 "shots": [
  {"out": "build/preview/room_door.png", "eye": [6.5, 2.62, 8.9], "look": [5.5, 1.6, 3], "fov": 80, "width": 1000, "height": 640},
  {"out": "build/preview/room_corner.png", "eye": [10.2, 2.62, 4.4], "look": [3, 1.4, 6.5], "fov": 80, "width": 1000, "height": 640}]}
```

在仓库根目录跑。拍图要有 JDK，这台机器上还要构建过一次仓库：

```
uv run --no-project --python 3.14 python -B -X utf8 build/preview/room.py
bash tools/preview/preview.sh build/preview/room.json
```

图是 `build/preview/room_door.png` 和 `room_corner.png`。

`markers` 只是让那一格和旁边一圈空着，模板里什么也不写，图上也没有。真正的标记写在处理器里，见[怪、武器、辐射](#怪武器辐射)。

## 摆东西的工具

### room_kit

`Rooms(b, markers=…, keep=…)`。`markers` 是刷怪标记和巢穴标记的坐标，`keep` 是另外要空着的格：首领的场地、吊轨下面、没有门板的门洞、卷帘门前后。它自己只认得有门板的门。

| 函数 | 做什么 |
| --- | --- |
| `plan(x0, y, z0, 图, 图例)` | 从上往下看的平面图，一个字符一格，从北到南一行行。`.` 不动；`#` 表示“这里已经有东西”，图画错位时会报错，拿它对准床脚、柱子。能搜的在图例里写成 `("名字 朝向", loot_marks(base=16))` |
| `put(什么, x, y, z, loot)`、`things(y, (什么, x, z, loot), …)`、`row(什么, x0, y, z0, x1, z1, step)` | 一件；零散的几件；一排。`loot` 可以不写 |
| `set(名字, x, y, z, 朝向, …)` | 一件，用在墙上的 |
| `lamps(y, [(x, z), …], broken=, off=, name=)` | 吊灯，上面没有顶就报错。默认 `industrial_lamp` |
| `floor(…)`、`walls(…)` | 换地面和顶、换墙，见[墙、地、顶、窗](#墙地顶窗) |
| `tray(…)`、`stencil(…)` | 顶上一溜桥架；墙上地上刷的字和箭头 |
| `done()` | **一定要调**。放不下的都记着，到这里才报；不调就悄悄少了东西 |

`plan`、`put`、`things`、`row` 里一样东西写成 `名字 朝向 状态=值 x2`，`x2` 是摞两个；`a + b` 是 b 放在 a 上。名字不带命名空间就是 `apoc_facility`。另有几个现成的：

| 写法 | 放什么 | 坐标是 |
| --- | --- | --- |
| `desk east` | 办公桌、显示器、椅子，人坐在朝向那一边；加 `bare` 只有桌子 | 桌子 |
| `bunk`、`stretcher`、`bed`、`ward` | 上下铺、担架、军用病床、病床，都是两格 | 枕头，朝向是枕头那一边 |
| `locker`、`case`、`tank` | 高柜、长枪箱、标本柱 | 下半格；左半格；下半格 |
| 多格的（车、CT 机、被褥……） | 整件 | 顺着它的朝向看，左下角最前面那一格 |

**朝向是正面朝的那一边**：柜子和机器是有门、有屏的那边，椅子是坐着的人看的那边，挂墙的是离开墙的那边。挨着桌子的 `folding_chair` 必须朝桌子（哪些算桌子见表 `TABLE_BLOCKS`），不然审核报错；歪着放的用 `swivel_chair`。

**床头靠墙，床脚朝屋里**：靠北墙的床写 `bunk north`。写反了，床脚伸进墙里，这里会报 `… is there`。用 `b.place_ward_bed`、`b.place_military_bed` 直接放的不报：墙被换成半张床，从外面看是个洞。

常用的几种架子有现成的词：`SHELF`（空书架）、`RACK`、`EMPTY`（有货、空的托盘货架）、`BARE`、`FALLEN`（空的、塌的工业货架），都不能搜；`STOCKED` 是能搜的工业货架。用法 `SHELF.format("south") + " x2"`。

#### 要自己挑的状态

不写就是方块自己的默认。值写错了审核会报，并列出能写的；状态的名字写错了不报，照默认画；`blood_decal` 两样都不报。别的方块有哪些状态，看 `assets/apoc_facility/blockstates/<名字>.json`。

| 方块 | 状态 |
| --- | --- |
| `military_sign` | `symbol=` `hazard`、`radiation`、`restricted`、`shield` |
| `hospital_wayfinding_sign` | `symbol=` `biohazard`、`biolab`、`clinic`、`pharmacy` |
| `port_wayfinding_sign` | `symbol=` `anchor`、`cargo`、`crane`、`customs`、`hazard`、`pier` |
| `mall_wayfinding_sign` | `symbol=` `anchor_red`、`anchor_green`、`anchor_blue`、`electronics`、`food`、`parking` |
| `weapon_rack` | `display=` `rifle`（默认）、`shotgun`、`smg`、`empty` |
| 货架、书架 | `condition=` `stocked`（默认，[能搜](#能搜的)）、`empty`、`collapsed`；`steel_bookshelf` 没有塌的，`pallet_rack` 是 `loaded`、`empty` |
| `sandbag` | `layers=` 1–3，`damaged=` `true`、`false` |
| `roller_shutter` | `state=` `closed`、`half`、`open`、`bent` |
| `blood_decal` | `amount=` 1–3。没有朝向：`r.set("blood_decal", x, y, z, None)` |
| `concrete_rubble` | `size=` `small`、`medium`、`large` |
| 刷的字和箭头 | 用 `r.stencil(…)`，名字在 `STENCILS` |
| 带电的 | `state=`，见[灯和带电的东西](#灯和带电的东西) |

### 三套工具差在哪

新房间一律用 room_kit。另外两套查得少：

| | room_kit | fitter | room_plans |
| --- | --- | --- | --- |
| 和别的东西抢一格 | 报 | 报 | 报，当场停 |
| 放在标记上或旁边一圈（3×3，两格高） | 报 | 报 | **不知道** |
| 挡在门前门后 | 报（卷帘门不算） | **不知道** | **不知道** |
| 脚下没有地 | 不查 | 不查 | 报（上下铺、担架、多格的除外） |
| 平面图错位 | `#` 对 | 没有平面图 | 只查每行一样长 |
| 图里写能搜的 | 可以 | — | 不行，另用 `put(…, loot=)` |
| 一次报全 | `done()` | `done()` | 碰到第一处就停 |

所以改医院、研究所、诊所、分诊营地、隔离楼时，标记和门口要自己避开，坐标见[标记的坐标在哪](#哪些是脚本写的哪些是手写的)。

### 直接放大件

`nbt_writer.py` 里的函数，要的格子被占就报错。只看有碰撞的：地上的纸、血迹会被悄悄盖掉，所以先放大件，再放碎屑。

| 函数 | 放什么 | 坐标是 |
| --- | --- | --- |
| `big(b, 名字, x, y, z, 朝向, loot)` | `BIG_SPECS` 里的 | 顺着朝向看的左下角最前面那格 |
| `tall_machine(…, state)` | `vending_machine`、`display_cooler`，标记写在下半格 | 下半格 |
| `long_bed(…, high)` | `bunk_bed_frame`、`field_stretcher`，`high=2` 是双层 | 枕头那格 |
| `b.place_bulkhead_3x3(…)` | 三格宽的 `heavy_bulkhead_door`。`VoxelWorld` 和地堡有，`StructureBuilder` 没有 | 顺着朝向看的左下角 |
| `b.place_airlock_2x3(…)`、`b.place_double_swing_door(…)` | 两格宽三格高的气闸门；双开门 | 同上 |

重型门要整扇放。只放其中几格，它永远打不开。

`b.set`、`b.fill`、`b.place_door`、`b.place_ward_bed`、`b.place_military_bed`、`b.place_tall_locker` 不看原来有什么，直接盖掉。

## 墙、地、顶、窗

现在的屋子用的材料，一间挑一行：

| 用在 | 地 | 墙脚一格 | 往上 | 顶 |
| --- | --- | --- | --- | --- |
| 营房、岗哨、地堡、走廊 | `weathered_concrete` | `bunker_dado_concrete` | `weathered_concrete` | `weathered_concrete` |
| 病房、诊室 | `clinical_tile` | `hospital_dado_tile` | `clinical_tile` | `acoustic_ceiling_tile` |
| 盥洗间、厨房 | `clinical_tile` | `clinical_tile` | `clinical_tile` | `weathered_concrete` |
| 实验室 | `cleanroom_floor_tile` | `cleanroom_dado_panel` | `cleanroom_wall_panel` | `cleanroom_wall_panel` |
| 住处、值班室 | `tatami`，木地板 `town_wood_slab type=double` | `town_wood_siding` | `town_plaster_white`、`town_plaster_ochre` | `acoustic_ceiling_tile`、`weathered_concrete` |
| 办公楼、海关 | `mall_terrazzo_tile` | `town_plaster_white` | `town_plaster_white` | `quay_concrete` |
| 商场 | `mall_terrazzo_tile` | `mall_cladding_ivory`，各家店 `_red`、`_blue`、`_green` | 同墙脚 | `weathered_concrete` |
| 仓库、车间 | `quay_concrete` | `quay_concrete` | `town_corrugated_rust`、`town_corrugated_blue` | `town_roof_felt` |
| 船舱 | `deck_plate` | `hull_plating` | `hull_plating` | `deck_plate` |

- **地和顶**：`r.floor(2, 0, 2, 10, 8, "clinical_tile")`，y 是地板那一层；换顶就写顶那一层。
- **墙**：`r.walls(2, 1, 2, 10, 8, 1, "hospital_dado_tile", openings=True)`，y 是脚下那一格，接着是几格高、换成什么。墙脚和上面分两次写。`openings=True` 连门窗旁边的一起换；不写的话门窗两边各留一条素混凝土，地堡就留着。
- 只换素混凝土和地堡墙裙（表 `PLAIN_WALLS`、`PLAIN_FLOORS`），别的材料不动，也不报。墙的另一边不是整块方块的也不换，怕隔壁看见，所以要换的墙砌两格厚；一格厚的隔墙，砌的时候就用那种材料。
- 木地板是双层的半砖，不在 `FULL_CUBE_BLOCKS` 里，刷怪和巢穴标记脚下的那一格要换成别的。老建筑铺的还是原版木板，别照抄。

| 窗 | 状态 | 用在 |
| --- | --- | --- |
| `window_sliding` 推拉窗 | `condition=` `whole`、`broken`、`boarded` | 住处、病房、小屋 |
| `window_ribbon` 带形窗 | 同上 | 办公楼、仓库，横着连成一条 |
| `window_frosted` 磨砂窗 | 同上，没有 `boarded` | 厕所、浴室 |
| `shopfront_glass` 店面玻璃 | 同推拉窗 | 店面 |
| `boarded_window` 木板封窗 | `broken=` `true`、`false` | 路卡、据点、安全屋 |
| `mall_storefront_glass` | 自己和邻居接上 | 屋里的玻璃隔断。底下那格每隔几块印着一张 閉店セール，只给店面用；办公室、车间朝屋里的窗用 `window_sliding` |

- `facing` 朝屋外，写法见[例子](#从头到尾的例子)。一排里好坏混着放，用 `fitter.py` 的 `Fitter(b, ()).windows("window_sliding", (3, 5), (2, 3), 9, "south", broken=(2, 3))`：坐标里的 `(3, 5)` 是从 3 到 5；`broken`、`boarded` 是第几格，从 0 数，一列里先下后上，这里是第二列的两格。
- 多数两格高，窗台比脚下高一格。窗放两格厚的墙的里面那层，斜着也看得见；放外面那层，屋里多一道能放东西的深窗台，斜着看只是个凹洞。另一层挖空。
- **`condition=broken` 没有碰撞，钻得过，也打得穿**，但要两格高、窗台只高一格，人才进得去。`assert_all_in_reach` 把它当路，`audit()` 的 `unlocked_targets` 不认。没碎的，子弹一枪打碎。`boarded_window` 破了也只剩框里一个小洞，钻不过。

## 家具的尺寸

单位是十六分之一格，一格 16。每种的碰撞箱在 `assets/apoc_facility/shapes/<名字>.json`；没有这个文件的是早一批的方块，写在 Java 里。

**桌面都在 13–14**（办公桌、折叠桌、食堂长桌、厨房台面、地图桌），所以摆在桌子上一格的显示器、纸箱会悬 2–3。这一点现在到处都有，近看才看得出。要紧的地方换台面 16 的：`reception_counter`、`canteen_counter`、`gun_workbench`。`low_table` 只有 6，上面不放东西，摆坐垫。

| | |
| --- | --- |
| 放地上，不放桌上 | `tv_old`（自带矮柜，顶 14）、`cctv_console`（自带台面） |
| 两格高的 | `home_fridge` 28、`drink_machine_*` 29、`switchgear_cabinet` 32、`vending_machine`、`display_cooler`、`tall_locker_*`、`bio_specimen_tank` |
| 更大的 | `transformer_unit` 2×2×1、`reefer_unit` 3×3×1、`ct_scanner` 和 `xray_tunnel` 3×3×3、`marine_engine` 3×3×6（宽×高×深），`futon` 1×1×2、`bicycle` 2×1×1 |
| 占一格但画得更高，头顶不能压整块方块 | `medical_screen`、`field_stove`、`decon_shower_frame`、`road_sign`、`bus_stop_sign`、`post_box`、`tv_antenna`、`laundry_rack`、`helm_wheel`、`crane_seat`、`engine_control_panel`、`izakaya_counter`、`workbench_vise`（表 `TALL_DRAWN`） |
| 上面要有东西挂着 | `chain_hoist`、`lantern_red`、`high_bay_lamp`、`ivy_hanging`（表 `HANGING_BLOCKS`）；`noren`、`cargo_net` 上面或背后有就行 |
| 背后要有墙、正面不能贴着东西 | 牌子、公告板、钟、灯箱、武器架、读卡器等（表 `WALL_MOUNTED_BLOCKS`） |
| 正面不能朝着墙 | 柜子、冰箱、电视、洗衣机等（表 `FRONT_FACING_FURNITURE`） |
| 穿得过、可以放在门口和标记旁 | 纸、血迹、碎玻璃、裂缝、焦痕、锈迹、草、布帘、墙上的管线和钟（表 `NON_COLLIDING_PASSABLE`） |

表都在 `nbt_writer.py`。新画的家具要自己加进该进的表，不加就查不出来。吊在顶下的 `industrial_lamp`、`cleanroom_light_panel`、`mall_ceiling_light`、`surgical_lamp` 和原版灯笼不在“挂着”的表里：用 `lamps()` 放才会查。

每种方块长什么样，见[方块图册](../preview/README.md#方块图册)。

## 密度、灯、直线怎么数

目标在主规范里。这里写现在的成品各是多少、怎么数出来的，数法不同就不能比。

| 建筑 | 每 100 格家具 | 两格内有东西 | 每个箱子配几格家具 | 一盏亮灯管几格 | 坏的灯 | 最长直线 |
| --- | --- | --- | --- | --- | --- | --- |
| 路卡 | 38 | 100% | 5 | 26 | 0 | 7 |
| 据点 | 28 | 93% | 5 | 14 | 0 | 13 |
| 安全屋 | 17 | 75% | 2 | 17 | 0 | 7 |
| 诊所 | 29 | 94% | 13 | 25 | 0 | 11 |
| 隔离楼 | 25 | 85% | 9 | 29 | 25% | 10 |
| 军事基地 | 21 | 78% | 16 | 31 | 26% | 31 |
| 综合医院 | 20 | 85% | 22 | 37 | 37% | 20 |
| 生物研究所 | 19 | 85% | 13 | 44 | 40% | 24 |
| 地堡 | 17 | 76% | 12 | 30 | 25% | 42 |
| 求生者地堡 | 18 | 64% | 4 | 19 | 0 | 31 |
| 驳船码头 | 17 | 75% | 7 | 46 | 30% | 24 |
| 集装箱港 | 15 | 64% | 12 | 67 | 26% | 41 |
| 铁工所（屋里） | 33 | 98% | 11 | 33 | 40% | 16 |
| 变电所（屋里） | 31 | 88% | 6 | 30 | 43% | 12 |
| 购物中心 | 13 | 60% | 18 | 67 | 19% | 144 |
| 化工厂 | 20 | 91% | 11 | 52 | 35% | 20 |

- **地面**：有顶、从外面走得到、站得住人的格，加上站着家具的格。门和三格以内的窄口把它分成一间间，不到 11 格的不算。
- **家具**：脚下那一层里有碰撞的方块，不算墙、门、窗、隔断、楼梯、灯。纸、血迹、挂在墙上的不算。占满一格的家具（柜台、木箱）要列在 `room_kit.py` 的 `SOLID_FURNITURE` 里，不然当成墙。
- **两格内有东西**：空着的地面里，以它为中心的 5×5 格里有家具的占几成。
- **灯**：`industrial_lamp`、`mall_ceiling_light`、`cleanroom_light_panel`、`high_bay_lamp`、`surgical_lamp`。`on` 和 `broken` 都算亮的，地面除以它。商场另有四分之一的灯是 `off`。
- **直线**：沿东西或南北，脚下一直空着、眼高那一格（脚上一格）没有整块方块、门、帘子，最多连着几格。数的时候碰到家具就断，打起来却看得过去：眼睛在 1.6 格高，**一格高的沙袋、箱子挡不住视线**，要挡就用两格高的：`"crate_stack x2"`、`gabion_barrier` 摞两个、一段隔板，左右错开放。例子见 `port_rooms.py` 的 `lanes()`。
- 没列的五座：哨塔、营地、分诊营地没有大过 11 格的屋子；灯塔、栈桥一共只有一百来格，数出来不作准。

最长直线超过 20 的都是没做到，别照着学。

只数一间，在脚本里写 `print(count(b, 2, 1, 2, 10, 8))`，数字是屋里的四角和脚下那一格，顺序和 `walls` 一样；只看框里，出了门的直线不算。上面例子里的保安室每 100 格 25 件、两格内有东西的占 83%，医院三楼的营地 21 件、96%，地堡食堂 27 件、92%，大港海关大厅 22 件、91%。

小屋和窄走廊比大屋密，贴着墙摆一圈就到了：现在不到 50 格的屋子中位 25 件（最低一成 10，最高一成 38），4 格宽以内的走廊 19 件（8、39），完全空着的没算。

## 灯和带电的东西

- **凡有 `state` 的都写明** `on`、`off`、`broken`。不写就按方块自己的默认，而默认不一样：灯、终端、电台、监视器、服务器柜默认开着，`field_generator`、`trailer_generator`、`field_stove`、`exhaust_fan`、`broadcast_speaker`、`pachinko_machine`、`barber_pole` 默认关着。
- **前面亮，越往里坏得越多**，`off` 只留几盏。几成坏、几格一盏，照[上面的表](#密度灯直线怎么数)。全黑的屋子要有意留，别是忘了。
- **坏灯现在不会闪。** `broken` 的灯换了模型，照样发光，和好的一样亮；闪烁的代码在 `apoc-fx`，开关 `Flicker.ON` 目前关着，等修好变暗的毛病再开。坏了还亮的：工业灯、净化灯板、商场顶灯、高棚灯、警示灯、灯箱、霓虹牌、售货机、冷柜、提款机、弹珠机、标本柱、港口的频闪灯和灯塔的灯。坏了就黑的：`surgical_lamp`、泛光灯、出口牌、终端、探照灯、高杆灯。
- `emergency_beacon` 亮着会把周围染红，只用在警戒区、红卡走廊。
- **能用的机器不当摆设。** `safehouse_generator` 只放在安全屋：谁都能启动，一开方圆 32 格、所有高度都不刷怪，玩家还挖不掉。要发电机的样子就放 `field_generator` 或 `trailer_generator`。别的机器摆之前看一眼右键会做什么。
- 高杆灯：`light_mast(b, x, y, z, 节数, 朝向)`，照亮脚下半径 24 格。基地 5 根，每根 10 节；据点 1 根，8 节；商场、大港、码头也有。
- 探照灯 `searchlight` 真的照亮前面 32 格内打到的地方，朝大门外、朝院子，别朝天，别贴墙。

## 看图

**每间至少两张：门口一张，最远的角一张。** 眼睛在脚下那一层加 1.62，视角 75–85。脚本全过时，电视飘着、阀门挂在半空、公告板挂在窗上都不会报，只有看图才看得到。预览读的是工作树里的模板，改完先跑脚本再拍。

综合医院三楼的营地，存成 `build/preview/camp.json`：

```json
{"scene": [{"structure": "apoc_facility:general_hospital", "at": [0, -6, 32]}],
 "shots": [
  {"out": "build/preview/camp_door.png", "eye": [17.5, 15.62, 16.5], "look": [10, 14.6, 14], "fov": 80, "width": 1000, "height": 640, "ambient": 0.45},
  {"out": "build/preview/camp_corner.png", "eye": [8.5, 15.62, 24.5], "look": [15, 14.6, 14], "fov": 80, "width": 1000, "height": 640, "ambient": 0.45}]}
```

```
bash tools/preview/preview.sh build/preview/camp.json
```

**`at` 要按下表写，图里的坐标才和脚本里的一样。** 大建筑从起始那一块拼起，`at` 是这一块的角在脚本坐标里的位置。写 `[0, 0, 0]` 的话，整座都偏了。

| 建筑（`structure`） | `at` | 屋里脚下的 y |
| --- | --- | --- |
| `general_hospital` | `[0, -6, 32]` | 地下 -4，一楼 2，二楼 8，三楼 14，楼顶 19 |
| `bio_lab` | `[0, -2, 0]` | 地面 2，B1 -10，B2 -26 |
| `bunker` | `[0, -2, 0]` | 地面 1，B1 -8，B2 -15，B3 -22，B4 -30，B5 -40 |
| `prepper_bunker` | `[0, -15, 0]` | 地面 1，地下 -10 |
| `military_base` | `[32, -4, 32]` | 楼里 1，锁房 2，地下 -12 |
| `mega_mall` | `[64, -7, 64]` | 车库 -5，一楼 1，二楼 9 |
| `container_port` | `[64, -7, 64]` | 地面 1，楼上 6、11、16，地下 -5，船舱 -3，船上 2、7、12、17 |
| `cargo_wharf` | `[0, -6, 0]` | 岸上 1，码头和甲板 2，货舱 -2 |
| `coastal_lighthouse`、`fishing_pier` | `[0, -6, 0]` | 岸上 1，码头 2 |
| `town_workshop` | `[0, 0, 0]` | 地面 1，阁楼和办公间的屋顶 6 |
| `relay_substation` | `[0, -2, 0]` | 一楼 1，二楼 6，楼顶 11 |
| `chemical_plant` | `[64, -6, 64]` | 地面 1，楼上和走道 7，总控室 12，反应坑 -1，罐区围堰和卸货坑 0，地下 -5 |

- 沙漠版把名字换成 `apoc_facility:<建筑>_desert`，`at` 不变。
- 单块的八座直接写 `{"template": "apoc_facility:clinic/woodland"}`，坐标就是脚本里的，`at` 不用写。屋里脚下的 y：诊所、路卡 2，隔离楼 2、8，安全屋、据点和帐篷里 1，哨塔的瞭望间 7。
- 任务里的相对路径从仓库根目录算，在那里跑。
- 一座建筑两到五秒，商场、大港也一样；同一份任务里每多一张加不到一秒，所以一座的图写在一起拍。
- 铁笼子是刷怪标记，红方块是巢穴标记，游戏里都看不见。
- 预览画不出废墟版。坏的工业灯在预览里偏暗（按 8 级算，游戏里和好的一样是 13 级）。`ambient` 调到 0.45 看得清摆设；判断暗不暗时用默认的 0.35。
- 一间间看完再看走廊：从两头各拍一张。

定稿以游戏为准，怎么在游戏里拍同一个场景见 [tools/preview](../preview/README.md#在真游戏里拍同一个场景)。

## 箱子

### 能搜的

哪些能搜、算哪种，由 `data/apoc_facility/apoc_raid/searchable_block/` 决定；脚本里的同一张表是 `nbt_writer.py` 的 `SEARCHABLE_CONTAINERS`。加一种，这两处都要改；方块不是用 `ContainerBlock`、`BigContainerBlock`、`TallMachineBlock` 写的，还要加进 `KeycardGameTests.isContainer`。

| 算什么 | 倍率 | 方块 |
| --- | --- | --- |
| 保险柜 | 2.5 | `commercial_safe` |
| 武器箱 | 1.8 | `equipment_crate`、`weapon_case_left` |
| 手提箱 | 1.8 | `transit_case`、`contraband_case`、`electronics_shelf`* |
| 补给箱 | 1.8 | `export_supply_pallet` |
| 货运木箱 | 1.5 | `shipping_crate`、`pallet_cargo`、`army_truck` |
| 弹药箱 | 1 | `ammo_crate`、`ammo_shelf` |
| 急救箱 | 1 | `first_aid_kit`、`medicine_cabinet`、`medical_refrigerator`、`crash_cart`、`pharmacy_glass_cabinet`* |
| 文件柜 | 1 | `medical_file_cabinet`、`customs_file_cabinet`、`cash_register_counter` |
| 储物柜 | 0.8 | `tall_locker_bottom`、`steel_footlocker`、`steel_wardrobe`、`crew_locker`、`tansu` |
| 杂物箱 | 0.6 | `ration_box`、`cardboard_boxes`，和这几种架子：`industrial_shelf`*、`supermarket_shelf`*、`hardware_shelf`*、`cargo_rack`*、`steel_bookshelf`* |
| 残骸、报废车辆 | 0.6 | `industrial_toolbox`、`mechanical_parts_crate`、`marine_junction_cabinet`；`kei_car`、`kei_van`、`kei_truck`、`bus_wreck`、`snowplough`、`snowed_car` |
| 杂物袋 | 0.4 | `home_fridge`、`drink_machine_*`、`vending_machine`、`display_cooler`、`chest_freezer`、`washing_machine`、`shoe_rack`、`magazine_rack`、`mailbox_bank`、`trash_bags`、`trash_cage` |

- **带 * 的只有 `condition=stocked` 能搜，不写也算有货。** 当摆设就写 `condition=empty` 或 `collapsed`。忘了写就多一个箱子，测试报错；哨塔、路卡、安全屋的数目没写死，谁也不会报，自己数。
- 没有 * 的摆出来就能搜，冰箱、洗衣机、垃圾袋也是。只要样子时换长得像的：纸箱用 `paper_box_stack`，木箱用 `crate_stack`，托盘货用 `supply_pallet`，货架用 `pallet_rack`，垃圾桶用 `mall_trash_bin`。
- 按房间放：营房是 `steel_footlocker`、`steel_wardrobe`，食堂是 `ration_box` 和货架，医务室是 `first_aid_kit`、`medicine_cabinet`，弹药点是 `ammo_crate`，车旁边是 `transit_case`、`equipment_crate`。
- 一眼就看得出好坏：武器箱、三防箱、保险柜少放、放深、放显眼；杂物箱、货架多放。不要全贴墙一排，有的要绕一下、爬一层、翻个窗。
- **改陈设时只加摆设，不加箱子。** 战利品按箱子给，多一个就多一份钱。要加，就把[上面的表](#固定建筑)里写死数目的几处一起改，再把基数调低，让总价值不变。

### 标记

一箱的预算 = 基数 × 结构 × 锁 × 容器 × 区域危险 ×（1 + 0.1 ×（区域等级 − 1））。摆的时候能标两样，其余自动算：

```python
b.set(23, 1, 9, "apoc_facility:tall_locker_bottom", {"facing": "west"}, loot_marks(base=35, lock="apoc_facility:bunker_core"))
```

- **基数** `base`：10 到 50 的整数，不标是 20。
- **锁** `lock`：算在哪种锁后面，填[锁的类别](#锁着的房间)或 `none`。不标就看箱子实际在哪几道锁里面。
- **钥匙门有时会变成普通门的建筑（哨塔、路卡、营地、据点、隔离楼）不标 `lock`。** 标了，门没锁时还按锁着的算。
- 两格的标下半边、左半边那一格。

基数越往里、越往下越高。现在用的：

| | 没锁的 | 锁着的 |
| --- | --- | --- |
| 哨塔、路卡、营地、安全屋、据点、基地 | 不标 | 不标 |
| 诊所、分诊营地、隔离楼 | 15–22 | 26 |
| 医院：一楼 → 三楼 | 14–18 → 20–24 | 22 → 36 |
| 研究所：地面、B1、B2 | 14–18、20–22、24–28 | B1 22–32，B2 36–50 |
| 地堡：地面、B1、B2、B3、B4、B5 | 10–12、14–18、22–25、26–30、32–34、40–42 | B1 18–22，B3 32–34，B4 38–40，B5 46–50 |
| 商场 | 14–26，多数 15–18 | 26–42 |
| 大港 | 地上 18–34，地下 24–32 | 28–42，总控室 50 |
| 化工厂 | 多数 20–28，毒气里和爬上去才拿得到的 28–40 | 28–42，总控室 48–50 |
| 求生者地堡：地面、地下 | 12–14、16–26 | 26–42 |
| 码头 | 16–26 | 26–30 |
| 灯塔、栈桥 | 12–20 | 22–25 |
| 铁工所、变电所 | 14–22 | 22–25 |

预算到 40 才可能出稀有，120 史诗，300 传说，550 神话；一箱最多 6 件。地堡 B1 没锁的武器箱：16 × 2.5 × 1.8 = 72。紫卡房的武器箱：50 × 2.5 × 5 × 1.8 = 1125，还没乘辐射。所以 40 以上只给最深处的几个，整层都填满，好东西就不稀罕了。结构和锁的倍率在 `apoc-raid` 的 `data/apoc_raid/apoc_raid/loot_value/default.json`，区域危险是辐射，1.3 到 2 倍。

在游戏里检查（创造模式，权限 2）：准星对着箱子，提示第二行写着“基数 35 · 锁 红卡”，没标的写“（默认）”“（自动）”；`/apoc_raid loot show` 列出每一项和算出来的预算。两件事会让人误会：自己手放的箱子写“这里不能搜”是对的，raid 记着哪些是玩家放的；用 `/place` 放出来的建筑在区块里没有记录，结构倍率和自动的锁都不算，要看这两项得找自然生成的。

## 锁着的房间

- **六面封死，两层。** 墙、地、顶、门框、角都用打不坏的方块。先用 `build_locked_vault`（军用的）或 `VoxelWorld.build_architectural_vault`（民用的），再开门。通风口用 `reinforced_vent_seal`，窗用 `reinforced_viewport` 或 `reinforced_security_glass`。`audit()` 从 `locked_seeds` 给的点往外漫，漏了或只有一层就报错。
- **屋里不超过 8000 格**，空的和摆了东西的都算。再大，找锁的代码就放弃，当成没锁（`SiteKeys.ROOM`）。基地地下那间最大：里面 49×8×20，算出来 7839 格，再挖大一点就超。
- **锁写类别**，不写是哪一座：`place_door(…, lock_categories=["apoc_facility:military_storage"])`，读卡器用 `place_reader(…, ["apoc_facility:bunker_core"])`，锁在读卡器上。`blast_airlock_door` 只能从读卡器和按钮开，旁边一定要有读卡器。钥匙只开自己那座建筑的门，磁卡不分建筑。
- **读卡器和逃生按钮管离自己最近的那道门**，每个方向 3 格以内。放在门旁边，离别的门更远。
- **只从一边开的门**（闩着的）：`vault_steel_door`，锁写 `facility_id` 一个哪里都没有的地方、`mode: keycard`、不写类别，旁边不放读卡器，逃生按钮放在开得了的那一边。钥匙、磁卡都开不了，也不会因此多出一种钥匙，点它提示“从那一边闩着”。样子见破冰船的右舷通道。
- 双开门两扇、一排卷帘门算一道，锁一处就都锁。门一律关着存。
- **每间里面放一个逃生按钮** `emergency_exit_button`。
- 钥匙和卡从锁外面来：没锁的箱子每个 30% 出这座的钥匙，附近 32 格的怪 8%；卡见 `data/apoc_facility/apoc_facility/keycard_drop/`。锁着的箱子不出钥匙。所以外面的箱子要够多。

| 类别 | 开它的 | 倍率 | 现在用的门 | 在哪 |
| --- | --- | --- | --- | --- |
| `military_storage` | 库房钥匙 | 1.5 | `armory_grate_door` | 哨塔、路卡、营地、安全屋、隔离楼、灯塔、变电所、基地、医院一楼、研究所 B1、地堡 B1、求生者地堡、商场车库 |
| `military_armory` | 军械室钥匙 | 2 | `vault_steel_door`（商场经理室是 `armory_grate_door`） | 据点、基地两间、医院地下、地堡 B3、求生者地堡、商场 |
| `military_common` | 绿卡 | 2 | `vault_steel_door` | 基地营房 |
| `military_hospital` | 黄卡 | 2.5 | `vault_steel_door` | 基地、医院二楼、研究所 B1、商场药房 |
| `modern_base` | 蓝卡 | 3 | `vault_steel_door`（基地地下是 `blast_airlock_door`） | 基地地下、医院三楼、商场枪店 |
| `bunker_core` | 红卡 | 4 | `blast_airlock_door` | 地堡 B4、求生者地堡、研究所 B2、商场金库 |
| `ship_stores` | 这条船的钥匙 | 1.5 | `vault_steel_door` | 破冰船的船货库、船长室 |
| `magitech_containment` | 紫卡 | 5 | `blast_airlock_door` | 地堡 B5、研究所 B2 |
| `industrial_ops` | 蓝工牌 | 1.5 | `vault_steel_door` | 码头、大港两间、化工厂两间 |
| `industrial_customs` | 紫工牌 | 2.5 | `blast_airlock_door` | 大港保税库、化工厂保税库 |
| `industrial_director` | 金工牌 | 4 | `blast_airlock_door` | 大港总控室、化工厂总控室 |

加一个新类别：`nbt_writer.py` 的 `LOOT_LOCKS`；raid 的 `loot_value` 里的倍率，不写就是 1；用钥匙开的，还要在 facility 的两个语言文件里加房间名 `apoc_facility.room.apoc_facility.<类别>`。准星提示里的名字是 raid 语言文件的 `apoc_raid.lock.apoc_facility.<类别>`，不写就显示编号，大港那三种现在就是这样。

## 怪、武器、辐射

**别的 mod 的方块不写进模板**，单装 facility 时会缺一格。模板里留空气或替身，由处理器 `apoc_facility:other_mods` 在生成时按位置换上，对方没装就不换：

```json
{"processor_type": "apoc_facility:other_mods", "blocks": [
  {"at": [23, 4, 22], "state": {"Name": "apoc_raid:spawn_marker"}, "nbt": {"pool": "apoc_mobs:bandits/strongpoint", "count": [2, 4], "radius": 8}}
]}
```

`at` 是模板自己的坐标，从 0 开始，不是整座建筑的。多块的建筑把坐标写进脚本的 `SPAWN_MARKERS` 这些表里，由 `export_jigsaw_tiles` 换算。

- **刷怪标记** `apoc_raid:spawn_marker`：有人出击走到 48 格内、又看不见那里时刷一批。一个区域纪元（地图刷新一次算一个）只刷一批，下个纪元才换，中间不消失。`nbt` 都可以不写：`pool` 刷怪池（不写用所在区域的）、`count` 一次几只（`[1, 3]`）、`radius` 几格内找地方站（4）、`chance` 每个纪元来不来（1）、`reach` 多近才刷（48）、`occupation` 和 `side` 只在某一方占着这座楼时刷。
  - 标记那格和上面一格是空气，脚下是整块、打得坏的方块，所以锁着的房间里放不了；这几条脚本会查，写在处理器 JSON 里的不查。旁边一圈不放挡人的。放在进门看不见的地方。
  - 现在的数目：诊所、分诊营地、渔港 2；隔离楼、灯塔、基地、变电所 3；铁工所 2；据点 1；码头 5；医院 8；研究所 10；地堡 18，每层 3–4；商场感染体、土匪两方各 20；化工厂 24；大港 30。哨塔、路卡、营地没有。
  - 首领是单独一个标记：小队在据点、基地，安德烈在研究所和地堡门口，绮良在商场，老格雷格在求生者地堡。求生者地堡里不许有别的怪。
- **巢穴标记** `apoc_raid:nest_marker`：四周 3×3、两格高要空，不然脚本报错（写在处理器 JSON 里的不查）；实际留 6–7 格见方，巢穴和首领才施展得开。`when` 写它等哪一方；同一座的几个标记最多来一个。样子见 `processor_list/clinic_woodland.json` 和 `apoc_raid/occupation/clinic_nest.json`。
- **手术床**：模板里放 `military_hospital_bed` 的头和脚，生成时换成 medical 的。两格要在同一块里。
- **首领和巢穴要的空地传给 `Rooms(keep=…)`**，见 `mall_rooms.py` 的 `wide`、`prepper_rooms.py` 的 `under`。

固定武器只在哨塔、路卡、据点、基地有。别的单块建筑写 `allow_weapons=False`，放了就报；`VoxelWorld` 默认就不让，但只认机枪、迫击炮、自动炮塔。下面的要求，基地的脚本只查机枪和迫击炮。

| 武器 | 要求 | 现在 |
| --- | --- | --- |
| `heavy_machine_gun`、`grenade_launcher` | 枪口前的沙袋最多两层，身后一格站得下人 | 机枪：哨塔、路卡 1，据点 2，基地 4；榴弹：据点、基地 1 |
| `recoilless_rifle` | 同上，身后 3 格是空的：尾焰会烧人 | 路卡、据点、基地 1 |
| `mortar` | 头顶露天 | 基地 2 |
| `auto_turret` | 只有外观，不会开火 | 基地 2 |

**辐射源** `radiation_source` 看不见，直接写进模板。`radius` 默认 12，`strength` 是中心每秒剂量，默认 10；要一阵一阵地亮，再写 `flare: {quiet, rise, bright, fall, strength}`，前四个是刻，箱子按最亮时定价；要让人看见、听见它亮，再写 `glow: {pit, wide, high, pipes, hull}`，坐标从源的正中量，按 `facing=north` 写，建筑转了它跟着转（字段见策划案的“辐射源”）。要它能炸，再写 `reactor`（字段见策划案的“辐射源”，写法见 `build_icebreaker.py` 的 `reactor()`）；炸完的样子另画，见下面一段。写 `radiator: true`，它就是下面一格那片暖气片里的：暖气片开着才有剂量，也才是热的（见破冰船的驾驶台）。放在地堡和研究所最底下的紫卡房，和破冰船的坏堆里，`audit(allow_radiation=True)` 才让放。入口挂 `military_sign`（`symbol=radiation`），别的提示不加。

**炸完的样子**（现在只有破冰船）：先照常搭好整座，复制一份，在复制的上面改（`icebreaker_torn.tear`），再把两份比一遍，只把不一样的格子写进 `structure/<建筑>/torn.nbt`；晚些才落地的（堆盖）单写一个 `torn_lid.nbt`。两个模板和整座用同一个角，不分块。改的时候：
- 源那一格不许动；没写过的格（`structure_void`）只能写成别的，不能从写过变成没写。
- 海面那层，模板没写的地方是海自己的冰，要裂的地方写水，上面一格写空气，不然雪层浮在水上；裂到模板边上之前先收细。
- 箱子、多格的东西要么整个留、要么整个没；挂在墙上的、立在地上的，墙没了地没了就一起拿掉（`unhang`）。
- `check` 查：走得进去、该留的箱子一格没变、该没的没了；`assert_tight` 再查一遍漏水。
- 只看样子不用开游戏：把两份叠起来交给 `tools/preview`。

**安全屋**：发电机在一楼 `(8, 1, 11)`，从外面到它要有怪走得通的路，一格宽两格高，路上只有怪拆得动的，测试让一只僵尸从大门外找路。围墙用拆得掉的方块。处理器要在这五格换东西，别占它们和它们前面那格：楼顶 H 正中 `(7, 6, 11)`，南墙 `(7, 1, 15)`、`(8, 1, 15)`，手术床 `(10, 1, 9)`、`(10, 1, 10)`。

## 废墟版

**只搭完好的。** 废墟由处理器 `apoc_facility:ruin` 在生成时做：带 `state` 的七成变 `broken`、三成变 `off`，武器多半坏，沙袋破，木门倒下或敞着，空货架一半塌掉（工业、超市、五金、电子、货运的和药房玻璃柜；空书架、托盘货架不塌），墙上开几个洞（`breaches`），撒焦痕、纸、弹孔、蛛网。锁着的房间、打不坏的方块、箱子不动；安全屋的发电机不动。

- 单块的：模板池里同一个模板写两遍，废墟权重 2，完好 1，照 `template_pool/clinic/woodland.json` 抄。
- 多块的：整座一起定。`export_jigsaw_tiles` 写出完好和 `ruined/` 两套池，结构 JSON 里用 `pool_aliases` 抽一次，每一块都要列到，这部分手写。照 `structure/general_hospital.json` 抄。
- `breaches`：医院、隔离楼 4，商场 0（一个洞都不开），其余 3。
- 只出完好的：安全屋、基地、求生者地堡、海岸四座、铁工所、变电所、化工厂。
- 墙用了新方块，加进标签 `data/apoc_facility/tags/block/ruin/walls.json`，不然不开洞。挂在墙上的加 `mounted.json`，布和棚加 `torn.json`。
- 哨塔、路卡、营地、据点 35%，隔离楼 70% 会把钥匙门换成普通木门（处理器 `apoc_facility:plain_doors`，排在 `ruin` 前面）。模板照常放锁着的门。

## 海上的：船、筏子、沉船

脚本照 `build_oyster_raft.py`（浮着的，一块），大船和沉在海底的照 `build_sea_tests.py`（那几座只给 GameTest 用，不进 jar）。公用的在 `sea_kit.py`，自己跑一遍会试它自己的检查：`python -B -X utf8 tools/structures/sea_kit.py`。

坐标：y = 0 是水面最上一格水，站在齐水的木板上是 1。`VoxelWorld` 建好先写 `w.afloat = True`，不然审核以为人能站在没写的海面上。坐海底的，另挑一层当地面。

| 函数 | 做什么 |
| --- | --- |
| `hull(b, x0, sea, middle, Lines(…), paint, decks=, bow=)` | 按船型出一条船壳：一格厚、不漏，里面全是空气，甲板铺好。`Lines` 写长、宽（奇数）、吃水、干舷、舷弧（船头船尾甲板高起几格）、船头前倾、多长收到全宽、多胖、外飘、船尾多宽、舷墙；`paint` 按部位写用什么方块：`bottom`、`boot`（水线那层）、`side`、`deck`、`bulwark`。返回的 `Ship` 里有壳、舱里、甲板各是哪些格，`ship.at(x, y, z)` 按船自己的方向找格子 |
| `flood(b, 起点, 水面)` | 摆完东西以后给舱里灌水：从起点漫到水到得了的地方，不高过那一层，上面的空气留着换气。能含水的标上含水（箱子、柜台也标）；会被冲掉的（血迹、纸、锈渍）、不能含水又占不满一格的（`gantry_steel_truss`、老的四种车），列出来报错 |
| `assert_tight(b, 水面)` | **查漏**：干的格旁边或上面不许是水，水线以下没写的格也算水；比海面高的水池、水舱往外漏也查。整条沉在水里的，水面写 `b.max_y` |
| `swim(…)`、`assert_all_in_reach(b, 起点, 水面, bed=, breath=, dive=)` | 走路、爬梯子、游泳都算，查每个箱子够得着、每扇门过得去。`breath`：两口气之间最多潜几格（24）；`dive`：箱子离换气的地方最多几格（8）。返回值交给 `audit(reached=…)`，灌水的舱就能过原来的审核 |
| `save(名字, [几种摆法], 标记, level=)` | 一块的建筑写模板、模板池、处理器 |

**水的规矩**

- 结构 JSON 一定写 `"liquid_settings": "ignore_waterlogging"`。船外不写；干的地方写空气，进水的地方写水。
- **漏水当时看不出来。** 模板按“形状已定”放下，没有方块问旁边是什么，破了的船壳照样干着，等有人碰一下旁边才灌。所以只能靠 `assert_tight`。
- 干湿之间用 `ship_door`、`vault_steel_door`、原版木门这些原版做法的门，开着也不过水。`hermetic_blast_door`、`heavy_bulkhead_door`、`cleanroom_airlock_door` 开着是空的，只能放在两边都干的地方，查漏时当成洞。
- 水线以下别用带形窗：不满一格的方块两面挨着水，会自己灌满再往里漏。`porthole` 满一格，没事。
- 水对每种方块怎样，写在 `water.json`（`holds` 能含水、`washes` 会被冲掉、`stops` 挡得住）。用到新方块而它没写，会报错并告诉你怎么重写：`APOC_WRITE_WATER=1 ./gradlew :apoc-facility:test --tests '*WaterTableTest'`。
- 玩家挖穿船壳，水真的会进来，不拦。但一个洞只淹到水流得到的那几格（实测十秒 37 格，那个舱有 1572 格），不会灌满整舱。

### 结构类型 `apoc_facility:sea`

和 `minecraft:jigsaw` 一样写，另加下面几项。`start_height` 写 `{"absolute": 0}`，不写 `project_start_to_heightmap`；起始池用 `sunk_pool_element`，`ground_level` 是和水面最上一格水齐平的那层，坐海底的是和海底齐平的那层。

| 字段 | 意思 |
| --- | --- |
| `seat` | `surface` 浮着（默认），`bed` 坐海底，放在它下面海底高度的中位 |
| `water` | `{"least": 8, "most": 18}`，占地里每个看的点，水深都要在这中间（海底到水面几格水）。必写 |
| `slope` | 只管 `bed`：它下面的海底高低最多差几格，默认 4 |
| `shore` | 四周几格以内都得是海的群系，默认 16。占地自己还要全在 `biomes` 里 |
| `icebergs` | 占地里最多几成可以是冰山，0 到 1，默认 1，不管。量高度看不见冰山，这里照游戏铺冰山的算法先算。写了小于 1 的，原版那种小冰山和蓝冰也不会从它旁边 12 格以内长出来，不然会长进舱里 |
| `clear` | `true`：压在它身上的冰山清掉。只清模板在水面那一层写了格子的那些列，从冰山顶一直到海底，模板自己写的格不动；没写的列冰山照样站着，所以水面那层的边写得参差一点，断面才不像刀切的 |
| `apart` | `[{"set": "…", "reach": 29}]`，躲开另一个结构集：那边可能放东西的区块，从角上算起 `reach` 格以内不去。那边的群系对不上就不躲，所以浅海里不会白白躲神殿 |
| `legs` | `true`：模板最底一层里，标签 `#apoc_facility:sea/legs` 的方块一直往下接到海底，穿过水和冰山。必须是一格的整块或柱子；多格的、`gantry_steel_truss`（不能含水）不行 |
| `ice` | `{"wide": 12, "deep": 3}`：沿着船壳的水线铺一圈厚冰（`packed_ice`，夹着 `shore_ice`），最宽 `wide` 格，外沿参差，贴着船 `deep` 格厚，到边上一格。不化。模板写了的格不动，要在冰里留个洞就在模板里写水；冷的地方它会结一层原版的薄冰，要一直开着，水面那格放能含水的方块（钢缆之类） |
| `lane` | `{"side": "east", "reach": 44, "wide": 14, "block": {"Name": "minecraft:ice"}}`：从船中间往一边（按模板画的方向）留一道，换成这种冰，伸出模板外 `reach` 格。穿过冰裙 |
| `outlying` | `[{"template": "…", "x": 70, "z": -40, "sunk": 3}]`：四周的小东西（浮标），各是一个小模板，位置从建筑西北角算起，跟着它一起转，`sunk` 是有几层在水面下。那里不够深就不放。写 `"bed": true` 的只有一格，放在建筑正下方的海底上，不管海有多深（破冰船底下那六个沉者的标记）；`processors` 是放它时过的处理器列表，别的 mod 的方块照旧用 `other_mods` 换进去 |

- 桩、冰、水道、浮标都是直接写进世界的，不是建筑的一块：人走到浮标跟前不会报钻井平台的名字，航图上的记号也还在正中。
- 四种朝向、抽中的区块和旁边八个，一共 36 种放法，近的先试。
- **伸得太远会当场报错**：原版只让起点周围 8 个区块看见一座结构，所以连冰、水道、浮标在内，从起点区块的角算起往哪边都不能超过 112 格（还要留一个区块给它挪）。长船把锚点往船尾挪：`long_hull` 150 格长，船头加冰 112，船尾加水道 103。
- 水深每 16 格看一次，坐海底的小东西看得更密。

### 两套结构集

海上的不进 `military`，另有两套，都手写：

| | 放什么 | 一格 | 至少隔 | `frequency` |
| --- | --- | --- | --- | --- |
| `sea` | 大的：船、平台、海上安全屋，现在只有破冰船 | 20 区块 | 15 | 0.95 |
| `sea_small` | 小景，长不过 44 格 | 8 | 5 | 0.4，现在只有养蚝筏；多一种往上调一点，最后 0.8 左右 |

- 另开是因为陆地的建筑在海里都站不下，并在一起的话海上的权重调不了密度，只能每格一座。
- `sea` 隔 15 个区块，176 格长的船两头相对也碰不上，所以这个类型没有 `room`，再长的船也不用少站几格。
- 小的用 `apart` 躲 `sea`：`reach` 写那边最大的一座从起点区块的角伸出多远（锚点到船头，加冰，加挪的 16 格）；GameTest `apartIsFarEnough` 会量，小了就报。
- 岸边的建筑（渔港、码头、大港）伸进海里多半不过 62 格，所以 `shore` 写 64 几乎碰不到；大港站得浅的时候能伸到一百格上下，极少数会挨着一行。
- 写了 `icebergs` 又没写 `ice` 的，离锚超过 100 格的那一头，旁边区块的小冰山还可能长进最外一两格：船头船尾离锚别超过 100，或者自己带冰。

### 新加一座海上的

照[新加一座建筑](#新加一座建筑)，不同的是：

1. 脚本照上面；`structure/<建筑>.json` 的 `type` 写 `apoc_facility:sea`，加进 `sea` 或 `sea_small`。
2. 小景加进 `data/apoc_facility/tags/worldgen/structure/unannounced.json`（人走进去不报名字，也不算“第一次走进建筑”的进度）和 `data/apoc_ark/tags/worldgen/structure/unmarked.json`（航图上不标）。漏了后一个，GameTest 报错。
3. 进游戏看：`./gradlew :apoc-facility:runClient -PfacilityScenes=sea_site:<种子>:<建筑>@<x>,<z>`，从空中、船上、水下各拍；那里世界没放的话就放一座。大的那套另有 `sea_shots:<任务.json>`：自己找到世界放它的地方，机位照脚本里的坐标写，建筑转了跟着转（写法见 `SeaShotScenes`）。天色、冻实的海面在 apoc-land 里，把它的 jar 放进 `-PfacilitySeed` 的 `mods` 再拍。

## 新加一座建筑

1. **脚本** `build_<建筑>.py`。48 格以内用 `StructureBuilder`，照 `build_road_outpost.py`；更大的用 `VoxelWorld` 和 `export_jigsaw_tiles`，照 `build_prepper_bunker.py`。最后依次是 `audit()`、`assert_all_in_reach()`、箱子数、写模板。
   - 只放原版和 `apoc_facility` 的方块。不放刷怪笼、原版箱子和木桶、铁门、原版告示牌、实体。
   - 不写的格子是 `structure_void`，生成时保留原来的地形；要挖空就写明空气。
   - 每块不超过 48×48×48。两块相接的面上，离边 4 格以内的地方不算，两边至少要有一对写了的格子（空气也行），不是楼梯、打不坏的方块、多格的东西、有数据的方块，用来放拼图方块；没有就报 `No clean BE-free seam cell`。
2. **世界生成**，在 `data/apoc_facility/worldgen/` 手写。整份从最像的一座抄，再改下面几项：
   - 单块的：`template_pool/<建筑>/<版本>.json` 和 `processor_list/<建筑>_<版本>.json`（有标记、手术床、会换的门才要），照诊所抄。用 `export_jigsaw_tiles` 的不用写。
   - `structure/<建筑>.json`：`type` 写 `apoc_facility:level_ground`，`terrain_adaptation` 写 `beard_thin`；`max_slope` 小的 6，大的 9，基地 12。海边的用 `apoc_facility:coastal`，照灯塔。比 96 格宽的要写 `room`，照商场。
   - 有地基、往地下挖的：`start_height` 写 `{"absolute": 0}`，起始池用 `apoc_facility:sunk_pool_element` 加 `ground_level`（模板里和地面齐平的那一层，最底下是 0）。只有起始那块要写。没有地基的单块：`start_height` 写 `{"absolute": -1}`，最底下一层就是地面。
   - `structure_set/military.json` 里加一条。陆上和岸边的都在这一个集里，不另开，不然会叠在一起；海上的[另有两套](#两套结构集)。权重：常见的 8，少见的 4–6。商场 800、化工厂 60、海边四座 125–600 是因为放得下它们的地方少，别照抄。
   - 群系写在标签 `tags/worldgen/biome/has_structure/<建筑>_<版本>.json`，不写进结构。
3. **名字**：两个语言文件加 `structure.apoc_facility.<建筑>`，沙漠版共用。不加，测试 `everyBuildingIsCalledSomething` 报错。
4. **raid 的两份数据**（按[谁改哪些文件](../../CONTRIBUTING.md#谁改哪些文件)办）：`loot_value/default.json` 里写结构倍率，不写按 0.7；标签 `tags/worldgen/structure/renewed.json`，地图刷新时才会还原。医疗类的还有 `medical.json`。
5. **磁卡**：要出卡就在 `apoc_facility/keycard_drop/` 加上它的结构 ID，林地、沙漠都写。
6. **测试** `<建筑>GameTests.java`，用 `StructureTestHelper`：放得出来、登记了、锁房封死、从大门走到每间没锁的房间、卡和按钮开对门、箱子数。有锁的再加进 `KeycardGameTests`。
7. **策划案** apoc-facility 一章写上大小、房间、箱子、标记。

结构 ID 定了就不改：倍率、磁卡、翻新标签都按它认。

## 脚本查什么，不查什么

| 查 | 不查，要看图或自己记着 |
| --- | --- |
| 方块名和状态值存在。写错的名字进游戏是空气 | 像不像这间屋、暗不暗、重不重复 |
| 床、多格的、两格的、重型门都完整；双开门铰链一左一右 | 用 `b.place_*_bed` 直接放的床伸进外墙，从外面看是洞 |
| 挂墙的背后有墙、正面没被挡；挂着的上面有东西 | 挂在窗户、玻璃、另一件家具上也算有墙。医院现在就有公告板、钟、灯箱挂在窗上 |
| 柜子、电器不朝着墙；挨着桌子的折叠椅朝着桌子 | 桌上的东西悬 2–3（十六分之一格）；电视放在箱子上 |
| 楼梯头上有空、两头接得上；栏杆朝里、不悬空 | 梯子通不通 |
| 道闸的杆子（`barrier_gate_pole`）左手边 4 格内有朝向、开合一致的闸机 | |
| `VoxelWorld` 的：没有整堆悬空的 | `StructureBuilder`、地堡、基地的悬空。挨着任何东西都算连着 |
| `audit()` 里手写的几个点走得到 | 你新加的屋子，除非把点加进去 |
| `assert_all_in_reach()`：每个箱子的前后左右有一格走得到（多格的两格），每扇门走得到，锁着的门当开着 | 被挡住视线。它只会走，不会爬梯子；斜着才够得到的也报。会爬会游的是 `sea_kit` 里那个 |

`assert_all_in_reach` 只有九座在调（见[表](#固定建筑)）。改另外十二座时，自己在 `audit()` 后面、写模板前面加上，第三个参数填那座的 `entrance_seed`（大建筑里变量叫 `w`，不叫 `b`）：

```python
from room_kit import assert_all_in_reach
assert_all_in_reach(b.cells, b.get, [(15, 1, 22)], b._has_support)
```

拿现在的模板试过，十二座里只有哨塔报一处：帐篷角上的床尾箱 `(4, 1, 9)`，要斜着开。本来就这样的写进 `but=[(4, 1, 9)]` 跳过。

交之前：

- [ ] 每间门口、最远的角各一张，走廊两头各一张，自己看过
- [ ] 数过密度和灯，箱子数没变，或者几处一起改了
- [ ] 林地、沙漠两版都跑了，`git status` 里只有该变的模板
- [ ] 本模块的 GameTest 过了（怎么跑见 [CONTRIBUTING](../../CONTRIBUTING.md#测试)）
- [ ] 进游戏走过三间：预览里没有真的光影，也没有怪
