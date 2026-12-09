# Archive Android 独立签名

本分支包名为 `com.zentrosein.ohmymeme.archive`，不使用官方签名密钥。

- Debug：直接运行 `gradlew.bat :app:assembleDebug`，使用 Android 标准调试签名，无需私有文件。
- Release：准备本分支自己的固定密钥 `archive-release.jks`，安全备份；同一安装须保持签名一致才能覆盖升级。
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

GitHub Actions 正式构建需要本仓库的四个 Secrets：`SIGNING_KEYSTORE_BASE64`、`SIGNING_STORE_PASSWORD`、`SIGNING_KEY_ALIAS`、`SIGNING_KEY_PASSWORD`。开发构建和 Check 不需要这些 Secrets。
