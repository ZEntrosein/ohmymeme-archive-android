# OhMyMeme Archive Android

表情包与聊天记录归档工具的安卓定制分支，计划逐步适配 [OhMyMeme Archive 电脑版](https://github.com/ZEntrosein/ohmymeme-archive)的扩展功能。

**这是非官方的二次开发项目，由 ZEntrosein 独立维护，不是 OhMyMeme 官方安卓版本，也不代表上游团队。** 本项目基于 [OhMyMeme/OhMyMeme-Android](https://github.com/OhMyMeme/OhMyMeme-Android) 修改，沿用 GPL-3.0，保留原始提交历史、许可证与已有版权声明。基础功能及原始实现归功于上游作者和贡献者。

## 项目关系

| 项目 | 关系 |
| --- | --- |
| [OhMyMeme 官方电脑版](https://github.com/OhMyMeme/OhMyMeme) | 原始桌面项目 |
| [OhMyMeme 官方安卓版](https://github.com/OhMyMeme/OhMyMeme-Android) | 本仓库的直接上游，提供安卓基础实现 |
| [OhMyMeme Archive 电脑版](https://github.com/ZEntrosein/ohmymeme-archive) | 电脑版定制分支，作为扩展功能与数据结构的适配参考 |
| [OhMyMeme Archive Android](https://github.com/ZEntrosein/ohmymeme-archive-android) | 本仓库，独立维护和发布的安卓定制分支 |

本项目的目标包括可编辑的表情详情与描述、层级类别、聊天记录归档和电脑版扩展元数据迁移。**这些是分阶段移植的目标，不代表当前 APK 已经具备全部功能。** 请根据下方进度和[适配路线](ARCHIVE_ROADMAP.md)判断当前可用范围。本分支的问题请提交到[本仓库 Issues](https://github.com/ZEntrosein/ohmymeme-archive-android/issues)。

## Archive 当前进度

首批功能移植：表情包详情。在独立应用身份和构建流程的基础上，增加详情预览与编辑。类别目录、聊天记录归档和元数据 v2 导入仍在后续计划中，不要将电脑版完整数据库直接覆盖到手机端。

- 安装名称：**OhMyMeme Archive**；独立包名：`com.zentrosein.ohmymeme.archive`，可与官方版共存，各自保留数据。
- 开发版本：`0.1.1`；基于上游 `dev` 的 `f9a283aa1d55fd0735207d0ce80841a362c481dc`（上游版本 0.7.0）。
- 下载开发 APK：本仓库 **Actions → Check → 最近成功的运行 → Artifacts → OhMyMeme-Archive-Android-debug**。解压后安装 APK；首次构建完成前不会有下载产物。
- 本地构建：安装 JDK 17+ 和 Android SDK 36 后运行 `gradlew.bat :app:assembleDebug`，无需官方私有签名。详见 [CONTRIBUTING.md](CONTRIBUTING.md)。
- 默认 Debug 签名适合临时测试，不保证不同 CI 构建间可覆盖升级；正式发布须配置本分支的固定签名，见 [keystore/README.md](keystore/README.md)。
- 后续任务及电脑版数据兼容边界见 [ARCHIVE_ROADMAP.md](ARCHIVE_ROADMAP.md)。

首轮验证（2026-12-09）：[Check 构建](https://github.com/ZEntrosein/ohmymeme-archive-android/actions/runs/48305640294) 对代码提交 `d24096b` 完成 APK 打包、84 项单元测试及 Lint（无错误，130 条警告），并校验包名、显示名称和 APK 签名。尚未进行真机运行验证；正式发布签名尚未配置。

以下为当前继承的官方安卓功能，文中“桌面端一致”指官方原版协议，尚不代表 Archive 扩展元数据完整兼容。

## Archive 新增功能

- **详情入口**：本地表情卡片右上角「⋯」→「查看表情包详情」。大图按完整比例预览，支持 GIF/WebP 动画；显示尺寸、大小、格式、存储文件名和时间。
- **直接编辑**：修改标题、图片描述和图片文字；普通标签、分组均可搜索和多选，标签支持新增，分组显示完整层级路径。修改统一点「保存更改」写入，选择器内确认只更新草稿。
- **连续浏览**：按当前列表顺序切换上一张/下一张。返回或切图前若有修改，会询问保存、放弃或取消；旋转屏幕保留草稿。关闭和保存固定在底部。
- **数据保留**：增量添加与电脑版同名的人工/AI 文本字段；已有 AI 文本作为来源信息展示，人工编辑不会覆盖来源。文字、标签、分组使用事务保存，保留排序与原件。

本批次存储文件名仅展示；物理文件重命名、描述/图片文字的检索设置、分类标签属性和完整元数据迁移仍待后续移植。新字段目前保存在本机数据库及完整备份中，不会自动随原版云端清单或局域网协议同步。

以下为继承自上游的安卓基础功能和官方演示；演示不代表 Archive 扩展功能已完成。

![picture](https://raw.githubusercontent.com/OhMyMeme/OhMyMeme-Android/refs/heads/dev/resource/picture.gif)

## 继承的基础功能

- **界面复刻桌面端** — 暗色主题、左侧分组树侧栏（滑动手势展开/收起，180ms 抽屉滑出动画，返回键先收起侧栏）、3 列表情网格
- **表情导入** — 从文件导入（批量）/ 从手机相册导入（Photo Picker，免权限）/ 从手机 QQ 缓存导入（需 Shizuku 授权，双栏可视化勾选）
- **缓存扫描** — 启动/下拉刷新时自动注册已有文件，文件名 + 哈希双重去重
- **缩略图质量** — 设置页可调 WebP 质量（40–100，默认 85），保存后按新质量后台重建缩略图
- **缩略图性能** — 缩略图统一为内容哈希 WebP，内存缓存 + 共享加载线程 + 启动后台预热；刷新/回滚不再重复解码，动图先显示静帧再播放
- **下拉刷新** — 表情网格下拉即扫描缓存并重载，无需进入「更多」菜单
- **搜索** — 关键词实时筛选（匹配文件名/标签名），分组/收藏夹/最近使用/未分类过滤
- **排序切换** — 搜索框左侧两段式按钮：manifest 正/反向、显示名称 A-Z/Z-A（中文按拼音），全部视图生效，重启后保留
- **标签系统** — 长按打标签，标签行点击叠加筛选，标签随同步清单跨设备合并
- **整理模式** — 多选批量删除 / 加入分组 / 打标签
- **小分组** — 长按分组新建小分组（1 层），父分组激活时子分组平铺展开
- **拖拽排序** — 与整理模式共存（点击选中、手柄排序）
- **动图播放** — GIF/WebP 动图网格内直接播放，设置可关闭
- **长按菜单** — 重命名 / 收藏 / 打标签 / 添加分组 / 从分组移除 / 删除
- **点击分享** — 经系统分享面板分享到微信/QQ 等，自动记入最近使用
- **长按拖拽发送** — 直接把表情拖入微信/QQ 等聊天窗口
- **接收分享导入** — 从任意应用分享图片到 OhMyMeme 即可导入
- **云端同步** — FTP / S3 / R2 / WebDAV，进度/速度/后台运行；WebDAV 支持自签名证书确认
- **同步清单** — 标签 / 分组 / 收藏可分别选择是否写入 meme-index.json（关闭前会确认）
- **云端直接使用** — 本地未下载的云端表情带云角标显示，点击即下载并使用（默认开启）；顶栏在云端传输时显示「↑↓ + 进度环」图标；可设置「移动网络时不自动下载云端缩略图」（默认关闭预取，滚动按需加载不受限）
- **互联（局域网 / USB）** — 与电脑端配对，拉取/上传表情包与配置，密钥同步；局域网模式下电脑端生成连接二维码后手机「扫码连接」（竖屏扫描）即可直连，二维码里的互联密钥会自动填入；USB 模式下手机用数据线连电脑、电脑端开启「USB 互联」后点「USB 连接」，以 127.0.0.1 回环直连，无需同一局域网；若本机未开 USB 调试会弹窗一键跳转到系统开发者选项页，开启后返回应用自动连接
- **复制处理** — 默认仅把分享文件后缀改为 GIF（字节不变）；也可选 WebP 缩放 / 转 GIF / 转隐写 GIF，可避免 WebP
- **首次设置向导** — 欢迎 → 存储位置 → 复制处理 → 云同步 → 完成
- **备份与恢复** — 全库导出单 ZIP，校验后一键恢复
- **存储位置** — 可经系统目录选择器（SAF）自定义；设置页支持默认外部目录与内部存储互转（迁移数据库/缓存/缩略图），首次向导与设置页均提示内部存储速度更快；自定义目录下可在设置页控制是否把表情图片从系统相册隐藏（通过 `.nomedia` 标记）
- **版本更新检查** — 24 小时自动检查一次，镜像回退下载
- **控制中心快捷按钮** — 系统快捷设置磁贴一键打开
- **导入上限** — 单文件 >20MiB 或任一边 >2560px 拒绝导入

## 快速开始

### 环境要求

- Android Studio（AGP 9.0.0, Gradle 9.1）
- JDK 17+
- Android SDK 36（compileSdk）、minSdk 28

### 构建

```bash
./gradlew :app:assembleDebug        # 无需私有密钥的开发 APK
./gradlew :app:compileDebugKotlin   # 仅编译（快速验证）
```

开发产物：`app/build/outputs/apk/debug/OhMyMeme-Archive-Android-{版本}-debug.apk`；配置独立签名后的正式产物在 `release/` 目录。

构建同时保留 Android Studio 使用的标准 APK，另导出 Archive 命名的安装包；重复构建不会把旧版本误当作新产物。

> 本分支不使用官方私有密钥。Debug 无需配置密钥，Release 使用独立固定密钥；没有配置签名的本地 Release 产物带 `-unsigned` 后缀，不能直接安装。

### 安装

将 Debug APK 或已独立签名的 Release APK 安装到手机，需允许当前来源安装应用；也可通过 Android Studio 连接设备运行。Debug 与 Release 签名不同，不能直接互相覆盖。

CI 工作流与签名密钥配置见 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 使用

### 基本操作

1. **启动** — 首次运行进入设置向导（存储位置 / 复制处理 / 云同步）
2. **导入** — 点击标题栏「导入」按钮：从文件 / 从相册 / 从手机 QQ 缓存
3. **分享** — 点击表情卡片打开系统分享面板；长按弹出菜单；长按拖拽可直接发入聊天窗口
4. **搜索 / 排序** — 搜索栏输入关键词实时筛选，点击分组/标签胶囊叠加过滤；搜索框左侧按钮切换 manifest 正/反向与名称 A-Z/Z-A
5. **刷新** — 表情网格下拉即重新扫描缓存并刷新列表
6. **设置** — 点击⚙按钮进入设置页，修改后点「保存」持久化

### 路径说明

默认目录按独立包名隔离；原版基础同步协议仍保留，Archive 扩展元数据的完整兼容尚在适配中：

| 用途 | 路径 |
|------|------|
| 数据根目录 | `Android/data/com.zentrosein.ohmymeme.archive/` |
| 配置文件 | `Android/data/com.zentrosein.ohmymeme.archive/config.json` |
| 数据库 | `Android/data/com.zentrosein.ohmymeme.archive/files/memes.db` |
| 缓存原图 | 默认 `files/cache/`，SAF 指定目录后位于所选目录的 `cache/` |
| 缩略图 | 默认 `files/thumbnails/`，SAF 指定目录后位于所选目录的 `thumbnails/` |

> 设置页可经 SAF 修改存储位置并选择迁移现有文件；`memes.db` 始终在应用真实路径下。设置页还支持默认外部目录与内部存储互转（内部存储读写通常更快）。
> 自定义存储位置时，设置页「在系统相册中隐藏表情缓存」默认开启：应用会在所选目录及其 `cache/`、`thumbnails/` 写入 `.nomedia`，系统相册不再显示这些图片；关闭该开关（会先确认）会删除标记文件，图片重新出现在相册中。该目录内的其它图片也会一并隐藏，建议为表情库选择专用目录。默认位置在应用私有目录（`Android/data`），系统相册本就不会扫描。

## 许可证与致谢

本项目基于 [OhMyMeme 官方安卓项目](https://github.com/OhMyMeme/OhMyMeme-Android)，沿用 **GNU GPL v3.0**，完整条款见 [LICENSE](LICENSE)。感谢[上游作者和贡献者](https://github.com/OhMyMeme/OhMyMeme-Android/graphs/contributors)；上游代码、素材及已有版权和许可声明均予以保留。本 README 中的官方演示图片来自上游仓库。

**修改说明（2026-12-09，ZEntrosein）：** 从上游 `dev` 的 `f9a283aa1d55fd0735207d0ce80841a362c481dc` 建立独立安卓定制分支，修改应用名称、安装包身份、版本号、更新源、签名配置、构建流程和项目文档；新增详情预览与编辑、文本字段迁移、事务保存及 Android 集成测试。后续功能改动记录于 Git 提交历史及适配路线。

本仓库公开提供修改后的源码与构建脚本；Actions 中的 APK 可通过对应运行的提交找到匹配源码。再分发修改版或 APK 时，应遵守 GPL-3.0，保留相关版权和许可声明、标明修改及日期，并按许可证要求提供对应源码及构建所需文件。第三方依赖保留各自的许可证；GPL 不授予上游名称或标识的商标权。
