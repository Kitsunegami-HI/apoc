# 序章的街

从翻倒的货车到安全屋，280×96 格，是一整块模板 `prologue/street`。进去看：`/apoc_instance prologue`（要空着手、身边没有琴葉）。

```
uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/street/build.py                       检查，写模板；有错就不写
uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/street/build.py --look 6_street,plan   画图，不写；什么都不点就是全部机位；加 --clear 不带雾
uv run --project tools/art python -B -X utf8 apoc-instance/tools/street/gauge.py                               量街宽、天、招牌、家具，和镇上的常见范围并排
uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/street/build.py --shots                告诉游戏里的相机站在哪，再跑 :apoc-instance:runClient -PinstanceScenes=street -PinstanceWith=（序章要的八个模块），或者 -PinstanceScenes=prologue 用脚从头走到尾
```

图放在 `$STREET_SHOTS`，没设就是 `<临时目录>/apoc-prologue-street`。

| 文件 | 里面有 |
| --- | --- |
| `scene.py` | 画布：`tools/structures/wild` 的 `Wild`（树、岩壁、走不走得到），加上 `tools/city` 的词和贴一整座房子进来的 `lay`、`place` |
| `land.py` | 山路怎么弯、每一格地多高、树和草 |
| `houses.py` | 用镇上哪些房子、怎么关死；新画的三座：杂货店、面馆、公寓 |
| `layout.py` | 什么摆在哪：货车、隧道、街上的东西、天桥、草、标记，到公寓门口为止（x 116 以前） |
| `road.py` | 公寓以东的街：后巷、诊所、派出所和后院、石阶、桥、安全屋 |
| `bank.py` | 河堤、河、荒田和四周的山坡、树 |
| `check.py` | 走不走得到该到的地方，走不走得出去，掉下去出不出得来，方块完不完整。量的是会跑会跳的人：空三格跳得过去。`way(b, 条件)` 说出人是怎么走到那儿的，堵漏洞时用 |
| `look.py` `walk.py` `gauge.py` | 机位、出图；`-PinstanceScenes=prologue` 走的路和要用的东西在哪（`walk.py` 的 `STOPS`，换了地方就改那里）；量 |

`tools/city` 和 `tools/structures` 只借不改。横着走：z 36 是北边的墙，37–40 便道，41–47 路，48–49 便道，50 南边的墙；y 0 是街面，山路在 y 3。电线杆要立在 x 是 16 的倍数的地方，电线的弧度是按这个画的。

**人能到哪**：走着去，崖、墙、铁皮和塌下来的桥就拦住了。从车顶、棚顶往外跳的，由 `layout.rim` 立的一圈看不见的 `barrier` 拦住：崖沿往里两格、屋后、桥后。改了 `layout.inside` 就跑一遍 `build.py`，它会说漏在哪。

**店里的光**：两间店各有几格看不见的 `minecraft:light`（`layout.dusk`），当作窗外进来的天光。屋里的灯都是灭的，没有它们看不清货架。
