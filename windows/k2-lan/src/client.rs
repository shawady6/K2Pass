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

#[derive(Debug, PartialEq)]
pub enum PullError {
    NoServer,
    Denied,
    /// Answer without a valid signature (old app version, or someone else on that port).
    Unsigned,
    /// The phone has its vault locked; retry later.
    Locked,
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

fn request(addr: &SocketAddr, head: &str, body: &[u8], timeout: Duration) -> Option<Resp> {
    let mut s = TcpStream::connect_timeout(addr, timeout).ok()?;
    s.set_read_timeout(Some(Duration::from_secs(8))).ok()?;
    s.write_all(head.as_bytes()).ok()?;
    s.write_all(body).ok()?;
    let mut raw = Vec::new();
    s.take(30 * 1024 * 1024).read_to_end(&mut raw).ok()?;
    let split = raw.windows(4).position(|w| w == b"\r\n\r\n")?;
    let head = String::from_utf8_lossy(&raw[..split]).to_string();
    let mut lines = head.lines();
    let code = lines.next()?.split_whitespace().nth(1)?.parse().ok()?;
    let headers = lines.filter_map(|l| l.split_once(':')).map(|(k, v)| (k.trim().to_string(), v.trim().to_string())).collect();
    Some(Resp { code, headers, body: raw[split + 4..].to_vec() })
}

fn get(addr: &SocketAddr, path: &str, timeout: Duration) -> Option<Resp> {
    request(addr, &format!("GET {path} HTTP/1.1\r\nHost: {}\r\nConnection: close\r\n\r\n", addr.ip()), &[], timeout)
}

/// Signature over a /v answer: HMAC(secret, "r|<nonce>|<sha256hex(body)>") (same as LanSyncServer.responseMac on the phone).
pub fn response_mac(secret: &[u8], nonce: &str, body: &[u8]) -> String {
    mac_hex(secret, &format!("r|{nonce}|{}", hex::encode(Sha256::digest(body))))
}

/// True when one of the comma-separated MACs in `given` is valid for this answer.
pub fn verify_response(secret: &[u8], nonce: &str, body: &[u8], given: &str) -> bool {
    let want = response_mac(secret, nonce, body);
    let mut ok = false;
    for g in given.split(',') {
        ok |= bool::from(want.as_bytes().ct_eq(g.trim().to_ascii_lowercase().as_bytes()));
    }
    ok
}

fn nonce_of(addr: &SocketAddr) -> Result<String, PullError> {
    let n = get(addr, "/n", Duration::from_millis(1500)).ok_or(PullError::NoServer)?;
    let nonce = n.text().trim().to_string();
    if n.code != 200 || nonce.len() != 32 {
        return Err(PullError::NoServer);
    }
    Ok(nonce)
}

fn resolve(host: &str, port: u16) -> Result<SocketAddr, PullError> {
    (host, port).to_socket_addrs().ok().and_then(|mut a| a.next()).ok_or(PullError::NoServer)
}

/// Pulls and AUTHENTICATES the phone's vault: an answer without a valid `X-K2-Mac` is refused (`Unsigned`),
/// otherwise anything on the Wi-Fi could feed us a fake vault.
pub fn pull(host: &str, port: u16, secret: &[u8]) -> Result<String, PullError> {
    let addr = resolve(host, port)?;
    let nonce = nonce_of(&addr)?;
    let r = get(&addr, &format!("/v?a={nonce}.{}", mac_hex(secret, &format!("v|{nonce}"))), Duration::from_millis(1500)).ok_or(PullError::NoServer)?;
    match r.code {
        200 => {}
        403 => return Err(PullError::Denied),
        _ => return Err(PullError::Bad),
    }
    let mac = r.header("X-K2-Mac").ok_or(PullError::Unsigned)?;
    if !verify_response(secret, &nonce, &r.body, mac) {
        return Err(PullError::Unsigned);
    }
    let body = r.text();
    if body.contains("\"wk\"") && body.contains("\"data\"") {
        Ok(body)
    } else {
        Err(PullError::Bad)
    }
}

/// PC → phone: send our (merged) vault file to the phone's server. Outgoing, so the Windows firewall does not matter.
/// `Locked` = the phone has the vault locked (or could not merge); try again later.
pub fn push(host: &str, port: u16, secret: &[u8], vault: &str) -> Result<(), PullError> {
    let addr = resolve(host, port)?;
    let nonce = nonce_of(&addr)?;
    let head = format!(
        "POST /push?a={nonce}.{} HTTP/1.1\r\nHost: {}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
        mac_hex(secret, &format!("p|{nonce}")),
        addr.ip(),
        vault.len()
    );
    let r = request(&addr, &head, vault.as_bytes(), Duration::from_millis(1500)).ok_or(PullError::NoServer)?;
    match r.code {
        200 => Ok(()),
        403 => Err(PullError::Denied),
        409 => Err(PullError::Locked),
        _ => Err(PullError::Bad),
    }
}

/// Hosts of the given /24 prefixes ("192.168.1") that accept a TCP connection on `port` (fast parallel connect).
pub fn scan_open(prefixes: &[String], port: u16) -> Vec<String> {
    let (tx, rx) = mpsc::channel();
    let mut n = 0;
    for p in prefixes {
        for h in 1..=254u8 {
            let ip = format!("{p}.{h}");
            let tx = tx.clone();
            n += 1;
            std::thread::spawn(move || {
                let ok = format!("{ip}:{port}").parse::<SocketAddr>().ok().map(|a| TcpStream::connect_timeout(&a, Duration::from_millis(800)).is_ok()).unwrap_or(false);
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
    hits
}

/// Scans the /24 prefixes for an open `port`, then pulls from each responder with each secret.
/// Returns (ip, vault) of the first that accepts.
pub fn find_phone(prefixes: &[String], port: u16, secrets: &[Vec<u8>]) -> Option<(String, String)> {
    for ip in scan_open(prefixes, port) {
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

    /// Minimal stand-in for the Android server (same protocol as LanSyncServer.kt: signed /v, POST /push).
    fn fake_phone_mode(secret: Vec<u8>, sign: bool, locked: bool, got: std::sync::Arc<std::sync::Mutex<Vec<String>>>) -> u16 {
        let l = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = l.local_addr().unwrap().port();
        std::thread::spawn(move || {
            for s in l.incoming() {
                let mut s = s.unwrap();
                let mut buf = vec![0u8; 65536];
                std::thread::sleep(Duration::from_millis(100));   // head and body arrive in separate writes
                let n = s.read(&mut buf).unwrap_or(0);
                let req = String::from_utf8_lossy(&buf[..n]).to_string();
                let line = req.lines().next().unwrap_or("").to_string();
                let nonce = "00112233445566778899aabbccddeeff";
                if line.starts_with("GET /n") {
                    let _ = s.write_all(format!("HTTP/1.1 200 X\r\nContent-Length: 32\r\nConnection: close\r\n\r\n{nonce}").as_bytes());
                } else if line.starts_with("POST /push") {
                    let ok = line.contains(&format!("a={nonce}.{}", mac_hex(&secret, &format!("p|{nonce}"))));
                    let code = if !ok { 403 } else if locked { 409 } else { 200 };
                    if code == 200 {
                        got.lock().unwrap().push(req.split("\r\n\r\n").nth(1).unwrap_or("").to_string());
                    }
                    let _ = s.write_all(format!("HTTP/1.1 {code} X\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok").as_bytes());
                } else if line.contains(&format!("a={nonce}.{}", mac_hex(&secret, &format!("v|{nonce}")))) {
                    let body = br#"{"v":1,"wk":"a","data":"b"}"#;
                    let mac = if sign { response_mac(&secret, nonce, body) } else { "00".into() };
                    let h = format!("HTTP/1.1 200 X\r\nContent-Length: {}\r\nX-K2-Mac: bad,{mac}\r\nConnection: close\r\n\r\n", body.len());
                    let _ = s.write_all(h.as_bytes());
                    let _ = s.write_all(body);
                } else {
                    let _ = s.write_all(b"HTTP/1.1 403 X\r\nContent-Length: 6\r\nConnection: close\r\n\r\ndenied");
                }
            }
        });
        port
    }
    fn fake_phone(secret: Vec<u8>) -> u16 {
        fake_phone_mode(secret, true, false, Default::default())
    }

    #[test]
    fn pulls_with_the_right_secret_only() {
        let secret: Vec<u8> = (0..32).collect();
        let port = fake_phone(secret.clone());
        assert_eq!(pull("127.0.0.1", port, &secret).unwrap(), r#"{"v":1,"wk":"a","data":"b"}"#);
        assert_eq!(pull("127.0.0.1", port, &[9u8; 32]), Err(PullError::Denied));
        assert_eq!(pull("127.0.0.1", 1, &secret), Err(PullError::NoServer));
    }

    #[test]
    fn unsigned_or_forged_answers_are_refused() {
        let secret: Vec<u8> = (0..32).collect();
        let port = fake_phone_mode(secret.clone(), false, false, Default::default());
        assert_eq!(pull("127.0.0.1", port, &secret), Err(PullError::Unsigned));
        assert!(!verify_response(&secret, "n", b"x", "zz"));
    }

    #[test]
    fn push_reaches_the_phone_or_reports_denied_and_locked() {
        let secret: Vec<u8> = (0..32).collect();
        let got: std::sync::Arc<std::sync::Mutex<Vec<String>>> = Default::default();
        let port = fake_phone_mode(secret.clone(), true, false, got.clone());
        let v = r#"{"v":1,"wk":"x","data":"y"}"#;
        assert_eq!(push("127.0.0.1", port, &secret, v), Ok(()));
        assert_eq!(got.lock().unwrap().as_slice(), &[v.to_string()]);
        assert_eq!(push("127.0.0.1", port, &[9u8; 32], v), Err(PullError::Denied));
        let locked = fake_phone_mode(secret.clone(), true, true, Default::default());
        assert_eq!(push("127.0.0.1", locked, &secret, v), Err(PullError::Locked));
        assert_eq!(push("127.0.0.1", 1, &secret, v), Err(PullError::NoServer));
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
