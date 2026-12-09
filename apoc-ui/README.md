# apoc-ui

各模块界面共用的客户端组件和一套皮肤（#133，策划案“自研 Mod 架构”的 apoc-ui 段）。只放界面组件，不放玩法、不放网络包：界面怎么打开（服务端菜单、自己的网络包）、按钮按下后做什么，都由用它的 mod 决定。

用到的 mod 在自己的 `gradle.properties` 里写 `embeds=apoc-lib,apoc-ui`，构建时用 Jar-in-Jar 打进去。apoc-ui 不依赖 apoc-lib。所有组件在 `dev.apoc.ui.client`，只能在客户端用；`dev.apoc.ui.SkinSpec`（皮肤格式）是公共代码。

## 屏幕

| 类 | 用途 |
| --- | --- |
| `UiScreen` | 用组件搭的屏幕：皮肤的背景遮罩、最后画的提示框、组件之间的拖放；Esc 和物品栏键关闭；不暂停游戏。在 `init()` 里按 `width`、`height` 布局，窗口或界面尺寸变了会重新 `init()`，状态放字段里 |
| `UiMenuScreen<M>` | 服务端菜单打开的屏幕（`RegisterMenuScreensEvent` 注册）。关屏幕即关菜单，服务端关菜单屏幕也关。不画菜单的格子；要显示玩家背包的菜单仍应加上背包格，服务端才会在菜单打开期间同步背包 |
| `UiHost`、`UiLayer` | 不能继承 `UiScreen` 的屏幕实现 `UiHost`，把鼠标和按键事件先交给 `UiLayer`，最后调用 `UiLayer.render` |

```java
public class ShopScreen extends UiMenuScreen<ShopMenu> {
    protected void init() {
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 16, 400), Math.min(height - 16, 280)), title).titleReserve(70));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect body = panel.content();
        TabBar tabs = addRenderableWidget(new TabBar(body.top(UiSkin.get().metric(UiSkin.TAB_HEIGHT))));
        ScrollList<Offer> list = addRenderableWidget(new ScrollList<Offer>(body.withoutTop(19).left(180)));
        // …
    }
}
```

界面最小是 320 × 240 GUI 像素（原版选界面尺寸时保证宽不小于 320、高不小于 240），布局要在这个大小里放得下，更大时可以放宽到一个上限。

## 组件

| 类 | 做什么 |
| --- | --- |
| `Panel` | 九宫格面板、标题栏（标题过长时截断，悬停显示全文），给出 `content()`、`titleBarRect()`、`closeRect()` 用来布局；`titleReserve` 给标题栏右端留位置（余额等） |
| `UiButton` | 按钮：文字和/或图标，常态、悬停、按下、禁用四态；`disable(原因)` 置灰并在悬停时写明原因；`UiButton.close(panel, …)` 是标题栏的关闭按钮 |
| `TabBar` | 页签：每个按名字宽；放不下时宽的先缩、名字截断（悬停显示全文），最窄 28；再放不下就整行滚动（滚轮或两端箭头），选中的页签保持可见；有焦点时左右键切换 |
| `ScrollList<T>` | 可滚动的多列列表：列可以是图标、按权重分宽的文字、定宽文字或自定义；可选表头；行交替底色；行可以置灰（仍可选中，好让详情写明原因）；单击或上下键选中，双击或回车执行；滚轮和滚动条；格子文字被截断时悬停显示全文 |
| `ItemGrid` | 物品格网格，每帧从函数读物品，只显示不移动物品。`playerInventory` 是原版背包的排法（格号就是 `Inventory` 的格号）。可以当拖动来源（按住移动拖走，Shift 单击 `onQuickMove`，单击 `onClick`）、当放置目标（`acceptDrops`）；可以置灰、描边某些格、给物品提示框加行 |
| `ProgressBar` | 0–1 的进度条，新值平滑过渡；可着色、可写字、可带提示框 |
| `NumberInput` | 整数输入 `[-] 12 [+]`：打字、按钮、滚轮、方向键（Shift、PageUp/PageDown 一次 10，Home/End 到两端）；值总在范围内；`limitReason` 写明为什么最多只能这么多 |
| `CountingLabel` | 数字变化时滚动过去（涨时正色、跌时负色），变化量（+120、-40）在旁边上飘淡出；余额、库存用 |
| `TextBlock` | 详情用的多行文字：普通行自动换行，带图标的行截断（悬停全文），放不下时滚轮滚动 |
| `Rect`、`UiDraw`、`UiIcon` | 布局矩形（切边、内缩、居中）、按皮肤画图和文字（截断加 "..."）、16 × 16 图标（物品或精灵图） |

## 拖放

拖动从不移动物品：拖的是一份“图像和来源格号”（`UiDrag`），物品一直在原处，直到用它的 mod 处理放下（通常是给服务端发“对第 N 格做某事”）。所以拖丢不了东西。

- 按住来源格移动几个像素就开始拖，松开处的目标接收。按下不移动就松开：来源有 `onClick` 就执行它，否则把物品“拿起来”，下一次单击放下，右键或 Esc 放回。鼠标和触摸板都好用。
- 放置目标实现 `DropTarget`（矩形用 `DropTarget.region`），用 `UiScreen.addDropTarget` 注册。`checkDrop` 返回 `DropCheck.OK`（接收）、`DropCheck.deny(原因)`（拒绝，光标下标红并在光标旁写明原因）或 `DropCheck.IGNORE`（与它无关，不标记，下面的目标可以接）。
- 拖动中所有会接收的目标淡淡标绿，光标下的标绿或标红。目标形状不限：`isDropOver` 做命中判断，`renderDropState` 画标记。

医疗界面把药拖到部位上：

```java
for (BodyPart part : BodyPart.values()) {
    addDropTarget(DropTarget.region(() -> figure.rectOf(part),
            drag -> treatable(drag.stack(), part) ? DropCheck.OK : DropCheck.deny(reasonFor(drag.stack(), part)),
            (drag, rect) -> PacketDistributor.sendToServer(new UseOnPart(drag.slot(), part))));
}
addRenderableWidget(ItemGrid.playerInventory(x, y, minecraft.player.getInventory()).draggable(true));
```

## 皮肤

皮肤是精灵图加一份样式 json，资源包整体或部分替换。格式和精灵图的名字、大小跟 art 为 #133 出的风格样张一致，负责人挑定的风格导出后直接替换占位皮肤。

### 样式 json：`assets/apoc_ui/ui_style.json`

```json
{
  "name": "placeholder",
  "shadow": false,
  "text":    { "body": "#E6E0D2", "title": "#F0C890" },
  "lines":   { "divider": "#3A3C42" },
  "fills":   { "backdrop": "#A0101114" },
  "spacing": { "padding": 8, "row_height": 20 },
  "timing":  { "transition_ms": 450 }
}
```

- `name`：风格名，只做记录；`shadow`：文字有没有阴影。
- 其余每一项是一个分区（json 对象）。分区里的字符串是颜色（`#RRGGBB` 不透明，或 `#AARRGGBB`），数字是尺寸（0 到 10000 的整数）。代码里按 `分区.键` 读，如 `text.body`。
- 每个资源包的这个文件都算数，从包列表底部往上逐个覆盖，所以资源包可以只写要改的键。
- 不认识的分区和键会保留：mod 可以把自己的颜色和尺寸放进皮肤（如 `apoc_medical.wound_severe`），用 `UiSkin.get().colour(键, 默认值)` 读，在自己的 README 里写明。
- 写错的项跳过并在日志里报出来，其余照常读。

库用到的键（随库的 `ui_style.json` 全部写了，测试会核对）：

| 键 | 用处 |
| --- | --- |
| `text.title` | 标题、详情里的名字、数字输入的光标 |
| `text.body` | 正文、列表行、数字输入里的数字、提示框的正文 |
| `text.muted` | 次要文字、置灰的行、空列表的提示 |
| `text.header` | 列表表头、详情里的小标题 |
| `text.positive`、`text.negative` | 涨、跌；接受、拒绝的原因 |
| `text.warning` | 提醒（数字输入到顶时的限制原因） |
| `text.price`、`text.price_short` | 价格；付不起的价格（商店界面） |
| `text.limit`、`text.limit_out` | 限购剩余；已售罄（商店界面） |
| `text.button`、`text.button_hover`、`text.button_disabled` | 按钮文字的三态 |
| `text.tab`、`text.tab_selected` | 页签文字 |
| `text.tooltip_title` | 提示框（多行时）的第一行 |
| `lines.divider` | 表头下的分隔线 |
| `lines.strike` | 删除线（拿不到的东西的名字） |
| `lines.focus` | 有焦点的输入框、被描边的物品格 |
| `fills.backdrop` | 屏幕后面的遮罩 |
| `fills.slot_dim` | 置灰的物品格 |
| `fills.drop_hint`、`fills.drop_ok`、`fills.drop_denied` | 拖动时：会接收的目标、光标下接收的、光标下拒绝的 |
| `spacing.frame` | 面板边框厚度（标题栏从这里开始） |
| `spacing.padding`、`spacing.gap` | 内边距、组件间距 |
| `spacing.title_height`、`spacing.tab_height`、`spacing.row_height`、`spacing.header_height`、`spacing.button_height` | 标题栏、页签、列表行、表头、按钮的高 |
| `spacing.slot` | 物品格边长 |
| `spacing.scrollbar` | 滚动条宽 |
| `spacing.pressed_dy` | 按下的按钮文字下移多少 |
| `spacing.close_size` | 关闭按钮边长 |
| `spacing.field_height` | 输入框高 |
| `spacing.progress_height` | 进度条高 |
| `spacing.icon_gap` | 图标和文字的间距 |
| `timing.transition_ms` | 数字和进度条的过渡时长（毫秒） |
| `timing.delta_ms` | 变化量上飘淡出的时长（毫秒） |

### 精灵图：`assets/apoc_ui/textures/gui/sprites/ui/<名字>.png`

在原版 GUI 图集里，ID 是 `apoc_ui:ui/<名字>`。要拉伸的写 `<名字>.png.mcmeta`（原版的 `gui.scaling`：`nine_slice`，宽高和边框），没有 mcmeta 的按原大小画。1 像素对应 1 个 GUI 像素。

| 名字 | 大小 | 九宫格边框 | 用处 |
| --- | --- | --- | --- |
| `panel` | 32 × 32 | 8 | 面板 |
| `title` | 32 × 16 | 4 | 标题栏 |
| `close`、`close_hover`、`close_pressed` | 11 × 11 | — | 关闭按钮 |
| `button`、`button_hover`、`button_pressed`、`button_disabled` | 32 × 16 | 4 | 按钮 |
| `tab`、`tab_hover`、`tab_selected` | 32 × 15 | 4 | 页签 |
| `inset` | 16 × 16 | 4 | 面板里凹下去的区域（列表、详情） |
| `row`、`row_alt`、`row_hover`、`row_selected`、`row_disabled` | 32 × 20 | 3 | 列表行（各自画底部分隔线），交替、悬停、选中、置灰 |
| `scroll_track`、`scroller` | 6 × 16 | 2 | 滚动条的槽和滑块 |
| `slot`、`slot_hover` | 18 × 18 | — | 物品格 |
| `slot_large` | 26 × 26 | — | 突出显示一件物品的大格 |
| `progress_track`、`progress_fill` | 16 × 7 | 3、2 | 进度条的槽和填充（填充画在同一矩形上，按进度截短；着色时乘上颜色） |
| `field` | 16 × 14 | 3 | 输入框 |
| `tooltip` | 16 × 16 | 4 | apoc-ui 屏幕上的提示框背景（原版仍负责摆位置和画字，自己的背景变透明） |

占位皮肤是铁灰加铜边（取自调色板），由 `tools/PlaceholderSkin.java` 生成（在仓库根目录 `java apoc-ui/tools/PlaceholderSkin.java apoc-ui/src/main/resources/assets/apoc_ui/textures/gui/sprites/ui`）。挑定风格后连同这个工具一起换掉。

## 核对和测试

- `./gradlew :apoc-ui:test`：皮肤格式（读取、跳过坏项、逐层覆盖、随库的 json 完整）、每张精灵图都在且 mcmeta 原版能读、宽高和图一致、两种语言的键齐全，以及滚动、数字输入、过渡、页签宽度、矩形和拖放规则的逻辑。
- `./gradlew :apoc-ui:runGameTestServer`：库在专用服务器上能单独加载（不碰客户端类），jar 里的皮肤完整。
- `./gradlew :apoc-ui:runClient -PuiScenes`：在标题画面打开组件样板（一个商店、一个拖放测试，数据是编的，不进 jar），按英文和中文、854 × 480、960 × 720、1280 × 720、1920 × 1080 四种窗口、窗口允许的每个界面尺寸（1–4）各拍一张，再拍几张特定状态（禁用按钮的原因、接受的放置、拿起的物品、拖进回收栏、物品提示框），存到 `apoc-ui/run/screenshots/apoc-ui-<场景>-<语言>-<宽>x<高>-s<尺寸>.png` 后退出。和画面环境无关（纯 2D，不受光影影响）。
