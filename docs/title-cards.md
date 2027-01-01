# 字幕卡：片头的致谢、演员表，片尾的标题

屏幕上出一张字：谁做的、谁演的、叫什么。像电影片头那样，玩着玩着边上浮出一张，过几秒散掉。**不碰玩家的任何操作**，只是画面。由 apoc-fx 画，谁都能用。

**要改名字、改词，只动一个文件**：序章的在 [`prologue.json`](../apoc-instance/src/main/resources/assets/apoc_instance/apoc_fx/titles/prologue.json)，片尾的在 [`homecoming.json`](../apoc-ark/src/main/resources/assets/apoc_ark/apoc_fx/titles/homecoming.json)。写完跑一遍 `uv run tools/titles/title_font.py`（把新用到的字放进字体），游戏里按 F3+T 就是新的。

## 写法

`assets/<命名空间>/apoc_fx/titles/<文件>.json`，一个文件里好几张，每张一个名字；用的时候写 `<命名空间>:<文件>/<名字>`，如 `apoc_instance:prologue/director`。

```json
{
  "director": {"at": [0.07, 0.6], "align": "left", "lines": [
    {"role": "导演"},
    {"latin": "Directed by"},
    {"name": "某某某"}
  ]},
  "cast_kotoba": {"at": [0.93, 0.42], "align": "right", "vertical": true, "lines": [
    {"name": "琴葉　{饰}　琴葉"}
  ]}
}
```

| 字段 | 写什么 |
| --- | --- |
| `at` | 在屏幕哪里，`[横, 竖]`，都是 0 到 1：横的是靠 `align` 的那一边，竖的是整张的正中 |
| `align` | `left`、`right`、`center`。靠边的那一侧有一根细竖线 |
| `vertical` | `true` 就竖排，从右往左一列一列；字大两成。拉丁字母躺着写 |
| `seconds` | 出齐以后留几秒，默认 4.5。整张还要加上浮出来和散掉的两三秒 |
| `over` | `true` 就盖在所有东西上面、马上出，黑屏上也看得见，片头片尾的大字用。不写是 HUD 的一部分，见下 |
| `lines` | 一行一行，从上到下，一行写一样：下面几种挑一种 |

| 一行 | 是什么 |
| --- | --- |
| `role` | 职务，小字，拉得开 |
| `latin` | 职务的英文，更小 |
| `name` | 名字，大字。好几个人就写好几行 |
| `note` | 名字底下的一句小注 |
| `display` | 最大的字，标题用 |
| `rule` | 一根横线，写长度（占屏幕高的几成），如 `0.3` |
| `image` | 一张图，写贴图路径；`height` 是多高，默认 `0.1` |

字的那几种可以加 `scale` 放大缩小；`{花括号}` 里的字小一半，演员表的“饰”就是这么写的。全角空格是半个多字宽的空。

**放哪里**：别挡准星、快捷栏、底下的提示和台词。左上是身体小人，左边三成高的地方是小队的交战规则，左下是聊天，右下是枪，右上弹进度。空着的是右边两成到七成、左边五成到七成，还有小人右边（横两成、竖一成到四成五）。竖排的长，放右边或者小人右边。

## 怎么放出来

- 剧情里：`{"type": "apoc_instance:credit", "card": "apoc_instance:prologue/director"}`，副本里的人都看得到，见[副本内容](instance-content.md)。**写在一步的最前面**：一步提前走完，后面没轮到的事就不做了。
- 命令：`/apoc_fx title <谁> <编号>`，权限 2。
- 代码：服务端 `ScreenFx.title(玩家, 编号)`；自己画的界面用 `Titles.draw`，时间自己定。

HUD 上的卡**一张一张来**，上一张散了才出下一张，所以连着放两张也行。开着背包、伤情界面的时候，黑屏、运镜的时候，时间停着，回来接着走；按 F1 藏起 HUD 就看不见。转头的时候卡会慢半拍跟上来，像浮在眼前。

## 字体

思源宋体（Noto Serif SC，SIL OFL 1.1），裁到只剩用得到的字，改了名，许可证在字体旁边。按屏幕的真实像素现画，多大的界面缩放都是清楚的。英文、假名和常用标点总是有的，汉字只有写进过卡里的：少了字，那个字空着，日志里说是哪个，`TitleCardTest` 也会报。
