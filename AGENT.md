# AGENT.md — 小说阅读 / Novel-Export 开发交接

给接手继续开发的人 / AI Agent 的说明。先读这一页，再动代码。

## 1. 项目是什么

- **App**：`小说阅读`，包名 `com.novel.reader`，纯 Java 8，**无 Gradle**，单模块 Android 应用。
- **定位**：本地离线小说阅读器。读取本机「书旗 / 番茄 / 七猫」App 已下载的章节并解密显示，支持 TXT 导入、阅读进度、导出 TXT / EPUB、自定义背景、翻页动画。
- **仓库**：https://github.com/iamlinxuhan/Novel-Export （MIT）
- **许可证**：MIT（保留 `LICENSE`）
- **当前版本**：`AndroidManifest.xml` 为准（写此文档时 2.0.16 / versionCode 18）。
  - 历史发布 `v2.0.14` / `v2.0.15` 的 APK 内 `versionName` 实际是 2.0.13（当时 manifest 未同步），以 manifest/代码为准，后续发版重新对齐即可。

## 2. 仓库结构

```
AndroidManifest.xml          包名/版本/权限/两个 Activity
build.sh                     无 Gradle 构建脚本（aapt + javac + d8 + zipalign + apksigner）
debug.keystore               本地签名密钥（密码 android，alias debug；已 .gitignore，不在仓库内）—— 保留同一个，更新安装才不会签名冲突
res/mipmap-xxxhdpi/          由 tools/make_icon.py 生成的图标
tools/make_icon.py           纯 Python 生成图标
src/com/novel/reader/
  Book.java                  书籍/章节模型
  Store.java                 扫描、解密、目录合并、封面、导出、进度（最核心，约 1300 行）
  MainActivity.java          书架 / 历史 / 我的（设置）
  ReaderActivity.java        阅读器、设置面板、目录、主题、导出
  PageView.java              分页/滚动、翻页模式（左右、覆盖、仿真）
build/                       构建产物（小说阅读.apk）
README.md                    面向用户的说明
AGENT.md                     本文件
```

手机开发时的目录约定：`分析 书旗/Novel/` 是构建工作区，`分析 书旗/shuqi-export/` 是 git 仓库（内容与 Novel-Export 同步后提交）。**在电脑上开发直接 clone 仓库即可**，把 `Novel-Export/` 当作仓库根。

## 3. 构建

### 3.1 依赖

- JDK 21（`javac -source 8 -target 8`）
- Android SDK：`platforms/android-28/android.jar`（API 28；minSdk 21，targetSdk 28）
- build-tools：`aapt`、`d8`、`zipalign`、`apksigner`
- python3（生成图标、往 APK 塞 classes.dex）

### 3.2 在电脑上构建

`build.sh` 默认用 Termux 路径，改成你的环境即可，或直接设 `ANDROID_JAR`：

```bash
# 需要把 aapt / d8 / zipalign / apksigner 加进 PATH（build-tools/<ver>/ 下的可执行文件）
export ANDROID_JAR=$ANDROID_HOME/platforms/android-28/android.jar
export PATH=$ANDROID_HOME/build-tools/34.0.0:$PATH
./build.sh
# 产物：build/小说阅读.apk
```

注意：

- Termux 上工具不在标准 SDK 目录，`aapt` 来自 Termux 包，`d8` 是 `d8` 命令，`apksigner` 同样；PC 上 build-tools 里的 `d8` 可能叫 `d8`、`aapt` 叫 `aapt`（或 `aapt2`，需 aapt1 的 `aapt package` 语法）。
- `build.sh` 里 `JAR` 默认 `/data/local/tmp/apkbuild/sdk/android-9/android.jar`（手机上的 API 28 jar），用 `ANDROID_JAR` 覆盖。
- 打包步骤：`aapt package` 生成未签名 APK → `javac` → `d8 --min-api 21` → python zipfile 把 `classes.dex` 塞进 APK → `zipalign` → `apksigner`。
- 构建时会先执行 `python3 tools/make_icon.py` 重画图标。
- `RenderEffect`（API 31 磨砂模糊）android.jar 28 里没有，代码里用**反射**调用，不要直接引用。

### 3.3 签名

`debug.keystore` 已入库（`storepass=android`、`keypass=android`、alias `debug`）。**换 key 会导致老用户不能覆盖安装。** 要发布正式 key 时，单独管理并同步更新构建脚本，不要在仓库里放真实发布私钥。

## 4. 数据来源与格式

所有扫描/解密都在 `Store.java`。App 需要 **root（KernelSU / Magisk）**，用 `su -c <shell>` 读取其他 App 私有目录；`Store.su()` 用 `ProcessBuilder("su","-c",cmd)`，**20 秒超时**（超时 destroy 返回空串，避免永远卡「扫描中」）。

### 4.1 书旗 `com.shuqi.controller` ✅

- 数据库：`/data/data/com.shuqi.controller/databases/ishuqi_unen.db`
  - `book_info`：书名/作者等，含 `book_cover_img_url`（封面，http 升级 https）
  - `book_catalog_*`：目录（章节标题）
  - `download_info`：已下载章节
- 章节文件：`/data/data/com.shuqi.controller/files/chapter/<uid>/<bookId>/<chapterId>.sqc`
- 加密：**UTF-8 逐字节 XOR**。不同账号目录密钥可能不同：主账号 **0x37**，另一个 **0x39**。`bestKey()` 用常见汉字打分自动探测每个目录；同一本书多账号都有时优先章节多的账号。
- 封面：来自 DB 的 `book_cover_img_url`，http→https。
- 已实现：扫描、解密、阅读、TXT/EPUB 导出。

### 4.2 番茄 `com.dragon.read` ✅

- 章节缓存：`/data/data/com.dragon.read/files/<uid>/prefix_public_<bookId>/<无扩展名文件>`（每章一个 JSON；有的账号目录是 `files/0/...`）
  - 内容 JSON 字段：`book_id`、`book_name`、`chapter_id`、`name`、`content`（base64）、`key_version`、`content_type`、`compress_status`。
  - 也混有非章节文件：`prefix_catalog_*`、Java 序列化目录（`\xac\xed\x00\x05` 开头）等 —— **必须过滤**：要求 JSON 同时有 `content`、`chapter_id` 且 content 非空，否则会报「缺少番茄密钥 key_0」。
- 密钥：`/data/data/com.dragon.read/files/mmkv/prefix_public_crypt_key_kv_<uid>`，格式 `key_<版本>! <32位hex>`（也可能有 `_0`）。`parseFanqieKeys()` 用 `key_([0-9]{3,})` 解析。
- 解密：`content` base64 → **AES-CBC**，key = 版本对应 hex，**IV = 密文前 16 字节** → gzip 解压 → XHTML → 取 `<h1>` 后的 `<blk>` 段落拼正文；数字 HTML 实体（`&#34;` 等）要解码（`decodeEntities`）。
- 完整目录：`/data/data/com.dragon.read/files/*/prefix_public_item_cache/*.0`
  - 书信息（JSON 对象，含 `book_id`、`book_name`、`author`、`thumb_url` 等）→ 书名/作者/封面 URL。
  - 某本书的**完整目录**是 `item_cache` 里的一个 JSON **数组**（每项 `item_id` + `title`，数组内顺序即目录顺序，可能含 `volume_name`）。`findCatalog()` 通过已下载章节的 `chapter_id` 在 item_cache 数组里匹配。
  - 番茄目录合并逻辑：以完整目录为骨架，有本地文件的章 `file != null`，没下载的 `file == null`，目录显示 `（未下载）` 灰色、点不了；保存的进度落在未下载章时自动跳到最近已下载章（`nearestDownloaded`）。
  - 番茄封面很多是 `.heic`，`BitmapFactory` 解不了 → `MainActivity.decodeCover()` 回退 `ImageDecoder`（反射，API 28+）。
  - 元数据缺失的旧书：`fanqieWebCover()` 抓 `https://fanqienovel.com/page/<书号>` 提封面 URL（新书该页面 404，靠 item_cache）。
- **同步（重要，踩过坑）**：
  - 章节：每次扫描 `su` 跑 `cp -rn` 整目录合并（只补缺失，不覆盖；以前逐文件 `[ -e ] || cp` 很慢）。
  - `item_cache`：**每次扫描都要增量同步**（`cp -rn`）。以前写成「缓存为空才拷一次」，导致新下载的书拿不到书名/封面。
  - 扫描流程：`scanFast()`（无 su，先读本地缓存秒开书架）→ `scan()`（su 增量同步）串行执行，见 `MainActivity.scan()`。
  - 章节目录缓存：`.ch_<dirName>_<fileCount>.tsv`（在 `cache/fanqie/user/` 下），文件数变化自动失效；二次打开毫秒级。
  - 线程/锁：`ensureFanqieChapters(Book)` 用 **Book 对象锁**（不要用 Store 类锁！）；`showChapter` / `showToc` 在章节为空时**不能**在 UI 线程解析，否则 ANR。已改成后台解析 + `ui.post` 回调。
  - 扫描时**不能清空书架**：`Store.doScan()` 先写临时 list，扫完再整体替换 `BOOKS`。

### 4.3 七猫 `com.kmxs.reader` ✅ 可读可导出

- 数据库：`/data/data/com.kmxs.reader/databases/km-book-db`（SQLite；WAL 文件 `km-book-db-wal` 要一起拷）。`scanQimao()` 读 `books` 表拿书名/作者/封面/完结状态，读 `chapters` 表（`chapter_id`、`chapter_name`，跳过 `COVER`、按 `chapter_sort` 排序）拿到完整目录，本地没有文件的章节 `file == null`（目录灰色显示「未下载」）。
- 章节文件：`/sdcard/Android/data/com.kmxs.reader/files/KmxsReader/books/<bookId>/<chapterId>.txt`（外部 App 目录）；每次扫描 `su` 用 `cp -rn` 增量同步到 `cache/qimao/books/<bookId>/`。外部文件按完整目录全部下载时数量与 DB 章节数一致（也是「章节数」正确性的依据）。
- 解密算法：整文件是 Base64 文本 → Base64 解码得到 `[16 字节 IV（ASCII 数字字符串，如 9584525257892839）][AES 密文]` → **AES-128-CBC/PKCS5Padding**，key = `"242ccb8230d709e1"`（16 字节 ASCII），IV = 前 16 字节，解密结果就是 UTF-8 正文（末尾 PKCS5 padding 自动去除）。
  - 算法来源（8.12/8.13.5 一致）：`com.qimao.qmreader.chaptermanager.*` → `r74.e / ckd.e` 调用 `AESUtil` 路径上的 `Security.decryptV2/decrypt`（native `libcommon-encryption.so`）→ native `AKeyGenerator` 解密 assets 里的 `read_btn_buy_sale.png` 尾部并由 `AKeyGenerator::init` 拼接出字符串键 `242ccb8230d709e1` → 调 Java `com.km.encryption.aes.AESManager.decrypt(byte[], String)`，即上面的 AES/CBC/PKCS5Padding。新版本若改算法优先看 `com/km/encryption/*` 与 `libcommon-encryption.so`。
- 相关类（dex）：`com.qimao.qmreader.*`、`mu4`（文件路径）、`r74`/`ckd`/`oi7`（解析文件生成）、`libcommon-encryption.so`。逆向环境：MT Manager MCP（`http://192.168.1.3:8787/mcp`），APK 在 `/storage/emulated/0/MT2/mcp/`。

### 4.4 TXT 导入 ✅

- `importTxt()`：系统文件选择器（SAF）选 TXT → 复制到 `cache/txt/` → 按「第X章」等标题切章（`CHAP` 正则）→ 编码自动识别 UTF-8 / GB18030。
- 书架里来源为 TXT，点右上角 `＋` 导入。

### 4.5 远程配置（key 兜底）

- 仓库根目录 `config.json`：`{"qimao_key":"...","fanqie_keys":{"<版本>":"<32位hex>"}}`，App 通过 `https://raw.githubusercontent.com/iamlinxuhan/Novel-Export/main/config.json` 拉取。
- `Store.loadRemoteConfig(ctx, sync)`：每次扫描先读本地缓存 `cache/config/config.json`（离线可用）；`scan()` 同步扫描时若距上次尝试超过 6 小时才联网（连接/读取各 3s），失败静默回退内置默认 key。番茄本地 mmkv 密钥优先，远程 `fanqie_keys` 仅作缺失兜底；七猫远程 `qimao_key` 覆盖内置值（须 16 字符）。
- 这只能解决官方 App 更新导致 key 失效时免发版更新，不能保密（仓库公开）。

## 5. 界面与设置

- 底部三栏：`书架 / 历史 / 我的`（「我的」= 设置页：导入 TXT、默认导出格式、设置阅读背景图、恢复默认背景、重新扫描、信息面板显示版本/root 状态/各来源本数）。
- 书架：3 列封面网格（`GridView`，`BookAdapter`，`LruCache` 封面缓存，`inSampleSize` 降采样）；来源筛选 chip 只在书架页显示（全部/书旗/番茄/七猫/TXT）。
- 长按书架书 → 导出 TXT/EPUB 弹窗；默认导出格式在设置里预选（`app` prefs `exportFmt`：0 询问 / 1 TXT / 2 EPUB）。
- 阅读器 `ReaderActivity`：
  - 翻页模式：上下一体滚动（`mode 0`，滑到底自动衔接下一章，滚到顶部附近自动向前插入上一章并保持画面位置不跳，连续无缝）、左右（`mode 1`）、覆盖（`mode 2`，新页覆盖旧页，页面背景随文字一起移动；左右/上下背景不动）、仿真（`mode 3`），`PageView` 实现。顶栏 A-/A+、导出；底栏 上一章/目录/下一章/设置。
  - 仿真翻页：完整移植经典开源 `SimulationPageAnim`（与番茄录屏抽帧/字节 `ep7.b` 一致）：页面快照 `simCur/simNext` 用 RGB_565 渲染**整页（背景+文字）**；`simCalcCornerXY` 按按下象限选角、`simSetDirection` 按方向校正、`simSetTouchPoint` 还原番茄的折点吸附（中间 1/3 吸到屏幕底部，靠上中段 NEXT 吸到顶部）；`simCalcPoints` 用二次贝塞尔控制点/顶点/交点并做越界修正；绘制顺序 `当前页(XOR path0) -> 目标页(path0∩path1)+背面阴影 -> 翻起页投影 -> 背面镜像(page0∩翻转路径) + 阴影`；松手用 400ms Linear 动画沿 `Scroller` 同款 dx/dy 目标扫完/回弹，结束后才切换页面。来源：GitHub `newbiechen1024/NovelReader` 的 `SimulationPageAnim.java`（番茄 APK 中为 `ep7.b`/`ep7.e`/`lo7.s`）。

  - 章节标题在正文中加粗显示（滚动模式的 TextView 与分页模式的 StaticLayout 均用 `StyleSpan(BOLD)`）。
  - 点击正文不会隐藏顶栏/底栏（已移除旧的点击切换栏显示逻辑）；仅打开目录/设置浮层时临时隐藏，关闭后恢复。
  - 阅读页沉浸全屏：`ReaderActivity.applyFullscreen()` 隐藏系统底部导航栏（API 30+ 反射 `WindowInsetsController.hide(navigationBars)` + 划出临时显示，旧系统用 `SYSTEM_UI_FLAG_IMMERSIVE_STICKY`/`LAYOUT_HIDE_NAVIGATION`），`onWindowFocusChanged/onResume` 重新应用；状态栏保持显示（与番茄阅读页一致）。
  - 设置面板：20% 透明磨砂（`RenderEffect` 反射模糊，API 31+）；顶部/底部透明度滑块（0–100，`topTrans` / `bottomTrans`）、字号 12–36、行距 1.00–2.60、字体（默认/衬线/等宽）、主题（深色/纸色/护眼/图片）、背景图、护眼开关、翻页方式。
  - 目录/设置浮层打开时隐藏顶栏底栏（关闭恢复，`barsVisible`），面板 35% 透明。目录未下载章灰色 + `（未下载）`。
  - 阅读进度存 `history` SharedPreferences（`<bookId>` → `chapter:page:scroll:time`，兼容旧 `chapter:page:time`），`Store.saveProgress/loadProgress/lastRead`。分页模式恢复上次页码，滚动模式恢复章节内精确滚动偏移（`ReaderActivity.currentScrollPosition()`），重新打开定位到上次那一屏。
  - 页眉/背景图：`read` SharedPreferences：`bg`、`theme`、`font`、`lineMult`、`fontFamily`、`mode`、`eye`、`topTrans`、`bottomTrans`。
- 导出：
  - TXT：`/sdcard/Novel/<书名> - <作者>.txt`，含书籍信息头、32 个 `—` 分隔线、章节标题、`——全文完——`（对齐用户提供的参考格式）。
  - EPUB：`Store.exportEpub()`，EPUB2；`mimetype` 必须第一个且 STORED；`META-INF/container.xml`、`OEBPS/content.opf`、`toc.ncx`、`OEBPS/text/chX.xhtml`。
  - 文件名会做非法字符清理（`esc` / `clean`）。

## 6. 已知问题 / TODO

优先级从高到低：

1. 番茄「番外」：目前只认 `item_cache` 里的目录数组；若缓存的目录没有番外（例：某书目录最后是 第962章 大结局），就显示不出来。让用户在番茄里打开该书目录页刷新缓存后再扫描即可；长期可考虑在线拉目录（注意合规/签名）。
2. 番茄未下载章节只能灰色显示，无法在线获取（没做网络取正文）。
3. 扫描性能：`scanFanqie` 每次解析全部 `item_cache`（~200 个 JSON，约 7MB）拿元数据，可做持久化 meta 缓存加速；`scanShuqi` 每次解析书旗 DB 的 catalog；七猫每次 `cp -rn` 同步外部章节目录。
4. 书旗多账号：密钥探测基于常见字频率，极端情况可能误判；同书多账号已按章节数优先。
5. 封面：`item_cache` 里的 `thumb_url` 是带 `x-expires` 的签名地址，过期后需重新从番茄 App 缓存拿；我们下载后缓存到 `cache/covers/` 所以本地永久有效。新书网页 `fanqienovel.com/page/<id>` 会 404，只能靠 item_cache。
6. 版本号漂移：发版前确认 manifest 的 `versionCode/versionName` 与 tag 一致（历史 v2.0.14/15 有偏差）。
7. 测试时若用 `am start` 直接起 `ReaderActivity`，它是 `exported=false`；临时改 true 测完记得改回。
8. 其他：`RenderEffect` 需 API 31+；旧设备仅无模糊；Android 5–6 没做兼容测试。
9. 书架网格 `BookAdapter` 章节数：番茄取 item_cache 的 `serial_count`（缺失才回退本地文件数），TOC 以完整目录数为准，避免把 `prefix_catalog_*` 等非章节文件算进去；网格条目标题固定占 2 行（`t1.setLines(2)`），防止不同条目高度不一导致 GridView 行高按较短条目计算、下一行封面盖住「书旗 · N 章」。
10. 番茄章节目录缓存已是 `.ch2_<dir>_<fileCount>_<serialCount>.tsv`，并用 `serialCount` 校验大小；`findCatalog` 优先取含 `title` 的完整目录数组（区分 `catalog_title` 概要数组）。

## 7. 调试方法

```bash
# 安装/覆盖
adb install -r build/小说阅读.apk
# 启动
adb shell am force-stop com.novel.reader
adb shell am start -n com.novel.reader/.MainActivity
# 看崩溃/ANR
adb logcat -d | grep -E 'FATAL EXCEPTION|ANR in com.novel.reader' -A20
# 看当前版本
adb shell dumpsys package com.novel.reader | grep -E 'versionName|lastUpdateTime'
```

手机上（Termux，root）常用：

- 截图：`screencap -p /data/local/tmp/x.png`，再用图片查看。
- 直接起阅读页（临时把 manifest 的 `ReaderActivity` 设 `exported="true"`）：
  `am start -n com.novel.reader/.ReaderActivity --es book fanqie_<书号>`
  （`ReaderActivity` 从 `Store.BY_ID` 找书，找不到会 `Store.scanFast` 兜底，所以先启动 MainActivity 等书架出来再起它。）
- 看缓存：`/data/data/com.novel.reader/cache/`
  - `covers/` 封面；`fanqie/user/prefix_public_<id>/` 番茄章节；`fanqie/item_cache/` 元数据+目录；`fanqie/user/.ch_*.tsv` 章节缓存；`shuqi/chapter/`、`shuqi/shuqi.db`；`qimao/km-book-db`。
- 书旗/番茄/七猫的源目录见 §4。

## 8. 发版流程

1. 改 `AndroidManifest.xml`：`versionCode +1`、`versionName` 更新（如 `2.0.16`）。
2. `./build.sh`，确认 `build/小说阅读.apk` 生成且 `apksigner verify` 通过。
3. 在真机验证至少：书架显示、番茄打开/目录、书旗打开、导出。
4. 提交（中文提交信息即可），`git push`。
5. 打 tag 并建 GitHub Release，上传 APK：
   ```bash
   git tag -f -a v2.0.16 -m v2.0.16 && git push -f origin v2.0.16
   gh release create v2.0.16 build/小说阅读.apk --title "小说阅读 v2.0.16" --notes "..."
   ```

   （GitHub 网络在手机上不稳定，push/上传失败就重试；也可以用 API 上传到已有 release。）
6. 不改 `debug.keystore`；用户用同一签名覆盖安装。

## 9. 给 Agent 的约定

- 用户说中文；回复简洁、直接、先讲原因再讲改了什么。用户经常在真机上边用边报问题（截图/书号），要能根据截图和日志定位。
- **不要** 在扫描开始时清空书架（`BOOKS`）；**不要** 在 UI 线程做目录解析/解密/`su`；**不要** 用 Store 类锁包住慢操作；**不要** 用逐文件循环拷贝（用 `cp -rn`）。
- 涉及 `su` 的命令要考虑超时（20s）与路径引号（`Store.q()`）。
- 改完代码要 `./build.sh` 编译，装到真机验证（`pm install -r -d`，同一签名），并提交/推送。推送前 `git status` 确认没有凭据/临时文件。
- **不要** 把 GitHub token / `~/.git-credentials` 写进仓库或打印出来。
- 不要改包名 `com.novel.reader`、App 名「小说阅读」、仓库名 `Novel-Export`（用户明确要求过「别沾边书旗」）。
- 保留 MIT 许可与 `debug.keystore`；`README.md` 面向用户，`AGENT.md` 面向开发者/Agent。
- 功能取舍：用户注重「书旗/番茄/七猫能正常看、目录和封面完整、扫描快、导出 TXT/EPUB」。
