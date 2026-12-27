//! La huella de una foto: `[0..64]` gradiente doble de 16×16 (bits), `[64..112]` color medio en 4×4 (Y, Cb, Cr),
//! `[112]` luz media, `[113]` contraste, `[114..116]` proporción ancho/alto en milésimas, `[116]` versión y el resto ceros.

pub const LARGO: usize = 128;
pub const VERSION: u8 = 1;
/// Una foto con más lado que esto no es una miniatura: no se mira.
pub const LADO: usize = 4096;
const N: usize = 17;

/// Media de cada casilla de una rejilla de `n`×`n`, para los tres canales.
fn reduce(px: &[i32], w: usize, h: usize, n: usize) -> Vec<[f32; 3]> {
    let mut suma = vec![[0u64; 4]; n * n];
    // Con menos píxeles que casillas, cada casilla toma el píxel que le toca.
    if w < n || h < n {
        return (0..n * n).map(|i| canales(px[(i / n * h / n) * w + i % n * w / n]).map(|c| c as f32)).collect();
    }
    let col: Vec<usize> = (0..w).map(|x| x * n / w).collect();
    for y in 0..h {
        let fila = &mut suma[y * n / h * n..][..n];
        for (p, c) in px[y * w..][..w].iter().zip(&col) {
            let s = &mut fila[*c];
            let [r, g, b] = canales(*p);
            s[0] += r as u64; s[1] += g as u64; s[2] += b as u64; s[3] += 1;
        }
    }
    suma.iter().map(|s| [s[0], s[1], s[2]].map(|c| c as f32 / s[3].max(1) as f32)).collect()
}

/// ARGB de Android; lo transparente se ve sobre blanco.
fn canales(p: i32) -> [u32; 3] {
    let p = p as u32;
    let a = p >> 24;
    [p >> 16 & 255, p >> 8 & 255, p & 255].map(|c| if a == 255 { c } else { (c * a + 255 * (255 - a)) / 255 })
}
fn luz(c: &[f32; 3]) -> f32 { 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2] }

/// `None` si las medidas no cuadran con los píxeles.
pub fn huella(px: &[i32], w: usize, h: usize) -> Option<[u8; LARGO]> {
    if w == 0 || h == 0 || w > LADO || h > LADO || px.len() != w * h { return None }
    let mut a = [0u8; LARGO];
    let g: Vec<f32> = reduce(px, w, h, N).iter().map(luz).collect();
    let mut bit = 0;
    let mut pon = |si: bool| { if si { a[bit / 8] |= 1 << (bit % 8) } bit += 1 };
    for y in 0..16 { for x in 0..16 { pon(g[y * N + x] > g[y * N + x + 1]) } }
    for y in 0..16 { for x in 0..16 { pon(g[y * N + x] > g[(y + 1) * N + x]) } }
    for (i, c) in reduce(px, w, h, 4).iter().enumerate() {
        let y = luz(c);
        let v = [y, 128.0 + 0.564 * (c[2] - y), 128.0 + 0.713 * (c[0] - y)];
        for k in 0..3 { a[64 + i * 3 + k] = v[k].round().clamp(0.0, 255.0) as u8 }
    }
    let media = g.iter().sum::<f32>() / g.len() as f32;
    let contraste = (g.iter().map(|v| (v - media).powi(2)).sum::<f32>() / g.len() as f32).sqrt();
    a[112] = media.round() as u8;
    a[113] = contraste.round().min(255.0) as u8;
    a[114..116].copy_from_slice(&((w * 1000 / h).clamp(1, 65535) as u16).to_be_bytes());
    a[116] = VERSION;
    Some(a)
}
