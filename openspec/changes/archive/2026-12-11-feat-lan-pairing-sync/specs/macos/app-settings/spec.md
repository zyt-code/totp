# Spec Delta

## MODIFIED Requirements

### Requirement: About and storage status

The settings window MUST show the app name, the version "v2.0.0", and a status line that states local Keychain encrypted storage and that the app is offline by default but can open a temporary LAN pairing session when the user starts one. The status line MUST NOT claim absolute zero network permission.

#### Scenario: About section

- **WHEN** the settings window is shown
- **THEN** the app name, "v2.0.0", and a status line describing Keychain storage plus default-offline with optional temporary LAN pairing are visible
