//! La Bóveda, también contra la biblioteca `age` (otra implementación del mismo formato).
use std::io::{Cursor, Read, Write};
use std::str::FromStr;

use luma_motor::boveda::*;

const S: [u8; SEMILLA] = *b"una semilla fija";
fn datos(n: usize) -> Vec<u8> { (0..n).map(|i| (i * 31 + i / 251) as u8).collect() }
fn cierra(d: &[u8]) -> Vec<u8> { let mut v = vec![]; assert_eq!(sella(&mut &d[..], &mut v, &publica(&S)).unwrap(), d.len() as u64); v }
fn abierto(c: &[u8], s: &[u8; SEMILLA]) -> std::io::Result<Vec<u8>> { let mut v = vec![]; abre(&mut &c[..], &mut v, s)?; Ok(v) }

const LARGOS: [usize; 9] = [0, 1, 1000, 65535, 65536, 65537, 131072, 131073, 700_001];

#[test]
fn cierra_y_abre_igual() {
    for n in LARGOS {
        let d = datos(n);
        let mut f = Cursor::new(vec![]);
        let mut guardado = false;
        assert_eq!(sella_seguro(&mut &d[..], &mut f, &publica(&S), |_| { guardado = true; Ok(()) }).unwrap(), n as u64);
        assert!(guardado);
        assert_eq!(abierto(f.get_ref(), &S).unwrap(), d, "{n}");
    }
    assert_ne!(cierra(b"igual"), cierra(b"igual")); // nunca dos veces lo mismo
}

/// Un disco que cambia un byte al escribir: el original no se puede borrar.
#[test]
fn si_lo_escrito_sale_mal_se_nota() {
    struct Roto(Cursor<Vec<u8>>);
    impl Write for Roto { fn write(&mut self, b: &[u8]) -> std::io::Result<usize> { let mut b = b.to_vec(); if b.len() > 60000 { b[5] ^= 1 } self.0.write(&b) } fn flush(&mut self) -> std::io::Result<()> { Ok(()) } }
    impl Read for Roto { fn read(&mut self, b: &mut [u8]) -> std::io::Result<usize> { self.0.read(b) } }
    impl std::io::Seek for Roto { fn seek(&mut self, p: std::io::SeekFrom) -> std::io::Result<u64> { self.0.seek(p) } }
    assert!(sella_seguro(&mut &datos(100_000)[..], &mut Roto(Cursor::new(vec![])), &publica(&S), |_| Ok(())).is_err());
}

#[test]
fn lo_cambiado_recortado_o_ajeno_no_abre() {
    let c = cierra(&datos(200_000));
    assert!(abierto(&c, b"otra semilla  16").is_err());
    for i in (0..c.len()).step_by(997).chain(0..184) { let mut x = c.clone(); x[i] ^= 1; assert!(abierto(&x, &S).is_err(), "byte {i}"); }
    let cab = c.len() - 200_000 - 4 * 16; // 4 trozos
    for n in [0, 10, cab - 16, cab, cab + 65552, cab + 2 * 65552, c.len() - 1] { assert!(abierto(&c[..n], &S).is_err(), "hasta {n}"); }
    let mut x = c.clone(); x.push(0); assert!(abierto(&x, &S).is_err());
    let mut x = c[..cab].to_vec(); x.extend(&c[cab + 65552..cab + 2 * 65552]); x.extend(&c[cab..cab + 65552]); x.extend(&c[cab + 2 * 65552..]);
    assert!(abierto(&x, &S).is_err()); // trozos cambiados de sitio
    assert!(sella(&mut &b"x"[..], &mut vec![], &[0; 32]).is_err()); // clave pública nula
}

fn bech32(hrp: &str, d: &[u8]) -> String {
    const A: &[u8] = b"qpzry9x8gf2tvdw0s3jn54khce6mua7l";
    let mut v: Vec<u8> = vec![]; let (mut acc, mut bits) = (0u32, 0);
    for b in d { acc = acc << 8 | *b as u32; bits += 8; while bits >= 5 { bits -= 5; v.push((acc >> bits & 31) as u8) } acc &= (1 << bits) - 1 }
    if bits > 0 { v.push((acc << (5 - bits) & 31) as u8) }
    let pre: Vec<u8> = hrp.bytes().map(|c| c >> 5).chain([0]).chain(hrp.bytes().map(|c| c & 31)).collect();
    let mut chk = 1u32;
    for x in pre.iter().chain(&v).chain(&[0; 6]) { let t = chk >> 25; chk = (chk & 0x1ffffff) << 5 ^ *x as u32; for (i, g) in [0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3u32].iter().enumerate() { if t >> i & 1 == 1 { chk ^= g } } }
    chk ^= 1;
    v.extend((0..6).map(|i| (chk >> (5 * (5 - i)) & 31) as u8));
    format!("{hrp}1{}", v.iter().map(|x| A[*x as usize] as char).collect::<String>())
}

#[test]
fn se_entiende_con_age() {
    let id = age::x25519::Identity::from_str(&bech32("age-secret-key-", &privada(&S)[..]).to_uppercase()).unwrap();
    assert_eq!(id.to_public().to_string(), bech32("age", &publica(&S)));
    for n in LARGOS {
        let d = datos(n);
        let mut v = vec![];
        age::Decryptor::new(&cierra(&d)[..]).unwrap().decrypt(std::iter::once(&id as &dyn age::Identity)).unwrap().read_to_end(&mut v).unwrap();
        assert!(v == d, "age abre lo nuestro: {n}");
    }
}

#[test]
fn el_codigo_de_rescate_vuelve_a_la_semilla() {
    for i in 0..2000u32 {
        let s: [u8; 16] = std::array::from_fn(|j| (i.wrapping_mul(2654435761) >> (j % 24)) as u8 ^ (j * 7) as u8);
        let c = codigo(&s);
        assert_eq!(c.len(), 34);
        assert_eq!(semilla(&c), Some(s));
        assert_eq!(semilla(&c.to_lowercase().replace('-', " ").replace('0', "o").replace('1', "l")), Some(s));
    }
    let c = codigo(&S);
    let mut pasan = 0;
    for i in 0..c.len() { for l in "0123456789ABCDEFGHJKMNPQRSTVWXYZ".chars() {
        let x: String = c.chars().enumerate().map(|(j, k)| if j == i && k != '-' { l } else { k }).collect();
        if x != c && semilla(&x).is_some() { pasan += 1 }
    } }
    assert!(pasan <= 2, "{pasan} de 868 letras mal copiadas pasan");
    assert_eq!(semilla(""), None); assert_eq!(semilla(&c[..33]), None); assert_eq!(semilla(&c.replace('-', "ñ")), None);
}

/// Cuánto corre (se mira a mano: `cargo test --release -- --nocapture velocidad`).
#[test]
fn velocidad() {
    let d = datos(50_000_000);
    let t = std::time::Instant::now(); let mut f = Cursor::new(vec![]); sella_seguro(&mut &d[..], &mut f, &publica(&S), |_| Ok(())).unwrap();
    let a = t.elapsed(); let t = std::time::Instant::now(); assert!(abierto(f.get_ref(), &S).unwrap() == d);
    println!("50 MB: cerrar y comprobar {a:?}, abrir {:?}", t.elapsed());
}
