# 分享封面字体

- 文件：`NotoSansSC-Regular.otf`（子集）、`OFL.txt`
- 来源：Noto Sans CJK SC Regular（上游 `https://github.com/notofonts/noto-cjk/blob/main/Sans/OTF/SimplifiedChinese/NotoSansCJKsc-Regular.otf`）
- 上游版权：`© 2014-2021 Adobe (http://www.adobe.com/).`（字体 name 表元数据）
- 许可：SIL Open Font License 1.1（见 `OFL.txt`），上游未声明 Reserved Font Name（OFL 条件 3 无附加限制）；随包保留许可文本满足 OFL 条件 2。
- 用途：后端 `ShareCoverImageRenderer` 以 Java2D headless 绘制分享封面（SHR-01/SHR-02），不依赖运行环境字体。
- 子集化：仅保留 ASCII / Latin-1、常用标点（`U+2000–206F`）、CJK 符号与标点（`U+3000–303F`）、CJK 统一表意文字（`U+4E00–9FFF`）与全角字符（`U+FF00–FFEF`），命令：

```bash
pyftsubset NotoSansCJKsc-Regular.otf \
  --unicodes="U+0020-007E,U+00A0-00FF,U+2000-206F,U+3000-303F,U+4E00-9FFF,U+FF00-FFEF" \
  --output-file=NotoSansSC-Regular.otf --layout-features='' --no-hinting --desubroutinize
```
