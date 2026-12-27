//! De una frase a los números de sus trozos, igual que el partidor original (BPE), con el vocabulario recortado a español e inglés.
//! Lo que no está en él (otro alfabeto, un emoji) pasa byte a byte: nunca falla.

use std::collections::HashMap;
use std::sync::OnceLock;

/// Trozos que lee el modelo de texto; lo que sobra de la frase no cuenta.
pub const LARGO: usize = 64;
const FIN: u16 = 1;
const RARO: u16 = 3;
/// Letras de la frase que se miran, para que una muy larga no cueste nada.
const LETRAS: usize = 400;

struct Vocabulario {
    trozo: HashMap<&'static str, u16>,
    /// (izquierda, derecha) -> (orden, junto). Se une primero lo de menor orden.
    une: HashMap<(u16, u16), (u32, u16)>,
    bytes: [u16; 256],
    /// Los trozos «de paso» (desde `propios`) no los conoce el modelo recortado, pero hacen falta para unir en el mismo orden que el
    /// original: si uno queda al final, se vuelve a partir en estos dos.
    propios: u16,
    paso: Vec<[u16; 2]>,
}

fn lee(d: &'static [u8]) -> Option<Vocabulario> {
    let u16_en = |i: usize| Some(u16::from_le_bytes(d.get(i..i + 2)?.try_into().ok()?));
    if d.get(..4)? != b"LBV1" { return None }
    let (propios, n, mut i) = (u16_en(4)?, u16_en(6)?, 8);
    let mut trozo = HashMap::with_capacity(n as usize);
    for k in 0..n {
        let l = *d.get(i)? as usize;
        trozo.insert(std::str::from_utf8(d.get(i + 1..i + 1 + l)?).ok()?, k);
        i += 1 + l;
    }
    let mut paso = Vec::new();
    for k in propios..n {
        let p = [u16_en(i)?, u16_en(i + 2)?];
        // Siempre hacia atrás: partir termina seguro.
        if p[0] >= k || p[1] >= k { return None }
        paso.push(p);
        i += 4;
    }
    let m = u32::from_le_bytes(d.get(i..i + 4)?.try_into().ok()?) as usize;
    i += 4;
    let mut une = HashMap::with_capacity(m);
    for k in 0..m {
        une.insert((u16_en(i)?, u16_en(i + 2)?), (k as u32, u16_en(i + 4)?));
        i += 6;
    }
    let mut bytes = [0; 256];
    for (b, x) in bytes.iter_mut().enumerate() { *x = trozo.get(format!("<0x{b:02X}>").as_str()).copied().unwrap_or(RARO) }
    Some(Vocabulario { trozo, une, bytes, propios, paso })
}

fn vocabulario() -> &'static Vocabulario {
    static V: OnceLock<Vocabulario> = OnceLock::new();
    V.get_or_init(|| lee(include_bytes!("vocabulario.bin")).expect("vocabulario.bin dañado"))
}

/// Los números de la frase, siempre [`LARGO`]: los trozos, el de fin y relleno de ceros. El modelo aprendió en minúsculas.
pub fn numeros(frase: &str) -> [i32; LARGO] {
    let v = vocabulario();
    let limpia = frase.split_whitespace().collect::<Vec<_>>().join("▁");
    let mut t: Vec<u16> = Vec::new();
    let mut hueco = [0; 4];
    for c in limpia.chars().take(LETRAS).flat_map(char::to_lowercase) {
        let c: &str = c.encode_utf8(&mut hueco);
        match v.trozo.get(c) {
            Some(&k) => t.push(k),
            None => t.extend(c.bytes().map(|b| v.bytes[b as usize])),
        }
    }
    while let Some((i, (_, junto))) = t.windows(2).enumerate().filter_map(|(i, p)| Some((i, *v.une.get(&(p[0], p[1]))?))).min_by_key(|x| x.1 .0) {
        t[i] = junto;
        t.remove(i + 1);
    }
    let mut i = 0;
    while i < t.len() {
        match t[i].checked_sub(v.propios) {
            Some(k) => { t.splice(i..=i, v.paso[k as usize]); }
            None => i += 1,
        }
    }
    t.truncate(LARGO - 1);
    t.push(FIN);
    let mut r = [0; LARGO];
    for (r, t) in r.iter_mut().zip(t) { *r = t as i32 }
    r
}
