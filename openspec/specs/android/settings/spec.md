# settings Specification

## Purpose

提供设置页：控制复制后是否清空剪贴板、验证码是否分段显示、是否允许截屏录屏，以及与 macOS 互通的 `otpauth://` 文本备份导入和导出。

## Requirements

### Requirement: Clipboard auto-clear preference

Auto-clear MUST be enabled by default. Turning it off MUST leave the clipboard untouched after a copy. The setting MUST persist across launches.

#### Scenario: Disabled

- **WHEN** the switch is off and the user copies a code
- **THEN** the app never clears the clipboard because of that copy

### Requirement: Code grouping preference

The grouping switch MUST be enabled by default and MUST persist. The account list MUST follow it on the next frame after it changes.

#### Scenario: Turn grouping off

- **WHEN** the user turns the grouping switch off
- **THEN** cards show contiguous digits and the choice remains after relaunch

### Requirement: Export otpauth backup

Export MUST ask for confirmation, then write a UTF-8 file the user chooses whose content is the JSON backup document defined by `totp-core`. Each account entry MUST carry the secret, algorithm, digit count, and period. Cancelling MUST write no file.

#### Scenario: Round-trip

- **WHEN** an exported backup is imported
- **THEN** every account returns the same secret, algorithm, digit count, and period as before

#### Scenario: Cancelled export

- **WHEN** the user cancels the confirmation or the save picker
- **THEN** no file is written

### Requirement: Import otpauth backup

Import MUST read a user-chosen file, parse it as the JSON backup document defined by `totp-core`, and merge accepted entries into the local store using the `totp-core` secret-based merge rules. An entry the core rejects MUST be skipped. A file that is not a JSON backup — including the 1.0 line-per-URI text format — MUST be rejected with a message naming the expected format, and MUST save nothing. The result MUST report how many accounts were newly added, updated, and skipped. Cancelling the picker MUST save nothing.

#### Scenario: Mixed file

- **WHEN** the document has one new secret, one secret that already exists locally, and one whose secret is invalid
- **THEN** one account is added, one is updated, the invalid entry is skipped, and the result reports those counts

#### Scenario: 1.0 text backup is rejected

- **WHEN** the chosen file has one `otpauth://totp` URI per line and is not JSON
- **THEN** nothing is saved and the message names the expected JSON backup format

#### Scenario: Cancelled import

- **WHEN** the user cancels the file picker
- **THEN** no account is saved

### Requirement: Screenshot protection preference

Settings MUST offer "允许截屏与录屏", off by default, so screen capture is blocked unless the user allows it. Turning it on MUST clear `FLAG_SECURE` immediately and turning it off MUST set it again, both without restarting. The choice MUST persist across launches.

#### Scenario: Off by default

- **WHEN** the app is installed and the settings screen is opened
- **THEN** the screenshot switch is off and the window keeps `FLAG_SECURE`

#### Scenario: Turned on takes effect at once

- **WHEN** the user turns the screenshot switch on
- **THEN** the window clears `FLAG_SECURE` while the app stays open

### Requirement: LAN receive entry

The settings screen MUST offer a "从电脑接收" action that starts the `android/lan-pairing` receive flow. Cancelling before a transfer completes MUST leave the account store unchanged.

#### Scenario: Opens receive flow

- **WHEN** the user activates "从电脑接收"
- **THEN** the LAN receive flow starts

#### Scenario: Cancel leaves data unchanged

- **WHEN** the user cancels before a successful transfer
- **THEN** no accounts are added or updated
