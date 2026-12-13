# 固定武器音效

适配 apoc PR #374。全部声音为原创程序合成，无需下载采样。游戏和 Gradle 构建均无需 Python。制作时可使用独立的 Python 3.14 环境，从仓库根目录运行下列命令。

```sh
python -m pip install -r apoc-facility/tools/fire_sounds/requirements.txt
python apoc-facility/tools/fire_sounds/sfx.py check
python apoc-facility/tools/fire_sounds/extra.py check
```

| 脚本 | 管理的声音 | 试听文件 |
| --- | --- | --- |
| `sfx.py` | 重机枪、防空炮开火各 5 条 | `preview.wav` |
| `extra.py` | 空扣、过热各 3 条，榴弹发射器 5 条，迫击炮、无后坐力炮各 4 条 | `extra-preview.wav` |

将上述命令的最后一个参数换为相应操作。所有输出均在 `apoc-facility/build/fire_sounds/` 下。

- `check` 检查仓库中的音频、事件映射、字幕键、重复样本和尾音。重机枪、防空炮和榴弹发射器各执行 60 轮连发检查。过热样本会与最后一发炮声叠加检查。
- `preview` 使用仓库中的 OGG 生成试听。新增试听依次为空扣、过热、榴弹单发和连发、迫击炮、无后坐力炮。
- `render` 按固定随机种子重新合成到输出目录下的 `sounds/`，检查并生成试听。过热的两条对齐分轨保存在 `stems/`，同编号的 `lock` 和 `vent` 从零点同时播放即可。游戏内使用预混版本，每次过热只触发一次事件。
- `install` 在 `render` 基础上，检查通过后用新 OGG 覆盖该脚本管理的资源文件。不会修改 sounds.json。

模拟基于每秒 20 tick、默认触发间隔和 0.95–1.05 倍开火音高。检查采用单位增益，不包含游戏内距离衰减、分类音量和其他环境声。OGG 容器序列号可能变化，比较合成结果时请比较解码波形。
