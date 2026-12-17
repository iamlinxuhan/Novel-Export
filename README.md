# 小说阅读 / Novel-Export

一个深色多来源本地小说阅读器。读取本机已下载的章节，直接阅读；支持书旗、番茄、七猫（本地解密）。

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

## 功能

- **书架**：三列封面网格，番茄风格；底部 `书架 / 历史 / 我的` 三栏
- **来源筛选**：全部 / 书旗 / 番茄 / 七猫 / TXT
- **阅读器**：底部「设置」面板 —— 字号 A-/A+、字体（默认/衬线/等宽）、行距（紧凑/标准/宽松/加宽）、背景图、护眼、翻页方式（上下滚动/左右/覆盖/仿真，仿真支持右往左、右上往左下、右下往左上，背景随页卷曲；滚动滑到底自动衔接下一章、顶部自动衔接上一章）
- **导出**：阅读器顶栏「导出」，或长按书架书籍导出到 `/sdcard/Novel/<书名> - <作者>.txt`
- **TXT 导入**：系统文件选择器选 TXT，自动按「第X章」切分章节
- **历史**：记录每本书读到的章节和时间
- **封面**：书旗/番茄的封面走网络下载缓存，其它生成占位封面

## 各来源现状

| 来源 | 状态 | 说明 |
|---|---|---|
| 书旗 `com.shuqi.controller` | ✅ 可读可导出 | `.sqc` = UTF-8 逐字节 XOR；不同账号目录密钥可能不同（0x37 / 0x39），按目录自动探测 |
| 番茄 `com.dragon.read` | ✅ 可读 | 本地章节 `content` 为 AES-CBC 密文：key 来自 `files/mmkv/prefix_public_crypt_key_kv_<uid>`（`key_<版本>=32位hex`），IV = 密文前 16 字节，解密后 gzip，再解析 XHTML 的 `<blk>` 段落 |
| 七猫 `com.kmxs.reader` | ✅ 可读可导出 | 本地章节文件 Base64 解码后为 `[16字节 IV][密文]`，AES-128-CBC/PKCS5Padding，key `242ccb8230d709e1`；目录从 `km-book-db` 的 `chapters` 表读取 |
| TXT 导入 | ✅ 可读 | 自动识别 UTF-8 / GB18030 |

## 配置更新

根目录 `config.json` 可更新七猫解密 key（`qimao_key`）和番茄缺失 key 兜底（`fanqie_keys`）。App 扫描时最多每 6 小时尝试从仓库 raw 地址拉取一次，失败自动用本地缓存/内置默认值。

## 构建

不依赖 Gradle，Termux 手工工具链：

```bash
pkg install openjdk-21 aapt d8 apksigner
# 需要 android.jar（API 28），默认 /data/local/tmp/apkbuild/sdk/android-9/android.jar
./build.sh
# 产物：build/小说阅读.apk
```

## 使用

1. 安装 `小说阅读.apk`
2. 首次启动会请求 root（KernelSU 授权）。书旗/番茄需要 root 读取各自私有目录
3. 点「重新扫描」同步已下载的章节；或从「我的 → 导入 TXT」导入本地 TXT
4. 点书名进入阅读；顶栏 A-/A+ 调字号；底栏切换翻页模式、目录

## 目录结构

```
AndroidManifest.xml
build.sh
res/mipmap-xxxhdpi/
src/com/novel/reader/
  MainActivity.java   书架 / 历史 / 我的
  ReaderActivity.java 阅读器
  PageView.java       分页 + 翻页动画
  Store.java          三来源扫描 / 解密 / 封面 / 进度
  Book.java           模型
tools/
  make_icon.py        纯 Python 生成图标
```

## 说明

- 仅处理本机已下载、你有权访问的内容，用于个人备份与离线阅读
- 七猫、番茄、书旗的本地数据属于各自应用，解密实现仅用于个人离线阅读兼容

## License

[MIT](LICENSE)
