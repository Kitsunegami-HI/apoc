# 钟井镇样街

用同一机位对比北街的白天与黄昏，或走近面包坊、草药铺、井亭和钟楼检查立面细节。场景只用于离线美术预览，不会在游戏世界里生成。

## 先看两张图

准备 Python 3.11 或更高版本和 JDK 21，确保命令行能找到 `python`、`java` 和 `javac`。在仓库根目录跑过 `./gradlew build` 后，脚本会从 Gradle 用户目录中查找 Gson 2.10 以上的 2.x 版本。也可以用环境变量 `CLOCKWELL_GSON` 指向本地 Gson JAR。

```sh
cd tools/preview/clockwell
python -m pip install -r requirements.txt
python build.py sample row dusk
```

打开 `build/sample/row.png` 和 `build/sample/dusk.png`。两张小样都是 1110 × 716，使用仓库中的 `apoc-facility` 资源和脚本绘制的灯笼。若要对照原版灯笼，可将 `CLOCKWELL_GAME` 指向本机 Minecraft 1.21.1 客户端 JAR 后再渲染。

## 导出离线图册

在本目录安装 Node.js 依赖。以下流程用 Node.js 24 测过。

```sh
npm ci
npm run build
```

`npm run build` 调用 `python build.py all`，重建材质和场景，渲染全部 12 个机位并检查图片尺寸、页面引用和压缩包完整性。直接打开 `build/guide/index.html` 即可拖动分隔线对比昼夜，点击图片后用方向键翻页，按 Esc 退出。材质册在 `build/guide/materials.html`。分享时用 `build/Clockwell-Guide.zip`，解压后打开根目录的 `index.html`。

安装了 Chrome 还可以运行 `npm test` 检查交互和窄屏排版，运行 `npm run sheet` 生成机位总览。两张检查图分别在 `build/renders/check.png` 和 `build/renders/review.png`。

## 改一段街景

在 [town.py](src/town.py) 中找到 `line(-24, 0, 0, 4)`。前两个参数是起点的 X 和 Z，第三个参数控制朝向，第四个参数表示连续排四栋。调整后在本目录运行下面的命令。

```sh
python build.py scene
python build.py check
python build.py list
python build.py render row dusk
```

`scene` 会重建材质和场景。后续命令复用已有场景，修改建模、材质或机位后需重新运行 `scene`。`check` 检查机位、网格和材质引用。`render` 将 1680 × 1080 的正图写到 `build/guide/preview/`，每个像素采样 2 × 2 次。只改图册文字时，已有全部正图就能运行 `python build.py guide` 重新打包。街景改动影响多个视角时，用 `npm run build` 更新整套图。

| 要调整的内容 | 源文件 |
| --- | --- |
| 街屋布局、绿化和机位 | [town.py](src/town.py) 中的 `line` 和 `views`，保持 `row` 与 `dusk` 机位一致 |
| 店面、钟楼、井亭和小构件 | [model.py](src/model.py) 中的 `home`、`civic` 和 `well` |
| 40 种材质与默认灯笼 | [materials.py](src/materials.py) 和 [lamp.py](src/lamp.py) |
| 檐下反光、窗光与暮色 | [Clockwell.java](Clockwell.java)，只对钟井镇启用 |
| 图册文字、页面、交互和样式 | [guide.md](src/guide.md)、[index.cjs](src/index.cjs)、[view.js](src/view.js) 和 [book.css](src/book.css) |
| 离线包内容及校验 | [pack.py](src/pack.py) |

生成文件全部写入 `build/`。请修改源文件，避免下次构建覆盖手工调整。
