# 序章的街

从翻倒的货车走到安全屋，280×96 格，是一整块模板 `prologue/street`。分两截写：第一截（x 0–115，货车到塌下来的过街天桥）和第二截（公寓、诊所、河堤、田和安全屋）。进去看：`/apoc_instance prologue`（要空着手、身边没有琴葉）。

```
uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/street/build.py                       检查，写模板；有错就不写
uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/street/build.py --look 6_street,plan   画图，不写；什么都不点就是全部机位；加 --clear 不带雾
uv run --project tools/art python -B -X utf8 apoc-instance/tools/street/gauge.py                               量街宽、天、招牌、家具，和镇上的常见范围并排
uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/street/build.py --shots                告诉游戏里的相机站在哪、人怎么走，再跑 :apoc-instance:runClient -PinstanceScenes=street（拍图）或 prologue（用脚从头走到尾），都要 -PinstanceWith=（序章要的八个模块）
```

图放在 `$STREET_SHOTS`，没设就是 `<临时目录>/apoc-prologue-street`。

| 文件 | 里面有 |
| --- | --- |
| `scene.py` | 画布：`tools/structures/wild` 的 `Wild`（树、岩壁、走不走得到），加上 `tools/city` 的词和贴一整座房子进来的 `lay`、`place`，贴固定建筑的 `put_down` |
| `land.py` `bank.py` | 地：第一截的山路、每一格多高、树和草；第二截的河堤、河、田和四周的林子 |
| `houses.py` | 用镇上哪些房子、怎么关死；新画的三座：杂货店、面馆、公寓（公寓里面也在这里） |
| `layout.py` `road.py` | 什么摆在哪：第一截的货车、隧道、街上的东西、天桥、草、标记；第二截的后巷、诊所、交番（值班室）、后院、上堤的石阶、桥、田里的东西、安全屋 |
| `check.py` | 走不走得到该到的地方，走不走得出去，掉下去出不出得来，方块完不完整，剧情要看得见的看不看得见。量的是会跑会跳的人：空三格跳得过去。`way(b, 条件)` 说出人是怎么走到那儿的，堵漏洞时用 |
| `look.py` `walk.py` `gauge.py` | 机位、出图；`-PinstanceScenes=prologue` 走的路和要用的东西在哪（`walk.py` 的 `STOPS`，挪了标记就改那里）；量 |

`tools/city` 和 `tools/structures` 只借不改。横着走：z 36 是北边的墙，37–40 便道，41–47 路，48–49 便道，50 南边的墙；y 0 是街面，山路在 y 3，堤顶在 y 7。电线杆要立在 x 是 16 的倍数的地方，电线的弧度是按这个画的。

**两截怎么接**：第一截先盖，画布那时只到 x 115（`scene.FIRST`、`b.east`），骰子和它单独一块模板时一样；再盖第二截。所以改 `road.py`、`bank.py` 不会动到 x 100 以西的一草一木，改 `layout.py`、`land.py` 里用到骰子的地方会。

**人能到哪**：走着去，崖、墙、铁皮、防野猪的网和塌下来的桥就拦住了。从车顶、棚顶往外跳的，由 `layout.rim` 立的一圈看不见的 `barrier` 拦住：崖沿往里两格、屋后、桥上、田边的网后面。改了 `layout.inside`、`road.inside` 就跑一遍 `build.py`，它会说漏在哪。

**公寓里塌掉的地板**：标记 `flat` 脚下那 3×3 格，只有一格厚，底下四格空着，再底下是平地（标记 `pit`）。剧情把它打掉。从西边过来只能从这九格上走过去；里屋窗外是自行车棚的顶，不塌也下得去、回得来。`check.fall` 查这些。

**从堤顶看安全屋**：`bank.under_sight` 说气球那条线上的东西最高能到哪，树照它长；往田里添高的东西先看一眼。

**屋里的光**：两间店、公寓的楼梯间和两户、值班室各有几格看不见的 `minecraft:light`（`layout.dusk`），当作窗外进来的天光。屋里的灯都是灭的，没有它们看不清。掉下去的那间，后门边上比别处亮一点，人自己会往那边走。

**安全屋**：`build_safehouse.py` 原样转过来，闸门朝西，别的模组的东西（呼叫台、仓库柜、送货机、折叠手术床）照它的 processor 写进去；只有院子里原版的砾石和土换成了街上的。发电机是关着的、没坏，空手就能启动。
