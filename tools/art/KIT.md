# 方块怎么画：kits

`apoc_art/kits/` 里一个文件是一类方块，里面一个函数画一种（或一组）方块。函数用 `Solid`（拼形状）或大贴图（整块的墙和地）画，交给 `Kit` 写出模型、贴图、方块状态、物品模型。

```
cd tools/art
uv run python -X utf8 -m apoc_art.kits barriers                         # 画一整类
uv run python -X utf8 -m apoc_art.kits barriers razor_wire --look C:/…/look   # 只画几个，并出图：front.png、back.png
```

一个函数一般一两秒，同时画 8 个；内存紧就先设 `APOC_ART_JOBS=2`。`--look` 把每个方块按真实摆法画出来：能连成一排的摆四格，能往上连的摆三层，整块的砌成一个角，多格的拼成整件。想看别的摆法，在函数里写 `k.show('名字', ('id[facing=north]', x, y, z), …)`。

## 样子

- 参考图：`概念图/后启示录风参考图/`（整合包文件夹里）。日式小镇荒废多年，水彩画的灰绿色调，阴天。**不鲜艳，不塑料，不像玩具。**
- 每格 32 像素。先想"这东西在现实里是怎么做出来的"：有板厚，有边框，有门缝，有螺栓和铰链，底下有脚。圆的东西用 8 边以上。凹进去的地方真的凹进去，凸出来的把手真的凸出来。
- 磨损要有原因：锈从螺栓和接缝往下流，漆在棱角上掉，灰积在朝上的面，苔和藤从墙脚、背阴处爬上来。**不要撒随机小点，不要每一格都画一圈框。**
- 背面不是正面的复制：背面有散热栅、走线、背板。底面看不见就不画。
- 一排同样的方块，只在两头有立柱和收口（`s.only(east=False)`），中间每隔几格一根（`every=('x', 3)`）。
- 大面积的墙和地用 8×8 格的大贴图，特征稀而大；严重破损另做一种方块，不要画进主墙，否则一眼看出重复。
- 屏幕、灯管用 `lit`（发光面），玻璃后面要有东西。
- 字：街景用日文（店招、贩卖机、路牌），10 像素以下的汉字读不出来，就画成几道横线。医院、军事、港口的牌子不写字，不画红十字。

## 拼形状：`Solid`

单位是十六分之一格；x 向东，y 向上，z 向南；**正面朝北（z = 0 那面）**。可以比一格大（多格的东西整件画，由 `k.big` 切开）。

```python
@makes('jersey_barrier')
def jersey_barrier(k):
    s = Solid('jersey_barrier', along='x')              # along：同样的方块沿 x 接着摆，漆面、暗部、磨损都接得上
    s.box((0, 0, 2.5), (16, 2, 13.5), 'concrete')
    s.box((0, 5, 5.5), (16, 15, 10.5), 'concrete', on={'north': lambda p: chevrons(p, 0, 5, 32, 15, 'orange', 'white', 16)})
    s.tube([(3, 15, 8), (3, 16, 8), (5, 16, 8), (5, 15, 8)], .35, 'rust')
    k.prop('jersey_barrier', s)
```

- `box(lo, hi, 材质, on=…, only=…, skip=…, turn=(轴, 度数, 圆心), loose=, hollow=, lit=)`；材质可以按面给：`{'side': 'paint:red', 'up': 'steel', 'all': 'iron'}`。
- `cyl(轴, (另外两个坐标), 半径, 起, 止, 材质, sides=8, r2=远端半径, cap=画端面)`、`tube(点, 半径, 材质)`（弯管、电线、钢筋）、`quad(四个角：左上、左下、右下、右上, 材质, both=True)`（布、叶子、铁皮、贴纸）。
- `with s.turned(('y', 30, (8, 0, 8)), move=(0, 1, 0)):` 里面的东西整体转、移。
- `with s.only(west=False):` 只在那一侧没有同样方块（同朝向）时显示；`west=True` 反过来；`every=('x', 3)` 每三格一次。`s.alike = ('layers',)`：旁边的状态不同（矮一层）也算断开，两边各自收口。
- 自动做的：墙角和底下变暗、棱边磨损、朝上的面积灰、墙脚发脏、看不见的面去掉、图集拼好（最大 512，超了就把细节 `detail` 调低或少几个面）。
- **两个面贴在同一平面会报错**（游戏里会闪）：错开 0.1 以上，或让一个嵌进另一个。贴纸、标牌做成 `on` 画上去，或者突出 0.1 以上。
- **游戏里看不见面的背面**：少一面，就从那里看穿。每件东西都要是封住的：管子两头有盖（`tube` 不写 `ends=False`），薄板两面都画（`both=True`，两面剪的洞自动一样），掀开的门、裂口、格栅后面看得见的内壁也画，一排东西断开的那头有端面。画完跑“查漏”（见“规矩”）。
- `ground=False` 给不着地的（吊灯、挂墙的）；`dirt`、`wear` 调脏和旧。
- 面数：小物件 100 以内，大物件（车）200 以内，成片铺的（栏杆、铁丝网）越少越好。

材质（`materials.py`）：`concrete plaster asphalt steel iron zinc chrome brass copper rust rubber card paper glass leaf soil wood wood_up ply foam canvas sack`，和带颜色的 `paint:` `enamel:` `plastic:` `cloth:` `vinyl:` `timber:` `timber_up:` `corrugated:` `glow:` `flat:`（颜色见 `COLOURS`，或 `#rrggbb`）。

记号（`marks.py`，在 `on` 里用，坐标是这个面的像素，左上角是 0，`p.w`、`p.h` 是大小）：`seam frame panel paint_in bolt bolts vent grille ribs stripes chevrons band patch runs(锈水) pane(玻璃，broken=破多少) screen dent scratch leaves(藤) text label`。再底层的 `Paint`（`surface.py`）：`box disc every cloud patches crack runs spots draw` 出遮罩，`lift` 调明暗，`lay` 上色，`cut` 挖空。

## 整块的墙和地：`k.cube`

```python
k.cube('weathered_concrete', concrete(8, 8, 'weathered', age=0.7), (8, 8), stairs=True, slab=True)
k.cube('town_corrugated_blue', {'side': 侧面, 'up': 顶, 'down': 底}, {'side': (8, 8), 'up': (4, 4), 'down': (4, 4)})
```

贴图按世界坐标连着铺：第 n 格墙看到大图的第 n 块，所以窗、裂缝、水渍可以横跨好几格。`frame=` 再盖一层"连成一片的边框"（4×4 张小图，每张说明哪几边是边界），用来做面板收边。大图最好四边能接上（`Paint` 默认就接得上）。

`k.prop`（一种样子）、`k.states`（按状态不同样子：`{'state=open': s1, 'state=closed': s2}`）、`k.big(id, (宽, 高, 深), s)`（多格，每格一个模型，`part = x + 宽 × (y + 高 × z)`；**中空的**——门、铁架、车厢——加 `hollow=True`：只有画了面或有碰撞箱的格子才算它的，别的格子可以放路、箱子、草，格子的编号不变，清单写进 `shapes/<id>.json`；几件东西共用一张贴图时先 `solid.together(a, b, …)`，再各自 `texture='名字'`：同一个函数、同样的数字画出来的部分，怎么转都只画一次）、`k.raw_state`、`k.solid`、`k.json`、`k.flat_item`（特殊情况自己拼）。

碰撞箱：**新方块**在这几个函数里给 `shape=[(x0, y0, z0, x1, y1, z1), …]`（和画的同一个坐标系，几个大方盒，整数；`[]` 是能穿过去；按状态不同就给字典）。旧方块的碰撞箱在 Java 里，画的时候照着它。

## 颜色少，质感另给

画的时候不用省颜色：写文件前 `few.py` 把颜色减到很少几种（一半的 32×32 格子在 11 到 41 种之间，原先是上百种）。做法是先分出图上有几种东西（水泥、锈、苔、字），每种东西一条从暗到亮的色阶，明度每级 0.034；墙角的暗部是在减完色之后沿着色阶往下走，所以边缘干净。裂缝、接缝、螺栓、字保持原来的线条，像素大小不变（每格 32）。一件东西的面按材质分组一起减，一个方块的各种样子（开和关、亮和灭）共用同一套颜色。

要让一条缝、一道棱留下来，它和旁边的明度至少差 0.05；细密的花纹（席子、布纹、百叶）至少差 0.07，再淡就成了一片斑，不如只用 `raise_` 给光影看。

同时写出光影包用的两张图（LabPBR 1.3，`stuff.py`），和颜色图逐像素对应，放在同一个文件夹：

- `x_n.png`：红绿两路是朝向（绿往下），蓝是环境光遮蔽，透明度是高度（最深 2/16 格）。
- `x_s.png`：红是光滑，绿是反光或金属（255 = 用自身颜色反光），蓝是多孔或透光，透明度是发光（255 = 不发光）。

高度从笔画来：`lift` 压暗的细线是沟，提亮的细线是棱；一大片的明暗（污渍、晒白）不算高度。不是矩形的面没有高度：光影包按矩形算视差，斜边的面会扭。要明确说高低，用 `emboss`、`raise_`，或 `lay(…, up=)`。砖缝、板缝用 `joint(缝, 多暗, 多深)`：一样深，不看颜色；线画在像素正中（0.5，不是 0），不然一条缝摊在两个像素上，各淡一半，深度也没了。块越小缝越浅：4 像素的小砖 0.17，8 像素以上 0.65。

材质从名字来：模块里命名的 `Tone`、画立体东西用的材质（包括各家族自己的）都要在 `stuff.py` 的 `TONES`、`MATS` 里有一行，没有就报错；临时写的颜色加 `of='steel'`，不加就和底下一样（底下是裸金属时算漆）。没说清楚的部分按贴图名字补（`TEXTURES`），画完会列出来。灯不用管：`glow:` 材质，或 `lit` 超过 10 的面，自己最亮的部分就发光；`lit` 10 以下是被照亮的东西，不发光。

不是这里画的方块（方舟、工作台、小物件）：`python -m apoc_art.shader_maps`，按名字补 `_s`，模型里自己发光的面照着发光；整面画、自带暗缝的（墙板、地砖、箱子）把暗缝刻成浅沟，画上去的图案和小零件拼图是平的。

没有光影包时这些图不加载：`apoc-fx` 的 `atlases/blocks.json` 把它们挡在方块图集外面。所以我们的方块贴图名字不能以 `_n`、`_s` 结尾。

## 规矩

- 旧方块：编号、状态、模型被谁用（Java 里 `ModelResourceLocation`、其他模型的 parent）都不能变；先看现在的 `blockstates/<id>.json` 有哪些状态，一个都不能少。
- 只写自己这类方块的文件。生成的文件不手改。
- **查漏**：`bash tools/preview/preview.sh tools/preview/check.json`，约 40 秒，把所有方块的每种样子按游戏里的摆法放好（单个、成排、成摞、转角，多格的拼整件，床头配床尾），从四面八方看有没有看穿的地方，有就列出来并返回 1。只查一种、出图、怎么登记见 `tools/preview/README.md`。
- 同样的代码每次画出同样的字节：随机都用 `p.rng('名字')`、`seed_of(…)`。
- 新字会用到系统里的思源黑体（SIL OFL），画过一次就存进 `apoc_art/glyphs/`，要一起提交。
