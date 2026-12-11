# Proposal

## Why

自用只有一台 Mac 和一部 Android，两边账户要对齐时只能靠文件备份来回拷，步骤多且容易叠重复。同网扫码配对可以一次传完；合并时按 secret 去重，避免反复同步造出重复账户。

## What Changes

- 新增同网单次配对同步：Mac 作 Host 临时监听，展示 QR + 6 位配对码；Android 扫码后拉取加密载荷并导入。
- 载荷复用现有 `totp-backup` v2；传输在配对码约束下加密，成功或超时后立刻关闭监听。
- 第一版只做 **Mac → Android** 单向推送。
- 导入改为 **按 secret 去重后合并**：同 secret 更新展示名且不新建；新 secret 追加；接收端多出的账户保留。
- **BREAKING（产品口径）**：Android 不再坚持「Manifest 无 `INTERNET`」；设置/关于文案从「零网络权限」改为「默认离线 · 可临时局域网配对」一类表述。日常不后台联网，仅用户主动打开配对窗口时使用网络。
- JSON 文件导入导出仍保留；文件导入可选用同一套按 secret 合并规则，与配对导入一致。

## Capabilities

### New Capabilities

- `macos/lan-pairing`: Mac 端临时局域网发送：导出备份、配对码与 QR、短时 Host、传完即关。
- `android/lan-pairing`: Android 端扫码接收、校验配对码、解密并按 secret 合并入库。

### Modified Capabilities

- `totp-core`: 增加按 secret 字节比较的账户合并规则，以及合并结果计数（新增 / 更新 / 跳过）。
- `android/app-shell`: 允许声明 `INTERNET`（仅服务局域网配对；危险权限仍只有 `CAMERA`）。
- `macos/app-settings`: 关于区存储状态文案不再写「零网络权限」。
- `android/settings`: 设置页增加「从电脑接收」入口；文件导入改为按 secret 合并。
- `macos/backup-export`: 文件导入改为按 secret 合并（与配对导入同一套 core 规则），结果提示区分新增与更新。

## Impact

- `core/`：新增 merge-by-secret API（UniFFI 暴露给 Swift/Kotlin）；可选会话信封加解密若放在 core 亦在此。
- `MacOS/`：设置页「发送到手机」流程、临时 HTTP（或等价）监听、QR 展示、本地网络隐私提示。
- `Android/`：Manifest 网络权限、设置页接收流程、扫码解析配对 URI、合并写入 `AccountStore`。
- 规格与 README：更新「零网络」相关表述；不引入云后端或持续同步守护进程。
