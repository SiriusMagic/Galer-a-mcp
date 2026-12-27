//! Copias exactas: la huella de lo que hay dentro del archivo. Con 256 bits, dos archivos distintos no coinciden.

use std::io::{self, Read};

/// BLAKE3 de los primeros `tope` bytes (o de todo, con `u64::MAX`), con cuántos se leyeron.
pub fn contenido(de: impl Read, tope: u64) -> io::Result<([u8; 32], u64)> {
    let (mut h, mut de, mut b, mut n) = (blake3::Hasher::new(), de.take(tope), vec![0u8; 128 << 10], 0u64);
    loop {
        match de.read(&mut b) {
            Ok(0) => return Ok((*h.finalize().as_bytes(), n)),
            Ok(k) => { h.update(&b[..k]); n += k as u64 }
            Err(e) if e.kind() == io::ErrorKind::Interrupted => {}
            Err(e) => return Err(e),
        }
    }
}
