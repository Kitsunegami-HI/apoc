# 方块怎么画：kits

`apoc_art/kits/` 里一个文件是一类方块，里面一个函数画一种（或一组）方块。函数用大贴图（整块的墙和地）或 `Solid`（拼形状）画，交给 `Kit` 写出模型、贴图、方块状态、物品模型和碰撞箱。

这里只写怎么用工具。画成什么样算好、先画哪些、怎么评，看[场景美术规范](../../docs/scene-content.md)的“三、颜色”“四、方块”“九、怎么看、怎么评”。

下文常用的几个词：

- `k` 是交给每个函数的 `Kit`，`s` 是一件拼出来的东西（`Solid`），`p` 是一张往上画的图（`Paint`），坐标是像素，每格 32。
- `Tone` 是色阶：一种材料从暗到亮的几级颜色，画的时候用 0 到 1 取其中一处。
- `audit`、`clashes`、“查漏”是预览器（`tools/preview`）的三种检查：一种方块自己的面闪不闪、相邻的方块闪不闪、有没有看穿的洞。

`uv` 开头的命令都在 `tools/art` 里跑（[uv](https://docs.astral.sh/uv/) 要先装好），`bash tools/preview/…` 在仓库根目录跑（要 JDK，还要构建过一次）。

```
cd tools/art
uv run python -X utf8 -m apoc_art.kits barriers                              # 画一整类
uv run python -X utf8 -m apoc_art.kits barriers razor_wire --look C:/…/look   # 只画几个，并出图：front.png、back.png、small.png
```

一个函数一般一两秒，8×8 格的墙料几秒到半分钟；同时画 8 个，内存紧就先设 `APOC_ART_JOBS=2`。`--look` 把每个方块按真实摆法画出来：能连成一排的摆四格，能往上连的摆三层，整块的砌成一个角，多格的拼成整件。想看别的摆法，在函数里写 `k.show('名字', ('id[facing=north]', x, y, z), …)`。随机的样子只画第一个，看全部的办法见“画完怎么看”。画不出来的报 `FAILED`，写着哪个文件哪一行、正在画哪个面、多半是什么原因；别的照画。

| 要画什么 | 用什么 | 照着抄 |
| --- | --- | --- |
| 墙料，有墙顶和墙脚 | `town.py` 的 `tiered` | `town_block_wall`、`town_tile_white` |
| 墙的破损版：好墙上再盖一层 | 照 `town.py` 的 `_worn`、`flakes` 另写一份（这两个只认三种灰泥），见“破墙” | `town_plaster_grey_worn` |
| 墙、地、顶一套，带楼梯和半砖 | `surfaces.py` 的 `_block` | `weathered_concrete`、`clinical_tile` |
| 一格的东西，成排的东西 | `Solid`、`k.prop`、`k.states` | `street.py` 的 `guard_pipe`、`guardrail` |
| 占多格的 | `Solid`、`k.big` | `street.py` 的 `guard_booth`、`rail_track` |
| 压条、檐口、压顶（一个断面拉长） | `town.py` 的 `prism`、`extruded` | `parapet_cap`、`cornice` |
| 植物 | `nature.py` 的 `Growth`、`sheet`、`mass` | `weeds`、`ivy` |
| 横招牌 | `signs.py` 的 `Sign`、`board`、`letters` | 任一块 `shop_sign_*` |
| 竖招牌 | `signs._blade(k, 编号, 底色, 大字, 小字, hurt=坏法)` | `blade_sign_books`。小字写三个字以上：一两个字会竖着排，第二个压在边框上（`blade_sign_cleaning` 的“早い”就是） |

函数写在同类的文件里；一类新东西就在 `kits/` 里新开一个文件，文件名就是命令里的类名。画出来的只是图和模型，要在游戏里有这种方块还得登记，见“加一种新方块”。试着画的，看完用 `git status` 找出写了哪些文件，删掉。

## 颜色

![色板](../../docs/art/scene/palette.png)

新颜色先问工具合不合，超了它给出最近的一个：

```
uv run python -X utf8 -m apoc_art.belongs surface "#8a2d28" "#8f8f82"     # 墙、地、顶、路
uv run python -X utf8 -m apoc_art.belongs accent "#964f41"                # 招牌、机器、警示色；植物用 green，发光的用 light
uv run python -X utf8 -m apoc_art.belongs --texture town_plaster_grey "town_tile_*"
uv run python -X utf8 -m apoc_art.belongs --texture guardrail --like "painted metal"
```

```
#8a2d28  L 0.44  C 0.120  hue  18  outside: too strong, at most 0.047 at this hue  -> #6a4744
#8f8f82  L 0.65  C 0.015  hue 111  belongs
```

箭头后面是离它不远、合适的颜色：色相和明暗尽量不动，只收彩度。

工具放行的比规范“三、颜色”那张表宽：大面 L 0.41–0.79、植物 0.41–0.49，大致是成品里最暗和最亮的；表里的 0.44–0.75、0.44–0.48 是多数成品落在的地方。新颜色照表取；落在表外、界内的，工具会说 `but lighter than most of ours`，用在哪要说得出理由。

`--texture` 量画完的贴图：中位色、亮暗差（`spread`）、艳的像素占多少（`strong`）、相邻同色的占多少（`alike`），旁边是同类贴图的常见范围，出了就标 `outside`。哪一类只按名字认，`--kinds` 列出有哪些。认不出的算 `thing`（杂物，范围很宽），也会认错（`town_corrugated_…` 一律算铁皮）：两种都用 `--like` 指定跟哪一类比。光影包那边也看名字：有 `corrugated` 的，没说清材质的部分按锌处理（`stuff.py` 的 `TEXTURES`）。破墙盖上去的那张量到的是洞里面，不算数，看它的 `_worn_side`。范围取自 2026-12-24 的成品，是尺子不是规矩：出了范围不一定错，但要说得出为什么。色板用 `--sheet ../../docs/art/scene/palette.png` 重画。

- **有名字的颜色不都能刷墙。** `COLOURS` 里大面能用的只有 `grey olive sand khaki brown silver`（`cream`、`white` 只是亮一点）。`red maroon orange yellow pink green mint blue navy sky teal` 都超过大面的上限，只给小件，`dark`、`black` 也太暗；大面自己写一条 `Tone('#暗', …, '#亮', of='plaster')`，五级左右，中间那级大约就是墙的颜色。
- **锈和苔有两套。** `materials.py` 的 `RUST`（中间 `#76462e`，彩度 0.063）、`MOSS`（`#5f7434`，0.072）是给小件点缀的；铺满一面墙、一片屋顶就成了主色。大面用 `town.py`、`surfaces.py` 自己的（`#6b4837` 0.046，`#616c42` 0.048）：`from .town import MOSS, RUST`。它们也只是盖在上面的一块块，不当整面墙的底色。`steelwork.py`、`works.py` 的铁件也用灰的那套。
- `tone('颜色')` 从一个颜色推出一条色阶：暗处偏冷、亮处偏暖，不用自己配。
- `enamel:` 的碎口是深铁色，占棱边一成六：露天的机器合适，屋里的浅色柜子像迷彩。屋里用 `plastic:`，或照 `medical.py` 的 `KNOCK` 换成灰褐色碎口、比例 0.07。

## 整块的墙和地

一种料三张图：侧面、顶面、底面，每张 8×8 格（256 像素见方），按世界坐标连着铺：第几格墙看到大图的第几块，裂缝、水渍可以横跨好几格。`Paint` 画的图四边自动接得上。瓦楞、集装箱这类规则的花纹 8 格一轮看得出来，加宽到 16×8。侧面再画两张：

- **`top`**：墙到这里为止，雨水从上沿挂下来。
- **`foot`**：墙脚，溅上的泥和一点苔。

模型按上下有没有同一种方块挑：上面没有的用 `top`，下面没有的用 `foot`，中间用普通那张。每一面还是一个面，不多费。只有一格高的墙用 `top`；要另画就给 `_block` 一张 `only`。

下面这份放进新文件 `kits/sage.py`，跑 `uv run python -X utf8 -m apoc_art.kits sage --look C:/…/look` 就画得出来：

```python
from ..surface import Paint, Tone
from . import makes
from .town import DAMP, at_foot, drips, from_top, tiered, wash

SAGE = Tone('#4f574c', '#6d7567', '#8a9181', '#a4a998', '#babdac', of='plaster')      # 从暗到亮


@makes('town_plaster_sage')
def town_plaster_sage(k):
    p = Paint(8, 8, 'plaster sage').fill(SAGE, .6)                       # 8×8 格，底色取色阶的六成处
    wash(p)                                                             # 整面缓慢的深浅
    p.lift((p.cloud(1.5, 'spray', octaves=2) - .5) * .042)              # 喷上去的砂
    p.lift(-p.spots('pit', count=230, size=(.3, .6)) * .06)             # 砂眼
    drips(p, 'long', 26, (50, 150), (3, 11), .17, DAMP, .8, 2.0)        # 很淡的长水痕：几条、多长、多宽、多浓、什么颜色
    drips(p, 'thin', 26, (24, 80), (.8, 2.0), .24, DAMP, .6, .5)        # 细的
    # 裂缝不画在这里：盖房子时贴 surface_cracks，或做成 odd
    tiered(k, 'town_plaster_sage', p, top=lambda q: from_top(q, .46), foot=lambda q: at_foot(q, .36, .14))
```

画完量一遍：`uv run python -X utf8 -m apoc_art.belongs --texture "town_plaster_sage*"`，应该没有一行 `outside`。

要楼梯、半砖、偶尔一块坏的，用 `surfaces.py` 的 `_block`。仓库里的两行：

```python
_block(k, 'weathered_concrete', weathered_wall(), weathered_floor(), weathered_ceiling(), top=weathered_wall(True),
       edge=_worn_edge(WARM, .84, 'weathered'), stairs=True, slab=True)
_block(k, 'clinical_tile', ward_wall(), ward_floor(), None, edge=_nosing(), odd=('broken', 40, {'side': ward_wall(.5), 'up': ward_floor(True)}),
       stairs=True, slab=True)
```

顺序是侧、顶、底；写字符串就是借用画好的贴图（`'weathered_concrete_down'`；不是 8×8 格的要在 `size=` 里写格数），不写就和侧面一样。`foot` 要和 `top` 一起给才有用。`edge` 是楼梯踏步磨亮的边。`odd=(名字, 几分之一, {哪一面: 图})`：每 40 格随机一格换成坏的，坏得没有规律。

画大图的规矩：

- **混凝土的标准样子抄这三个**：`weathered_wall`、`weathered_floor`、`weathered_ceiling`。底色取色阶 0.5 到 0.62，上面叠四层云：100 像素上下一团的、30 上下的、5 上下的、1.5 的砂，明度总幅度依次约 0.07、0.065、0.03、0.03。
- **同样的小东西一次画完。** 每一次 `lay`、`lift`、`disc`、`runs` 都算整张图（8×8 格约 0.1 秒），两百颗螺栓一颗一颗画要几分钟。圆点用一次 `p.draw(lambda d, at: [d.ellipse([*at(x - 1, y - 1), *at(x + 1, y + 1)], fill=255) for x, y in 位置])` 画成一张遮罩再 `lay`；流下来的锈用一次 `p.runs(名字, xs=[…], top=[…])`。
- **大图里只有安静的底子**：几道淡的水痕、锈水。会被认出来的东西（长裂缝、异色的砌块、秃斑、草丛、大裂口）不画进大图：墙有 24 格宽时，8 格一轮的图上每个记号都要出现三次。做成 `odd`，或照 `nature.py` 的 `ground` 随机盖在单格上；裂缝已有 `surface_cracks` 可贴。现有的灰泥、砌块、木板墙没做到，别照抄这一点。
- **花纹的节距要除得尽一格的 32 像素**：4、8、16。除不尽，每格边上断一次，远看有条纹在晃。
- **墙顶、墙脚的痕迹一格一格画，不出格**（`town.cells`、`town.aside`）：隔壁那格可能还接着往上砌，水痕出了格会被直直切断。
- `cloud(大小, …, stretch=)`：大小是一团多少像素；`stretch` 大于 1 往下拉长（水痕、竖木纹），小于 1 横着拉长（横板、长凳条）。
- 现成的手法：`wash drips from_top at_foot courses bevel`（`town.py`），`joints cells tint bloom hair drips spalls rust_at moss worley stones`（`surfaces.py`）。`rust_at(p, where, …)` 的 `where` 是“哪里会锈”，锈从那里往外长。

**破墙**（`town.py` 的 `_worn`、`flakes`）是好墙上再盖一层，高出 0.1：`joined` 的 4×4 张小图按四边有没有同样的破墙挑一张，单独一格是一块剥落，连成片就是一大片。

- **第几张是哪几边**：上 1、右 2、下 4、左 8，挨着同样破墙的几边加起来就是号数；第 n 张在第 n % 4 列、第 n // 4 行（都从 0 数）。0 号四面都是好墙，15 号四面都是破墙。
- 每张图的边都要和邻格对得上：挨着好墙的边逐像素和好墙一样，挨着破墙的边不看是第几张、哪种随机样子都一样，所以越靠边图案越统一（`inner`），破口和水痕收在自己这格里。
- **它不知道斜对角那一格。** 一簇拐弯的地方，内角会多出一个直角台阶。在两条破边相交的角上留一小块没破的，三格就对得上；斜对角也破的时候这一小块还在，所以画小一点。

**地面不能再盖一层。** 贴着地看，0.1 的厚度是格边上一根黑线。路面的裂和补丁把两种样子在同一个平面里拼起来：`town.py` 的 `let_in`、`inlaid`。

一张大图不要给普通模型用（只有 `apoc_fx:kit` 会裁，别的把 8 格挤在一格里）。把旧的小贴图改成大图以前，先在 `assets` 里搜还有哪些模型写着它。

`k.cube(id, 图, 格数)` 是更早的写法：没有墙顶墙脚，仓库里只剩 8 处（`tank_shell`、`reefer_wall`、`deck_plate`、`sidewalk_paver`、`ash_ground`、`cracked_mud`、`warning_block`、`reinforced_security_glass`）。它的 `frame=` 贴在 0.02 上，太近，会闪；要用就照 `warning_block` 把那一层改成 0.06。

## 拼形状：`Solid`

单位是十六分之一格；x 向东，y 向上，z 向南；**正面朝北（z = 0 那面）**。站在正面看，x 大的在左手边，这一面的图也是左边对着 x 大的那头：合页、把手、一左一右两扇上的字按这个排。可以比一格大（多格的东西整件画，由 `k.big` 切开）。

```python
from . import makes
from .barriers import Solid, prism, tuft
from ..marks import band


@makes('crash_barrier')
def crash_barrier(k):
    s = Solid('crash_barrier', along='x')                               # along：同样的方块沿 x 接着摆，漆面、暗部、磨损都接得上
    foot = [(2.5, 0), (13.5, 0), (13.5, 2.6), (11, 5.4), (5, 5.4), (2.5, 2.6)]
    wall = [(5, 5.4), (11, 5.4), (9.7, 15), (6.3, 15)]
    prism(s, 'x', foot, 0, 16, 'concrete', skip=(0, 3), row=True)       # 断面 (z, y) 沿 x 拉长；row：两头的面只在一排断开处有
    prism(s, 'x', wall, 0, 16, 'concrete', on={3: lambda p: band(p, 5, 13, 'yellow', worn=.45)}, skip=(0,), row=True)
    with s.only(every=('x', 3), west=True):                             # 每三格一道接缝
        prism(s, 'x', [(4.9, 5.3), (11.1, 5.3), (9.8, 15.1), (6.2, 15.1)], -.3, .3, 'flat:#50514c', skip=(0, 4, 5))
    with s.only(every=('x', 3)):                                        # 和一个吊环
        s.tube([(6.7, 14.9, 8), (6.7, 16.3, 8), (9.3, 16.3, 8), (9.3, 14.9, 8)], .35, 'rust_old')
    with s.only(every=('x', 6, 2)):                                     # 墩脚积灰处的草
        tuft(s, 12.6, 0, 2.3, 5.2, 5.4, 11)
    k.prop('crash_barrier', s, shape=[(0, 0, 2, 16, 5, 14), (0, 5, 5, 16, 15, 11)])
    k.show('crash_barrier row', *[('crash_barrier[facing=north]', x, 0, 0) for x in range(7)])
```

同样放进一个新文件就能画。这是 `barriers.py` 里 `jersey_barrier` 的骨架。成品还有：六格一张的箭头漆面、脚下的缺口、两头的挂钩、一处崩掉的角露着钢筋、吊环往下的锈。

各类文件有自己的 `Solid`，材质也是各自的。拿不准就用 `medical.Solid`：大小不限，下面两样都有。

| 用哪个 | 多大 | 弯面的角放回去 | 出格的 `quad`、`tube`、`cyl` 关阴影 | 用在哪 |
| --- | --- | --- | --- | --- |
| `solid.Solid`、`steelwork.Solid` | 任意 | 否 | 否 | 全是长方体，或不出格的 |
| `barriers.Solid`、`power.Solid` | 只能一格 | 是 | 是 | 配 `barriers` 的 `prism body loft bag` |
| `medical.Solid` | 任意 | 是 | 是 | 同上，多格的也行；`enamel:` 是屋里那种 |
| `barracks.Solid` | 任意 | 是 | 否 | 不出格的软东西，配 `barracks.skin` |
| `street.Thing`、`signs.Sign` | 任意 | 否，弯面用自带的 `skin` 拆成三角 | 是 | 街上的、招牌 |
| `rooms.Thing` | 任意 | 否，同上 | 是 | 软的、圆角的（`smooth`、`drape`） |
| `facade.Front`、`works.Solid` | 任意 | 否 | 是；`even=True` 整件都关 | 窗洞里的；管道（`bend` 拐弯） |
| `vehicles.Wreck` | 任意 | 否 | 整件都关 | 车 |

“角放回去”：四个角不在一个平面的面画的时候会被压平，不放回去，邻面之间就裂开缝。“关阴影”见“伸出格子的面，斜的面”；长方体出格，哪个都会自动关。

- `box(lo, hi, 材质, on=…, only=…, skip=…, turn=(轴, 度数, 圆心), loose=, hollow=, lit=, keep=)`；材质可以按面给：`{'side': 'paint:red', 'up': 'steel', 'all': 'iron'}`。`box`、`cyl` 算实心的，画在里面的面会当作看不见去掉；开口的桶、网、玻璃写 `hollow=True`。
- `cyl(轴, (另外两个坐标，按 x、y、z 的先后), 半径, 起, 止, 材质, sides=8, r2=远端半径, cap=画端面的函数)`、`tube(点, 半径, 材质)`（弯管、电线、钢筋；默认四条边，平的那几面离中心只有 0.71 × 半径，挨着它的东西按这个数错开；圆的写 `sides=8`）、`quad(四个角：左上、左下、右下、右上, 材质, both=True)`（布、叶子、铁皮、贴纸）。
- `with s.turned(('y', 30, (8, 0, 8)), move=(0, 1, 0)):` 里面的东西整体转、移。
- 灯管、屏幕这类发光的面给 `lit=15`（0 到 15，这个面在夜里有多亮；方块照亮四周多远是 Java 里定的）。
- 自动做的：墙角和底下变暗、棱边磨损、朝上的面积灰、墙脚发脏、看不见的面去掉、图集拼好（最大 512，超了报 `too much for a 512 sheet`：把细节 `detail` 调低或少几个面）。
- `ground=False` 给不着地的（吊灯、挂墙的）**和会往上叠的**（柱、脚手架、货架）：默认每一格都把脚下画暗画脏，叠起来一节亮一节暗。`dirt`、`wear` 调脏和旧。
- 每面单独画，两三种材料。只有几个像素宽的杆、管、绳用安静的材料（`steelwork.py` 的 `_quiet`：斑块大、反差小、不带锈），锈再单独放在螺栓和焊缝下；公用的 `steel`、`rust` 放在细杆上读成麻点。

材质（`materials.py`）：`concrete plaster asphalt steel iron zinc chrome brass copper rust rubber card paper glass leaf soil wood wood_up ply foam canvas sack`，和带颜色的 `paint:` `enamel:` `plastic:` `cloth:` `vinyl:` `timber:` `timber_up:` `corrugated:` `glow:` `flat:`（颜色见 `COLOURS`，或 `#rrggbb`）。各类文件还有自己的，两种写法：在文件开头的 `OWN`、`FAMILY` 里的（`steelwork.py` 的 `rope`、`power.py` 的 `oldbrass`），只有那个文件的 `Solid` 认得；用 `materials.PLAIN.setdefault`、`FAMILIES.setdefault` 登记的（`rust_old`、`washi`、`coat:`），所有文件都能用，先读到的算（按文件名排）。取名前先搜一遍：`coat:` 就在 `barracks.py` 和 `facade.py` 各登记了一次，生效的是前一个。

记号（`marks.py`，在 `on` 里用，坐标是这个面的像素，左上角是 0，`p.w`、`p.h` 是大小）：`seam frame panel paint_in bolt bolts vent grille ribs stripes chevrons band patch runs(锈水) pane(玻璃，broken=破多少) screen dent scratch text label`。再底层的 `Paint`（`surface.py`）：`box disc every cloud patches crack runs spots draw` 出遮罩，`lift` 调明暗，`lay` 上色，`cut` 挖空。记号里还有个 `leaves`（藤），叶子粗、偏黄绿，新画的别用，用 `nature.py` 的。

### 只在两头、每隔几格

- `with s.only(west=False):` 只在那一侧没有同样方块时显示；`west=True` 反过来；`every=('x', 3)` 沿一个轴每三格一次，`('x', 6, 2)` 从第 2 格数起。`every` 只能写一个轴；套两层时只认里面那个。
- 一排东西的立柱、收口只在两头，中间常用每 3 格一根。两样东西各自重复时用互质的周期：卷帘门的损伤 5 格一轮、告示 7 格一轮，35 格后才同时重来。
- `s.alike = ('layers',)`：旁边的状态不同（矮一层）也算断开，两边各自收口。

**“同样的方块”只认同一个编号、同一个水平朝向**（加上 `alike` 写的状态）。`joined` 的图也按这个算。画的人和盖房子的人都要知道后果：

- 好墙挨着破墙、别的墙料、窗、半砖、楼梯，都算“到头了”：窗洞上沿那一格画墙脚，下沿那一格画墙顶。所以墙脚的苔要画得少，崩掉的缺口不画。
- 一排东西里有一格转了向或换了种，两边都会长出收口。
- 破墙要成簇摆，零散的一格像邮票。

一种状态有几个随机样子时，**有一个会看邻居（`only`、`joined`），列表里的第一个就必须也会看**：游戏只问第一个。

### 两个面离多远

| 差多少（十六分之一格） | 结果 |
| --- | --- |
| 0.03 以内 | 画的时候就报 `lie in one plane and overlap` |
| 0.048 以内 | 画得出来，`audit` 和 `clashes` 会报 |
| 0.1 | 一般东西、墙上的第二层；六七十格外开始闪 |
| 0.3 | 远处看得到的大件（楼、集装箱、车），一百多格外才闪 |

后两行是按近平面 0.05、24 位深度算的。最稳的是让一个嵌进另一个；贴纸、标牌做成 `on` 画上去。

### 伸出格子的面，斜的面

游戏的角落阴影是在方块的立方体里面算的，出了格就是黑的。预览里看不出来。

- 伸出去的布、草、弯铁皮、电线要用上面表里会关阴影的 `Solid`。自己写 json 就给这个面加 `"ambientocclusion": false`。
- 斜着盖在实心方块上的面、薄片的背面，取的是方块里面的光，全黑。盖到邻格地上的草边平着放，往下垂的一条竖直放、只画正面（`nature.py` 的 `fringe`）。
- 透明的薄图上不画细线：缩小时细线变黑，十格外是一圈黑边。辐条、铁丝用窄的 `quad(both=True)` 一根一根拼；`bicycle` 的辐条和车筐是旧做法，别照抄。
- 模型不占满整格，Java 里要 `noOcclusion()`，不然四周的方块少画一面，看见天。`BlockSet` 的 `prop`、`big` 这些自带，`cube`、`face` 没有。
- 贴图有透明像素，模型要写 `render_type`。`Solid` 自动写；手写 json 自己加。

### 封住

**游戏里看不见面的背面**：少一面，就从那里看穿。每件东西都要是封住的：管子两头有盖（`tube` 不写 `ends=False`），薄板两面都画（`both=True`，两面剪的洞自动一样），掀开的门、裂口、格栅后面看得见的内壁也画，一排东西断开的那头有端面。画完跑“查漏”。

- 看不见的面只按 25 个点判断。盖子比箱体宽一点点，露出来的那条边可能整面被去掉：`box(…, keep=True)`；`quad` 没有这个参数，画完写 `s.patches[-1].keep = True`。
- 圆孔用几何拼，不用透明像素抠：抠掉的角能看进去。

### 64 像素

一格 32 像素是墙、地、家具的。**字、植物、招牌正面、仪表、贴纸**用 `detail=2`（一格 64），否则字读不出，叶子成了色块。汉字低于 10 像素读不出来，画成几道横线或删掉；店名 25 像素以上。反过来，车里、箱底这些没人细看的面用 `detail=.5`，省图集。

### 面数

现在的成品（按邻居才显示的部分全算上）：一格的方块中位数约 110 个面，四分之三在 190 以下，一成超过 280；占多格的中位数 139，小车 314 到 372，公交车 591，军用卡车 751。要省的是**摆得多的**，不是单个大的：一格墙始终只有 6 个面，瓦、草皮、树叶也只有几十；一座镇里军车没几辆，不用省。

### 会踩的坑

- 三角形写成 `quad` 时把第三个角写两遍，**不能配 `both=True`**：正反各写一次。
- 四个以上角的面从第一个角扇形切开，凹进去的地方会被盖住：拆成几块凸的。
- 管子折回来，或拐得比它自己还急，会报没有宽度的面，或一串 `quad` 和 `quad` 重叠：放宽，或先用 `barracks.bend(点, r=)` 把拐角磨圆。

### 交给 `Kit`

| 写法 | 给什么 |
| --- | --- |
| `k.prop(id, s)` | 一格，一种样子 |
| `k.states(id, {'state=open': s1, 'state=closed': s2})` | 一格，每个状态一种样子；物品是第一个 |
| `k.big(id, (宽, 高, 深), s)` | 多格，每格一个模型，`part = x + 宽 × (y + 高 × z)` |
| `k.big(id, (宽, 高, 深), None, states={'condition=loaded': s1, 'condition=empty': s2})` | 多格，每个状态一种样子 |
| `k.big(id, (宽, 高, 深), s, shape=[…], hollow=True)` | 多格，中间是空的：门、铁架、桥 |
| `k.raw_state`、`k.solid`、`k.json`、`k.flat_item` | 特殊情况自己拼 |

碰撞箱：**新方块**在这几个函数里给 `shape=[(x0, y0, z0, x1, y1, z1), …]`（和画的同一个坐标系，几个大方盒，整数；`[]` 是能穿过去）。照身体画，不照每个把手。按状态不同就给字典，没写到的状态用 `''` 那一份：`{'state=open': […], '': […]}`，多格的也行：看得见的和打得中的要一样，膝盖高的石头不挡头顶的子弹，桥板掉了的地方子弹能过去。旧方块的碰撞箱在 Java 里，画的时候照着它。

**一格的东西可以高出、宽出自己那格**，不必因此做成多格：`post_box` 画到 20.8，碰撞箱到 20。长方体最远画到相邻的一格（−16 到 32，再远会报错），碰撞箱也不要超过 32，再远游戏不去找；现在最高的是 24。高出去的那一截挡得住人，准星却多半点不到：游戏只问视线穿过的那几格。要更大，或每格都要点得到、拆得掉，才用 `k.big`。

**中空的大件**（`torii`、`pylon_base`、`great_roots`、`wooden_footbridge`）写 `hollow=True`，一定要给 `shape`。只有画了面或有碰撞箱的格子才算它的，一边有，左右对着的那格也算；别的格子能放路、箱子、草。编号照整个盒子算，空了几格也不变。有哪些格子写在 `shapes/<id>.json` 的 `cells` 里，Java、预览、两个生成器都从那里读，不用另外登记。重画以后格子多了、少了，用到它的结构模板要重新生成。

**几件东西共用一张贴图**：在一个函数里画，先 `solid.together(a, b, …)`，再各自 `k.big(…, texture='名字')`。名字、材质、大小都相同的面只画一次，转到哪边都行。照着抄 `mast.py` 的 `pylon`。

## 常用的零件在哪个文件

零件散在各类文件里，有几个重名。先找现成的，用左边这个：

| 要什么 | 用 | 说明 |
| --- | --- | --- |
| 成排的长条（横梁、层板） | `retail.run` | 两头要缩进去（`end` 大于 0）只能用 `barracks.run`：`retail`、`rooms` 的那两个会在断口留一个看得穿的洞 |
| 一个状态几种随机样子 | `retail.looks` | `{'condition=empty': [s1, s2, (s3, 2)]}`，数字是多几份 |
| 断面拉长、软的鼓的东西 | `barriers.prism`、`body`、`loft`、`bag` | 配会把角放回去的 `Solid`（见“拼形状”的表）。`town.prism` 是另一种：断面的面贴世界连铺的大图 |
| 布、篷、帘 | `barriers.Draped`、`cloth`、`folds` | 褶子跨格不断，杆只在顶上，泥只在底下 |
| 软垫、盖着的被单、圆角的壳 | `rooms.Thing` 的 `smooth`、`drape` | |
| 圆环 | `power.ring` | 任意轴，能只画一段弧。`doors.ring` 只朝正面；`barracks.ring` 是画在面上的一圈印子；`rooms.ring`、`nature.ring`、`signs.ring` 只给出一圈点 |
| 表盘 | `works.dial` | 画在面板的一个位置；整个面就是一只表用 `power.dial` |
| 会动的贴图 | `k.film` | 只有亮着时会动的灯用 `power.film` |
| 看得穿的玻璃、碎玻璃 | `retail.clear`、`retail.shards` | 从外面看是暗的窗：`facade._sheet`、`marks.pane` |
| 整扇的门 | `doors.Leaf` | 门扇一整张画，开的时候整扇走 |
| 灰尘和拿走东西留下的印 | `retail.dust` | |
| 细杆用的安静的铁、绳 | `steelwork._quiet`、`_rope` | `works.py` 里另有差不多的一份 |
| 叶、草、藤 | `nature.Growth`、`mass`、`shoot`、`tuft`、`sheet`、`lapped` | 给一件东西添草、挂藤、藤爬杆子有现成的 `signs.tufts`、`vine`、`climb`。不抄 `street.py` 的 `_tuft`、`_ivy`，也不用 `marks.leaves`。铺满一片地的草和枯木照 `land.py`：面少，任何两丛挨着都没有两张面贴在同一平面 |
| 招牌的字、磨损、掉漆 | `signs.letters`、`worn`、`brush`、`flake`、`board` | 印刷小字用 `marks.text` |
| 墙上往下的水痕 | `town.drips`（任意处）、`surfaces.drips`（从一条边） | 参数顺序不同 |
| 每块板一个随机数 | `surfaces.cells(p, 宽, 高)` | `town.cells` 是另一回事：一格一格地走 |
| 车 | `vehicles.Wreck`、`Cabin`、`_coats` | |

共用的 `solid.py`、`surface.py`、`materials.py`、`marks.py` 改一次，所有方块都变。缺什么先写在自己的文件里。

## 颜色少，质感另给

画的时候不用省颜色：写文件前 `few.py` 把颜色减到很少几种（一半的 32×32 格子在 11 到 41 种之间，原先是上百种）。做法是先分出图上有几种东西（水泥、锈、苔、字），每种东西一条从暗到亮的色阶，明度每级 0.034；墙角的暗部是在减完色之后沿着色阶往下走，所以边缘干净。裂缝、接缝、螺栓、字保持原来的线条，像素大小不变（每格 32）。一件东西的面按材质分组一起减，一个函数里画的各种样子（开和关、亮和灭）共用同一套颜色；所以把一种方块挪进别的函数，颜色会差一点。

**太淡的会被并掉。** 要让一条缝、一道棱留下来，它和旁边的明度至少差 0.05；细密的花纹（席子、布纹、百叶）至少差 0.07，再淡就成了一片斑，不如只用 `raise_` 给光影看。大片缓慢的明暗渐变（倒影、柔光、鼓起）会变成一圈圈等高线，没有参数能救：不画。

同时写出光影包用的两张图（LabPBR 1.3，`stuff.py`），和颜色图逐像素对应，放在同一个文件夹：

- `x_n.png`：红绿两路是朝向（绿往下），蓝是环境光遮蔽，透明度是高度（最深 2/16 格）。
- `x_s.png`：红是光滑，绿是反光或金属（255 = 用自身颜色反光），蓝是多孔或透光，透明度是发光（255 = 不发光）。

高度从笔画来：`lift` 压暗的细线是沟，提亮的细线是棱；一大片的明暗（污渍、晒白）不算高度。不是矩形的面没有高度：光影包按矩形算视差，斜边的面会扭。要明确说高低，用 `emboss`、`raise_`，或 `lay(…, up=)`。砖缝、板缝用 `joint(缝, 多暗, 多深)`：一样深，不看颜色；线画在像素正中（0.5，不是 0），不然一条缝摊在两个像素上，各淡一半，深度也没了。块越小缝越浅：4 像素的小砖 0.17，8 像素以上 0.65。

材质从名字来：模块里命名的 `Tone` 要么写 `of='plaster'`，要么在 `stuff.py` 的 `TONES` 里有一行；画立体东西用的材质（包括各类文件自己的）在 `MATS` 里有一行。材质漏了，用到它的那个画不了；`Tone` 漏了报 `say in stuff.TONES what it is of`，所有类都画不了，因为每次都把全部文件读一遍。`lay` 里临时写的颜色加 `of='steel'`，不加就和底下一样（底下是裸金属时算漆）。没说清楚的部分按贴图名字补（`TEXTURES`），画完会列出来。灯不用管：给了 `lit` 的 `glow:` 材质，或 `lit` 超过 10 的别的材质，自己最亮的部分就发光；别的材质 `lit` 10 以下是被照亮的东西，不发光。

不是这里画的方块（方舟、工作台、小物件）：`uv run python -X utf8 -m apoc_art.shader_maps`，按名字补 `_s`，模型里自己发光的面照着发光；整面画、自带暗缝的（墙板、地砖、箱子）把暗缝刻成浅沟，画上去的图案和小零件拼图是平的。

没有光影包时这些图不加载：`apoc-fx` 的 `atlases/blocks.json` 把它们挡在方块图集外面。所以我们的方块贴图名字不能以 `_n`、`_s` 结尾。

## 画完怎么看

先看 `--look` 的 `front.png`，再看 `back.png`。然后按下面几样各看一遍；任务文件怎么写见 [tools/preview/README.md](../preview/README.md)，命令都是 `bash tools/preview/preview.sh <任务.json>`，在仓库根目录跑。

**墙料：24 宽 12 高正对着看，地面 32×32 从 6 格高看。** 找最显眼的那个记号，看它是不是排成了一行：是就画淡，或挪进 `odd`。

```json
{"scene": [{"fill": "apoc_facility:town_plaster_grey", "from": [0, 1, 0], "to": [23, 12, 0]},
           {"fill": "apoc_facility:asphalt_road", "from": [-4, 0, -32], "to": [27, 0, -1]}],
 "shots": [{"out": "C:/…/wall.png", "yaw": 0, "pitch": 0, "width": 1200, "height": 640},
           {"out": "C:/…/floor.png", "eye": [12, 7, -33], "look": [12, 0, -14], "fov": 70}]}
```

**成排的：五格一排、叠三层、四个朝向挨着摆，顺带查闪烁。** 两只把手在邻格碰头，只有这样看得见。

```json
{"scene": [{"fill": "apoc_facility:guardrail[facing=north]", "from": [0, 0, 0], "to": [4, 2, 0]},
           {"fill": "apoc_facility:guardrail[facing=south]", "from": [0, 0, 1], "to": [4, 2, 1]},
           {"fill": "apoc_facility:guardrail[facing=east]", "from": [5, 0, 0], "to": [5, 2, 4]},
           {"fill": "apoc_facility:guardrail[facing=west]", "from": [6, 0, 0], "to": [6, 2, 4]}],
 "shots": [{"out": "C:/…/row.png", "yaw": 30, "pitch": 20, "width": 1000, "height": 700}, {"clashes": "C:/…/clashes.json"}]}
```

**单件：眼高 1.6 格，离 2 到 4 格**，背后放我们自己的墙和地，不放空地上看。

```json
{"scene": [{"fill": "apoc_facility:asphalt_road", "from": [-4, 0, -6], "to": [4, 0, 0]},
           {"fill": "apoc_facility:town_plaster_grey", "from": [-4, 1, 1], "to": [4, 4, 1]},
           {"block": "apoc_facility:post_box[facing=north]", "at": [0, 1, 0]}],
 "shots": [{"out": "C:/…/one.png", "eye": [2, 2.6, -2.5], "look": [0.5, 1.5, 0.5], "fov": 60}]}
```

**闪烁和看穿**：`{"audit": "apoc_facility:guardrail", "out": "C:/…/audit.json"}` 查一种方块自己的面，只看结果里的 `flicker`；`see_through` 是单独一格看的，不准，看穿用“查漏”（见“规矩”）；多格的方块，查漏从 Java 的登记里读大小（下面第 1 步），还没登记就先写进 `openings.json` 的 `size`。全部方块跑一遍，现在有 16 种状态带 `flicker`（三种篷顶、旧木楼梯的内角），每处不到五个像素；多出来的就是新的。`area_texels` 是 0.0 的不用管：多角的面拆成几块，检查把拼缝也数了进去。

**每种随机样子。** 预览、`audit`、`clashes`、查漏都只取随机列表里的第一个。用 [tools/preview/README.md](../preview/README.md) “随机的样子”一节的办法把每个样子变成一个状态，再各跑一遍。

**物品格大小。** 缩到 48 像素还认得出是什么：看 `--look` 的 `small.png`，每件一格，48 像素宽。物品图标预览不画，进游戏看：任务的一条 `shots`（照样要有 `eye`、`look`、`out`）里加 `"items": ["apoc_facility:guardrail", …]`，最多 54 个，会摆在箱子界面里拍。

**定稿进游戏拍同一份任务**：近、远、低角度、夜里、开光影。发黑的面、远处的黑圈、缩小后的闪烁，预览里都是好的。

## 加一种新方块，从头到尾

先写定编号、大小、类别、状态和取值、能不能搜、要几个样子。编号定了不改：结构模板和生成器存的是编号。样板是一次加 15 种的提交：`git show --stat acaac26fd`。

**1. 登记**（`apoc-facility/src/main/java/dev/apoc/facility/`）：街上的写在 `town/TownBlocks.java`，屋里的写在 `interior/InteriorBlocks.java`，野外的草木和地写在 `land/LandBlocks.java`，野外的神社、老树、铁塔写在 `wild/WildBlocks.java`，海上和冰上的写在 `sea/SeaBlocks.java`，洋馆的写在 `manor/ManorBlocks.java`，一行一种。物品、创造栏、“没有掉落”自动有；`prop`、`big` 要掉东西的（老树的木头）末尾写 `true`，再写 `loot_table/blocks/<编号>.json`。

| 方法 | 给什么 | 图里要写的状态 |
| --- | --- | --- |
| `cube` | 整块，没有朝向 | 无 |
| `face` | 整块，有正面（路面标线） | `facing` |
| `stairs`、`slab` | 楼梯、半砖 | 原版的 |
| `prop` | 一格的东西 | `facing`，加上 `Look` 的那一个 |
| `panel` | 贴墙的一格，背朝墙 | `facing` |
| `loose` | 能穿过去的（电线、门帘） | `facing` |
| `container` | 一格、能搜的 | `facing`，加上 `Look` 的那一个 |
| `big`、`bigContainer` | 占多格的；后一种能搜，`main` 是放战利品的那格 | `facing`、`part`，加上 `Look` |
| `lamp`、`wallLamp`、`tallLamp` | 灯：站着的、贴墙的、两格高的 | `facing`、`state`（两格高的再加 `half`） |
| `door` | 门 | 原版的 |
| `plant`、`decal` | 草、贴在面上的记号 | `facing`（记号再加 `face`），加上 `Look` |
| `add` | 上面都不合的：`AxisBlock`（柱、梁）、`SixWayBlock`…… | 看那个类 |

`waterlogged` 不用写进方块状态。

- `Stuff` 管硬度、抗爆和声音；`MapColor` 是地图上的颜色。
- `Look`（`kit/Look.java`）是朝向以外的状态，**一种方块只能有一个**；要两个就得用 `add` 单写一个类。动笔前先选定，画的时候 `states=` 要照着写状态名和值。现成的不够就在那里加一种：

  | `Look` | 状态名 | 取值 | 手放下去是 |
  | --- | --- | --- | --- |
  | `VARIANT` | `variant` | 0–3 | 按位置挑 |
  | `PAINT` | `paint` | 0–3 | 按位置挑 |
  | `SHELF` | `condition` | `empty` `stocked` | `stocked` |
  | `RACK` | `condition` | `empty` `loaded` | `loaded` |
  | `WINDOW` | `condition` | `whole` `broken` `boarded` | `whole` |
  | `PANE` | `condition` | `whole` `broken` | `whole` |
  | `SHUTTER` | `state` | `open` `half` `closed` `bent` | `closed` |
  | `SIZE` | `size` | `small` `medium` `large` | `medium` |
  | `TEXT` | `text` | 0–2 | 0 |
  | `NUMBER` | `number` | 1–9 | 1 |
  | `STENCIL` | `kind` | 0–9 | 0 |
  | `SHEET`、`BAND` | `sheet`、`band` | 0–5、`true` `false` | 0、`false` |
  | `ROAD_SIGN` | `kind` | `stop` `speed` `no_parking` `crossing` `one_way` | `stop` |
  | `SIGNAL` | `kind` | `car` `walk` | `car` |
  | `VARIANT2` | `variant` | 0–1 | 按位置挑 |
  | `VARIANT3` | `variant` | 0–2 | 按位置挑 |
  | `LID` | `lid` | `open` `shut` | `open` |
  | `SACKS` | `layers` | 1–3 | 1，拿着同样的再点往上加 |

  只给厂里一种方块用的 `BEND`、`BURST`（`variant` 0–1）、`TRENCH`（`variant` 0–3），手放下去都是 0。只给山里一两种方块用的（`COVER GATE FIGURE CHO GIANT GIANT_END LOG ROOT_RUN THING OFFERING GRAVE GRAVE_POST`），取值看图册或 `Look.java`。

- **样子由谁挑**：随便哪个都行的一格小东西，用随机模型（`retail.looks`、`odd`）。占多格的、建筑里要写死的、一眼会被认出是“同一件”的（车、电线杆广告、门牌），用 `Look` 做成状态：结构里可以写死。

**2. 名字**（`apoc-facility/src/main/resources/assets/apoc_facility/lang/`）：`en_us.json`、`zh_cn.json` 各一行 `block.apoc_facility.<编号>`。

**3. 标签**（`apoc-facility/src/main/resources/data/` 下）：

| 标签 | 哪些要加 | 漏了 |
| --- | --- | --- |
| `minecraft/tags/block/mineable/*` | 除了布的、草、贴在面上的记号，都要 | 挖得慢 |
| `lostcities/tags/block/rotatable` | 会转的都要（楼梯和门靠自己的标签） | GameTest 报错；城镇里朝向全错 |
| `lostcities/tags/block/notbreakable`、`create/tags/block/non_movable`、`c/tags/block/relocation_not_supported` | 占多格的，三个都加；两格高、分上下半的机器加后两个 | 第一个漏了 GameTest 报错；后两个没有测试管 |
| `create/tags/block/non_movable` | 一格的容器也加 | 没有测试管 |
| `minecraft/tags/block/` 的 `stairs slabs doors leaves logs dirt climbable` | 是那种东西就加；门还有 `mob_interactable_doors` | 门漏了 GameTest 报错 |
| `c/tags/block/glass_panes` | 窗：子弹一枪打碎 | 打不碎。新窗要自己加进 `KitBlockGameTests` 里窗的那张单子 |
| `apoc/tags/block/breakable`（门再加 `doorlike`） | 怪和地表的爆炸拆得掉的 | 拆不动 |
| `apoc_facility/tags/block/ruin/` 的 `walls mounted torn` | 固定建筑做废墟版时：能破洞的墙、跟着洞掉的挂件、会撕没的布 | 废墟版里它总是完好 |

**光影里会动的**：草、叶、藤在 `apoc-facility/src/main/resources/assets/apoc_facility/apoc_fx/shader_blocks/plants.json` 加一行，写光影包该把它当原版的哪种，不然开着光影它一动不动。每片面都从地上一直到梢的写 `short_grass`、`tall_grass`（根不动，梢动）；几段面接成的、从中间往外长的、吊着的写 `oak_leaves`（整丛一起动，不会在接缝处裂开）。平铺在地上的不写，加进 `ShaderPlantGameTests` 的 `STILL`；漏了 GameTest 报错。

**4. 能搜的**：`data/apoc_facility/apoc_raid/searchable_block/town_*.json` 里加进 `blocks`；占多格的写主格（`kei_car[part=12]`），再在 `parts` 里给挨着主格的每一格写主格在它哪边，最后一行不带 `part` 的管其余各格。分空和有货的架子只写有货的那种（`steel_bookshelf[condition=stocked]`）。多格的柜子在主格、相邻格和其余各格都写 `condition=stocked`，见 `town_locker.json` 的餐边柜。漏了 GameTest 报错。

**5. 灯**：`client/LampLights.java` 一行：颜色、染多少、光晕多大。不加就只有方块亮度，没有光色。

**6. 画**：`kits/` 里一个 `@makes('编号')` 的函数，`shape=` 给碰撞箱。新的 `Tone`、材质名在 `stuff.py` 里登记。用了新字，`glyphs/` 里多出来的 png 一起提交。生成的贴图、模型、`blockstates`、`shapes` 全部提交。

**7. 预览的清单** `tools/preview/openings.json`：`big(…)` 的大小、`panel` 这类贴墙的，从 Java 里读得到；看不出来的（用 `big` 做的墙上招牌、用 `add` 做的多格方块）写进 `stands`、`size`。多格的漏了大小，查漏会停下来问。再在 `tools/preview/catalogue.py` 的 `PAGES` 里给它一页，重画那一页[方块图册](../preview/README.md#方块图册)。洋馆屋里和外面的 52 种都在 [manor](../../docs/art/blocks/manor.jpg) 这一页。

**8. 城镇生成器** `tools/city/lib/`：占多格的把大小写进 `shapes.json` 的 `big`；一定要站在地上、挂在顶上、贴着墙的，加进 `blocks.py` 的 `FLOOR`、`CEILING`、`WALL`；两格高、分上下半的加进 `TALL`。漏了大小，每一格都按整件的碰撞箱算，走不走得过去就算错；漏了另外几张，悬空的、没贴墙的不报。

**9. 测试里写死的数**（`gametest/KitBlockGameTests.java`）：全部 363 种、占多格的 112 种、多格能搜的 15 种、门 4 种。加了就改。`WildBlocks` 的另在 `WildBlockGameTests.java`：全部 87 种、占多格的 32 种、能搜的 4 种。策划案“设施”一章里“占多格的（……108 种）”和能搜的名单也改。

**10. 跑**：`kits`、`audit`、查漏、四个朝向的 `clashes`（都在“画完怎么看”），再跑本模块的 GameTest（命令见 [CONTRIBUTING](../../CONTRIBUTING.md)）。`KitBlockGameTests.eachIsDrawn` 会报缺图、缺箱、状态多一个少一个；`eachHasItsNameAndDropsNothing` 报缺名字。

## 怎么摆

每种方块长什么样，看[方块图册](../preview/README.md#方块图册)。有些只有按画的时候想的那样摆才对，写进城镇和固定建筑以前先看这张表：

| 方块 | 摆法 |
| --- | --- |
| `utility_pole_*` | 从下往上：`_base`、`utility_pole` 几节、顶上 `_arms`；变压器 `_transformer` 替掉上面的一节。`facing` 是电线走的方向。`sheet=0` 是光杆，五根里一根贴广告 |
| `overhead_wires` | 和 `_arms` 同高，两根杆之间每格一个。垂度按世界坐标 16 格一轮画，所以**杆站在 16 的倍数上，16 格一根**，否则接不上 |
| `street_lamp_head` | 杆顶，`facing` 朝路 |
| `village_speaker` | 两格高，立在一根电线杆的顶上，要高过屋檐和电线；`facing` 随便。脚下是空的就不响。城镇里的由 `apoc-city` 生成时放，街道的图里不画 |
| `road_line_edge`、`road_curb` | 路面 → 白线（线画在 `facing` 那一侧，朝路缘）→ 路缘（`facing` 朝路）→ 人行道 |
| `road_line_dashed` | 两格线两格空，按世界坐标自己断：整排都摆它，不要隔着摆 |
| `road_crossing`、`road_stop_line` | `facing` 沿着车走的方向。斑马线并排横着铺满路宽 |
| `highway_parapet` | `facing` 朝车道。背面不要贴着路缘的背面，会闪 |
| `cable_trench_grate`、`conveyor_belt` | 直的一排，`facing` 是**横过来**的方向：沿 x 排写 `north`，沿 z 排写 `east`；写反了断成一格一格。转角（盖板 `variant=2`，传送带 `variant=1`）通 `facing` 那边和它的右手边：`north` 通北和东，`east` 通东和南。丁字（盖板 `variant=3`）的 `facing` 是岔出去的那边。一排的两头自己收口 |
| `rail_tank_car` | 放在 `rail_track` 上面一格，轮子往下伸到那一格的轨面，和 `railcar_*` 一样。下面没有轨道，轮子就埋在地里。挂在一起的两节，起点相距 7 格；隔 8 格就是没挂上。车号跟着样子走，挨着的两节换个 `variant`。两侧正中的梯子爬得上去，通到罐顶的走道 |
| `chemical_reactor` | 正面朝北时，侧管口在东面第二层靠南那格的正中，排料口在西面最底层靠南那格的正中：旁边那格横放 `pipe_large` 就接上。`variant=3` 的人孔盖敞着，往前伸出四分之一格 |
| `stamping_press` | `state=broken` 的油往正面流出大半格，前面那格留空。`variant=1` 没有电机，不配 `state=on` |
| `sawtooth_skylight` | 沿 x 排写 `facing=north`。怎么碎由游戏按位置挑，挨着的不重样；碎的两三块一簇，底下放碎玻璃 |
| `rail_track` | 三格宽，`facing` 是铁轨走的方向，下面要有实地 |
| `timber_post`、`steel_post`、`burnt_beam`、`town_trunk` | 和**每个**挨着的同类都会连上：两组不相干的隔一格。`town_trunk` 四根 2×2 是一棵老树 |
| `wall_number` | 写 `face=wall`，画出来 2 格宽 3 格高：从它那格往上下各伸一格、往左右各伸半格，所以身后 3×3 格都要是净墙。两位数放两个，坐标差 2（中间空一格） |
| `lantern_red`、`ivy_hanging`、`icicles` | 上面要有东西吊着。`icicles` 的 `facing` 是檐朝外的那边，挂在 `roof_snow_slope` 的低段下面 |
| `ivy` | 后面要有墙 |
| `*_worn` | 二到六格一簇，嵌在同色的好墙里 |
| `roof_tile_grey_stairs`、`roof_tin_red_stairs` | 画成 45 度的斜坡，不是两级台阶：矮的一边高 5 上下，高的一边到 22，高出自己那格 6；山墙边的压条到 23（十六分之一格）。要盖在上面的东西（雪、落叶）放在上一格，往下画出格。倒着放的是平常的楼梯 |
| `great_roots`、`great_trunk`、`great_trunk_top` | 一棵老树从下往上：根（5 格见方）正中放干，一节 4 格高，顶上收尾；再往上接 `town_trunk`、`town_branch`。每节的朝向随便转 |
| `pylon_base`、`pylon_body`、`pylon_head` | 铁塔从下往上，中心对中心：底段、塔身几节、塔头。`facing` 是电线走的方向 |
| `fire_tower_legs`、`fire_tower_top`、`fire_bell` | 从下往上：塔架 11 格高，上面接平台（5 格见方，朝向各转各的）。正中一列从地面到平台那一层是空的，放 `caged_ladder`，和平台同一层的那格也放；平台那层再往上第三格挂钟，钟挂在顶篷的横梁上。藤在塔架画的西北那条腿上，记日子的木板在平台背面的栏杆里侧，梯子和平台朝同一边，爬上来正对着它 |
| `steel_cable` | 低的一头在背后，离这格的底 `height`，朝 `facing` 那头再高 `rise`，单位是八分之一格；`rise=9` 是在 `facing` 那条边上直着垂下。从塔头哪几格接出去，写在 `mast.py` 开头 |
| `white_strip` | 后面要有 `town_trunk` 或 `bare_trunk`；细柱子上会悬空 |
| `shrine_stone` | 台阶底下、台沿，一两层高。叠成墙，每层缝里都伸出一条落叶；挡土的墙用 `dry_stone_wall` |
| `bark_roof_stairs`、`bark_roof_slab` | 斜坡和下面的瓦一样；檐另摆一排 `half=top`，比最下面的斜坡低一格、往外一格，朝向相同。脊用半砖，`type=top` 的是平的 |
| `roof_tile_grey_slab`、`roof_tin_red_slab` | 排成一行是屋脊：两边斜，灰瓦的脊顶到 12、两头到 13，红铁皮的到 10；前后有、左右也有的那几块是平的，高 8 |
| `roof_snow_slope` | 一格升半格：`facing` 是往上爬的方向，`low`、`high` 一圈一圈轮着，两圈一格高；转角用 `*_outer_*`，脊用 `*_ridge`，两坡背靠背收顶用 `*_edge`；`*_gable` 只用在压着山墙的那一格。屋顶要伸出山墙至少一格。它挡得住上面的光，高段背后漏进阁楼的光挡不住，下面的屋子要有天花板。写场景用 `tools/structures/wild/house_kit.py` 的 `roof` |
| `roof_snow_stairs` | 45 度的陡坡；檐另摆一排 `half=top`，比最下面的低一格、往外一格，朝向相同，下面不挂冰柱 |
| `karahafu_porch`、`inn_sign` | 门廊两边各空一格；匾挂在它的屋脊上面一格，同高会被脊挡住 |
| `timber_rail` | 屋里的用 `make=bare`，别的上面都压着雪。`make=broken` 只放一两格，一长排都断的只留两头 |
| `chain_post` | 木桩、铁链一格隔一格摆，整排朝向相同；`facing` 是横过来的方向（朝北就沿 x 排）。断头的那段链子垂到地上，下面要有实地 |
| `gas_lamp`、`gas_lamp_post` | 灯柱一到两节，朝向一样（不一样会各长一个底座）；灯两格高，摆在柱顶，没有灯柱就没有底座。坏的那块玻璃在 `facing` 那面 |
| `ice_fall` | 整块，图按世界坐标 16 格一轮，前后错开的几层接得上。顶上自带雪檐；悬空的底下挂 `icicles`，朝向和冰面一样 |
| `barn_boards_gaps` | 嵌在 `barn_boards` 里，二到六格一簇最好；上下叠着洞会连成一条。哪块板掉了按世界坐标 5 格一轮，指定不了。看得穿，子弹和人过不去 |
| `barn_door` | 门板靠近格子的背面：摆在墙洞里是关着的，摆在墙前面一格是推开挂着的。`facing` 朝外 |
| `silo_brick`、`silo_dome` | 塔外径 7 格，每行 3、5、7、7、7、5、3；铁箍在 y 除以 8 余 3 的那一格，一圈同高。圆顶直接压在砖圈上，中心对中心，`variant=1`、`3` 的破口朝 `facing`；`2`、`3` 是没有雪的，罐顶用 |
| `cattle_stall`、`cow_name` | `facing` 是喂草的那边，牛站在背后；同朝向并排自动共用立柱。名牌挂墙上，或放在牛栏上半格的前面一格，朝向相同 |
| `pasture_fence` | 木桩之间放一到三格铁丝，整排朝向相同；`facing` 是横过来的方向（朝北就沿 x 排）。断头的铁丝垂到地上，下面要有实地 |
| `snowed_road`、`snowed_road_bare`、`snowed_road_line` | 换掉地面那一层。中间 `_line`（`axis` 沿路），两边 `_bare`，再外面 `snowed_road`，然后 `snow_ground`。`_bare` 的宽窄一格一格地变（每边 1 或 2 格），外沿压 `snow_drift`，不然从上面看有直边。线按世界坐标自己断，整排都摆 |
| `snowplough` | `facing` 是车头。雪堆往前、往两边伸出约 6/16 格，车前的雪墙可以紧挨着；两辆不要贴着放。开着的门在车的右边 |
| `snowed_car` | `facing` 是车头。雪堆往四周伸出约 7/16 格，车和车之间空一格。`snow=roof` 露出来的那一条在车的右边 |
| `snow_fence` | `facing` 是叶板朝的那面，往后仰，撑脚在背面。并排接着摆，朝向相同；`variant=1` 一长排里只放一两块 |
| `nav_buoy`、`lifeboat` | 都按海面在一格的 14/16 处画：最下面一层放进最上面那格水里（y 62），就正好浮着。浮标的锚链用原版铁链，接在第 0 格（正面靠右）的正下方。救生艇也能搁在吊架和甲板上，开着的门（`variant=1`）在它的右边，也就是面对船头时你的左手边 |
| `ship_name` | 贴在船身外面，四格一排都要是墙。`yunagi`、`shiomi` 是深蓝的，给浅色的船壳；`yukishiro` 是白的，给红船壳。`shiomi` 小一号，是船籍港，放在船尾船名的下面 |
| `ship_name_large` | 八格宽两格高，后面十六格都要是墙，只给破冰船：船头两侧、船尾。白的，给深色或红的船壳；下沿往下再流一格锈，那一格也要是墙才好看 |
| `porthole` | `facing` 朝屋里：里面是铜圈和盖子，外面只有一圈素边。`lid=shut` 是盖子放下来拧紧了，从外面看玻璃后面是一片白的；一面墙上掺三四成，就不是一排一样的窗 |
| `fuel_lattice` | 燃料。整块，不分朝向，永远是 15 级光，不含水。水面离它八格以内不结冰。海上只有它是蓝的，别的地方不用。剂量要另放 `radiation_source` |
| `rice_sack` | 和沙袋一样一到三层，三层正好一格高，再往上接着摞没有缝。站在 `facing` 那边看，最上面一层的字是正的 |
| `metal_catwalk` | 露天的不积雪：原版的雪、镇上和野外铺的雪都从格子里漏下去 |
| `clear_ice` | 看得穿：下面要有东西可看。它旁边围不透明的 `shore_ice`，轮廓才跳得出来（原版的冰也是半透明的）。原版的雪不会盖上去 |
| `thin_ice` | 铺在水面那一格，默认就含着水，和厚的冰、`clear_ice` 一样高。`cracks` 是裂到第几级，写 0 |
| `route_flag` | 立在整块的冰、雪上面一格。面对它的正面，旗子往右手边飘：一片地方朝向相同，风才是一个方向。同一样有两种弯法，按位置挑 |
| `hand_air_pump` | 胶管往前一格、再往下伸：洞开在它正面前一格、面对它时靠右那一格的冰里 |
| `float_lantern` | 冻住的（`frozen=true`）自己带着黑冰，占满冰面那一格，露出一半；和 `clear_ice` 挨着没有缝。浮着的（`frozen=false`）要写 `waterlogged=true`。`lit` 一处只放一盏 |
| `radiator` | 贴墙，一格一片，并排不相连。牌子上的字跟着开关走：`on` 是開，`off` 是閉 |
| `watertight_hatch` | 像原版活板门，`facing` 是合页对面那边。甲板、船顶上的用 `half=top`：关着和甲板平，打开时盖子立在甲板上面一格，那一格要空着（水可以）。地面一层的用 `half=bottom`，盖子立在自己那格。开着关着水都进不来，也不含水 |
| `manor_wallpaper_worn` | 在好墙纸里一簇一簇地摆，挨着的几格会连成一片剥落的墙纸。 |
| `manor_ceiling_broken` | 一个洞用一簇，和完好的天花板摆在同一层。洞里的每一格都摆它，`facing` 全写成同一个方向。 |
| `manor_puddle` | 铺在地板上面一格。同一摊积水的 `facing` 要相同，水边才接得上。 |
| `manor_cornice` | 贴着墙顶摆。直段用 `variant=0`，内角用 `variant=1`。从 `facing` 那边正对檐线看，墙在檐线背后和左手边。朝北的内角贴南墙和东墙。 |
| `manor_curtain` | 顺着 `facing` 看，`variant` 为 0、1 时从左边挂下来，为 2、3 时从右边挂下来。1 和 3 往屋里飘。帘子自带帘杆。 |
| `manor_window` | 墙厚两格，长窗装在里层，正面朝屋里。外层对着窗留一个宽三格、高四格的洞，窗背后的白框会伸进洞里。 |
| `manor_arch` | 石拱宽四格、高两格。两端架在墩子上，下面一排的中间两格留空。 |
| `manor_slate_stairs` | 和 `roof_tile_grey_stairs` 一样铺成斜坡，`facing` 朝坡顶。倒着放就是普通楼梯。 |
| `manor_slate_slab` | 和 `roof_tile_grey_slab` 一样沿屋脊排成一行。前后左右都接上瓦的那几块会变平。 |
| `manor_banister` | 平段用 `variant=0`，上楼的斜段用 `variant=1`，断了的用 `variant=2`。正对扶手看，斜段往左升，每走一格升一格。若 `facing=north`，就是西低东高。 |
| `manor_carpet` | 铺在地板上面一格，大小随意。整张地毯的 `facing` 要相同，花边会沿着外缘自己围一圈。 |
| `manor_chandelier` | `variant=0` 挂在天花板下，最上层正中一格的吊杆接着天花板。`variant=1` 是掉下来的，摆在地板上。两种都占三格见方、高两格。 |
| `manor_dining_table` | 沿长边摆四格，进深两格，餐椅摆在两条长边外，朝向桌子。`variant=0` 是空桌，`variant=1` 铺着桌布，摆好了餐具和烛台，桌面上方要留空。 |
| `manor_fusuma` | 金箔襖宽两格、高三格。`variant=0` 关着，`variant=1` 纸破了，仍然挡路。`variant=2` 推开一扇，正对画面看，左半边能走过去。 |
| `manor_piano_marks` | 平铺在地板上面一格，占两格见方，放在原本要摆乐团模组钢琴的位置。 |

### 上面写着什么

粗体是店名、地名：只能出现在那一家、那一带，换地方要另画。别的字也认行当，不要挂到别家门口。

| 方块 | 写着 |
| --- | --- |
| 横招牌 `shop_sign_…` | `barber` 理容；`bath` ゆ **松の湯**（镇上的澡堂和狐沢温泉街的公共浴场共用）；`books` 本屋；`butcher` 精肉 牛 豚；`cafe` 喫茶 軽食；`cleaning` クリーニング；`clothes` 洋品 婦人服 紳士服；`conbini` **ミドリマート**；`electric` 電器 **ヒカリ**；`gas` **日ノ出石油**；`greengrocer` 青果 やさい；`ironmonger` 金物 合鍵 刃物；`izakaya` 居酒屋 炭火 焼鳥；`liquor` 酒 地酒・ビール 米・味噌・醤油；`pharmacy` くすり；`ramen` ラーメン |
| 竖招牌 `blade_sign_…` | `books` 本・文具 **汐見堂**；`cleaning` クリーニング；`clinic` 歯科 予約制 2F；`hotel` 旅館 **みなと**；`izakaya` 居酒屋 **よし乃**；`pachinko` パチンコ；`pharmacy` くすり 処方箋；`snack` スナック **蘭** |
| 行业竖招牌 `blade_sign_trade[of=…]` | `ramen` 中華そば **浜や**；`cafe` 珈琲 **かもめ**；`liquor` 地酒 **升屋**；`electric` 電器 **ヒカリ**；`barber` 理容 **ハマナス**；`greengrocer` 青果 **八百清**；`ironmonger` 金物 かじや；`clothes` 洋品 **スミレ**；`butcher` 精肉 **福**；`tobacco` たばこ 切手 塩；`sweets` 駄菓子 **たまや**；`school` 学習塾 そろばん；`office` 会計事務所；`to_let` 貸室 空あり；`bar` バー **夜船**；`business_hotel` ホテル **汐風**；`parking` P 駐車場；`doctor` 只有图形；`street` **中央商店会** |
| 门头名牌 `name_board[of=…]` | `post` 郵便局；`town_hall` 役場；`school` 第二中学校；`bank` **汐見信用金庫**；`market` スーパー **まるしお**；`tobacco` たばこ 切手 塩；`sweets` 駄菓子 **たまや**；`garage` 自動車整備 板金 塗装；`timber` **山川木材**；`bus` **汐見バス** 営業所；`freight` **ミナト運輸** 倉庫；厂名：`ironworks` **槌音鉄工所** 製缶 溶接 旋盤（只给有车床、焊机的小铁工所），`machinery` **汐見精機**（装配厂），`chemical` **白波化学工業**（化工厂） |
| `koban_sign`、`checkpoint_sign` | 交番 KOBAN；検問所 立入禁止 |
| `standing_board[text=…]` | 0 饭馆的菜单（本日の定食 さば味噌煮 650円），背面 営業中：只放饮食店。1 粉笔字冲没了，哪儿都能放。2 本日休業：只放店门口 |
| `lantern_red[text=…]` | 0 酒：只放喝酒的店，不当祭典的灯笼。1 没有字。2 ラーメン |
| `noren[text=…]` | 0 めし、そば，夹着花纹：只放饮食店。1 没有字。2 ゆ 男，3 ゆ 女：澡堂 |
| `inn_sign[of=…]` | 旅馆的匾，都是地名店名：`kitsunezawa` **狐沢温泉**（地名），`otonashi` **音無館**（雪里那座旅馆），`kitsunebi` **狐火楼**，`yukimachi` **雪待館**，`sekirei` **鶺鴒館**，`shimotsuki` **霜月楼**，`tsurara` **垂氷亭**，`okibi` **燠火屋** |
| `nobori[text=…]` | 0 営業中，1 大売出し，2 ラーメン |
| `wall_advert_soy`、`wall_advert_ramune` | **汐見**醤油；ラムネ 冷えてます |
| `wall_advert_ironworks`、`substation_plate` | 漆在铁皮上的 **槌音鉄工所**；门柱上的竖名牌 **汐見変電所** |
| `bus_stop_sign`、`price_sign` | **日ノ出町** バス停 時刻表；**日ノ出石油** レギュラー ハイオク 軽油 |
| `road_sign[kind=…]` | `stop` 止まれ，`speed` 30，`one_way` 一方通行（箭头朝看的人的右边）；`no_parking`、`crossing` 只有图形 |
| `gantry_sign_green[text=…]` | 高速路出口：0 **緑ヶ丘** 1km，1 **汐見港** 2km，2 **白波** 4km |
| `gantry_sign_blue[text=…]` | 直行、左、右：0 **日ノ出町、港町、駅前**；1 **市民病院、本町、旧道**；2 **中央市場、団地、浜通り** |
| `utility_pole[sheet=…]` | 0 光杆，1 質店，2 内科，3 学習塾，4 歯科（撕掉一半），5 门牌 **日ノ出町 3-12** |
| 机器 | `drink_machine_red` つめたい，`_white` あったかい，`_blue` ドリンク；`vending_machine` つめた〜い 冷ドリンク；`fuel_pump` レギュラー 火気厳禁；`phone_booth` 公衆電話；`atm_kiosk` ATM 現金；`trash_cage` ごみ；`rail_tank_car` 罐身 タキ 加车号、35t，两头一块 危 |
| 车 | `bus_wreck` **汐見バス**，开往 **汐見駅前**；`box_truck_wreck` **ミナト運輸 汐見港**；`kei_van` **山川**；`kei_truck` **日ノ出**；`fishing_skiff_wreck` **汐丸**；车牌 **汐見**、**白波** |
| 门窗上的告示 | `shop_door_glass` 閉店，每扇都有；隔几格自己出现的：`roller_shutter` 閉店，`shopfront_glass` 完好的 特売、钉板的 立入禁止，`mall_storefront_glass` 閉店 セール，`security_shutter` 何もない（喷漆） |
| `mall_wayfinding_sign[symbol=…]`、`mall_neon_sign` | `anchor_blue` 家具，`anchor_red` 食品，`anchor_green` 工具，`electronics` 家電，`food` グルメ，`parking` 駐車場；カフェ |
| `choishi[says=…]` | 丁石，离神社还有多远：`three` 三丁，`two` 二丁，`one` 一丁，越往上越小 |
| `offering_box` | 奉納（从右往左）：只放神前 |
| `gravestone` | 先祖代々，不写谁家。只有 `kind=washed` 那块看得清，一处只放一块；别的磨得只剩几笔 |
| `cow_name[of=…]` | 牛的名字，小孩写的：`hana` ハナ，`momo` モモ，`yuki` ユキ，`sakura` サクラ，`koko` ココ，`chiyo` チヨ，`fuku` フク，`maru` マル，`tsuki` ツキ，`aki` アキ，`mimi` ミミ，`granny` ばあちゃん。一处牛舍里每个只放一块 |
| `winter_sign[says=…]`、`snowplough` | `closed` 冬期通行止 ゲート閉鎖中；`route` **狐沢温泉** 12km，箭头直行：只放在去温泉街的路上。铲雪车侧面 除雪車，车牌 **汐見** |
| `folding_chair[mark=hall]` | 公民館，喷在椅背后面：村里公民馆的，成套地放。`mark=grown` 是同一套里被灌木顶起来的 |
| `ship_name[of=…]` | 船名：`yunagi` **夕凪**（渡轮），`yukishiro` **ゆきしろ**（破冰船）；`shiomi` **汐見**，船籍港。各查过一次，没查到同名的渡轮和破冰船 |
| `ship_name_large` | **ゆきしろ** |
| `rice_sack` | 米 30kg，没有牌子：米店、粮库、船上的米库都能放 |
| `station_board[variant=…]` | 0 **おとなし** 音無，1 **きつねざわ** 狐沢，2 **ゆきむかえ** 雪迎（字快没了）：雪地里的，积着雪。3 **しおみ** 汐見：海边的，没有雪，是终点，只写着上一站 |
| `float_lantern[says=…]` | 死者的名字：`haru` はる，`shoichi` 正一，`mitsu` ミツ，`kenji` けんじ；`blank` 没有字，`lit` 没有字，亮着 |
| `radiator` | 阀门上的牌子：開、閉 |
| `ema_rack` | 绘马。愿望淋没了，看得清的只有朝上的箭头，几块画着马或南瓜 |
| 只有图形，没有字 | `military_sign[symbol=…]`：`hazard` 惊叹号（带弹孔），`restricted` 禁止入内，`shield` 盾徽，`radiation` 辐射。`hospital_wayfinding_sign`：`clinic` 心电 →，`pharmacy` 药 ←，`biolab` 烧瓶 →，`biohazard`。`port_wayfinding_sign`：`anchor` 锚 →，`crane` 吊机 →，`pier` 船 →，`customs` 验行李 ←，`cargo` 货箱 ←，`hazard`。`exit_sign`：逃生小人 ←。箭头是看的人的左右，画死的，按要指的方向挑 |
| `wall_number[number=1…9]`、`stencil_decal[kind=…]` | 楼号；喷漆：0 直箭头，1 右转箭头，2–5 数字 1–4，6 斜线区，7 车位的角，8 行人，9 三角里一道闪电（有电） |

### 画里带着草和藤的

草和藤是画进去的，去不掉。屋里、雪地、沙漠、死地用不了，要另画一种没有的：

- **车**：全部十种，`kei_car kei_van kei_truck sedan_wreck box_truck_wreck ambulance bus_wreck army_truck forklift_wreck fishing_skiff_wreck`。
- **街上的**：`bicycle post_box phone_booth guard_booth trash_bags planter drink_machine_red`（另两种颜色没有）`fuel_pump price_sign standing_board bus_stop_sign road_sign level_crossing_signal utility_pole_base street_lamp_head rail_track greenhouse_hoop tetrapod`；`downpipe` 落地的那一格（往上隔几格还有）；`bus_shelter_seat rooftop_ac_unit` 只有几片叶子。
- **招牌**：`shop_sign_cleaning shop_sign_izakaya gantry_sign_green gantry_sign_blue`。
- **按坐标隔几格才有**：`street_bench trash_cage overhead_wires jersey_barrier gabion_barrier`；`wire_mesh_fence` 是随机的。
- **地**：`road_cracked road_gravel_shoulder road_curb`、`sidewalk_paver`（连楼梯、半砖）的缝里。
- **山里的**：`rough_rock dry_stone_wall shrine_stone slip_earth` 的上沿或墙脚，`flagstone_path choishi stone_lantern_fallen`，`torii[make=red]` 上的藤，`jizo[figure=river_stone]`；`burnt_drum` 两种里的一种。`fire_tower_legs` 一条腿上的藤；`left_behind`、`offering_set` 旁边都有一两片落叶。`gravestone`、`grave_post`、`spider_lily` 脚下有草；`folding_chair[mark=grown]` 是一丛灌木。

苔更多，这里不列：墙顶、墙脚、瓦、檐口、雨棚、断板上都有，图册里看得见。

## 改了一处，哪些要重画

文件之间互相借用画法。`kits` 画完一类，最后几行列出哪些文件从它借了什么（按 `import` 算）：改了借出去的，借的那几类也整类重画一遍再看；它们又借给别人的，再往下一层。列不出来的有两样：

- 用 `setdefault` 登记的材质、写成字符串借用的贴图（`'weathered_concrete_down'`）：在 `kits/` 里搜名字，看谁在用。
- `solid.py`、`surface.py`、`few.py`、`stuff.py`、`materials.py`、`marks.py`：全部重画；不是 `kits` 的方块也用前几个，见 [README](README.md)。

改了路面（`surfaces.asphalt_sheet`）一定要重画 `town`：标线、裂缝、井盖都接着它画，不重画就对不上。

没改的代码再画一遍，`git diff --stat` 应该什么都不列（Windows 上 `git status` 还会列出一批 json，那只是换行符，不算）。列出来了，就是有人手改过生成的文件，或者用了不固定的随机。

## 原版和别的 mod：世界调色

原版的方块、草木、水、天，在游戏加载时被调灰（`apoc-fx` 的 `ToneRules`），不换贴图，不带别人的素材。规则在 `apoc-facility/src/main/resources/assets/apoc_facility/apoc_fx/tone/world.json`，写法见策划案“世界调色”。规则里还列着超多生物群系（整合包已经不带它）。**没有列名字的 mod 保持原样**，带方块的 mod 进整合包时要补规则。

- 新的一份放 `assets/<命名空间>/apoc_fx/tone/<名字>.json`。`sprites` 一条是：哪些命名空间、贴图路径的正则（要整个对上，如 `block/.*`）、怎么调；不写 `tone` 就是保持原样。
- **几份规则按路径排序接起来，路径相同再按命名空间。贴图是第一条对上的算，群系颜色是最后一份算，两边正好相反。** 新 mod 的贴图没有别的规则管，文件叫什么都行；要改 `world.json` 已经管着的贴图，文件名得排在它前面（`a_….json`），要改群系颜色得排在后面。
- 发光的不调（火把、灯、岩浆、点着的炉子），写在最前面。
- `gametest/WorldToneGameTests.java` 列着哪些该调、哪些该留，只读 `world.json`；往这份里加了规则，两张单子各补几个。现在 `tacz:block/gun_smith_table` 在“该留”那边。
- 改完在游戏里按 F3+T 重读；`apoc-fx` 的客户端配置 `worldTone = false` 可以对照。
- 调过以后仍然太艳、不能做墙的：羊毛、彩色混凝土、绿宝石块、金块、铜、红沙、红陶瓦、金合欢木板。橡木、云杉、砖、泥土已经在我们的范围里，不用它们是因为每格 16 像素，摆在一起近看粗细不同。
- 预览不调色，见 [tools/preview/README.md](../preview/README.md)。

## 规矩

- 旧方块：编号、状态、模型被谁用（Java 里 `ModelResourceLocation`、其他模型的 parent）都不能变；先看现在的 `blockstates/<id>.json` 有哪些状态，一个都不能少。
- 只写自己这类方块的文件。生成的文件不手改。
- **查漏**：`bash tools/preview/preview.sh tools/preview/check.json`，约 40 秒，把所有方块的每种状态按游戏里的摆法放好（单个、成排、成摞、转角，多格的拼整件，床头配床尾），从四面八方看有没有看穿的地方，有就列出来并返回 1。只查一种、出图、怎么登记见 [tools/preview/README.md](../preview/README.md)。
- 同样的代码每次画出同样的字节：随机都用 `p.rng('名字')`、`seed_of(…)`。
- 新字会用到系统里的思源黑体（SIL OFL，路径是 `marks.py` 的 `FONT`），画过一次就存进 `apoc_art/glyphs/`，要一起提交。
