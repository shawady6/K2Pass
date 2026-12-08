//! Discovery by announcement (the LocalSend idea): every paired device periodically says "I am here, port N" on the local
//! network, by UDP multicast AND by subnet broadcast (one of them usually gets through when the other is filtered).
//! Text format: `k2pass1|<role>|<port>|<tag>`; tag = first 16 hex of HMAC(secret, "disc|<role>|<port>"), so only holders of
//! the pairing secret recognise it and the secret itself never travels. Authentication of the real exchange is unchanged
//! (single-use nonce + HMAC); this only tells devices WHERE to connect.
use crate::mac_hex;
use std::net::{Ipv4Addr, SocketAddr, SocketAddrV4, UdpSocket};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

pub const DISC_PORT: u16 = 53318;
pub const GROUP: Ipv4Addr = Ipv4Addr::new(224, 0, 0, 167);

pub fn encode(secret: &[u8], role: &str, port: u16) -> String {
    format!("k2pass1|{role}|{port}|{}", &mac_hex(secret, &format!("disc|{role}|{port}"))[..16])
}

/// (role, port) when the datagram is a valid announcement signed by one of `secrets`.
pub fn decode(text: &str, secrets: &[Vec<u8>]) -> Option<(String, u16)> {
    let mut p = text.trim().split('|');
    if p.next()? != "k2pass1" {
        return None;
    }
    let role = p.next()?.to_string();
    let port: u16 = p.next()?.parse().ok()?;
    let tag = p.next()?;
    if p.next().is_some() || role.len() > 8 {
        return None;
    }
    secrets.iter().any(|s| mac_hex(s, &format!("disc|{role}|{port}"))[..16] == *tag).then_some((role, port))
}

pub struct Handle {
    stop: Arc<AtomicBool>,
    /// Announcements received from peers: count and the last (ip, role, when).
    pub heard: Arc<AtomicU64>,
    pub last: Arc<Mutex<Option<(String, String, Instant)>>>,
}

impl Handle {
    pub fn stop(&self) {
        self.stop.store(true, Ordering::Relaxed);
    }
}

/// Starts announcing as `role` on `port` and listening for peers. `ips()` returns this machine's private IPv4 addresses
/// (re-read every round, networks change). `on_peer(ip, port, role)` runs for every valid announcement from the other role.
pub fn start(
    role: &'static str,
    port: u16,
    secrets: Vec<Vec<u8>>,
    ips: fn() -> Vec<String>,
    on_peer: impl Fn(String, u16, String) + Send + 'static,
) -> Result<Handle, String> {
    let stop = Arc::new(AtomicBool::new(false));
    let heard = Arc::new(AtomicU64::new(0));
    let last: Arc<Mutex<Option<(String, String, Instant)>>> = Arc::new(Mutex::new(None));

    // a previous instance may still be releasing the port (its read timeout is 700 ms)
    let mut bound = UdpSocket::bind(("0.0.0.0", DISC_PORT));
    for _ in 0..5 {
        if bound.is_ok() {
            break;
        }
        std::thread::sleep(Duration::from_millis(300));
        bound = UdpSocket::bind(("0.0.0.0", DISC_PORT));
    }
    let rx = bound.map_err(|e| e.to_string())?;
    rx.set_read_timeout(Some(Duration::from_millis(700))).ok();
    for ip in ips().iter().filter_map(|i| i.parse::<Ipv4Addr>().ok()) {
        let _ = rx.join_multicast_v4(&GROUP, &ip);
    }
    let _ = rx.join_multicast_v4(&GROUP, &Ipv4Addr::UNSPECIFIED);

    // sender
    {
        let (stop, secrets) = (stop.clone(), secrets.clone());
        std::thread::spawn(move || {
            while !stop.load(Ordering::Relaxed) {
                for ip in ips().iter().filter_map(|i| i.parse::<Ipv4Addr>().ok()) {
                    let Ok(s) = UdpSocket::bind(SocketAddr::V4(SocketAddrV4::new(ip, 0))) else { continue };
                    let _ = s.set_broadcast(true);
                    let o = ip.octets();
                    let targets = [
                        SocketAddrV4::new(GROUP, DISC_PORT),
                        SocketAddrV4::new(Ipv4Addr::new(o[0], o[1], o[2], 255), DISC_PORT),
                        SocketAddrV4::new(Ipv4Addr::BROADCAST, DISC_PORT),
                    ];
                    for sec in &secrets {
                        let msg = encode(sec, role, port);
                        for t in targets {
                            let _ = s.send_to(msg.as_bytes(), t);
                        }
                    }
                }
                for _ in 0..8 {
                    if stop.load(Ordering::Relaxed) {
                        return;
                    }
                    std::thread::sleep(Duration::from_millis(500));
                }
            }
        });
    }
    // receiver
    {
        let (stop, heard, last) = (stop.clone(), heard.clone(), last.clone());
        std::thread::spawn(move || {
            let mut buf = [0u8; 256];
            while !stop.load(Ordering::Relaxed) {
                let Ok((n, from)) = rx.recv_from(&mut buf) else { continue };
                let Some((r, p)) = decode(&String::from_utf8_lossy(&buf[..n]), &secrets) else { continue };
                if r == role {
                    continue; // our own echo (or a second device of the same kind)
                }
                heard.fetch_add(1, Ordering::Relaxed);
                let ip = from.ip().to_string();
                *last.lock().unwrap() = Some((ip.clone(), r.clone(), Instant::now()));
                on_peer(ip, p, r);
            }
        });
    }
    Ok(Handle { stop, heard, last })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn announcement_roundtrip_and_wrong_secret() {
        let s: Vec<u8> = (0..32).collect();
        let m = encode(&s, "phone", 8765);
        assert_eq!(decode(&m, &[vec![9u8; 32], s.clone()]), Some(("phone".into(), 8765)));
        assert_eq!(decode(&m, &[vec![9u8; 32]]), None);
        assert_eq!(decode("k2pass1|phone|8765|0000000000000000", &[s.clone()]), None);
        assert_eq!(decode("garbage", &[s.clone()]), None);
        // a tag for one port is not valid for another
        let other = m.replace("8765", "9999");
        assert_eq!(decode(&other, &[s]), None);
    }
}
