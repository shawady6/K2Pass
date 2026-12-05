//! PC → phone direction: the phone (Android app) serves its encrypted vault on port 8765 (see LanSyncServer.kt):
//!   GET /n -> nonce ; GET /v?a=<nonce>.<hex HMAC-SHA256(secret,"v|"+nonce)> -> vault file.
//! Outgoing connections are not blocked by the Windows firewall, which is why this direction is the reliable one.
use crate::mac_hex;
use sha2::{Digest, Sha256};
use subtle::ConstantTimeEq;
use std::io::{Read, Write};
use std::net::{SocketAddr, TcpStream, ToSocketAddrs};
use std::sync::mpsc;
use std::time::Duration;

pub const PHONE_PORT: u16 = 8765;
const MAX_PLAIN: u64 = 64 * 1024 * 1024;

#[derive(Debug, PartialEq)]
pub enum PullError {
    NoServer,
    Denied,
    /// Answer without a valid signature (old app version, or someone else answering on that port).
    Unsigned,
    Bad,
}

struct Resp {
    code: u16,
    headers: Vec<(String, String)>,
    body: Vec<u8>,
}

impl Resp {
    fn header(&self, name: &str) -> Option<&str> {
        self.headers.iter().find(|(k, _)| k.eq_ignore_ascii_case(name)).map(|(_, v)| v.as_str())
    }
    fn text(&self) -> String {
        String::from_utf8_lossy(&self.body).to_string()
    }
}

fn get(addr: &SocketAddr, path: &str, timeout: Duration) -> Option<Resp> {
    let mut s = TcpStream::connect_timeout(addr, timeout).ok()?;
    s.set_read_timeout(Some(Duration::from_secs(5))).ok()?;
    s.write_all(format!("GET {path} HTTP/1.1\r\nHost: {}\r\nConnection: close\r\n\r\n", addr.ip()).as_bytes()).ok()?;
    let mut raw = Vec::new();
    s.take(30 * 1024 * 1024).read_to_end(&mut raw).ok()?;
    let split = raw.windows(4).position(|w| w == b"\r\n\r\n")?;
    let head = String::from_utf8_lossy(&raw[..split]).to_string();
    let mut lines = head.lines();
    let code = lines.next()?.split_whitespace().nth(1)?.parse().ok()?;
    let headers = lines.filter_map(|l| l.split_once(':')).map(|(k, v)| (k.trim().to_string(), v.trim().to_string())).collect();
    Some(Resp { code, headers, body: raw[split + 4..].to_vec() })
}

/// True when one of the comma-separated MACs in `given` is the phone's signature over this exact answer
/// (`r|nonce|rev|sha256(body)`), i.e. it was made by a holder of the pairing secret.
pub fn verify_response(secret: &[u8], nonce: &str, rev: u64, body: &[u8], given: &str) -> bool {
    let hash = hex::encode(Sha256::digest(body));
    let want = mac_hex(secret, &format!("r|{nonce}|{rev}|{hash}"));
    let mut ok = false;
    for g in given.split(',') {
        ok |= bool::from(want.as_bytes().ct_eq(g.trim().to_ascii_lowercase().as_bytes()));
    }
    ok
}

/// Pulls and AUTHENTICATES the phone's vault. An answer without a valid `X-K2-Mac` is refused: anything on the Wi-Fi
/// could otherwise inject or roll back the vault.
pub fn pull(host: &str, port: u16, secret: &[u8]) -> Result<String, PullError> {
    let addr = (host, port).to_socket_addrs().ok().and_then(|mut a| a.next()).ok_or(PullError::NoServer)?;
    let n = get(&addr, "/n", Duration::from_millis(1500)).ok_or(PullError::NoServer)?;
    let nonce = n.text().trim().to_string();
    if n.code != 200 || nonce.len() != 32 {
        return Err(PullError::NoServer);
    }
    let r = get(&addr, &format!("/v?a={nonce}.{}", mac_hex(secret, &format!("v|{nonce}"))), Duration::from_millis(1500)).ok_or(PullError::NoServer)?;
    match r.code {
        200 => {}
        403 => return Err(PullError::Denied),
        _ => return Err(PullError::Bad),
    }
    let raw = if r.header("X-K2-Enc").map(|e| e.eq_ignore_ascii_case("gzip")).unwrap_or(false) {
        let mut out = Vec::new();
        flate2::read::GzDecoder::new(&r.body[..]).take(MAX_PLAIN).read_to_end(&mut out).map_err(|_| PullError::Bad)?;
        out
    } else {
        r.body.clone()
    };
    let rev: u64 = r.header("X-K2-Rev").and_then(|v| v.parse().ok()).unwrap_or(0);
    let mac = r.header("X-K2-Mac").ok_or(PullError::Unsigned)?;
    if !verify_response(secret, &nonce, rev, &raw, mac) {
        return Err(PullError::Unsigned);
    }
    let body = String::from_utf8(raw).map_err(|_| PullError::Bad)?;
    if body.contains("\"wk\"") && body.contains("\"data\"") {
        Ok(body)
    } else {
        Err(PullError::Bad)
    }
}

/// Scans every host of the given /24 prefixes ("192.168.1") for an open `port` (fast TCP connect), then pulls from each responder
/// with each secret. Returns (ip, vault) of the first that accepts.
pub fn find_phone(prefixes: &[String], port: u16, secrets: &[Vec<u8>]) -> Option<(String, String)> {
    let (tx, rx) = mpsc::channel();
    let mut n = 0;
    for p in prefixes {
        for h in 1..=254u8 {
            let ip = format!("{p}.{h}");
            let tx = tx.clone();
            n += 1;
            std::thread::spawn(move || {
                let ok = format!("{ip}:{port}").parse::<SocketAddr>().ok().map(|a| TcpStream::connect_timeout(&a, Duration::from_millis(400)).is_ok()).unwrap_or(false);
                let _ = tx.send(if ok { Some(ip) } else { None });
            });
        }
    }
    drop(tx);
    let mut hits = Vec::new();
    for _ in 0..n {
        if let Ok(Some(ip)) = rx.recv() {
            hits.push(ip);
        }
    }
    for ip in hits {
        for s in secrets {
            if let Ok(v) = pull(&ip, port, s) {
                return Some((ip, v));
            }
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::TcpListener;
    use std::io::Write as _;

    /// Minimal stand-in for the Android server (same protocol as LanSyncServer.kt: gzip + X-K2-Mac).
    fn fake_phone_mode(secret: Vec<u8>, sign: bool) -> u16 {
        let l = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = l.local_addr().unwrap().port();
        std::thread::spawn(move || {
            for s in l.incoming() {
                let mut s = s.unwrap();
                let mut buf = [0u8; 2048];
                let n = s.read(&mut buf).unwrap_or(0);
                let req = String::from_utf8_lossy(&buf[..n]).to_string();
                let line = req.lines().next().unwrap_or("").to_string();
                let nonce = "00112233445566778899aabbccddeeff";
                if line.starts_with("GET /n") {
                    let _ = s.write_all(format!("HTTP/1.1 200 X\r\nContent-Length: 32\r\nConnection: close\r\n\r\n{nonce}").as_bytes());
                } else if line.contains(&format!("a={nonce}.{}", mac_hex(&secret, &format!("v|{nonce}")))) {
                    let body = br#"{"v":1,"rev":7,"wk":"a","data":"b"}"#;
                    let mut gz = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::default());
                    gz.write_all(body).unwrap();
                    let gz = gz.finish().unwrap();
                    let hash = hex::encode(Sha256::digest(body));
                    let mac = if sign { mac_hex(&secret, &format!("r|{nonce}|7|{hash}")) } else { "00".into() };
                    let h = format!("HTTP/1.1 200 X\r\nContent-Length: {}\r\nX-K2-Enc: gzip\r\nX-K2-Rev: 7\r\nX-K2-Mac: bad,{mac}\r\nConnection: close\r\n\r\n", gz.len());
                    let _ = s.write_all(h.as_bytes());
                    let _ = s.write_all(&gz);
                } else {
                    let _ = s.write_all(b"HTTP/1.1 403 X\r\nContent-Length: 6\r\nConnection: close\r\n\r\ndenied");
                }
            }
        });
        port
    }
    fn fake_phone(secret: Vec<u8>) -> u16 {
        fake_phone_mode(secret, true)
    }

    #[test]
    fn pulls_with_the_right_secret_only() {
        let secret: Vec<u8> = (0..32).collect();
        let port = fake_phone(secret.clone());
        assert_eq!(pull("127.0.0.1", port, &secret).unwrap(), r#"{"v":1,"rev":7,"wk":"a","data":"b"}"#);
        assert_eq!(pull("127.0.0.1", port, &[9u8; 32]), Err(PullError::Denied));
        assert_eq!(pull("127.0.0.1", 1, &secret), Err(PullError::NoServer));
    }

    #[test]
    fn unsigned_or_forged_answers_are_refused() {
        let secret: Vec<u8> = (0..32).collect();
        let port = fake_phone_mode(secret.clone(), false);
        assert_eq!(pull("127.0.0.1", port, &secret), Err(PullError::Unsigned));
        assert!(!verify_response(&secret, "n", 1, b"x", "zz"));
    }

    #[test]
    fn scan_finds_the_phone_among_254_hosts() {
        let secret: Vec<u8> = (0..32).collect();
        let port = fake_phone(secret.clone());
        // 127.0.0.1 is host .1 of 127.0.0.x
        let hit = find_phone(&["127.0.0".to_string()], port, &[vec![5u8; 32], secret]);
        assert_eq!(hit.map(|h| h.0), Some("127.0.0.1".to_string()));
        assert!(find_phone(&["127.0.0".to_string()], port, &[vec![5u8; 32]]).is_none());
    }
}
