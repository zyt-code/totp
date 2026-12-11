# Spec Delta

## MODIFIED Requirements

### Requirement: Import JSON backup

The settings window MUST offer an "导入备份（JSON）" action using an open panel. The chosen file MUST be parsed using the JSON backup format defined by `totp-core` and merged into the local store using the `totp-core` secret-based merge rules. Corrupted entries MUST be skipped without stopping valid accounts. The app MUST report newly added, updated, and skipped counts in an alert. Invalid file format or version MUST save nothing and display the format error. Cancelling the picker MUST leave all stores untouched.

#### Scenario: Valid JSON backup imports accounts

- **WHEN** the user selects a valid JSON backup containing 2 accounts whose secrets are not already stored
- **THEN** both accounts are saved and an alert reports them as newly added

#### Scenario: Matching secrets update names

- **WHEN** the backup contains an account whose secret matches a local account but with a different site or account name
- **THEN** the local names are updated, no duplicate account is created, and the alert reports an update

#### Scenario: Corrupted entries are skipped

- **WHEN** the backup contains 2 valid accounts and 1 invalid entry
- **THEN** the 2 valid accounts are merged, 1 is skipped, and an alert reports the merge and skip counts

#### Scenario: Non-JSON or unsupported version rejected

- **WHEN** the chosen file is not a valid 2.0 JSON backup
- **THEN** no account is saved and an alert shows the format error

#### Scenario: Cancelled import

- **WHEN** the user cancels the file picker
- **THEN** no account is saved and the store remains unchanged
