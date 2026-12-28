# tools/city：城镇的生成器

城镇的楼、街道和高架路都在这里用 Python 画，再写成 The Lost Cities（下称“引擎”）的数据，放在 `apoc-city/src/main/resources/data/apoc_city/lostcities/`。**那些文件不要手改**：改画它们的代码，再跑 `build`。连着跑第二遍，一个文件都不会变。

做成什么样算好、先做什么后做什么、怎么评，写在[场景美术规范](../../docs/scene-content.md)。这一份只讲工具怎么用。画新方块看 [tools/art/KIT.md](../art/KIT.md)，出图用的预览器看 [tools/preview/README.md](../preview/README.md)。镇在世界里怎么摆、游戏里有什么规则，看[策划案](../../docs/design/魔导末世%20搜打撤整合包%20策划案%20v0.3.md)的“城镇 Mod”。

| 在哪 | 有什么 |
| --- | --- |
| `places/` | 楼，一个文件一座，或一座的几个变体 |
| `kits/` | 盖楼的词：`shops` 店，`homes` 住家，`offices` 办公楼，`outskirts` 作坊、院子、树；`flank` 给空白墙自动补东西 |
| `streets/` | 路、门前、空地、高架路 |
| `town.py` | 四种镇各用什么、多常见 |
| `lib/` | 画布、检查、出图、量、写数据 |

目录：[命令](#命令) · [第一座楼](#第一座楼) · [坐标和层高](#坐标和层高) · [画布上的词](#画布上的词) · [一座楼要满足什么](#一座楼要满足什么) · [屋里](#屋里) · [用什么材料](#用什么材料) · [检查器说什么](#检查器说什么) · [量一量](#量一量) · [多块地](#多块地) · [四种地四种镇](#四种地四种镇) · [加第五种镇](#加第五种镇) · [街](#街) · [天色](#天色) · [引擎的脾气](#引擎的脾气) · [进游戏看](#进游戏看) · [数字在哪里](#数字在哪里) · [几个人一起做](#几个人一起做)

## 命令

都在仓库根目录跑。

```
python -X utf8 tools/city/city.py look shop_pair_1                                检查一座楼并画图：正面、街上、空中、背面、每一层
python -X utf8 tools/city/city.py look shop_pair --only front,rooms               一个文件的全部变体，只画点名的几种
python -X utf8 tools/city/city.py look shop_pair_1 --from 4,2.6,18 --to 4,3,5     从指定的地方看
python -X utf8 tools/city/city.py look shop_pair --no-pictures                    只检查，不画
python -X utf8 tools/city/city.py district 1 --town market_core                   拼一片街区，从空中看，再顺着小街看
python -X utf8 tools/city/city.py district 2 --town market --with shop_pair_1     同上，点名的楼一定在里面，另外从街对面各拍一张；加 --on main 指定路，加 --no-pictures 只说站在哪
python -X utf8 tools/city/city.py roads minor/straight                            一种路的全部版本
python -X utf8 tools/city/city.py measure shop_pair_1                             量尺寸、开口、空白墙、招牌，和常见范围并排（见“量一量”）
python -X utf8 tools/city/city.py check                                           检查全部，不写文件
python -X utf8 tools/city/city.py build                                           检查全部，写数据
```

- 要 Python 3.9 以上，和 Gradle 缓存里的原版客户端（构建过一次就有）。出图还要 Git Bash，和 `PATH` 里的 `java`、`javac`（JDK 21 以上）。只有 `measure` 另外要 numpy 和 Pillow，借 `tools/art` 的环境最省事（命令见“量一量”）。
- 图放在 `$CITY_SHOTS`，没设就是 `<临时目录>/apoc-city`；跑完会打印每张图的路径。一座楼几秒到半分钟，一片街区半分钟左右，`check` 和 `build` 一两分钟。
- `--only` 能写：`front` 正面，`street` 街上斜着看，`air` 空中，`back` 背面，`floors` 每层掀开顶，`rooms` 屋里。不写就是除了 `rooms` 的全部。
- `rooms` 站在每扇门里、每个朝街敞着的店面里、每段楼梯口各拍一张；楼上有一眼望得更远的地方，再加一张。隔墙后面、没有门的屋子拍不到，自己补：眼睛的 y 是那一层楼面加 2.62，如楼面在 5 的二楼 `--from 3.5,7.62,8.9 --to 3.9,6.5,13 --fov 85`。`floors` 和 `rooms` 的文件名里第一个数是第几层，从 0 起；平顶的楼，最上面一层常是屋顶的楼梯间。
- `--from` 是眼睛在哪，`--to` 看哪里，都是 `x,y,z`；`--fov` 是视角，默认 75。`look` 的坐标从这块地的西北角算起，`district` 的从街区的西北角算起。
- `district` 比游戏里简单：没有高低，不管相邻的是不是同款，没点名的高楼也会站在小街边，没点名的街角楼不一定在街角。平面图只有两张：单数的种子一张，有高架横过去，放得下 2×2 块地的楼；双数的一张，左右都有邻居的地多。

## 第一座楼

一个文件一座楼（或一组变体），放在 `places/`，自己会被找到，不用登记。

**1. 起名字。** 街占 16 格宽，可楼到路面之间有 4 格归这座楼，叫**门前**：院墙、棚子、小摊，由生成器按门开在哪里来做（见“街”）。文件名的第一段说这是哪类楼，门前就长哪类东西；必须是下面六个之一：

| 开头 | 是什么 | 门前长什么 |
| --- | --- | --- |
| `shops_`、`shop_`、`yokocho` | 店 | 伸出来的铺面、小摊、棚、立杆招牌，写的是后面这家店的字 |
| `homes_` | 住家 | 院墙和门、车棚、自行车棚 |
| `offices_` | 办公、旅馆、公家的楼 | 矮墙和绿篱、花坛、自行车棚 |
| `outskirts_` | 作坊、仓库、田、废墟 | 铁皮围栏、堆着的料 |

写错了，`look` 和 `build` 会说出这六个词。都不合适的，见[新的一类楼](#新的一类楼)。

**2. 写文件。** 店用 `kits/shops.py`：一栋是一个 `House`，正面和房间都照字母图画，`row` 把几栋并排放到一块地上。存成 `tools/city/places/shops_clothes.py`：

```python
"""A clothes shop with its racks picked over, the owner's rooms above, packed for leaving."""
from kits.shops import House, row
from lib.canvas import N, S
from places.shops_burnt import liquor
from places.shops_chemist import chemist

TOWNS = {"shops": 4, "homes": 1}


def clothier(seed, wall, awning):
    h = House("clothier", 8, wall, (0, 5, 10), seed=seed, awning=awning)
    h.trades = {0: "clothes"}                   # who is on which storey: all signs, lanterns and flags go by it
    h.flat(); h.patina()                        # a flat roof; patches of worn plaster
    h.up(0, 6, 12, N, under=None)               # stairs up from storey 0: the first step at x 6, z 12, going north; nothing built in under them
    h.face(S, """
 ggggg
 ggggDD
 ####DD""")
    h.face(S, " sss ss\n sss ss", y=7)
    h.hang(S, "aaaaaaa", y=4); h.hang(S, "    x", y=7); h.sign(1, 6, "clothes")          # the board of a clothes shop, its west end at x 1, y 6
    h.face(N, " DD  f\n DD", door="apartment_door"); h.face(N, "  ss", y=7)
    h.room(0, """
  Cc

b
r  r
r  r

m  K

m
""", {"C": "steel_wardrobe@S", "c": "crate_stack", "b": "paper_box_stack", "r": "clothing_rack", "m": "clothing_rack@E", "K": "cash_register_counter@W"})
    h.floor(0, "mall_terrazzo_tile"); h.litter(0, 4, ("scattered_papers", "broken_glass_debris", "leaf_litter"))      # tiles for the whole storey; four things on the floor
    h.mats(1, 1, 9, 4, 13)                      # mats on storey 1, x 1..4, z 9..13
    h.room(1, """
kSF


##/##

T  p
  p
f

""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "F": "kitchen_counter@S", "T": "tansu@E", "p": "paper_box_stack", "f": "futon@S"})
    h.litter(1, 4)
    h.yard(4, things={(2, 2): "oil_drum", (6, 3): "ac_outdoor_unit"})
    return h


def places():
    yield row("shops_clothes_1", [clothier(1, "town_tile_white", "red"), liquor(21, "town_wood_siding")], 1, "a clothes shop, a liquor store")
    yield row("shops_clothes_2", [chemist(22, "town_plaster_ochre", "blue"), clothier(2, "town_plaster_grey", "green")], 2, "a pharmacy, a clothes shop")
```

- `TOWNS`：在哪类地上、多常见，由这个文件的变体平分（见“四种地四种镇”）。
- `House(名字, 宽, 墙料, 楼面高度)`：x 从西往东，z 从北往南，y 往上；街在南边。楼面在 y 0 和 5，屋顶在 10。墙从 z 4 到 z 14，z 0–3 是后院，z 15 是人行道。
- `face` 画墙上的开口，从街上看是什么样就写什么样。第一个字母是 x 0，最下一行在 `y=` 那一格，不写就是墙脚。背面（`N`）也从西往东写，和站在屋后看到的左右相反。`hang` 一样，画的是挂在墙外一格的东西。字母的意思写在 `kits/shops.py`：开头的 `PANES`、`HUNG`，和 `face`、`hang` 两个函数的说明。
- `room` 照俯视图摆家具：第一行是挨着北墙的 z 5，最后一行挨着街那面墙，第一个字母是 x 1（和 `face` 差一格）。`#` 是隔墙，`/` 是一扇门（`+` 只是个光门洞），其余字母自己在后面的表里定。占几格的大件只在它的西北角写一个字母。**第一行空着就写一个空格**：开头的空行会被去掉，整张图往北挪。
- `"tansu@E"` 是柜子朝东；不写就背靠旁边的墙。
- 并排的两栋共用一道墙，所以 8 + 9 − 1 = 16；加起来不对，`row` 会说。邻居借别的文件里的（[单子](#借来当邻居的店)），换个墙料和种子就是新的一座：这是最便宜的不重样。

**3. 检查，看图。**

```
python -X utf8 tools/city/city.py look shops_clothes
python -X utf8 tools/city/city.py look shops_clothes_1 --only rooms
```

先打印每座一行：几块地、多高、每层能走的地、能搜的东西、刷怪标记。下面跟着 `ERROR` 的要改到没有（见“检查器说什么”）。然后一张张看图：`front`、`street`、`air`、`back` 看外面，`floor0`、`floor1` 看每层摆得够不够，`rooms` 看站在门口认不认得出是什么屋。

**4. 放到街上看。**

```
python -X utf8 tools/city/city.py district 2 --town market --with shops_clothes
python -X utf8 tools/city/city.py district 2 --town market --with shops_clothes --on main
```

先打印这两座各站在哪、朝哪边、挨着哪种路、左右是谁，再出图。`district-market-2-shops_clothes_1.png` 是从街对面看它：左右有了邻居，门前长出了棚子、立杆招牌、立牌、花盆。**这些只有 `district` 画，`look` 里没有。** 要换角度，照抄这条命令，加上打印在括号里的 `--from`、`--to`，改里面的数。加了 `--on` 的，文件名里多一段，如 `district-market-2-main-shops_clothes_1.png`。

点名的先挑地：办公类和只上大路的（`town.py` 的 `WIDE`）在大路，别的在小街或巷子，尽量左右都有邻居。`--on` 换一种路：小街（`minor`）和巷子（`alley`）门前满满 4 格，大路（`main`）只有墙脚一排和头上的棚，店两种都看一眼。团地以外的 `_core` 带，小街都是巷子；别的带里，巷子边的地只有单数的种子有。

**5. 量一量。**

```
uv run --project tools/art python -X utf8 tools/city/city.py measure shops_clothes
```

每行是这座楼的数和同类常见的范围，出了范围的标 `^`（大）或 `v`（小）。这两座一项都没标。若是 `things to search on a lot` 标了 `^`，就把一两样换成不能搜的（`cardboard_boxes` 换成 `paper_box_stack`）。

**6. 写数据。**

```
python -X utf8 tools/city/city.py build
```

末尾两行是几座进了镇、几个错误，写了几个文件、删了几个。再跑一遍应当是 `0 written, 0 removed`。

别的文件也会跟着变，一起提交：几份 `citystyles` 一定变，因为各座楼的比例要重算。有时 `palettes/streets.json` 和别家的门前、首层也变，因为街上的字符按出现的先后发，门开在同样位置的楼共用几份门前。

只是练手的话，删掉 `shops_clothes.py` 再 `build` 一次，数据就回到原样。

**7. 进游戏看**，见“进游戏看”。预览里没有高低差、没有海、没有镇的天色。

**照着学的样板**：`places/shop_pair.py` 不用 kit，一格格画一块地上的两栋，六种变体；`places/yokocho.py` 是多块地的，两排店夹着一条自己的巷子；`places/shops_mixed.py` 全是借来的楼重新搭配。

### 借来当邻居的店

`from places.<文件> import <函数>`，再写 `函数(种子, 墙料, …)`，放进 `row`。三栋一排共用两道墙，宽加起来要 18（有 `drinks`，又不在最西边，就是 17）。占满一块地的店不在里面。

| 宽 | 函数 | 文件 | 楼面在，末一个是屋顶 | 墙料后面的参数 | 自己的招牌 |
| --- | --- | --- | --- | --- | --- |
| 5 | `tobacco` 烟铺 | `shops_cafe` | 0、4、8 | `tile` | `tobacco` |
| 6 | `cafe` 咖啡店 | `shops_cafe` | 0、5、10 | `awning` | `cafe` |
| 6 | `drinks` 小酒馆，西边 1 格是露天楼梯，那边不共墙 | `shops_cafe` | 0、5、10 | `tile` | `izakaya`，竖的 `snack` |
| 6 | `ramen` 面馆 | `shops_noodles` | 0、5、10 | `awning` | `ramen` |
| 6 | `books` 旧书店 | `shops_noodles` | 0、4、9 | `tile` | `books` |
| 6 | `snacks` 摞起来的小酒吧 | `shops_noodles` | 0、5、10、15 | | 竖的 `snack`、`bar` |
| 7 | `barber` 理发店 | `shops_mansion` | 0、5、9 | `fascia` | `barber` |
| 7 | `butcher` 肉店，一层 | `shops_inn` | 0、5 | `band` | `butcher` |
| 8 | `sweets` 糖果铺 | `shops_broken` | 0、4、8 | `tile` | `sweets` |
| 8 | `burnt` 烧过的木房 | `shops_burnt` | 0、5、9 | `tile` | 没有 |
| 8 | `greengrocer` 菜店，整面敞着 | `shops_chemist` | 0、5、9 | `tile` | `greengrocer` |
| 8 | `ironmonger` 五金店 | `shops_iron` | 0、6、11 | `tile` | `ironmonger` |
| 9 | `liquor` 酒铺 | `shops_burnt` | 0、5、10 | `tile` | `liquor` |
| 9 | `broken` 鞋店，塌了一角 | `shops_broken` | 0、5、10、15 | `band` | 没有 |
| 9 | `chemist` 药房，楼上牙科 | `shops_chemist` | 0、5、10、15 | `awning` | `pharmacy`，竖的 `dentist` |
| 9 | `electrician` 电器店 | `shops_iron` | 0、5、10、15 | `band` | `electric` |
| 10 | `inn` 旅馆 | `shops_inn` | 0、5、9、13 | `tile` | 竖的 `hotel` |
| 10 | `mansion` 底层是店的公寓 | `shops_mansion` | 0、5、10、15、20 | `awning` | 种子是双数才有 `clothes` |

- `tile` 是屋顶：`roof_tile_grey` 或 `roof_tin_red`。`awning` 是雨棚：`red`、`green`、`blue`。`band`、`fascia` 是店面上那条招牌带的料：`mall_cladding_` 后面接 `blue`、`green`、`red`、`yellow`、`ivory`。
- 最后一列是行当，不是方块名，见[招牌：谁在哪](#招牌谁在哪)。
- 有几家单数、双数的种子门面不同，两种都看一眼。

### 新的一类楼

六个词都不合适时：

1. `streets/frontage.py` 的 `KINDS` 加一行，归到现有的 `shop`、`home`、`office`、`works`；要门前也是新的，就在 `LANE` 和 `WIDE` 各加一个函数。
2. `lib/measure.py` 的 `KINDS` 也加一行，归到最像的一类。
3. 里面有住家以外的，加进 `kits/flank.py` 的 `SHOPS`：只有这些才自动挂竖招牌。
4. GameTest `everyKindOfHouseHasThingsToSearch` 只点 `shops`、`homes`、`offices`、`outskirts` 四类，新的不拦也不管。

## 坐标和层高

x 从西往东，z 从北往南，y 往上。**正面朝南**，另外三个方向生成器自己转。一块地 16×16。y 0 是地面本身，人站在 y 1。

**引擎按 6 格一层切楼，画的时候不用管它**，总高不过 60 就行。实际的层高：

| | 层高 | 楼面在 | 在哪里定 |
| --- | --- | --- | --- |
| 店 | 多数 5，楼上或老木房子有 4 的，底层少数 6 | 0、5、10、15 | `House(…, floors=(0, 5, 10))`，每层可以不一样 |
| 住家 | 4 | 0、4、8 | `kits/homes.py` 的 `UP` |
| 办公楼 | 6 | 0、6、12 | `kits/offices.py` 的 `UP` |

`Canvas` 自己的 `stairs`、`repeat` 按 6 格一层算；店用 `House.up`，住家用 `Home.up`。

转方向按顺时针四分之一圈算，从上往下看：`paste(house, x, y, z, turn=1)` 把朝南的正面转成朝西，3 是朝东。

## 画布上的词

画布（`Canvas`）是一盒方块；`Place`（一座楼）和两套 kit 里的 `House`、`Home` 都是画布，下面的词都能用。

方块写短名，我们的排在原版前面：`kei_car`、`window_sliding[facing=south,condition=broken]`。名字或状态写错就停下，并说有哪些可选。每种长什么样、有哪些状态，看[方块图册](../preview/README.md#方块图册)。

| | |
| --- | --- |
| `put` `fill` `clear` `ring` `row` `swap` | 一格、一块、清空一块、四面墙、一排、把一块里的甲换成乙 |
| `back(x, y, z, side, name)` | 背靠那一边：靠墙的家具，和所有挂在墙上的东西（水管、雨棚、栏杆、电表） |
| `big(x, y, z, name, facing)` | 占几格的东西，整个放：车、床、招牌、贩卖机。不管朝哪边，x、z 都是它西北角那一格 |
| `door` `doors` `window` `shutter` | 整扇的。`window` 和 `shutter` 直接换掉那里的墙；每块玻璃怎么样给一个列表 |
| `stairs` `stairs_u` `ladder` | 一段直梯（6 级，头顶的楼板一起开）；转弯的，出来还在原处，给 `repeat` 用；梯子 |
| `flat_roof` `gable_roof` `shed_roof` | 平顶带女儿墙和压顶；两坡带山墙；单坡 |
| `paste` `cut` `mirrored` `repeat` | 贴另一张画布、剪一块、左右反、一层再来几遍 |
| `wear` | 墙上成片的旧。旧是一片一片来的，不是一格一格 |
| `crumble` `rubble` | 咬掉一角，悬空的跟着掉；掉下来的那一堆。`rubble` 全是混凝土块和钢筋，木房、瓦房用下面的 `Home.fall` |
| `box` `marker` | 没有哪件家具合适时的搜刮箱；刷怪标记 |
| `tagged(state, {…})` | 带方块实体数据的方块（见“引擎的脾气”） |
| `note("closed", …)` `note("float", …)` | 告诉检查器：这一块不让人进（阁楼）；这一块就是悬着的（电线）。后面写两个对角 `x0, y0, z0, x1, y1, z1` |
| `mix((3, "a"), (1, "b"))` | 代替一个方块：引擎每盖一座抽一次。只给单格的东西用，不给门、床的一半用 |
| `p.rng` | 每次都一样的骰子。不要用别的随机数，否则每次 `build` 都变 |

### 不照字母图，自己画一座

`kits/homes.py` 和 `kits/offices.py` 的词，在手填的画布上照样能用。`N, E, S, W` 和 `Place` 从 `lib.canvas` 拿。木房瓦顶，画在 `Home` 上（`from kits.homes import Home, place`）：

```python
h = Home(seed=1, wall="town_wood_siding")                       # 16 by 16
h.fill(0, 0, 0, 15, 0, 14, h.earth); h.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")
h.fill(3, 0, 3, 12, 0, 10, h.boards); h.ring(3, 3, 12, 10, 1, 3, h.wall); h.fill(3, 4, 3, 12, 4, 10, h.boards)      # floor, walls, ceiling
h.doors(7, 1, 10, S, "sliding_door_wood"); h.window(4, 2, 10, S); h.door(10, 1, 3, N)
h.roof(3, 3, 12, 10, 4, "half"); h.creep(3, 3, 12, 10, N, 3); h.litter((0,)); h.grow()
yield place("homes_hut_1", h)
```

混凝土楼，画在 `Place` 上（`from kits import offices as O`）：

```python
p, wall = Place("offices_block_1", seed=1), "town_tile_white"
O.shell(p, 1, 2, 14, 13, 2, wall); p.doors(7, 1, 13, S, open=True); p.door(12, 1, 2, N, open=True)
O.panes(p, 2, 8, 13, S, 12, 3, O.fates(p.rng, 12))
O.stairwell(p, 2, 6, 0, 2, N); O.roof_house(p, 1, 2, 4, 8, 12, wall, (2, 8, S)); O.parapet(p, 1, 2, 14, 13, 13, wall)
O.lay(p, O.counters, 5, 3, 13, 12, 1, S); O.lay(p, O.islands, 5, 3, 13, 12, 7, S); O.unblock(p)
yield p
```

`x0, z0, x1, z1` 都是墙的四角，`side` 是墙朝哪边。

| | |
| --- | --- |
| `h.roof(x0, z0, x1, z1, y, kind, tile, ridge, over)` | `y` 是天花那一层。`kind`：`hip` 四坡，`gable` 两坡，`half` 四坡上再起一段两坡，`low` 坡两级、上面平。`ridge` 是屋脊的方向，`over` 是檐伸出几格 |
| `h.creep(x0, z0, x1, z1, side, y1, many, size)` | 一面墙从墙脚长到 `y1` 的藤：`many` 丛，每丛 `size` 格 |
| `h.litter((0, 4), papers=.05, glass=.55)` | 破窗下的碎玻璃和纸。前面写每层楼面的高度；只落在木地板、榻榻米、混凝土、白瓷砖上 |
| `h.grow(much, tall, patches)` | 院子里的草，`much` 越大越密。只长在 `h.earth`、草皮、泥上：要留的路先铺成 `sidewalk_paver` |
| `h.fall(x0, z0, x1, z1, y)` | 一片塌下来的木板、瓦、碎石 |
| `O.shell(p, x0, z0, x1, z1, 层数, wall)` | 四面墙、每层的楼板和天花、屋顶面；一层 6 格 |
| `O.panes(p, x, y, z, side, 宽, 高, fate)` | 一排窗。`fate` 是一个词，或每列一个词的列表：`whole`、`broken`、`boarded`、`gone` |
| `O.stairwell(p, x, z, 从几层, 到几层, 朝哪边上, 往哪边转)` | 转弯的楼梯，往前占 4 格、横着占 2 格；每层都从 `(x, z)` 起步 |
| `O.roof_house(p, x0, z0, x1, z1, y, wall, (x, z, side))` | 屋顶上的楼梯间，`y` 是屋顶面，括号里是门 |
| `O.parapet(p, x0, z0, x1, z1, y, wall, rail=)` | 女儿墙和压顶；给了 `rail` 就是栏杆 |

`fall`、`creep`、`litter` 在别的画布上写成 `Home.fall(p, …)`，`roof` 和 `grow` 只有 `Home` 有。

## 一座楼要满足什么

- **最南一排是人行道。** z 15（两块地深的是 z 31）不砌墙，只放招牌、雨棚、阳台、立牌、花盆。再往外是街，那里的门前由生成器照这座楼的出口做：每个出口 1–3 格宽，从门到 z 15 不要挡东西。
- **不要一堵墙占满 16 格。** 一块地放一到三栋，各有各的宽、高、屋顶、棚子、招牌。
- **店至少有一块自己的招牌，挂 y 6；层高 5 的，楼上的窗从 y 7 起。** 小街和巷子门前的棚顶在 y 4，从街上看正好挡住 y 5。大路上的棚在 y 6，要让招牌也露出来，就写 `fronts=False`。横招牌 `h.sign(x, y, "ramen")` 正对着才看得清，顺着街看得见的是竖的，生成器会挂。
- **每个字都是这一家的，公家的楼有名字。** 先登记谁在哪，招牌、灯笼、暖帘、立牌、旗子跟着来，见[招牌：谁在哪](#招牌谁在哪)。写错了检查器报错，没有名字的店它会提醒。
- **两边的侧墙会露给横街看。** 引擎不会告诉一座楼它是不是在街角。外侧墙开几扇小窗（店用 `row` 拼的已经自动开了）；水管、电表、排气口、旧广告、铁皮、藤由 `kits/flank.py` 自动挂，空白稍大的墙都有。先看 `--only street,air,back`，再决定要不要自己挂。
- **街上有进口，有地方就再开一个后门**，每层都有楼梯。没有封死的屋子。
- **平均一块地 4–7 件能搜的，最多 12 件**，是这间屋子本来就有的东西。家具里没有枪。哪些方块能搜由 apoc-facility 的 `apoc_raid/searchable_block` 定：车、贩卖机、冰箱、洗衣机、衣柜、收银台、纸箱都能。
- **刷怪标记最多一个**，概率不过 .25。
- 原版方块只用链条和水。原版的草、叶、原木、木板、陶瓦、黑石，检查器会提醒；羊毛、彩色混凝土、铜它不管，一样不要用。
- **一张平面图出三到六个变体**：换墙料、棚子、邻居、左右、塌没塌。

`fronts=False` 写在 `Place` 或 `row` 里：站在大路边时，门前的人行道上不搭棚子。带院子、往后退、正面有自己阳台的楼也这样写；`kits/homes.py` 的 `place` 已经写了。

### 招牌：谁在哪

招牌从**行当**来，不直接写方块名。`lib/signs.py` 管三件事：每个行当有哪块横的、哪块竖的（`TRADES`），谁在哪（`OF_HOUSE`、`OF_ROOM`、`OF_PLACE`），带字的方块各对谁是真的（`SAYS`）。

**登记谁在哪**，四种写法，用得上哪种写哪种：

| 楼 | 写在哪 |
| --- | --- |
| 店用 `House` 拼的 | `h.trades = {0: "pharmacy", 1: "dentist"}`，层对行当。常借的那些在 `OF_HOUSE` 里按名字登记了，不用再写。`row` 会换算成整块地的 |
| 整座楼是一家的 | `OF_PLACE` 加一行，按楼名的开头：`"offices_post": "post"` |
| 办公楼 | `p.trades = [Tenant("cafe", 5, 14, 1, 6), *signs.upstairs(look["floors"], 1, 14)]`：底层的店自己写，楼上照房间的名字认（`OF_ROOM`：`seminar` 是补习班，`stripped` 是空房出租） |
| 别的 | `p.trades = [Tenant(行当, 从 x, 到 x, 从 y, 到 y, 从 z, 到 z), …]`，后面几个不写就是整个高、整个深 |

没有人做买卖的（住家、废墟、烧掉的店）什么都不写，它身上就不能有认行当的字。

**登记了，这些自己会对：**

- `h.sign(x, y, "ramen")` 挂横的；没有横的行当（小酒吧、旅馆、牙科）就挂竖的。`hang` 图里的 `l` 灯笼、`n` 暖帘写着这一家的字，不是饮食店的没有字。
- **墙上的竖招牌**（`kits/flank.py` 的 `signs`）：每家挂在自己那几列、靠自己那一层，从 y 7 到 11 起头，低了被门前的棚挡住。先挂没有横招牌的（楼上的牙科、事务所），有横招牌的一块地只再挑一家。连横的一块地最多 4 块，墙上没地方就不挂。
- **门前的**（`streets/frontage.py`）：路边立杆上写后面那家的名字。那家的竖招牌已经在墙上，或后面没有店，就写“中央商店会”。午饭的立牌只在饮食店前，酒灯笼只在喝酒的店前，旗子也看行当。

**手摆的**：`signs.front("cafe")`、`signs.blade("cafe")` 给出方块；公家的名牌是 `name_board[of=…]`，挂在门上方或门边。`standing_board`、`lantern_red`、`noren` 不写 `text` 就是认行当的那张旧画（午饭、酒、めし），别处写 `text=1`，没有字。不写镇名：镇有 64 个名字，由种子挑，所以是“役場”，不是“○○町役場”。

**改现成的楼，只动字。** 塌多大、草长在哪，是照放东西的先后一格一格抽出来的：多放、少放一块牌子，后面全变样。所以：

- 换字，不拿走。真要拿走，原来那一格写 `p.keep(x, y, z)`：占着位子，做完是空的。
- 新挂的写 `p.later(x, y, z, "name_board[of=post]")`：等塌完、长完再挂，墙塌了就不挂。

**加一个行当**：`TRADES` 一行；有客人上门的加进 `SELLS` 或 `SHOPS`，公家的加进 `PUBLIC`，这样没有名字时才会提醒；再把它放进上面三张表之一。横的没有画，给 `name_board` 加一个 `of`；竖的没有，给 `blade_sign_trade` 加一个：`tools/art/apoc_art/kits/names.py` 画，`HouseSigns.java` 登记。

## 屋里

密度、怎么讲故事、怎么看，见规范的“屋里”一节；自己的屋子有多密，`measure` 会数（见“量一量”）。店和住家约七格家具里有 1 格能搜，办公楼约十四格里有 1 格。这里讲三套工具各给什么。

**店：`kits/shops.py`**

| | |
| --- | --- |
| `room(层, 图, 表)` | 照俯视图摆（写法见“第一座楼”）。`+` 是没有门的门洞，`/` 是有门的；表里写成列表 `["crate_stack", "crate_stack"]` 就是从下往上摞 |
| `floor(层, 料)` `mats(层, x0, z0, x1, z1)` | 换地面，楼梯洞和榻榻米会留着。`mats` 铺榻榻米，**不留楼梯洞**，盖住了楼上就进不去：分两块铺，绕开它 |
| `pin(层, {(x, z): "briefing_board@S"})` | 脸那么高的墙上挂板子、钟、告示；格子是墙前那一格 |
| `litter(层, 几件)` | 纸、碎玻璃、落叶，不挡路 |
| `up` `stairhead` `yard` | 上楼的一段；屋顶上的楼梯间；后院的矮墙、门和东西 |
| `char(…)` 然后 `frame()` | 烧过：玻璃没了，黑从窗洞往上窜；再把剩下的窄墙换成焦黑的木架 |

**住家：`kits/homes.py`**，整块地连院子画成一张字母图，每层一张。字母表在文件开头。`plan` 画一层，`lid` 盖天花，`roof` 上屋顶，最后 `place` 把它做成一座楼。

同一张图，人走的样子不同就是另一家：

| | 屋里剩什么 | 怎么写 |
| --- | --- | --- |
| 住着 | 什么都在 | `left="lived"` |
| 打包 | 床、电视、坐垫没了；矮桌、书架、衣柜换成捆好的纸和纸箱 | `left="packed"` |
| 死守 | 矮桌换成木箱，坐垫没了；再配钉了木板的窗（`fate=`） | `left="held"` |
| 搬空 | 只剩灶台和水池，门开着 | 另画一张，见 `places/homes_danchi.py` 的 `bare` |

前三种由 `LEFT` 把字母换掉，不用另画。公寓和公团住宅每户写一个词，看 `homes_danchi.py` 的 `FLATS`、`homes_apartment.py`：多数搬空，少数原样，偶尔一户死守或烧过。`burn` 烧一座，`litter` 把碎玻璃撒在破窗下，`fall` 是木房子塌下来的东西。

**办公楼：`kits/offices.py`**，房间会照给的地方自己长大小。

```python
from kits import offices as O

O.lay(p, O.islands, 2, 8, 13, 13, 6 * k + 1, N)      # storey k: the room fills x 2..13, z 8..13; its free row is on the north
```

- 每种房间靠一边留一整行空的，门开在那一行哪里都行。`lay` 的方向说这一行朝哪边。
- 现成的：`islands` 办公桌、`booths` 隔间、`meeting` 会议室、`archive` 档案、`canteen` 食堂、`head` 主管、`servers` 机房、`seminar` 教室、`store` 库房、`lockers` 更衣、`toilets` 厕所、`pantry` 茶水、`flat` 有人住、`squat` 有人守过、`stripped` 搬空、`dentist` 牙科、`snack` 酒吧、`counters` 柜台、`assembly` 议事厅、`schoolroom` 课室、`laboratory` 实验室、`shelves` 货架、`books` 书店、`cafe` 咖啡店。
- 每层换一种，前屋和后屋配对，看 `places/offices_strip.py` 的 `LOOKS`、`BACK`。
- **全部房间放完，最后依次调 `O.unblock(p)` 和 `O.trim(p, 7)`。** 前一个拿走堵在门洞前的东西；后一个只留 7 件能搜的，多出来的多数换成翻空了的样子（空书架、纸堆、碎木头），屋子还是满的。换掉哪几件是随便抽的，鞋柜、信箱会直接拿走：讲故事要靠某一件时不调 `trim`，自己数到 7。
- 一层没东西可搜，就用 `stripped`：从门口就看得出是空的。

**灯和机器都写明状态。** 城镇没有电，灯写 `state=off`，一间屋最多一盏 `state=broken`（现在照样亮，不闪）。办公楼的房间已经这样写：全灭，`lay(…, on=2)` 是第 2 盏还亮着。带 `state` 的方块不写就是亮的（`PowerStateBlock` 的 `defaultOn` 默认是真），检查器不查。容易忘的：`vending_machine`、`display_cooler`、`atm_kiosk`、`radio_station`、`xray_lightbox`、`broadcast_speaker`。

**书架、货架、药房的玻璃柜一定写 `condition`**：`stocked` 有货、能搜，`empty` 空的，`collapsed` 塌的（`steel_bookshelf` 没有这一种）。`pallet_rack` 是 `loaded`、`empty`，都不能搜。不写的话，游戏里当有货，检查器却数不到它。

## 用什么材料

| | |
| --- | --- |
| 地 | `town_turf`、`town_soil`、`road_gravel_shoulder`，成片地铺（`kits/outskirts.py` 的 `yard`、`patch`，`kits/homes.py` 的 `sod`）。城镇里，世界生成不在它们上面种东西；野外由 apoc-land 种，草木会长到楼的边上来。野外的楼最外一圈不用自己画，`wild()` 会铺成草皮夹一点泥，接上野地。不用原版的 `grass_block` |
| 树 | 两套 kit 都有 `tree()`：`town_trunk[axis]` 粗 10/16，外面 `town_leaves`，偶尔 `town_leaves_withered`，神社用 `town_leaves_pine`。靠边的树冠会往里收：越过地界的方块直接没有，会切成一面平的。地上的原木用 `pier_piling[axis=x]` |
| 绿篱 | `garden_hedge`，最下一格放在地上 |
| 柱、梁 | `timber_post[axis]`、`steel_post[axis]`，烧过的 `burnt_beam[axis]`。每一种都会和**旁边所有**同类连上：梁就是两根立柱之间横放的柱；不相干的两个架子中间要隔一格。柱子比一格细，不要拿它换掉墙里的方块，两边会各漏一条缝：贴着墙立在外面一格 |
| 烧过的 | 墙和楼板用 `burnt_siding`，里面立着的用 `burnt_beam`。砖石还是砖石 |
| 木楼梯、木楼板 | `town_wood_stairs`、`town_wood_slab`、`town_wood_siding`；`stairs` 自己会用 |
| `pachinko_machine` `vending_machine` `display_cooler` | 两格高；`put`、`fill`、`back` 会自己补上半截 |
| `wall_number[face=wall,facing,number]` | 以它为中心 2 宽 3 高，背后要整片空墙。两个隔两格就是两位数 |
| `barber_pole[facing]` | 用 `back`，在门边、离地两格 |
| `lantern_red` `ivy_hanging` | 吊着的，头顶要有东西 |
| 招牌、立牌、旗子、灯笼、站牌 | 都写着字，有的认行当、认地名：行当的见[招牌：谁在哪](#招牌谁在哪)，写的是什么查[上面写着什么](../art/KIT.md#上面写着什么) |
| 电线杆 | `streets/kit.py` 的 `pole` 一次放好底座、杆、横担。电线走 y 10 和 y 8，杆子立在 x 0：电线的弧度是按整 16 格的间距做的 |

## 检查器说什么

`ERROR` 的不进游戏，`note` 自己掂量。

| | |
| --- | --- |
| `X lacks its cell` | 有东西盖住了半张床。`big` 最后放，或者挪开 |
| `half a X` | 门或两格高的东西只有一半 |
| `stands on`、`hangs from nothing`、`has nothing behind it`、`hang in the air` | 字面意思；`crumble` 之后会自己清 |
| `no way for a player into a room at …` | 楼梯顶着天花、门后是桌子、净高不够两格 |
| `enemies cannot come to …` | 敌人两格高，不爬梯子 |
| `one can fall to … and not come out again` | 没有门的院子、竖井 |
| `X cannot be got at` | 旁边没地方站，或看不见它 |
| `a hole into the earth` | y 0 缺一格 |
| `looks out of place` | 用了扎眼的原版方块 |
| `has no wall behind it`（只是 `note`） | 板子、钟、灭火器挂在半空，或挂在门洞、门前。只认这几样，别的挂件看图 |
| `stands in the line of a wall`（只是 `note`） | 墙里有一格换成了柱子，两边漏缝 |
| `opens on to X`（只是 `note`） | 门前或门后紧挨着一件家具、一块立牌。阳台的栏杆、塌下来的碎石不算。现有的楼里有 67 处，新的别再添 |
| `is painted over X and Y`（只是 `note`） | 墙上的旧广告盖住了两种墙料，或盖住了窗：多半是跨到了隔壁那栋 |
| `X speaks of A; there: B` | 字和店对不上：换一块；或者 `trades` 写漏了、列数写错了。街和空地上的字不能认行当 |
| `… has no name out`（只是 `note`） | 店或公家的楼一块招牌也没有 |
| `… things to search on … lots` | 一块地超过 12 件；`only … things to search`（只是 `note`）是不到 2 件 |
| `no way 2 wide from …`（街） | 从一头走不到另一头，或只剩一格宽 |
| `… blocks without cover`（街，只是 `note`） | 连着超过 8 格没有齐胸的东西 |
| `so it is left out`（街，只是 `note`） | 最低五层的实心方块过了 110，这个版本不写进数据 |

它按四分之一格从人行道走进来，身高两格走一遍。玩家另外会爬、会跳，摔得起 7 格。

第一行的 `walkable a/b/c m2 by storey` 按 6 格一层数，层高 4、5 的楼上下两层会数在一起。要看清每层，用 `--only floors`。

它靠 `assets/apoc_facility/shapes` 里的同名文件，或 `lib/shapes.json`，认得一个方块多大。没有形状文件的新方块、占几格的新方块，要在后一个文件里补上（十六分之一格为单位，正面朝北；宽、高、深）。不认得的当整方块。

它不管好不好看：0 个错误的楼照样可能很难看。

## 量一量

```
uv run --project tools/art python -X utf8 tools/city/city.py measure shop_pair              一座或一个文件：每栋的宽、高、层数，开口，最大的空白墙，招牌，扎眼的颜色，能搜的，每层的家具
uv run --project tools/art python -X utf8 tools/city/city.py measure all                    全部楼按类合起来，按在镇里多常见加权
uv run --project tools/art python -X utf8 tools/city/city.py measure streets --town market_core      一圈街区合起来，按路宽分
uv run --project tools/art python -X utf8 tools/city/city.py measure shots C:/…/street1.png          游戏截图：天、绿各占多少，颜色有多淡
```

前半句借的是 `tools/art` 的环境，numpy 和 Pillow 都在里面，第一次跑会自己装好（要联网）。手边的 python 已经有这两样，就直接用它。

每行是量到的数，和常见范围“中位数（最低一成 to 最高一成）”。出了范围的标 `^`（大）或 `v`（小）；有的只怕大：空白墙、扎眼的颜色、天。**它是尺子，不是门槛**：不拦任何东西，出范围可以有理由；同时偏三四项，就再看一遍图。公家的矮房子（如学校）也和办公楼比，高度、层数、开口、空白偏小是正常的。

| 量什么 | 怎么量的 |
| --- | --- |
| `width of a house`、`height of its front wall`、`its storeys` | 正面按 16 格一段看；墙料换了、退进 4 格以上就算另一栋 |
| `openings in the front` | 窗、橱窗、门、卷帘、破洞占正面的多少 |
| `largest blank …` | 没有开口、前面也没东西的最大一块矩形，多少格 |
| `strong colour in the front` | 正对着看，彩度 C\* 超过 25 的像素占多少 |
| `furniture on 100 of a floor` | 每层一个数，从底层起：100 格室内地面里几格站着家具。撞得到的都算，碎木头、碎石也算；墙、门、窗、隔断、柱、栏杆、楼梯不算；不到 11 格的屋子不数。和[固定建筑的数法](../structures/README.md#密度灯直线怎么数)大体一样，可以并排看 |
| `floor within 2 of furniture` | 每层一个数：空着的地面里，几成在同一间屋的家具两格以内 |
| `clear width at eye height` | 从路中间往两边，到第一样两格高的东西 |
| `things on 16 blocks` | 车、杆、箱子、自行车、贩卖机、花盆、招牌……草和碎石不算；挨着的箱子算一堆 |
| `longest stretch without cover` | 车道上（不算便道和门前）没有齐胸掩体的最长一段 |
| `sky / ground / walls / green in a view` | 站在路中间往前看，眼睛离路面 1.62（y 2.62），视角 70，和进游戏拍的街景一样 |
| `signs to read in a view` | 一眼里各占画面千分之一以上的招牌、旗子，和有字的立牌、灯笼、暖帘 |
| `sky`、`green`（截图） | 按颜色认：天是最上面几行最亮的那种颜色；有云的、夜里的、开着界面的图不准 |
| `colour …`、`strongest twentieth …`（截图） | 天以外的彩度 C\*：中位数，和最艳的二十分之一从多少起 |

- 街区是 `district` 拼的：没有高低、没有世界生成加的草和藤，所以真镇里天和绿都会多一点。每片只看五眼，差一两个百分点不算数。“一圈”是一种镇的一带（见“四种地四种镇”），共十二圈。`--many` 是每圈拼几片，默认 3，全部约两分钟；加 `--town` 只量一圈。
- 常见范围写在 `lib/measure.py` 开头的三张表。大改过楼或街，用 `measure all` 和 `measure streets --many 12`（约五分钟）重量，再改那三张表和规范里的表。

## 多块地

`Place(name, lots=(2, 1))`，最多 3×3，画成一整张。引擎先放它们，单块的填剩下的。比镇里的街更窄的巷子只能做在这种地方里面，正面朝人行道敞开。

## 四种地四种镇

一座楼在 `TOWNS` 里说它在每一**类地**上多常见：`shops` 店，`homes` 住家，`centre` 办公和旅馆，`edge` 作坊、场院、田。数字只和同类地上别的楼比，单块地的和多块地的各比各的。

**镇**有四种，在 `town.py` 的 `TOWNS`：`market` 老商店街（最多），`station` 车站前，`estate` 团地，`works` 工场。每种分三带，各是引擎的一份 citystyle：`_core` 正中，镇本身，`_ring` 外圈，比如 `market_core`、`market`、`market_ring`。一带写四样：

- `of`：各类地占多少，如 65% 店、35% 住家。
- `built`：多少块地盖楼（.78–.90）。两块空地挨着时会补盖一座。
- `more`：这一带里比楼自己说的更常见的，按名字开头写倍数。
- `lanes`：小街用巷子的零件。团地以外的正中都是。`district` 也按它画。

带的边界是 `apoc-city/src/main/resources/apoc_city/apoc_town.json`（下称 `apoc_town.json`）的 `cityStyleThreshold`。一座楼最后有多常见，要经过 `town.shares()` 和四种镇各自的 `often`：`TOWNS` 里写得大不等于满街都是，`measure all` 用的就是折算后的。

引擎不管周围，抽到哪座就盖哪座；apoc-city 的 `Lots` 会一直重抽到合适：

- 没有路挨着的地空着。楼朝着旁边最宽的路。
- `town.py` 的 `WIDE` 点名的只站在最宽的路边。
- 有第二门脸的楼（`Place.corner`，由 `kits/shops.py` 的 `corner()` 设）只在两条街相交的地方，路口的地有一半给它。别处抽到它都要重抽，所以权重要写得很大：`shops_corner.py` 是 24、15、8。
- 两块地以内没有同款。多块地的，一片 10×10 区块里没有同款，`ROWS`（公团住宅、仓库）除外。

`town.py` 的 `WORTH` 是比别处值得去的楼和倍数（apoc-raid 的 `loot_value`）。

**野外**：文件里写 `SCATTERED = {"<楼>": 权重}`，单块地的楼就会单独站在野外，不挨着路，要地够平，离开别的结构，约每 300 格一座。门前的人行道变成草（`kits/outskirts.py` 的 `wild`）。

## 加第五种镇

1. `town.py` 的 `TOWNS` 加一项：`often` 和三带。**每一带都要有单块地的楼，也要有多块地的楼**，否则 `build` 停在 `has no lots of one chunk, or none of several`；引擎少了哪一种都会坏。
2. 新的楼写进 `places/`；用现有四类地就够，除非这种镇有它独有的一类。
3. 三带各画一片：`district 1 --town <名字>_core`，再换成 `<名字>` 和 `<名字>_ring`；三带各量一次：`measure streets --town <名字>_core`。
4. GameTest `aTownHasAMiddleAndARing`（`LotGameTests`）里写死了四种镇的名字，而且最近的 16 座镇里每种都要出现：名字加进去，`often` 不要太小。
5. `apoc_town.json` 的 `cityStyleAlternative` 只给没有自己外圈的风格用，三带写全就不用动。
6. `CityScenes` 的 `-PcityKind=<名字>` 直接能用。
7. 天色和镇外的地四种镇共用一份（见“天色”、“街”末尾）。要不同的天色，得改 `TownSky`：它现在只认“镇”，不分哪种。
8. 策划案“城镇 Mod”的“四种镇”表加一行。

## 街

一条街占一整块地，16 宽。两面墙之间看得见的：

| | 柏油 | 两边 |
| --- | --- | --- |
| `main` 大路 | 10 | 每边 3 格人行道，墙脚一排东西 |
| `minor` 小街 | 8，白边线，没有人行道 | 每边 4 格是门前 |
| `alley` 巷子、断头路 | 6，两边各一格碎石 | 同上 |

**路**在 `streets/roads.py`。一个版本是 `@road(MINOR, "straight", 权重, 版本数)` 下的一个函数；`kit.py` 有路面、磨损、电线杆、电线、车、碎石堆。直路沿 x 画，沿 z 的由引擎转；断头、拐弯、丁字、十字四个方向都用得到。过边界的东西要和下一块接得上。拐弯和丁字路引擎会转，可它们周围的电线永远在北边和东边，所以这些路自己不带电线，`lines/` 里每种摆法各有一份，由 apoc-city 的 `Lines` 盖上去。一段路要从头到尾有 2 格宽的通道，8 格内有掩体（只提醒，而且便道也算在内；只算车道看 `measure streets`）。

看全部版本：`roads <路>` 或 `roads <路>/<形状>`。

| | 形状 |
| --- | --- |
| `minor` `main` `alley` | `straight` `end` `bend` `t` `all` `none` |
| `highway` | `bridge` `open` `tunnel`，后面可以带 `_bend` `_bi` `_t`；`span` 是连着底下那段街一起画 |
| `front` | `shop_lane` `home_lane` `office_lane` `works_lane` `side_lane` `lot_lane` `bank_lane` `ledge_lane`，大路的把 `lane` 换成 `main` |
| `other` | `lot` 空地，`steps` 坡和台阶，`connector`，`bridge` |

**限量**：一段路最低五层（y 1–5）不超过 `MOST_SOLID`（110）个实心方块，过了的版本画出来、报告、不写进数据。只数路自己的部件，生成器在门前铺的不算。“实心”照原版的老规则：碰撞箱满一格高，或长、宽、高平均到 0.73 格；所以铺满一格、只有 3/16 高的也算，草、纸、碎木头、中小碎石不算。能搜的超过 `MOST_FINDS`（2）件时，袋子、纸箱、洗衣机、垃圾笼自动换成不能搜的；车和贩卖机不换，所以画的时候自己数好。

**空地**在 `lots.py`，自己带地面，不转方向，所以四面都要敞开。

**门前**（`streets/frontage.py`）让 16 格的街变成 8 格。它是一条 4 格深的带子，画的时候墙在西边。楼的门前是照楼做的：有人出来的列（`must`）从墙到路全空，橱窗前（`seen`）不放比木箱高的东西，写的字照后面的店（`trades`）；门开在同样位置、行当也一样的楼共用几份。别的情况各有一族：`side` 没有门的墙，`lot` 空地，`bank` 高一层的墙脚，`ledge` 落差或镇边，`corner` 两条门前相交的角。楼的首层在数据里写自己用哪几份（`lane_e`、`main_e`），apoc-city 的 `Frontage` 来铺。新楼不用做任何事，用 `district --with` 看一眼就行。门前要新的一样东西，就在 `frontage.py` 写个函数，加进 `shop`、`home`、`office` 或 `works` 的单子。高不过 8 格，能搜的最多一件（一对并排的贩卖机算一件）。

**侧墙**：`kits/flank.py` 每 38 格空白挂一样（`A_FEW`），一面最多 9 样，各种的比重在 `WHAT`。只算四周也都是墙的格子，不到 14 格的面不挂。正面的竖招牌是同一个文件的 `signs`，见[招牌：谁在哪](#招牌谁在哪)。墙紧贴地界时，挂的东西要占隔壁一格，存在 `place.hung`，写成 `front/on/<楼>_<边>_<地>`（`wall_e`），铺在旁边的街或空地上，一直到屋顶。`look` 和 `district` 都画它。

**高架路**（`highway.py`）：桥面高出街面 12。一段桥可以带着底下那段街（`below`）：掉下来的桥面、上去的楼梯，`roads highway/span` 连着画。有洞或塌了的写 `tear`，apoc-city 的 `Breaks` 每 10 个区块才放一段，其余都是完好的。桥面用 `piers` 点名用哪种桥墩，有检修口的配带梯子的。

**高低**：相邻两条街最多差一层（6 格）。整段爬坡（`slope`），或墙上一道台阶（`flight`）。楼和门前的街一样高，剩下的落差在屋后。

**镇边**：引擎在镇四周挖和填，apoc-city 的 `TownBanks` 收拾：土上长回草，三格以上的落差砌墙，藤盖住，码头边有碎石和消波块。本来要通出去的街，`Ways` 接一道坡下到地面，或一道下水的坡道。它要求门前的 `ledge` 在第 6–9 列空着。镇里的藤、草、垃圾是 `worldgen/configured_feature/town_dressing.json`，镇外 96 格内的墙、草皮、野树是旁边的 `town_banks.json`，这两份手写。

## 天色

对画面影响最大的一样，预览里看不到。数值和理由见规范的“颜色”一节。

- 样子：`apoc-city/src/main/resources/assets/apoc_city/apoc_fx/atmosphere/town.json`，格式见策划案 apoc-fx 段的“大气层”。改了重新构建资源，在游戏里按 F3+T 重读。
- 强弱：`TownSky.java`。离镇 8 个区块开始（`NONE`），2 个区块内满（`FULL`），一次变化 80 刻（`EASE`），排在灾害下面（`UNDER`）。
- 想先看看别的配置：`/apoc_fx atmosphere set <玩家> <来源> <配置> <强度> <刻数>`（权限 2），配置是资源包里任何一份的 ID，如 `apoc_city:town`。

## 引擎的脾气

- **比路高一格的地会留在路上。** 所以路的第二层写满“要设的空气”（`swept`）。
- **每种镇都要有多块地的楼**，没有就坏；`build` 会先拦下来。
- **它从上往下毁楼。** 每座楼报的层数比真的多一层空的，毁掉的只是那一层。废墟自己画，用 `crumble`。
- **不认得的方块会毁掉整个区块。** 造世界时 apoc-facility 和 apoc-raid 必须都在。日志搜 `Error generating chunk`。
- **楼的数据里不要写 `inbiome` 条件。** 引擎会去问两个区块外、还没有群系的地方，那一片整个生成不出来。
- **它直接写方块，不建方块实体。** 要方块实体的（箱子、刷怪标记）用 `tagged(state, {…})` 给数据，`box` 和 `marker` 就是这么写的。靠方块实体画的光束、文字，不给就没有。
- **写的时候会拿旧地形去问邻居。** 靠着墙才能活的方块，墙还没写上就会被删掉。常春藤为此在世界生成时不看邻居（`IvyBlock.updateShape`）；新做一种挂墙的植物要照做，并比着 `theIvyDrawnOnAHouseIsThere` 写测试：拿画了的和世界里有的逐格对，只数总数看不出少了一半。
- **原版村庄里和紧挨着村庄的地，它不盖楼**，镇里会空一块。
- **冷的群系里，原版自己会铺雪。** 每一竖列最上面那个实心方块（按“街”里“限量”的规则），顶面是满的、上面那格又是空气，造世界时就铺一层 `minecraft:snow`，以后下雪时再补。所以路面、平顶、树冠、木箱上会白，瓦坡和下半砖上不会。这是读原版代码得来的，没有进游戏逐样核对。我们的镇子在雪地里另有一套（策划案“雪地里的镇子”），原版那一层比它先铺，它先收走再铺自己的。要某种方块不积雪，可以把它加进原版标签 `minecraft:snow_layer_cannot_survive_on`：没试过，而且对整个世界都生效。
- **它只会抬高高度表，不会降低。** 削平过的山，高度还是原来的。在 Java 里问镇边的地面，先 `Heightmap.primeHeightmaps` 重算（`TownBanks` 就是这样）。
- **风格的调色板每个区块都要抄一份**，野外也抄。所以 `palettes/town.json` 只放引擎点名要的十来个字符，街道近两千个字符另放 `palettes/streets.json`，由部件自己点名。

## 进游戏看

`-PcityScenes` 让客户端用每个种子建一个普通世界，拍离出生点最近的镇，然后退出：

```
./gradlew :apoc-city:runClient -PcityScenes=21 -PcityKind=market -PcityOut=<目录>
```

`-PcityKind` 对这一次的全部种子都有效，所以四种镇要分四次拍。

| 选项 | |
| --- | --- |
| `-PcityScenes=<种子>[,<种子>…]` | 必写 |
| `-PcityOut=<目录>` | 图放哪，写全路径（相对的从 `apoc-city/` 算起）；默认 `apoc-city/run/screenshots` |
| `-PcityKind=station` | 最近的那一种镇，至少 100 个区块；不写就是离出生点最近的一座，不管哪种 |
| `-PcityAt=<区块 x>,<区块 z>` | 围着这个区块拍；`-PcityAt=highway` 是最近的一段过镇的高架 |
| `-PcityFind=playground,shops_pachinko` | 改拍镇中心 18 个区块内名字里带这些字的楼和空地：街对面一张，上面一张 |
| `-PcityLook=x,y,z,x,y,z[;…]` | 改从指定的地方看指定的地方 |
| `-PcityTowns=false` | 不要镇、不拍图，只量同一片地的生成时间；配 `-PcityAt` |
| `-PcityWorld=standard` | 换成引擎自带的风格，拿来比 |

拍下来的是 `<种子>-<镇>-<哪张>.png`：`above` 正上方，`air` 斜上方，`street1`–`10` 顺着街，`lane1`–`4` 巷子，`deck1`–`3` 桥面，`under…` 高架下面。同一个种子、同一个编号基本是同一个机位（路上放的东西变了，会挪开几格），前后对比就用它；要一格不差就用 `-PcityLook`：眼睛的坐标日志里有（`… from (x, y, z)`），街景看的是往前 20 格、再高 1.5 格。日志里有每座镇的种类、有哪些楼、一张字符地图（`H` 楼，`M` 多块地，`#` `+` `-` 从宽到窄的路，`=` 高架，`o` 空地）。`above` 和 `air` 隔着雾几乎看不清，看布局用字符地图。放进 `apoc-city/run/mods` 的 jar 也会加载。

**选种子。** 平地的种子会把一半毛病藏起来：

| 种子 | 哪座镇 | 看什么 |
| --- | --- | --- |
| 1、7 | 出生点最近的（-30_-18、5_34） | 又平又靠海。只能看楼和街本身，看不出高低和镇边的毛病 |
| 21 `-PcityKind=market` | 38_36 | 商店街 |
| 42 `-PcityKind=station` | -33_16 | 车站前 |
| 100 `-PcityKind=estate` | -11_-27 | 团地，有高低 |
| 256 `-PcityKind=works` | 71_43 | 工场，四座里最大 |
| 2、12 | 出生点最近的（-22_-17、-17_-22） | 坡：门对着墙、街尾是墙、楼高出门前的街 |
| 4 | 出生点最近的（-27_-32） | 雪地里的镇子：积雪、白屋顶、冰柱，夏天的草和藤都没有（`town_dressing.json` 的 `snow`）。路面全被盖住，不要拿它看路 |

拍完先在日志里搜 `Error generating chunk`，必须一条都没有。

## 数字在哪里

改一个数之前，先看谁在管它。“检查”是 `city.py check`，其余是 `apoc-city` 的 GameTest（`./gradlew :apoc-city:runGameTestServer`）。

| 数 | 在哪里定 | 谁管 |
| --- | --- | --- |
| 楼高不过 60 | `lib/check.py` `place()` | 检查报错 |
| 一块地能搜的最多 12 | `lib/check.py` `MOST_A_LOT` | 检查报错；`everyKindOfHouseHasThingsToSearch`：盖好的每块地不过 13 件，平均 4–8 件 |
| 一座楼一个标记，概率 .25 以下 | `lib/check.py` `finds()` | 检查报错 |
| 一段路实心方块 110 | `lib/check.py` `MOST_SOLID` | 过了不写进数据；`aTownIsWhereTheServiceSays`：路正中 6×6、五层里不过 70 |
| 一段路能搜的 2 件 | `streets/roads.py` `MOST_FINDS` | 只自动换掉袋子、箱子之类，不报错；现在有两种巷子是 3 件 |
| 门前能搜的 1 件、高 8 | `streets/frontage.py` `MOST_FINDS`、`check()` | 检查报错 |
| 8 格内有掩体 | `lib/check.py` `street()` | 只提醒 |
| 每 38 格空白墙挂一样；每块地最多 4 块招牌 | `kits/flank.py` `A_FEW`、`signs(a_lot=4)` | 没有；看 `measure` |
| 盖楼的地 .78–.90 | `town.py` 每带的 `built` | `aTownIsBuiltUp`：路边的空地不到 20%（外圈 28%），两边都有楼的街过 50%（外圈 30%） |
| 四种镇的名字和三带 | `town.py` `TOWNS`；`apoc_town.json` `cityStyleThreshold` | `aTownHasAMiddleAndARing` |
| 只在大路、只在街角、两块地内不重样 | `town.py` `WIDE`、`Place.corner`；`Lots.java` `NEAR`、`AT_CORNERS` | `aHouseSuitsItsLot`：重样的不到 2%，街角楼多于 30，大路楼多于 20（最近 16 座镇） |
| 相邻街最多差一层 | `Levels.java` `STEP` | `noStreetLiesFarAboveTheNext`、`streetsClimb`、`aHouseIsAsHighAsItsStreet`（不齐的不到 1%） |
| 高架每 10 个区块断一次 | `Breaks.java` `EVERY`、`ROOM` | `aHighwayIsBrokenHereAndThere`：两处至少隔 6 个区块 |
| 电线在 y 10 和 8、杆在 x 0 | `streets/kit.py` `WIRES`、`LOW_WIRES` | `theWiresGoOnFromStreetToStreet` |
| 镇边的坡道对着第 6–9 列 | `Ways.java` `FIRST`、`LAST`；`frontage.py` `ledge` 和它的缺口 | `oneGetsIntoATownOnFoot`：走不到的街不到 5% |
| 镇外 8 格内全是镇的草皮，96 格内过渡 | `TownBanks.java` `OURS`、`THEIRS` | `theBanksRoundATownAreHeld` |
| 天色从 8 个区块外开始 | `TownSky.java` `FULL`、`NONE` | `aTownHasItsOwnSky` |
| 镇占干地 8%–13% | `apoc_town.json` `cityChance` 和半径 | `aboutATenthOfTheLandIsTown` |
| 每座楼看得出是楼 | 画的时候 | `aTownIsWhereTheServiceSays`：每块地地面以上 20 格里要多于 128 个实心方块。操场、田、塌光的楼容易不够，`kits/outskirts.py` 的 `weighty(p)` 数得出来 |

- `oneGetsToEveryStorey` 只看楼面在 6 的倍数的层。4、5 格一层的店和住家，走不走得到全靠 `city.py check`。
- 掩体、搜刮量、敌人密度都还没有试玩的结论，将来会动。

## 几个人一起做

- **一人一类，一类几个文件。** `places/` 里各写各的，互不影响。`kits/`、`lib/`、`streets/`、`town.py` 是共用的，开工期间不要改；缺什么先写在自己的文件里，最后统一收。
- **每人一个 git 工作树**，这样构建目录、运行目录、写出来的数据都是自己的。两个人的游戏共用一个 `apoc-city/run`，或者一个在跑、另一个在 `build`，会互相弄坏。图也各放各的 `CITY_SHOTS`。
- **写出来的数据由一个人在合到一起之后统一 `build`、提交。** 加一座楼、动一下街，`citystyles`、`palettes/streets.json` 和别家的门前都可能变。这些文件冲突了不要手工合：随便留一边，跑一遍 `build`。
- 自己那几座用 `look` 和 `district --with` 看，不用跑 `build`。
- 交出去之前：`check` 0 个错误，`build` 第二遍 `0 written, 0 removed`。
