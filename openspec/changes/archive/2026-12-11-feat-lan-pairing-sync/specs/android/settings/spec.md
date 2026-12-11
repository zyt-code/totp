# Spec Delta

## ADDED Requirements

### Requirement: LAN receive entry

The settings screen MUST offer a "从电脑接收" action that starts the `android/lan-pairing` receive flow. Cancelling before a transfer completes MUST leave the account store unchanged.

#### Scenario: Opens receive flow

- **WHEN** the user activates "从电脑接收"
- **THEN** the LAN receive flow starts

#### Scenario: Cancel leaves data unchanged

- **WHEN** the user cancels before a successful transfer
- **THEN** no accounts are added or updated

## MODIFIED Requirements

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
