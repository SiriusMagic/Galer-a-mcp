//! El cifrado de la Bóveda. No es un invento propio: cada archivo sale en el formato abierto age v1 (age-encryption.org) para un
//! destinatario X25519, y las pruebas comprueban con la biblioteca `age` que las dos partes se entienden.
//!
//! - Cada archivo lleva su propia clave al azar, cerrada con la clave pública: **ocultar no necesita abrir la Bóveda**.
//! - Abrir necesita la semilla (16 bytes al azar), de la que sale la clave privada. La semilla la guarda Kotlin, cerrada por el teléfono.
//! - El contenido va en trozos de 64 KB con ChaCha20-Poly1305: cambiado, recortado o con trozos movidos, no abre.
use std::io::{self, Read, Seek, SeekFrom, Write};

use base64::{engine::general_purpose::STANDARD_NO_PAD as B64, Engine};
use chacha20poly1305::{aead::{Aead, KeyInit}, ChaCha20Poly1305};
use hkdf::Hkdf;
use hmac::{Hmac, Mac};
use sha2::Sha256;
use x25519_dalek::{PublicKey, StaticSecret};
use zeroize::Zeroizing;

pub const SEMILLA: usize = 16;
pub const PUBLICA: usize = 32;
const TROZO: usize = 64 * 1024;
const SELLO: usize = 16;
const INICIO: &str = "age-encryption.org/v1\n-> X25519 ";
/// Todo lo de delante del contenido mide siempre lo mismo: un solo destinatario.
const CABECERA: usize = INICIO.len() + 43 + 1 + 43 + 1 + 4 + 43 + 1;

type Clave = Zeroizing<[u8; 32]>;
type Llave = Zeroizing<[u8; 16]>;

fn malo(que: &'static str) -> io::Error { io::Error::new(io::ErrorKind::InvalidData, que) }
fn azar<const N: usize>() -> io::Result<Zeroizing<[u8; N]>> {
    let mut b = Zeroizing::new([0u8; N]);
    getrandom::fill(&mut b[..]).map_err(|_| io::Error::other("sin azar"))?;
    Ok(b)
}
fn deriva(de: &[u8], sal: &[u8], para: &str) -> Clave {
    let mut k = Zeroizing::new([0u8; 32]);
    Hkdf::<Sha256>::new(Some(sal), de).expand(para.as_bytes(), &mut k[..]).expect("32 bytes siempre caben");
    k
}
fn cifra(k: &Clave) -> ChaCha20Poly1305 { ChaCha20Poly1305::new((&**k).into()) }

/// La clave privada (la «identidad» de age) que sale de la semilla.
pub fn privada(semilla: &[u8; SEMILLA]) -> Clave { deriva(semilla, &[], "luma boveda v1") }
/// Con esta se cierra; no abre nada, así que puede estar a la vista.
pub fn publica(semilla: &[u8; SEMILLA]) -> [u8; PUBLICA] { PublicKey::from(&StaticSecret::from(*privada(semilla))).to_bytes() }

/// La clave que cierra la del archivo.
fn acuerdo(mia: &StaticSecret, suya: &PublicKey, efimera: &[u8; 32], publica: &[u8; 32]) -> io::Result<Clave> {
    let comun = mia.diffie_hellman(suya);
    if !comun.was_contributory() { return Err(malo("clave pública nula")) }
    Ok(deriva(comun.as_bytes(), &[&efimera[..], &publica[..]].concat(), "age-encryption.org/v1/X25519"))
}
fn firma(llave: &Llave, cabecera: &[u8]) -> Hmac<Sha256> {
    let mut m = <Hmac<Sha256> as hmac::KeyInit>::new_from_slice(&deriva(&**llave, &[], "header")[..]).expect("cualquier largo vale");
    m.update(cabecera);
    m
}
fn nonce(n: u64, ultimo: bool) -> [u8; 12] {
    let mut x = [0u8; 12];
    x[3..11].copy_from_slice(&n.to_be_bytes());
    x[11] = ultimo as u8;
    x
}
/// Lee hasta llenar [b] o acabar.
fn llena(r: &mut impl Read, b: &mut [u8]) -> io::Result<usize> {
    let mut n = 0;
    while n < b.len() {
        match r.read(&mut b[n..]) {
            Ok(0) => break,
            Ok(k) => n += k,
            Err(e) if e.kind() == io::ErrorKind::Interrupted => {}
            Err(e) => return Err(e),
        }
    }
    Ok(n)
}

/// Pasa [r] a [w] trozo a trozo. [f] recibe el trozo, su número y si es el último.
fn trozos(r: &mut impl Read, w: &mut impl Write, largo: usize, mut f: impl FnMut(&[u8], &[u8; 12]) -> io::Result<Zeroizing<Vec<u8>>>) -> io::Result<()> {
    let (mut a, mut b) = (Zeroizing::new(vec![0u8; largo]), Zeroizing::new(vec![0u8; largo]));
    let mut hay = llena(r, &mut a)?;
    let mut i = 0u64;
    loop {
        // Para saber si es el último hay que mirar el siguiente.
        let sigue = if hay == largo { llena(r, &mut b)? } else { 0 };
        w.write_all(&f(&a[..hay], &nonce(i, sigue == 0))?)?;
        if sigue == 0 { return Ok(()) }
        std::mem::swap(&mut a, &mut b);
        hay = sigue;
        i += 1;
    }
}

fn pon(r: &mut impl Read, w: &mut impl Write, publica: &[u8; PUBLICA]) -> io::Result<(Llave, u64, blake3::Hash)> {
    let llave: Llave = azar()?;
    let mia = StaticSecret::from(*azar::<32>()?);
    let efimera = PublicKey::from(&mia).to_bytes();
    let k = acuerdo(&mia, &PublicKey::from(*publica), &efimera, publica)?;
    let cerrada = cifra(&k).encrypt(&[0u8; 12].into(), &llave[..]).map_err(|_| malo("no cierra"))?;
    let cab = format!("{INICIO}{}\n{}\n---", B64.encode(efimera), B64.encode(cerrada));
    let mac = firma(&llave, cab.as_bytes()).finalize().into_bytes();
    w.write_all(format!("{cab} {}\n", B64.encode(mac)).as_bytes())?;
    let sal = azar::<16>()?;
    w.write_all(&sal[..])?;
    let c = cifra(&deriva(&*llave, &*sal, "payload"));
    let (mut n, mut suma) = (0u64, blake3::Hasher::new());
    trozos(r, w, TROZO, |t, non| {
        n += t.len() as u64; suma.update(t);
        c.encrypt(non.into(), t).map(Zeroizing::new).map_err(|_| malo("no cierra"))
    })?;
    Ok((llave, n, suma.finalize()))
}

fn quita(r: &mut impl Read, w: &mut impl Write, abre: impl FnOnce(&[u8; 32], &[u8]) -> io::Result<Llave>) -> io::Result<u64> {
    let mut cab = [0u8; CABECERA];
    if llena(r, &mut cab)? != CABECERA || !cab.starts_with(INICIO.as_bytes()) { return Err(malo("no es de la Bóveda")) }
    let mut p = INICIO.len();
    let mut lee = |fin: &[u8]| -> io::Result<Vec<u8>> {
        let v = B64.decode(&cab[p..p + 43]).map_err(|_| malo("cabecera rota"))?;
        if !cab[p + 43..].starts_with(fin) { return Err(malo("cabecera rota")) }
        p += 43 + fin.len();
        Ok(v)
    };
    let efimera: [u8; 32] = lee(b"\n")?.try_into().map_err(|_| malo("cabecera rota"))?;
    let cerrada = lee(b"\n--- ")?;
    let mac = lee(b"\n")?;
    let llave = abre(&efimera, &cerrada)?;
    firma(&llave, &cab[..CABECERA - 45]).verify_slice(&mac).map_err(|_| malo("cabecera cambiada"))?;
    let mut sal = [0u8; 16];
    if llena(r, &mut sal)? != 16 { return Err(malo("recortado")) }
    let c = cifra(&deriva(&*llave, &sal, "payload"));
    let mut n = 0u64;
    trozos(r, w, TROZO + SELLO, |t, non| {
        let claro = c.decrypt(non.into(), t).map(Zeroizing::new).map_err(|_| malo("cambiado o recortado"))?;
        n += claro.len() as u64;
        Ok(claro)
    })?;
    Ok(n)
}

/// Cierra [r] en [w] con la clave pública. Devuelve cuántos bytes tenía.
pub fn sella(r: &mut impl Read, w: &mut impl Write, publica: &[u8; PUBLICA]) -> io::Result<u64> { pon(r, w, publica).map(|x| x.1) }

/// Como [`sella`], pero vuelve a leer lo escrito y comprueba que abre y es igual: después se borrará el original.
pub fn sella_seguro(r: &mut impl Read, w: &mut (impl Read + Write + Seek), publica: &[u8; PUBLICA], guarda: impl FnOnce(&mut dyn Write) -> io::Result<()>) -> io::Result<u64> {
    let (llave, n, suma) = pon(r, w, publica)?;
    w.flush()?;
    guarda(w)?;
    w.seek(SeekFrom::Start(0))?;
    let mut otra = blake3::Hasher::new();
    let m = quita(w, &mut otra, |_, _| Ok(llave))?;
    if m != n || otra.finalize() != suma { return Err(malo("lo escrito no es igual")) }
    Ok(n)
}

/// Abre [r] en [w] con la semilla. Si falla, lo que ya haya en [w] no vale y hay que borrarlo.
pub fn abre(r: &mut impl Read, w: &mut impl Write, semilla: &[u8; SEMILLA]) -> io::Result<u64> {
    let (mia, mi) = (StaticSecret::from(*privada(semilla)), publica(semilla));
    quita(r, w, |efimera, cerrada| {
        let k = acuerdo(&mia, &PublicKey::from(*efimera), efimera, &mi)?;
        let l = Zeroizing::new(cifra(&k).decrypt(&[0u8; 12].into(), cerrada).map_err(|_| malo("otra clave"))?);
        Ok(Zeroizing::new(l[..].try_into().map_err(|_| malo("cabecera rota"))?))
    })
}

/// Sin I, L, O ni U: no se confunden al copiarlas a mano.
const LETRAS: &[u8; 32] = b"0123456789ABCDEFGHJKMNPQRSTVWXYZ";
const CODIGO: usize = 28;

/// La semilla y 12 bits de comprobación, en 7 grupos de 4: «ABCD-EFGH-…».
pub fn codigo(semilla: &[u8; SEMILLA]) -> String {
    let n = numero(semilla);
    let mut s = String::with_capacity(34);
    for i in 0..CODIGO {
        if i > 0 && i % 4 == 0 { s.push('-') }
        let desde = 5 * (CODIGO - 1 - i);
        s.push(LETRAS[(cinco(n, desde)) as usize] as char);
    }
    s
}
fn suma(semilla: &[u8; SEMILLA]) -> u16 {
    let h = blake3::derive_key("luma boveda codigo v1", semilla);
    u16::from_be_bytes([h[0], h[1]]) & 0xFFF
}
/// 140 bits: la semilla (128) y la suma (12).
fn numero(semilla: &[u8; SEMILLA]) -> (u128, u16) { (u128::from_be_bytes(*semilla), suma(semilla)) }
fn cinco((alto, bajo): (u128, u16), desde: usize) -> u8 {
    let bit = |i: usize| if i < 12 { bajo as u128 >> i & 1 } else { alto >> (i - 12) & 1 } as u8;
    (0..5).fold(0, |v, i| v | bit(desde + i) << i)
}
/// De lo escrito a mano (minúsculas, espacios, O por 0, I o L por 1) a la semilla; `None` si hay un error al copiar.
pub fn semilla(escrito: &str) -> Option<[u8; SEMILLA]> {
    let mut v = Vec::with_capacity(CODIGO);
    for c in escrito.chars().filter(|c| c.is_alphanumeric()) {
        let c = match c.to_ascii_uppercase() { 'O' => '0', 'I' | 'L' => '1', c => c };
        v.push(LETRAS.iter().position(|x| *x as char == c)? as u8);
    }
    if v.len() != CODIGO { return None }
    let (mut alto, mut bajo) = (0u128, 0u16);
    for b in v.iter().flat_map(|x| (0..5).rev().map(move |i| x >> i & 1)) {
        alto = alto << 1 | (bajo >> 11 & 1) as u128;
        bajo = (bajo << 1 | b as u16) & 0xFFF;
    }
    let s = alto.to_be_bytes();
    (suma(&s) == bajo).then_some(s)
}
