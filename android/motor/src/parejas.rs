//! Junta las huellas que se parecen. Cada grupo tiene una foto central y todas las demás se parecen a **ella**: así una cadena
//! de parecidos no acaba uniendo dos fotos que no tienen nada que ver.
//!
//! Los límites salen de medir 2.500 fotos y 482 capturas distintas, y diez cambios de cada una (`examples/calibra.rs`).

use crate::huella::{LARGO, VERSION};
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering::Relaxed};

/// Bits distintos (de 512), y cuánto puede cambiar la luz y el color de una casilla de 4×4 (de 255).
struct Limite { bits: u32, luz: u8, color: u8 }
const NORMAL: Limite = Limite { bits: 96, luz: 44, color: 22 };
/// Hechas con menos de [`SEGUIDAS_MS`] entre una y otra: la misma escena con la mano movida.
const SEGUIDAS: Limite = Limite { bits: 150, luz: 60, color: 24 };
pub const SEGUIDAS_MS: i64 = 60_000;
/// Capturas de pantalla: dos conversaciones distintas se ven casi igual en pequeño.
const CAPTURAS: Limite = Limite { bits: 16, luz: 8, color: 6 };
/// Con menos contraste (cielo, pared, bolsillo) los bits son ruido: no se compara.
const LISA: u8 = 6;

/// Lo que se compara, junto en memoria.
struct Foto { bits: [u64; 8], color: [u8; 48], ms: i64, media: u8, captura: bool, vale: bool }

fn se_parecen(a: &Foto, b: &Foto) -> bool {
    if a.media.abs_diff(b.media) > SEGUIDAS.luz { return false }
    let l = if a.captura || b.captura { &CAPTURAS } else if a.ms > 0 && b.ms > 0 && a.ms.abs_diff(b.ms) <= SEGUIDAS_MS as u64 { &SEGUIDAS } else { &NORMAL };
    let d = |r: std::ops::Range<usize>| r.map(|i| (a.bits[i] ^ b.bits[i]).count_ones()).sum::<u32>();
    let medio = d(0..4);
    if medio > l.bits || medio + d(4..8) > l.bits { return false }
    a.color.chunks_exact(3).zip(b.color.chunks_exact(3)).all(|(x, y)| x[0].abs_diff(y[0]) <= l.luz && x[1].abs_diff(y[1]) <= l.color && x[2].abs_diff(y[2]) <= l.color)
}

/// `huellas`: una tras otra. `ms`: cuándo se hizo cada foto (0: no se sabe). `capturas`: si es una captura de pantalla.
/// Devuelve el grupo de cada foto (el número de su central) o -1 si está sola. `None`: medidas que no cuadran o cancelado.
pub fn parecidas(huellas: &[u8], ms: &[i64], capturas: &[bool], cancela: &AtomicBool) -> Option<Vec<i32>> {
    let n = ms.len();
    if huellas.len() != n * LARGO || capturas.len() != n || n > i32::MAX as usize { return None }
    let f: Vec<Foto> = huellas.chunks_exact(LARGO).zip(ms).zip(capturas).map(|((h, ms), captura)| Foto {
        bits: std::array::from_fn(|i| u64::from_le_bytes(h[i * 8..][..8].try_into().unwrap())),
        color: h[64..112].try_into().unwrap(), ms: *ms, media: h[112], captura: *captura, vale: h[116] == VERSION && h[113] >= LISA,
    }).collect();

    // Cuántas se parecen a cada una, con todos los núcleos: casi todas dan 0 y ya no se vuelven a mirar.
    // Cada hilo lleva su cuenta y al final se suman.
    let turno = AtomicUsize::new(0);
    let cuenta = || {
        let mut mia = vec![0u32; n];
        loop {
            let de = turno.fetch_add(64, Relaxed);
            if de >= n || cancela.load(Relaxed) { return mia }
            for i in de..(de + 64).min(n) {
                if !f[i].vale { continue }
                for j in 0..i { if f[j].vale && se_parecen(&f[i], &f[j]) { mia[i] += 1; mia[j] += 1 } }
            }
        }
    };
    let hilos = std::thread::available_parallelism().map_or(1, |x| x.get()).min(8);
    let cuantas = std::thread::scope(|s| {
        // Si el teléfono no da otro hilo, este lo hace todo.
        let otros: Vec<_> = (1..hilos).filter_map(|_| std::thread::Builder::new().spawn_scoped(s, cuenta).ok()).collect();
        let mut total = cuenta();
        for h in otros { match h.join() { Ok(v) => total.iter_mut().zip(v).for_each(|(a, b)| *a += b), Err(_) => return None } }
        Some(total)
    })?;

    // La que más parecidas tiene es la central y se lleva las que quedan libres.
    let mut orden: Vec<(u32, usize)> = cuantas.into_iter().enumerate().map(|(i, c)| (c, i)).filter(|x| x.0 > 0).collect();
    orden.sort_unstable_by(|a, b| b.0.cmp(&a.0).then(a.1.cmp(&b.1)));
    let mut libres: Vec<usize> = orden.iter().map(|x| x.1).collect();
    let mut grupo = vec![-1i32; n];
    for (_, c) in orden {
        if cancela.load(Relaxed) { return None }
        if grupo[c] >= 0 { continue }
        let mut sola = true;
        libres.retain(|&i| {
            if i == c || grupo[i] >= 0 || !se_parecen(&f[c], &f[i]) { return i != c && grupo[i] < 0 }
            grupo[i] = c as i32; sola = false; false
        });
        if !sola { grupo[c] = c as i32 }
    }
    if cancela.load(Relaxed) { None } else { Some(grupo) }
}
