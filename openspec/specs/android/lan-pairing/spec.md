# android/lan-pairing Specification

## Purpose
让 Android 在用户主动发起时，扫码加入 Mac 的临时局域网配对会话，拉取加密备份并按 secret 合并入库，不维持后台同步。

## Requirements

### Requirement: Start LAN receive flow

The settings UI MUST offer a "从电脑接收" action that opens a receive flow. The flow MUST let the user scan the Mac pairing QR (reusing camera capture) or otherwise obtain the session endpoint and pairing code, then connect only while that flow is active.

#### Scenario: Entry from settings

- **WHEN** the user chooses "从电脑接收"
- **THEN** the app opens the receive flow ready to scan or enter pairing details

#### Scenario: Leaving the flow stops networking for pairing

- **WHEN** the user leaves or cancels the receive flow before a transfer completes
- **THEN** the app abandons the in-progress pairing connection and does not keep fetching

### Requirement: Authenticated pull and merge

After obtaining a valid session endpoint and pairing code from the Mac QR, the app MUST authenticate with that code, download the encrypted backup, decrypt it into a `totp-backup` v2 document, and merge accounts using the `totp-core` secret-based merge rules. On success it MUST report how many accounts were added and how many were updated. A wrong code, unreachable host, or undecryptable payload MUST save nothing and show a readable error.

#### Scenario: Successful merge

- **WHEN** the Mac session is valid and the decrypted backup contains one new secret and one secret already stored locally with a different name
- **THEN** one account is added, one is updated, and the result reports those counts

#### Scenario: Wrong pairing code

- **WHEN** the user supplies an incorrect pairing code for the session
- **THEN** no accounts are saved and the UI shows an authentication or pairing error

#### Scenario: Host unreachable

- **WHEN** the scanned endpoint cannot be reached on the local network
- **THEN** no accounts are saved and the UI shows a connection error

### Requirement: Pairing uses network only during receive

The receive flow MAY use the network only while the user is in that flow or completing the transfer. The app MUST NOT run a background pairing listener or keep a persistent sync connection after the flow ends.

#### Scenario: After success returns to settings

- **WHEN** a transfer completes successfully
- **THEN** the receive flow ends and no pairing connection remains open
