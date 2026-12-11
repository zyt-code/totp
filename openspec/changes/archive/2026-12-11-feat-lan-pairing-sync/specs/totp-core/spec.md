# Spec Delta

## ADDED Requirements

### Requirement: Merge accounts by secret

The core MUST merge a local account list with incoming parsed accounts by comparing secret bytes, preserve local-only accounts, and report counts for newly added, updated, and unchanged-matched accounts (plus invalid skips when applicable).

#### Scenario: Matching secret updates names only

- **WHEN** local and incoming accounts share the same secret bytes but different site or account names
- **THEN** the merge keeps one account with that secret, applies the incoming names, and reports one update

#### Scenario: New secret is added

- **WHEN** an incoming account has secret bytes that no local account has
- **THEN** the merge reports it as newly added

#### Scenario: Local-only accounts are kept

- **WHEN** a local account's secret does not appear in the incoming list
- **THEN** that account remains in the merged set and is not counted as removed

#### Scenario: Identical duplicate is unchanged

- **WHEN** an incoming account matches a local account on secret, site name, and account name
- **THEN** the merge reports it as unchanged-matched and does not create another account
