use crate::model::{AccountParams, MergeResult, ParsedAccount};

/// 按 secret 字节合并：同 secret 更新展示字段与算法参数并保留 local id；新 secret 进入 to_add。
pub(crate) fn merge_accounts(
    local: Vec<AccountParams>,
    incoming: Vec<ParsedAccount>,
) -> MergeResult {
    let mut to_add = Vec::new();
    let mut to_update = Vec::new();
    let mut added = 0i32;
    let mut updated = 0i32;
    let mut unchanged = 0i32;

    for account in incoming {
        match local.iter().find(|existing| existing.secret == account.secret) {
            Some(existing) => {
                let names_changed = existing.issuer != account.issuer
                    || existing.account_name != account.account_name;
                let params_changed = existing.algorithm != account.algorithm
                    || existing.digits != account.digits
                    || existing.period != account.period;
                if names_changed || params_changed {
                    to_update.push(AccountParams {
                        id: existing.id.clone(),
                        issuer: account.issuer,
                        account_name: account.account_name,
                        secret: existing.secret.clone(),
                        algorithm: account.algorithm,
                        digits: account.digits,
                        period: account.period,
                    });
                    updated += 1;
                } else {
                    unchanged += 1;
                }
            }
            None => {
                to_add.push(account);
                added += 1;
            }
        }
    }

    MergeResult {
        to_add,
        to_update,
        added,
        updated,
        unchanged,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::HashAlgorithm;

    fn local(id: &str, issuer: &str, account_name: &str, secret: &[u8]) -> AccountParams {
        AccountParams {
            id: id.into(),
            issuer: issuer.into(),
            account_name: account_name.into(),
            secret: secret.to_vec(),
            algorithm: HashAlgorithm::Sha1,
            digits: 6,
            period: 30,
        }
    }

    fn incoming(issuer: &str, account_name: &str, secret: &[u8]) -> ParsedAccount {
        ParsedAccount {
            issuer: issuer.into(),
            account_name: account_name.into(),
            secret: secret.to_vec(),
            algorithm: HashAlgorithm::Sha1,
            digits: 6,
            period: 30,
        }
    }

    #[test]
    fn matching_secret_updates_names_only() {
        let result = merge_accounts(
            vec![local("1", "GitHub", "old", b"secret-a")],
            vec![incoming("GitHub", "new", b"secret-a")],
        );
        assert_eq!(result.updated, 1);
        assert_eq!(result.added, 0);
        assert_eq!(result.unchanged, 0);
        assert_eq!(result.to_update.len(), 1);
        assert_eq!(result.to_update[0].id, "1");
        assert_eq!(result.to_update[0].account_name, "new");
        assert!(result.to_add.is_empty());
    }

    #[test]
    fn new_secret_is_added() {
        let result = merge_accounts(
            vec![local("1", "GitHub", "ada", b"secret-a")],
            vec![incoming("Acme", "bob", b"secret-b")],
        );
        assert_eq!(result.added, 1);
        assert_eq!(result.updated, 0);
        assert_eq!(result.to_add.len(), 1);
        assert_eq!(result.to_add[0].secret, b"secret-b");
    }

    #[test]
    fn local_only_accounts_are_kept() {
        let local_accounts = vec![
            local("1", "GitHub", "ada", b"secret-a"),
            local("2", "Keep", "me", b"secret-keep"),
        ];
        let result = merge_accounts(
            local_accounts.clone(),
            vec![incoming("GitHub", "ada", b"secret-a")],
        );
        assert_eq!(result.unchanged, 1);
        assert_eq!(result.added, 0);
        assert_eq!(result.updated, 0);
        // 本地独有账户不出现在 to_add/to_update，由宿主原样保留
        assert!(result.to_add.is_empty());
        assert!(result.to_update.is_empty());
    }

    #[test]
    fn identical_duplicate_is_unchanged() {
        let result = merge_accounts(
            vec![local("1", "GitHub", "ada", b"secret-a")],
            vec![incoming("GitHub", "ada", b"secret-a")],
        );
        assert_eq!(result.unchanged, 1);
        assert_eq!(result.updated, 0);
        assert_eq!(result.added, 0);
        assert!(result.to_update.is_empty());
        assert!(result.to_add.is_empty());
    }

    #[test]
    fn incoming_algorithm_wins_and_counts_as_update() {
        let mut incoming = incoming("GitHub", "ada", b"secret-a");
        incoming.algorithm = HashAlgorithm::Sha256;
        incoming.digits = 8;
        incoming.period = 45;
        let result = merge_accounts(vec![local("1", "GitHub", "ada", b"secret-a")], vec![incoming]);
        assert_eq!(result.updated, 1);
        assert_eq!(result.to_update[0].algorithm, HashAlgorithm::Sha256);
        assert_eq!(result.to_update[0].digits, 8);
        assert_eq!(result.to_update[0].period, 45);
    }
}
