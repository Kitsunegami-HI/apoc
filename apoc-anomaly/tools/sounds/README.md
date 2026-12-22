# apoc-anomaly 的声音

`sfx.py` 用算式把每个声音算出来，不用采样，也不下载任何东西。一个声音一个函数，登记在 `SOUNDS`；循环的还登记在 `LOOPS`。

```sh
pip install -r requirements.txt
python sfx.py render             # 写到 build/anomaly_sounds/，先听一遍
python sfx.py install [名字…]    # 写进 assets/apoc_anomaly/sounds/
python sfx.py check              # 长度、电平、循环接不接得上
```

加一个声音还要写 `sounds.json`、字幕和登记，见 [docs/anomaly-content.md](../../../docs/anomaly-content.md)。
