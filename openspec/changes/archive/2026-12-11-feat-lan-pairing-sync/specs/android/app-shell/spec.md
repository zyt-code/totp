# Spec Delta

## REMOVED Requirements

### Requirement: Offline manifest

**Reason**: LAN pairing needs local-network connectivity; absolute zero-`INTERNET` is incompatible with that flow.

**Migration**: Replaced by "Network manifest for pairing" below. Dangerous permission remains `CAMERA` only; network use stays limited to an active receive flow.

## ADDED Requirements

### Requirement: Network manifest for pairing

The packaged app MAY declare the `INTERNET` permission so the LAN pairing receive flow can connect to a Mac on the local network. The only dangerous permission it declares MUST be `CAMERA`. The app MUST NOT use the network except when the user has an active pairing receive flow (see `android/lan-pairing`).

#### Scenario: Camera remains the only dangerous permission

- **WHEN** the packaged manifest is inspected
- **THEN** it contains `CAMERA` as a dangerous permission and does not add other dangerous permissions for pairing

#### Scenario: Internet allowed for pairing

- **WHEN** the packaged manifest is inspected
- **THEN** it may contain the `INTERNET` permission required for LAN pairing
