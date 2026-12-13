# ShuqiExport · 书旗导出

读取书旗小说（`com.shuqi.controller`）已离线下载的章节，解密导出为 txt，并内置阅读器直接阅读。

> 只处理你本机已经下载、你有权访问的内容，用于个人备份与离线阅读。请勿用于传播受版权保护的作品。

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

## 功能

- 扫描 `files/chapter/<账号ID>/<书籍ID>/<章节ID>.sqc`
- 自动探测每个账号目录的异或密钥（实测主账号 `0x37`、副账号 `0x39`）
- 同一本书在多个账号下都有分片时，优先用章节最多的账号，其余账号只补缺失章节
- 内置阅读器：上一章 / 目录 / 下一章，记住阅读进度
- 每本书右侧「导出」按钮，输出到 `/sdcard/Novel/<书名> - <作者>.txt`
- 书籍信息（书名、作者、连载状态、字数、章节数、阅读量、更新时间、简介）来自 `databases/ishuqi_unen.db`

## 输出格式

```
书籍信息

书名：重生后，白月光为我疯魔
作者：夜影恋姬
连载状态：已完结
字数：166.91 万字
章节数：342 章
书籍 ID：9080207
最后更新时间：2025-02-26 08:51

————————————————————————————————

第1章 这就重生了？

正文段落……

——全文完——
```

## 原理

- `.sqc` = UTF-8 正文逐字节 XOR 密钥，`<br/>` 为段落分隔
- 不同账号目录的密钥可能不同：对目录内首个文件的前 2KB 遍历 256 个候选密钥，用「高频汉字命中 + 乱码惩罚」打分选最优，结果按目录缓存
- 章节标题与书籍元数据来自 SQLite 数据库 `ishuqi_unen.db`（`book_info`、`book_catalog_*`）

## 构建

不依赖 Gradle，用 Termux 手工工具链即可编译：

```bash
pkg install openjdk-21 aapt d8 apksigner
# 另需一份 android.jar（API 28），默认路径 /data/local/tmp/apkbuild/sdk/android-9/android.jar
cd apk && ./build.sh
# 产物：build/shuqi-export.apk
```

可用环境变量覆盖 `android.jar` 路径：

```bash
ANDROID_JAR=/path/to/android.jar ./build.sh
```

构建流程：`aapt package` → `javac` → `d8` → 写入 `classes.dex` → `zipalign` → `apksigner sign`。
`debug.keystore` 首次构建生成后保留，重装不会因签名不一致失败。

## 安装与使用

```bash
pm install -r build/shuqi-export.apk
```

1. 打开「书旗导出」，首次启动会请求 root（KernelSU 弹窗，允许并记住）
2. 授权后自动把书旗的章节目录和数据库复制到应用私有缓存
3. 点书名阅读，点「导出」写 txt 到 `/sdcard/Novel/`（不存在自动创建）
4. 换账号或新下载后点「重新扫描」

> KernelSU 的超级用户列表只显示**发起过 su 请求**的应用，新装的 app 在第一次启动前不会出现在列表里。

## 目录结构

```
apk/
├── AndroidManifest.xml
├── build.sh                 # 构建脚本
├── src/com/shuqi/exporter/
│   ├── MainActivity.java    # 扫描 / 合并 / 导出 / 列表
│   └── ReaderActivity.java  # 阅读器
├── res/mipmap-xxxhdpi/      # 图标（构建时生成）
└── tools/
    ├── make_icon.py         # 纯 Python 生成 PNG 图标
    └── TextTest.java        # 桌面 JVM 测试导出格式
```

## License

[MIT](LICENSE)
