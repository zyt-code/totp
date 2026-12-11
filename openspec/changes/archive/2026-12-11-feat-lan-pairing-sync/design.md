# Design

## Context

现状与动机见 `proposal.md`。约束：

- 双端已共用 `totp-backup` v2（`export_backup_json` / `import_backup_json`）；文件导入目前一律新建 UUID，无 secret 去重。
- Android Manifest 显式 `tools:node="remove"` 去掉 `INTERNET`；macOS 关于文案写「零网络权限」。配对功能会改这两处口径。
- 密钥仍只落在 Keychain / Keystore+Tink；core 不接管平台存储。
- 第一版只做 Mac → Android；Android → Mac 与 mDNS 自动发现不在本次。

## Goals / Non-Goals

**Goals:**

- 用户主动发起的同网单次传输，扫码配对即可完成。
- 传输载荷与文件备份同一 schema；合并规则两端一致（按 secret 字节）。
- 会话短命：成功 / 取消 / ≤120s 超时都关监听。
- 配对码错误时不泄露备份明文。

**Non-Goals:**

- 云同步、持续后台同步、多设备 mesh。
- Android 作 Host、Mac 作 Client（可后加，协议可复用）。
- 加密「文件备份信封」（磁盘上的 JSON 仍可明文，与现状一致）。
- 删除接收端多出的账户、冲突 UI、按 issuer 去重。

## Decisions

1. **Mac = Host，Android = Client。** Mac 常开、防火墙可控、展示 QR 方便；Android 已有相机扫码。  
   *备选（否决）*：双向任选 Host（首版 UX 与测试面翻倍）；Android Nearby（Mac 无对等 API）。

2. **传输：临时 HTTP on LAN + QR 携带 endpoint。** QR 内容形如 `totp-sync://<lan-ip>:<port>/<session-id>?c=<code>`（最终 scheme/字段名实现时可微调，但必须同时携带可达地址与配对材料）。不做 mDNS，避免多一套发现失败模式。  
   *备选（否决）*：纯手输 IP（自用可兜底，但不作为主路径）；WebRTC（过重）。

3. **鉴权与加密：配对码派生对称密钥，载荷 AES-GCM（或等价 AEAD）后下发。** 流程：Host 生成 6 位数字码 + 随机 session salt；用 HKDF(code, salt) 得密钥；响应体为 `{salt, nonce, ciphertext}`，明文为 `totp-backup` JSON。错误码返回通用失败，不区分「无会话」细节到可枚举程度以外。加解密可放在 `totp-core`（两端同一实现）或平台 CryptoKit/Tink——优先下沉 core，避免两套信封。  
   *备选（否决）*：明文 HTTP + 仅靠「知道 URL」（局域网不可信）；自签 TLS（证书钉扎与扫码 UX 更烦，自用收益有限）。

4. **合并逻辑下沉 `totp-core`。** 新增类似 `merge_accounts(local: Vec<AccountParams>, incoming: Vec<ParsedAccount>) -> MergeResult`：按 `secret` 字节相等匹配；命中则产出更新后的 `AccountParams`（保留 local `id`，采用 incoming 的 names/algorithm/digits/period 或仅 names——规格要求更新 site/account name；算法等字段若不同，以 incoming 为准并计为 update）；未命中则列入 `to_add`（无 id，由平台分配 UUID）。平台只负责读本地、调 merge、写回。文件导入与配对导入共用此 API。  
   *备选（否决）*：各端手写去重（易漂移）；按 issuer+account 去重（换绑 secret 会误伤，secret 才是身份）。

5. **算法/digits/period 冲突时以 incoming 为准并计 update。** 自用 Mac 为源，Android 跟上即可；避免交互式冲突 UI。

6. **Android 声明 `INTERNET`，去掉 `tools:node="remove"`。** 不申请 `ACCESS_NETWORK_STATE`（非必须）。文档与关于文案改为「默认离线 · 可临时局域网配对」。不引入后台 WorkManager/前台服务。

7. **Mac 监听绑定 `0.0.0.0` 的临时高位端口，仅在发送 UI 存活期间运行。** 用系统本地网络隐私提示（macOS 15+）时，失败要有可读错误。成功传完或超时用同一 teardown 路径。

8. **Android 接收复用现有扫码栈解析 `totp-sync://`，不与 `otpauth://` 混用同一保存路径。** 扫到配对 URI → 拉密文 → 解密 → `import`/`merge` → 写 `AccountStore`。需要短暂清除 `FLAG_SECURE` 才能扫 Mac 屏上的 QR 时，沿用现有「允许截屏」偏好或接收流程内临时处理——实现时优先：接收流程在扫码页临时 clear `FLAG_SECURE`，离开恢复（若与偏好冲突，偏好 off 时仍允许扫码页临时 clear，否则无法完成配对）。

9. **结果计数：`added` / `updated` / `unchanged` / `skipped`。** UI 至少展示 added 与 updated；unchanged 可省略。

## Risks / Trade-offs

- [局域网明文侧信道 / 错误 Host] → 配对码 + AEAD；超时关端口；QR 含 session id，旧码失效。
- [手机连错 Wi‑Fi / AP 隔离] → 连接失败给出「确认同一局域网」文案；可后续加手输 IP 兜底（非本版必须）。
- [macOS 本地网络权限拒绝] → 设置页说明如何开启；绑定失败不导出明文到别处。
- [声明 INTERNET 削弱「零网络」信任叙事] → 文案改口径；无后台同步；代码路径仅配对流程触网。
- [secret 相同但用户期望保留两端不同名字] → 以 Mac（发送端）为准，符合单向推送假设。
- [core 增加加密依赖] → 选用已在生态内的 crate（如 `aes-gcm` + `hkdf`），控制 `.so`/静态库体积；构建脚本已有尺寸上限需回归。

## Migration Plan

- 现有账户与 `totp-backup` v2 文件无需迁移。
- 升级后首次文件导入改为合并语义：以前「再导一次会翻倍」变为「同 secret 更新」；属行为变化，在设置导入确认文案中说明。
- 回滚：去掉配对 UI 与 Manifest `INTERNET` 即可回到旧行为；合并 API 可保留（仅文件导入受益）。

## Open Questions

- 接收扫码页是否无条件临时 clear `FLAG_SECURE`（实现细节，不影响规格主路径）。
- 手输 IP+配对码兜底是否做进第一版（默认不做，真机若 AP 隔离再加）。
