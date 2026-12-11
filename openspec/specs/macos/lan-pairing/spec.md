# macos/lan-pairing Specification

## Purpose
让 macOS 在用户主动发起时，通过同网临时配对把本地 TOTP 账户加密发送到 Android，传完即停，不维持后台同步。

## Requirements

### Requirement: Start LAN send session

The settings UI MUST offer a "发送到手机" action. Activating it MUST export the current accounts as a `totp-backup` v2 document, create a short-lived pairing session with a six-digit pairing code, bind a local-network listener, and show a QR code plus the pairing code. Cancelling MUST stop the listener and discard the session without sending data.

#### Scenario: Confirmed start shows code and QR

- **WHEN** the user starts "发送到手机" and the listener binds successfully
- **THEN** the UI shows a six-digit pairing code and a QR that encodes the session endpoint and code material needed for Android to connect

#### Scenario: Cancel stops listening

- **WHEN** the user cancels an active send session
- **THEN** the listener is closed and no further clients can fetch the payload

### Requirement: Ephemeral encrypted transfer

While a send session is active, the host MUST serve the backup payload only to a client that presents the correct pairing code (or material derived from it). The payload MUST NOT be served in cleartext on the wire. The session MUST end after a successful transfer, after an idle timeout of at most 120 seconds, or when the user cancels — whichever comes first — and MUST close the listener in every case.

#### Scenario: Wrong code is rejected

- **WHEN** a client connects with an incorrect pairing code
- **THEN** the host does not return the backup payload

#### Scenario: Success closes the session

- **WHEN** a client with the correct code completes a transfer
- **THEN** the host closes the listener and the send UI returns to idle

#### Scenario: Timeout closes the session

- **WHEN** no successful transfer occurs within the session timeout
- **THEN** the host closes the listener and indicates the session expired

### Requirement: No background networking

Outside an active user-started send session, the macOS app MUST NOT keep a LAN listener open for pairing.

#### Scenario: Idle after settings close

- **WHEN** no send session is active
- **THEN** no pairing listener is bound
