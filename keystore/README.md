# Archive Android 独立签名

本分支包名为 `com.zentrosein.ohmymeme.archive`，不使用官方签名密钥。

- Debug：直接运行 `gradlew.bat :app:assembleDebug`，使用 Android 标准调试签名，无需私有文件。
- Release：本分支已生成自己的固定密钥 `archive-release.jks` 并配置四项仓库 Secrets；同一安装须保持签名一致才能覆盖升级。禁止因 CI 缺少密钥而重新生成。
- 不同机器或临时 GitHub runner 的默认 Debug 签名可能不同；临时 APK 不作为稳定升级渠道。由 Debug 切换 Release 也不能直接覆盖安装，应先导出备份。
- 缺少 Release 签名时，本地 `assembleRelease` 只能产出带 `-unsigned` 的不可直接安装 APK；CI 正式构建提前拒绝缺少密钥的情况。

项目根目录 `keystore.properties`：

```properties
KEYSTORE_PATH=keystore/archive-release.jks
KEYSTORE_STORE_PASSWORD=<store-password>
KEYSTORE_KEY_ALIAS=<key-alias>
KEYSTORE_KEY_PASSWORD=<key-password>
```

已有独立密钥备份时可执行 `scripts/setup-keystore.ps1 -Source <备份目录>`，脚本不覆盖现有文件。备份目录需含 `archive-release.jks` 和 `keystore.properties`。密钥和密码文件须保持 gitignored。

GitHub Actions 固定签名构建需要本仓库的四个 Secrets：`SIGNING_KEYSTORE_BASE64`、`SIGNING_STORE_PASSWORD`、`SIGNING_KEY_ALIAS`、`SIGNING_KEY_PASSWORD`，现已配置。Check 的公开 PR/非 main 构建只跑 Debug 验证，不接触这些 Secrets；仅受信任的 main push 生成固定签名安装包。Build 默认 Release 且仅允许 main；正式 Release 流程仍需手动触发。

固定证书 SHA-256 公开记录在 [release-certificate.sha256](release-certificate.sha256)，CI 每次校验一致后才提供安装包。私钥与密码的主备份位于维护者本机 `%USERPROFILE%\.android\ohmymeme-archive-signing\`，目录仅本人和 SYSTEM 可访问；仓库内的工作副本仍 gitignored。应将备份目录另行安全备份到自己的离线介质，不能上传到公开仓库或作为 Actions artifact。

0.1.0–0.1.3 的 CI 默认 Debug 私钥未保存，无法恢复，也不能用新证书绕过 Android 的升级签名校验。旧用户需一次性备份/卸载迁移。0.1.4 后日常分发只使用固定签名的 Release APK，Debug 始终为开发用途。
