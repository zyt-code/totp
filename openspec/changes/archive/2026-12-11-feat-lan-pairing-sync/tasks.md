# Tasks

## 1. Core merge and session crypto

- [x] 1.1 在 `totp-core` 实现按 secret 字节的 `merge_accounts`（及 `MergeResult` 计数：added/updated/unchanged），用 `cargo test` 覆盖同 secret 改名、新 secret、本地独有保留、完全相同 unchanged（对齐 `specs/totp-core`）
- [x] 1.2 在 `totp-core` 实现配对会话信封：由 6 位码 + salt 经 HKDF 派生密钥，对 backup JSON 做 AEAD 封装/解封；错码或篡改必须失败；`cargo test` 覆盖往返与失败路径
- [x] 1.3 经 UniFFI 导出 merge 与信封 API，重建 macOS/Android 绑定（跑 `core/scripts/build-macos.sh` 与 `build-android.sh`），确认生成绑定含新符号

## 2. macOS Host 发送

- [x] 2.1 设置页增加「发送到手机」：导出当前账户 JSON、生成配对码与 session、展示 QR + 六位码；取消时 teardown；验证 UI 可见且取消后无监听
- [x] 2.2 实现临时 LAN HTTP（或等价）Host：正确码返回密文信封，错误码拒绝；成功/超时(≤120s)/取消均关闭监听；用本机 curl/小脚本验证成功与拒绝路径
- [x] 2.3 将关于区文案从「零网络权限」改为默认离线 + 可临时局域网配对；打开设置窗口目视确认

## 3. macOS / Android 文件导入改合并

- [x] 3.1 macOS「导入备份（JSON）」改为调用 merge 再写 Keychain/元数据，alert 区分新增与更新；用含重复 secret 的备份文件手测不产生重复账户
- [x] 3.2 Android 文件导入同样走 merge 写 `AccountStore`，结果文案含 added/updated/skipped；仪器或本地手测与 macOS 同一份备份行为一致

## 4. Android Client 接收

- [x] 4.1 Manifest 恢复/声明 `INTERNET`（去掉 remove），危险权限仍仅 `CAMERA`；合并后的 manifest 检查通过
- [x] 4.2 设置页增加「从电脑接收」入口并接入接收流程；取消不改动账户库
- [x] 4.3 实现扫码解析 `totp-sync://`、拉取信封、解封、merge 入库；扫码页在需要时临时 clear `FLAG_SECURE` 并在离开时恢复；与 Mac Host 联调一次完整 Mac→Android 同步，确认 added/updated 计数

## 5. 文档与口径

- [x] 5.1 更新根 `README.md` 与 `Android/README.md`：说明默认同离线、可临时局域网配对、文件导入改为按 secret 合并；通读无残留「零网络权限 / 无 INTERNET」绝对表述（配对相关段落除外）

## Workflow follow-up

- 实现完成后跑 `/opsx:apply` 已完成任务的勾选，再按项目流程 archive 本 change。
- 真机联调：Mac「发送到手机」+ Android「从电脑接收」走通一次（任务 4.3 的端到端确认）。
