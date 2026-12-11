use aes_gcm::aead::{Aead, KeyInit};
use aes_gcm::{Aes256Gcm, Nonce};
use hkdf::Hkdf;
use rand::RngCore;
use serde::{Deserialize, Serialize};
use sha2::Sha256;

use crate::model::{CoreError, PairingEnvelope};

const SALT_LEN: usize = 16;
const NONCE_LEN: usize = 12;
const KEY_LEN: usize = 32;
const INFO: &[u8] = b"totp-pairing-v1";

#[derive(Serialize, Deserialize)]
struct EnvelopeDocument {
    salt: String,
    nonce: String,
    ciphertext: String,
}

/// 生成 6 位数字配对码（000000–999999，左侧补零）。
pub(crate) fn generate_pairing_code() -> String {
    let mut bytes = [0u8; 4];
    rand::thread_rng().fill_bytes(&mut bytes);
    let value = u32::from_le_bytes(bytes) % 1_000_000;
    format!("{value:06}")
}

/// 用配对码封装明文（通常是 totp-backup JSON）。
pub(crate) fn seal(code: &str, plaintext: &[u8]) -> Result<PairingEnvelope, CoreError> {
    let mut salt = vec![0u8; SALT_LEN];
    let mut nonce_bytes = vec![0u8; NONCE_LEN];
    let mut rng = rand::thread_rng();
    rng.fill_bytes(&mut salt);
    rng.fill_bytes(&mut nonce_bytes);

    let key = derive_key(code, &salt)?;
    let cipher = Aes256Gcm::new_from_slice(&key).map_err(|_| CoreError::PairingAuth)?;
    let nonce = Nonce::from_slice(&nonce_bytes);
    let ciphertext = cipher
        .encrypt(nonce, plaintext)
        .map_err(|_| CoreError::PairingAuth)?;

    Ok(PairingEnvelope {
        salt,
        nonce: nonce_bytes,
        ciphertext,
    })
}

/// 用配对码解开信封；错码或篡改返回 `PairingAuth`。
pub(crate) fn open(code: &str, envelope: &PairingEnvelope) -> Result<Vec<u8>, CoreError> {
    if envelope.nonce.len() != NONCE_LEN || envelope.salt.is_empty() {
        return Err(CoreError::PairingEnvelope);
    }
    let key = derive_key(code, &envelope.salt)?;
    let cipher = Aes256Gcm::new_from_slice(&key).map_err(|_| CoreError::PairingAuth)?;
    let nonce = Nonce::from_slice(&envelope.nonce);
    cipher
        .decrypt(nonce, envelope.ciphertext.as_ref())
        .map_err(|_| CoreError::PairingAuth)
}

pub(crate) fn envelope_to_json(envelope: &PairingEnvelope) -> Result<String, CoreError> {
    let document = EnvelopeDocument {
        salt: base64_encode(&envelope.salt),
        nonce: base64_encode(&envelope.nonce),
        ciphertext: base64_encode(&envelope.ciphertext),
    };
    serde_json::to_string(&document).map_err(|_| CoreError::PairingEnvelope)
}

pub(crate) fn envelope_from_json(text: &str) -> Result<PairingEnvelope, CoreError> {
    let document: EnvelopeDocument =
        serde_json::from_str(text).map_err(|_| CoreError::PairingEnvelope)?;
    Ok(PairingEnvelope {
        salt: base64_decode(&document.salt)?,
        nonce: base64_decode(&document.nonce)?,
        ciphertext: base64_decode(&document.ciphertext)?,
    })
}

fn derive_key(code: &str, salt: &[u8]) -> Result<[u8; KEY_LEN], CoreError> {
    let hk = Hkdf::<Sha256>::new(Some(salt), code.as_bytes());
    let mut key = [0u8; KEY_LEN];
    hk.expand(INFO, &mut key).map_err(|_| CoreError::PairingAuth)?;
    Ok(key)
}

fn base64_encode(bytes: &[u8]) -> String {
    use base64::Engine;
    base64::engine::general_purpose::STANDARD.encode(bytes)
}

fn base64_decode(text: &str) -> Result<Vec<u8>, CoreError> {
    use base64::Engine;
    base64::engine::general_purpose::STANDARD
        .decode(text.trim())
        .map_err(|_| CoreError::PairingEnvelope)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pairing_code_is_six_digits() {
        for _ in 0..20 {
            let code = generate_pairing_code();
            assert_eq!(code.len(), 6);
            assert!(code.chars().all(|c| c.is_ascii_digit()));
        }
    }

    #[test]
    fn seal_open_round_trip() {
        let code = "123456";
        let plaintext = br#"{"format":"totp-backup","version":2,"accounts":[]}"#;
        let envelope = seal(code, plaintext).unwrap();
        let opened = open(code, &envelope).unwrap();
        assert_eq!(opened, plaintext);
    }

    #[test]
    fn wrong_code_fails() {
        let envelope = seal("123456", b"secret-payload").unwrap();
        assert_eq!(open("000000", &envelope).unwrap_err(), CoreError::PairingAuth);
    }

    #[test]
    fn tampered_ciphertext_fails() {
        let mut envelope = seal("654321", b"payload").unwrap();
        if let Some(byte) = envelope.ciphertext.first_mut() {
            *byte ^= 0xff;
        }
        assert_eq!(open("654321", &envelope).unwrap_err(), CoreError::PairingAuth);
    }

    #[test]
    fn json_envelope_round_trip() {
        let envelope = seal("111222", b"hello").unwrap();
        let json = envelope_to_json(&envelope).unwrap();
        let parsed = envelope_from_json(&json).unwrap();
        assert_eq!(open("111222", &parsed).unwrap(), b"hello");
    }

    #[test]
    fn invalid_json_envelope() {
        assert_eq!(
            envelope_from_json("not-json").unwrap_err(),
            CoreError::PairingEnvelope
        );
    }
}
