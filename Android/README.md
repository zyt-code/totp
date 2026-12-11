# Android

Kotlin + Jetpack Compose 的离线优先 TOTP 客户端。算法、Base32、`otpauth://totp/` 解析、备份序列化与配对信封在仓库根 `core/`（Rust），经 UniFFI 生成 Kotlin 绑定到 `:core` 模块；与 `openspec/specs/totp-core` 一致，不另写一套规则。

## 权限与安全

- 危险权限只有 `CAMERA`；另有普通权限 `VIBRATE`（扫码成功反馈）与 `INTERNET`（仅「从电脑接收」临时拉取局域网加密备份，无后台同步）。不申请存储读写权限，也不声明 `ACCESS_NETWORK_STATE`。
- 密钥用 Android Keystore 主密钥和 Tink `AES256_GCM` 加密后写进 Room 的 `secrets` 表。`accounts` 表只有元数据，没有密钥列。
- 窗口默认设置 `FLAG_SECURE`；接收配对二维码时会短暂清除以便扫描电脑屏幕，离开后按偏好恢复。
- 云备份与设备迁移排除了数据库和偏好，避免密钥被备份带走。

## 添加账户

没有手动填写表单。用相机实时扫码，或用系统照片选择器从相册选一张图。只接受 `totp-core` 判定合法的 `otpauth://totp/`。

## 备份与局域网配对

导出为 JSON 文档（`format=totp-backup`、`version=2`），和 macOS 端的格式相同。文件导入与「从电脑接收」都按 secret 合并：同密钥更新名称，新密钥追加，本地多出的账户保留。1.0 的「每行一条 URI」文本文件会被拒绝并提示期望的格式。

局域网配对：在 Mac 设置里点「发送到手机」，用本机「从电脑接收」扫描二维码。手机与电脑需在同一局域网；载荷经配对码 AEAD 加密，传完即结束。

## 构建与测试

先构建核心产物（`.so` 与 Kotlin 绑定不入库）：

```bash
core/scripts/build-android.sh
```

然后：

```bash
cd Android
./gradlew :app:assembleDebug                  # 产物 app/build/outputs/apk/debug/
./gradlew :app:lintDebug                      # 静态检查
./gradlew :app:connectedDebugAndroidTest      # 需要设备或模拟器
```

算法向量、URI 解析、备份往返的单元测试在 Rust 侧，随核心一起跑：

```bash
cd core && cargo test
```

需要本机 Android SDK（`compileSdk` 37，`minSdk` 26）、JDK 21+、NDK r28 以上和 `cargo-ndk`。`:core` 现在是 Android library（承载 jniLibs 与 JNA 绑定），它的测试只能在真机/模拟器上跑；JVM 单元测试已随算法一起迁到 Rust。`AccountStoreTest`（Keystore 加密往返、配对与删除）在 `app/src/androidTest`，属于仪器测试。
