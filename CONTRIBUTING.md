# OhMyMeme Archive Android 贡献指南

本分支基于官方安卓 `dev`，本地 `origin` 仅指向 `ZEntrosein/ohmymeme-archive-android`，`upstream` 指向 `OhMyMeme/OhMyMeme-Android`。默认分支 `main`。不向官方推送；更新上游时先 `git fetch upstream`，评估后再合并。

包名 `com.zentrosein.ohmymeme.archive` 与官方版隔离；Kotlin namespace 保留 `com.ohmymeme.app`。元数据移植以 Archive 电脑版为准，进度见 [ARCHIVE_ROADMAP.md](ARCHIVE_ROADMAP.md)，官方功能列表不代表扩展兼容已经完成。

这是非官方二次开发项目，保留上游历史、GPL-3.0 许可证与已有版权声明。修改需记录内容及日期；分发 APK 时提供匹配提交的对应源码与构建脚本，保留第三方许可，不宣称得到上游背书。README 的项目关系、修改说明和已完成/待移植范围需随实际进度更新。

面向开发者的环境搭建、构建、签名与 CI 说明。用户文档见 [README.md](README.md)，AI 编码助手的完整项目上下文见 [AGENTS.md](AGENTS.md)。

## 开发环境

- JDK 17+、Android Studio（AGP 9.0.0, Gradle 9.1）
- Android SDK 36（compileSdk / targetSdk），minSdk 28
- 依赖用 `gradle/libs.versions.toml` 版本目录管理
- 扫码连接二维码依赖 `com.journeyapps:zxing-android-embedded`（自带 Camera 权限与扫码 Activity，经 `ScanContract` 走 Activity Result API）
- `AndroidManifest.xml` 声明 `INTERNET` 与 `ACCESS_NETWORK_STATE`（后者供「移动网络时是否预取云端缩略图」判定，缺失时 `ConnectivityManager.activeNetwork` 抛 `SecurityException` 导致启动崩溃）

```bash
./gradlew :app:compileDebugKotlin   # 快速编译验证（约 12-19s）
./gradlew :app:assembleDebug        # Debug APK
```

- **跑 gradle 命令务必设置超时**（600s+），否则可能卡死
- 改动后先跑 `compileDebugKotlin` 验证，用户通常自行 `assembleDebug`

## 构建与签名

```bash
./gradlew :app:assembleRelease      # 完整构建已签名 Release APK
./gradlew :app:testDebugUnitTest    # 单元测试
./gradlew :app:lintDebug            # Lint
```

产物：`app/build/outputs/apk/debug/OhMyMeme-Archive-Android-{appVersionName}-debug.apk`；独立签名的 Release 在 `release/` 目录，后缀为 `-release.apk`。

`exportDebugApk/exportReleaseApk` 复制确定的标准 APK，不移动文件、不改 AGP 的 output-metadata；Android Studio 与 connected 测试继续使用标准产物。CI 校验导出件与元数据所指 APK 一致，上传仅匹配 Archive 文件名。

**本分支使用独立签名，不访问或依赖官方私有密钥。**

- Debug 使用 Android 默认调试密钥，`assembleDebug` 不需要私有配置，不能作为用户更新渠道。0.1.4 起 Check 不再上传临时签名 Debug APK，日常分发固定签名的 Release。
- Release 从环境变量或根目录 `keystore.properties` 读取 `KEYSTORE_PATH/KEYSTORE_STORE_PASSWORD/KEYSTORE_KEY_ALIAS/KEYSTORE_KEY_PASSWORD`，配置完整后使用自有密钥。缺少签名的本地 Release 带 `-unsigned` 后缀，不能直接安装。
- `scripts/setup-keystore.ps1 -Source <自有备份目录>` 只导入显式选择的 `archive-release.jks` 与配置，不覆盖已有文件；具体格式见 [keystore/README.md](keystore/README.md)。Debug/Release 签名不同，切换前先备份数据。
- 固定密钥现已私下备份并配置仓库 Secrets；仓库只保存公开 SHA-256 指纹。CI 共用 `.github/actions/prepare-signing`，缺失 Secrets 即失败，验证包名、非 debuggable 和固定指纹后才上传安装包，不自动换密钥。

### CI Secrets（签名密钥）

仓库 `Settings → Secrets and variables → Actions` 配置 4 项：

| Secret | 值 |
|--------|-----|
| `SIGNING_KEYSTORE_BASE64` | 本分支独立固定 `archive-release.jks` 的 base64 |
| `SIGNING_STORE_PASSWORD` | keystore 密码 |
| `SIGNING_KEY_ALIAS` | 独立密钥实际使用的别名 |
| `SIGNING_KEY_PASSWORD` | 密钥密码 |

## 代码规范

### QQ 缓存可视选择（0.1.10，2026-12-10）

- 已验证：`5a58b0b` 的 [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48510755967) 全通过，103 JVM / 40 Android 测试、Lint（0 错误，171 警告）、固定证书与覆盖安装标记、Release 冷启动均通过。已检查网格和大预览截图；大预览显式设置按窗口计算的图片高度，避免 AlertDialog 中 weight=1 被压到小 GIF 的原始高度，回归检查 12×8 动图也有足够预览空间。生产包无测试组件，真机 Shizuku/QQ 新界面效果仍待用户确认。
- QqCacheSelection 管理新到旧的稳定排序、目录/搜索交集和跨筛选选中；全选仅影响当前结果。QqCachePicker 负责独立对话框、自适应网格、放大动画与生命周期，MainActivity 保留原导入/转存回调。视图复用先取消请求，迟到的解码结果不能覆盖新项。
- QqCachePreviewLoader 每个选择器单工作线程、48 项有界队列、8 MiB 位图缓存；只读取可见/预取项，缩略图不超过 192px，格式从魔数识别，放大图独立按需解码。ShizukuBridge.readFile 增加字节上限，缩略图/放大图/导入为 20 MiB，转存仍为 64 MiB；关闭取消请求，无自动入库或长期原件副本。
- stat 输出 size/TAB/Unix 修改秒/TAB/path，保留旧两列解析；时间不是访问/消息时间。测试涵盖大小上限、筛选和选中、Android toybox 实际格式与带空格/单引号路径、820 项只加载可见缩略图、错后缀 GIF 动画、复用取消、失效/超限反馈。测试只读合成材料及自身缓存，不需要 Shizuku/真实 QQ；CI 导出 qq-picker-preview.png 与 qq-media-preview.png，不能当作真机已通过。

### 启动异常诊断（0.1.8，2026-12-10）

- 0.1.9 根据真机报告修复 FolderStore.restoreSnapshots 的 CursorWindow 超大行：游标只读 rowid，复用 SQLiteStatement.simpleQueryForString 读取完整 JSON，不扩大窗口、不截断或丢弃快照。回归使用含中文/emoji 的 4 MB 快照，先验证受限窗口会报 SQLiteBlobTooBigException，再确认启动迁移、完整正文保留和幂等性。
- 拖拽夹具源与目标仍是不同 APK/UID；源浮动 Activity 由目标显式启动并保留在同一任务，避免 ActivityRecordInputSink 阻断跨任务浮窗的穿透事件，见 [AOSP 的限制说明](https://android.googlesource.com/platform/frameworks/base/+/b9d9d7adeb5b6bdf1b95d9d3e27af38f5ae2757b)。不关闭系统触摸安全开关，也不扩大 URI 权限；这仍只验证接收端，不能替代 QQ 分屏/小窗真机验证。
- ArchiveApplication 链接系统未捕获异常处理器，只在内部 filesDir 保存有界错误栈，不读配置、不自动上传；CrashReportActivity 使用平台视图，MainActivity 初始化图库前优先显示已有报告。复制与重试均由用户触发，重试只删除报告。
- check-apk-upgrade.sh 仅在 qemu 模拟器上执行，校验证书、覆盖安装数据标记及正式包冷启动后卸载测试包；根权限仅用于写升级标记，随后恢复 adb 普通模式。创建标记目录时恢复应用 UID，避免根目录所有权影响启动。正式包检查先于 Debug 集成测试，不能以 Debug 成功代替 Release 启动验证。
- 跨 UID 拖拽测试等待目标视图完成布局并使用可见区域坐标，记录合成源/目标坐标；测试 APK 及模拟器均不提供 Shizuku 服务。0.1.9 的 `b60e5ab` [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48497390499) 已通过 97 JVM / 36 Android 测试、Lint（0 错误，160 警告）、固定证书与 Release 冷启动/覆盖安装数据标记。包含 3 项真实拖拽和大快照回归，截图已检查；生产 APK 无夹具。用户确认真机主页正常，但 QQ 聊天界面长按只弹内部菜单、图片无法拖出、未发生系统拖拽；该来源当前不可用，不能混同接收器测试通过。

### 跨应用拖拽验证（0.1.7，2026-12-10）

- DropProbeActivity 为非导出的独立小窗/分屏 Activity，从导入菜单进入；ACTION_DRAG_STARTED 接收声明类型，ACTION_DROP 才读取 ClipData 并申请 requestDragAndDropPermissions，权限保持至后台有界读取结束后释放。授权返回 null 时仍允许尝试公开资源，不能把 null 直接当作权限失败。
- IncomingImages 共用 content/file URI 提取，不执行嵌套 Intent 或下载文本链接。复用 MemeImporter 的 20 MiB 有界读取；实际魔数/系统解码判别格式，GifStructure 只扫描 GIF 块和帧数，避免为统计帧数解码整段动画。临时图片不持久化、不自动入库，按按钮复用原有导入校验；检测文本不记录原 URI、QQ 号或聊天正文。
- DragSourceActivity/DragSourceProvider 仅注册在测试 APK，纯 Java/平台库独立进程提供合成双帧 GIF。提供方 exported=false，测试注入真实全局拖拽，比对“有临时授权可读 / 无授权拒绝 / 仅链接不下载”三种情况；不通过 adb 读取文件、Shizuku 或假造 DragEvent 绕过权限。截图为合成图，不能代替 QQ 真机验证。

### 类别与完整分组层级（0.1.6，2026-12-10）

- `FolderStore` 为 categories/collections 提供按父级定位的路径创建、同级重名校验、重命名和两种删除模式；类别使用电脑版 `categories` 表及 `memes.category_id`，分组保持多对多。删除保留图片；类别成员回到被删根节点的父级。类别批量归属与详情保存使用事务。
- 升级仅一次扫描已有 `archive_metadata` 快照，按哈希恢复类别归属，按路径重映射类别 ID；不读取媒体正文。`archive_category_edits` 保护手机主动更改/清空的归属，后续导入不覆盖。外部媒体映射路径保持原样，不向只读来源移动文件。
- `FolderTree` 提供任意层级展开、完整路径与去重子树计数；搜索使用递归 CTE 包含后代。主界面两个 tab 仅切换树，单击条目再切换图库，展开箭头不改变当前视图；空条目和固定入口持续展示。类别子集和含后代的分组视图禁止局部拖拽改全局排序。
- 新增数据库回归、侧栏导航/截图和详情类别草稿测试；CI 保持模拟器唤醒并关闭锁屏，输出 folders-preview.png。云盘授权、手机端实际显示仍需真机验证。物理目录联动、隐藏/随机页面及类别导出尚未实现。
- 已验证：`101771e` 的 [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48468868479) 通过 92 JVM 单测、31 Android 集成测试、Lint 无错误（156 警告）、固定证书及覆盖安装数据标记检查；已检查侧栏和详情截图，正式包不含测试组件。仅文档修改无需重复测试。

### 外部打开与分享导入（0.1.5，2026-12-10）

- `IncomingImages` 统一提取 `ACTION_VIEW` 的 data、`ACTION_SEND` / `ACTION_SEND_MULTIPLE` 的 EXTRA_STREAM，以及仅 ClipData 的后备 URI，去重且只接收本地 content/file。Manifest 声明 image/* 和 application/octet-stream 的分享/打开入口，并兼容未标类型的本地打开，不处理网页链接。
- `MemeImporter.importUris` 单次打开正文，流式限制 20 MiB 后用实际魔数和解码尺寸校验，避免普通文件入口整块读取过大文件或按扩展名误收非图片。拒绝与读取失败分别计数；旧去重、隐写还原和 2560px 上限保留。
- `IncomingImagesTest` 在 API 35 验证系统解析器是否列出应用、data/stream/ClipData、错误/超限文件、冷启动/运行中打开及旋转不重复接收。`TestLibraryProvider.setup_image` 只在测试 APK 生成 PNG、非图片和稀疏超限样本，不使用 QQ 私人文件；不能据此宣称所有 QQ 自定义面板已真机验证。
- 已验证：`05cf3a2` 的 [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48393561462) 通过 89 单测、22 Android 测试（含 5 项新接收测试）、Lint 无错误/143 警告、固定证书及覆盖安装数据标记验证。测试期间标记并恢复更新检查时间，避免依赖外部网络；新 Intent 后恢复测试框架原启动 Intent，以保持 ActivityScenario 生命周期匹配。仅文档变化不重复构建。

- Kotlin，原生视图（AppCompat + RecyclerView + ConstraintLayout，**无 Compose**）
- 无冗余注释；Kotlin 按语言惯例写类型标注
- 无 emoji（除非用户要求）
- 数据库/网络等 IO 用单线程 Executor；缩略图解码使用受限线程池（2 工作线程），`runOnUiThread` 回主线程更新 UI
- **存储结构严格对齐桌面端** — 表 schema、列名、重命名规则（`{sha256 前16位}{魔数扩展名}`）、缩略图命名、去重逻辑逐条对照桌面端 `src/database.py`/`config.py`，不得随意改动；如需同步桌面端数据层逻辑，以桌面端源码为唯一事实来源
- 增改功能后同步更新 `README.md`、`CONTRIBUTING.md` 和 `AGENTS.md`

## 主要模块

| 文件 | 职责 |
|------|------|
| `MainActivity.kt` | 主界面：导入/刷新/搜索/网格/整理模式/拖拽/分享/云行下载 |
| `SettingsActivity.kt` | 设置页：配置读写、缩略图质量、存储迁移、云端同步、局域网互联、备份、更新检查 |
| `MemeDb.kt` | SQLite 封装（7 表 schema 与桌面端逐列一致 + 列迁移） |
| `ConfigStore.kt` | JSON 配置（DEFAULTS 与桌面端 `config.py` 一致），6 个密钥字段经 Keystore 加解密 |
| `CryptoUtil.kt` | Android Keystore AES-GCM 加解密（硬件背书密钥） |
| `StoragePaths.kt` | 路径解析（SAF 树持久化 + `.nomedia` 标记） |
| `StorageMigrator.kt` | 默认外部目录与内部存储互转（数据库/清单/cache/thumbnails，staging + 失败时尽力回滚并保留备份） |
| `StorFile.kt` | cache/thumbnails 统一文件句柄（content URI / 真实路径双模式） |
| `MemeImporter.kt` | 导入管线：去重/魔数/20MiB-2560px 上限/隐写解码 |
| `CacheScanner.kt` | 缓存扫描（文件名 + 哈希双重去重） |
| `MemeCopyProcessor.kt` | 分享前复制处理（WebP 缩放 / 转 GIF / 转隐写 GIF） |
| `GifFrameDecoder.kt` / `GifEncoder.kt` | 自研最小 GIF 解码/编码器（与 Pillow 逐字节一致） |
| `GifStego.kt` | STG3 隐写检测/7 模式解码/encode 写入 + 自研 PNG 编码 |
| `WebpAnim.kt` | 动画 WebP 解析（RIFF/VP8X/ANIM/ANMF），WebP→GIF 帧源 |
| `CloudSync.kt` | 云端同步（FTP/S3/R2/WebDAV + `meme-index.json` 清单 v3）+ 云端直接使用 |
| `LanClient.kt` | 局域网互联客户端（UDP 发现 + TCP 握手 + AES-GCM 会话，协议逐字节对齐桌面端 `lan.py`） |
| `TransferRingView.kt` | 顶栏云端传输进度环（自绘轨道 + 进度弧/不定进度动画） |
| `QqCacheImporter.kt` + `ShizukuBridge.kt` | 手机 QQ 缓存扫描（Shizuku 远程 shell）+ 双栏可视化勾选导入/转存 |
| `BackupManager.kt` | ZIP 备份/恢复（staging 校验防路径穿越） |
| `UpdateChecker.kt` | 版本更新检查（GitHub Releases + 24h TTL + 镜像下载） |
| `SetupGuideActivity.kt` | 首次设置向导（5 步） |
| `QuickTileService.kt` | 控制中心快捷磁贴（TileService） |

## 存储布局（与桌面端对应）

```
Android/data/com.zentrosein.ohmymeme.archive/
├── config.json                       ← 桌面端 %APPDATA%/OhMyMeme/config.json
└── files/                            ← 桌面端 %LOCALAPPDATA%/OhMyMeme
    ├── memes.db                      ← 始终在真实路径，不随 SAF 存储位置迁移
    ├── cache/                        ← 导入原图，命名 {sha256前16位}{ext}
    └── thumbnails/                   ← {meme_id}_{size}.png
```

- 存储位置可经 SAF（`ACTION_OPEN_DOCUMENT_TREE`）自定义：`cache/`/`thumbnails/` 经 `StorFile` 双模读写，`memes.db` 与云端临时清单始终在真实路径
- 切换存储位置时只转移 `cache`/`thumbnails` 两个子目录（绝不拷贝 `memes.db`），成功后删除源子树
- 自有数据目录写空 `.nomedia` 阻止媒体库扫描；同步以数据库驱动，不会上传该文件

## CI（.github/workflows）

- **`check.yml`**：push/PR 跑 Debug 编译/lint/单测；仅 main push 的 signed_apk job 读取签名 Secrets 并提供 `OhMyMeme-Archive-Android-release`。其他来源不提供日常安装包。device-tests 在签名 job 成功或跳过后运行；main 另验证固定签名覆盖安装。
- SDK 安装显式指定 `platform-tools`、`platforms;android-36`、`build-tools;36.0.0`，避免安装已下架的旧 `tools` 包。开发 APK 另验包名、名称与签名。
- 初始验证：`d24096b` 的 [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48305640294) 已通过，14 个测试类共 84 项测试全部成功，Lint 无错误（130 条警告）。尚无真机验证；正式签名 Secrets 未配置，Release 流程尚未实际运行。
- **`build.yml`**：手动选择 debug/release，默认 release；Release 仅 main 可构建，缺任一签名 Secret 或指纹不匹配即失败。Debug 只供开发。
- **`release.yml`**：仅手动发布，从触发时 `github.sha` 读取版本和构建，校验 tag 不存在，串行发布本仓库 Release；签名缺失即失败，仅 publish job 有 contents:write。不会自动创建正式版。

## 测试

- 0.1.4：`scripts/verify-release-apk.sh` 固定验证单一签名证书、正确包名与非 debuggable；`scripts/check-apk-upgrade.sh` 必须显式选择模拟器并验证 qemu 标志，先移除模拟器内临时测试安装，再装固定签名 APK、创建数据标记、执行 `adb install -r` 并验证标记仍在。不得在真实手机运行该测试或自动卸载旧应用。
- 验证完成：`f9431b9` 的 [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48356875705) 全部成功；固定证书与仓库指纹一致，Release 覆盖安装成功且数据标记保留，89 单测/17 Android 测试通过，Lint 无错误（143 警告）。这不表示能覆盖此前丢失私钥的临时 Debug 安装。

- 0.1.3：`ExternalLibrary.Resolver` 通过一次 ContentResolver 查询取得目录的 document_id/display_name/mime_type，按父目录 ID 缓存成功列表和缺失结果；每次导入创建独立实例。不可在匹配循环中恢复 DocumentFile.findFile / exists / isDirectory 查询。文档句柄通过 `StorFile.safDocument` 构建，仍只读。
- `ExternalLibrarySafTest` 记录提供方的目录查询、单项查询和正文读取次数，覆盖 800 次文件匹配仅列举 3 个祖先目录、缺失缓存、文件不能作为中间目录、下次导入刷新；另验证 EXTRA_LOADING 不入缓存、不提交元数据。进度核对/合并各以图片总数为分母。
- 0.1.3 已验证：`79bd19e` 的 [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48351588173) 全部通过，89 JVM 单测、17 API 35 集成测试，Lint 无错误（143 警告）；查询次数与加载中列表保护均通过，未测量真实 CD2 网络速度。

- 0.1.2：`MetadataDocument` 对照电脑版 `METADATA_COLUMNS` 校验 v1/v2、关联、循环、路径、哈希和资源限制（32 MiB/10 万行）；合成 fixture 经电脑版实际 `_validate_metadata` 验证，无用户数据。JVM 与 androidTest 通过 sharedTest/resources 共用样本。
- `MetadataMerger` 先核对目录/可选哈希，再单事务重映射 ID、合并正文/关系/顺序并保存原始快照；保留本机非空编辑，新增成员追加，隐藏成员跳过。属性标签在现有普通标签界面按名称展示，完整属性保留在来源 JSON。快照按 root_uri+SHA256 去重。
- `ExternalLibrary` 独立持久读授权，`archive_media` 保存来源 URI/相对路径/类别路径；不改变默认 cacheDir 为外部来源。接入时脱离旧 SAF 写入目录并保留文件，缩略图始终本地；`StorFile.readOnly` 向子项/兄弟/列表传播写入保护。不得在外部来源创建探针、.nomedia 或写入数据库。
- `MetadataImportTest` 验证导入幂等、本机编辑与排序、缺失/冲突/隐藏、事务回滚及只读保护；真实 CD2 提供方授权、断网、重新启动仍需用户设备验证。外部原件不包含在 BackupManager 完整备份里，恢复后必须重新授权并导入关联。
- `ExternalLibrarySafTest` 通过仅测试 APK 内实现文档查询协议的 ContentProvider 验证系统树 URI、同名文件精确定位、默认零正文读取，以及只读保护。提供方在自己的进程创建/清理固定样本目录，通过测试调用返回统计，避免测试进程跨 UID 访问私有文件；不进入应用 APK，也不代替真实 CD2 授权测试。
- 测试提供方使用纯 Java 和 Android/JDK 标准库：其独立 APK 进程不能依赖目标应用中的 Kotlin 运行库。
- 0.1.2 验证（2026-12-10）：`0c103d4` 的 [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48342854925) 通过 89 项 JVM 单测、15 项 API 35 集成测试，Lint 无错误（143 条警告）；已核对 APK 不含测试提供方/样本，界面截图正常。尚无真实手机 CD2 授权验证。

- Archive 详情使用 `MemeDetailsActivity`，通过菜单与 Activity Result 接入主界面；`MemeDetailsDraft` 保留未保存编辑。存储文件名只读，人工字段不覆盖 AI 来源，云端清单/LAN 尚不携带这些字段。
- `MemeDb` 的增量迁移添加四个电脑版同名文本列；详情保存把文字、标签和分组放在一个事务中。排序使用清单序及创建时间/ID，避免修改时间改变列表顺序；已有分组内排序不重置。
- Check 增加 Android 15（API 35）模拟器任务，运行 `connectedDebugAndroidTest`。`MemeDetailsDbTest` 使用独立内存数据库，验证旧库升级、失败回滚、排序及来源保留；`MemeDetailsActivityTest` 使用临时测试表情，验证草稿重建、固定操作栏保存、关闭确认，并输出界面截图。真机体验仍需单独验证。
- 仅 CI 的模拟器任务传入 `android.injected.androidTest.leaveApksInstalledAfterRun=true`，以便测试结束后读取截图；同时验证 PNG 文件头，避免把卸载后的 `run-as` 错误提示当作图片上传。
- 0.1.1 已验证：`d66a73d` 的 [Check](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48314138598) 通过 84 项 JVM 测试、8 项 API 35 集成测试、APK 导出一致性与截图校验；Lint 无错误（137 条警告）。截图已检查，仍不替代真机验证。

- `GifEncoderTest` / `GifStegoEncodeTest` / `WebpAnimTest` 等纯 JVM 单测覆盖自研编解码器（与 Pillow 跨边界逐字节验证）
- `CloudDirectTest`（8 例）覆盖云端直接使用合并/差集/回填
- `QqCacheImporterTest`（18 例）覆盖 QQ 缓存扫描/导入/转存

## 桌面端参考

与桌面端行为对齐时，以桌面端仓库的 `src/database.py`（schema/迁移）、`src/config.py`（配置默认值）、`src/sync.py` + `src/manifest.py`（清单格式）、`src/lan.py`（局域网协议）、`src/clipboard_util.py`（复制处理模式）为唯一事实来源。
