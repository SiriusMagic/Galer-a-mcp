//! «HD ×2» y el desenfoque del editor: las mismas cuentas que hacía Kotlin, con el mismo resultado píxel a píxel, pero
//! leyendo la memoria por filas y con todos los núcleos. Píxeles 0xAARRGGBB, fila a fila.

use std::thread;

/// Lado máximo que se acepta.
pub const LADO: usize = 16_384;

fn canales(c: i32) -> [i32; 4] { [(c as u32 >> 24) as i32, (c >> 16) & 255, (c >> 8) & 255, c & 255] }
fn junta(a: i32, r: i32, g: i32, b: i32) -> i32 { a << 24 | r << 16 | g << 8 | b }

/// Reparte las filas de `sale` (de `ancho` píxeles) entre los núcleos: cada uno recibe la primera suya y su trozo.
fn por_filas(sale: &mut [i32], ancho: usize, hace: impl Fn(usize, &mut [i32]) + Sync) {
    let filas = sale.len() / ancho;
    let n = thread::available_parallelism().map_or(1, |n| n.get()).min(filas / 16 + 1);
    let trozo = filas.div_ceil(n);
    thread::scope(|s| for (i, t) in sale.chunks_mut(trozo * ancho).enumerate() { let hace = &hace; s.spawn(move || hace(i * trozo, t)); });
}

/// Peso cúbico de Keys (a = −0,5) a distancia `x`.
fn peso(x: f32) -> f32 {
    let (a, t) = (-0.5f32, x.abs());
    if t <= 1.0 { (a + 2.0) * t * t * t - (a + 3.0) * t * t + 1.0 }
    else if t < 2.0 { a * t * t * t - 5.0 * a * t * t + 8.0 * a * t - 4.0 * a }
    else { 0.0 }
}

/// Para cada punto de `n`: de qué cuatro de los `len` sale y cuánto pesa cada uno. En el borde se repite el último.
fn pesos(len: usize, n: usize) -> Vec<([usize; 4], [f32; 4])> {
    let escala = len as f32 / n as f32;
    (0..n).map(|i| {
        let x = (i as f32 + 0.5) * escala - 0.5;
        let x0 = x.floor() as i32;
        let mut w = [0f32; 4];
        let mut suma = 0f32;
        for (k, w) in w.iter_mut().enumerate() { *w = peso(x - (x0 - 1 + k as i32) as f32); suma += *w }
        for w in &mut w { *w /= suma }
        (std::array::from_fn(|k| (x0 - 1 + k as i32).clamp(0, len as i32 - 1) as usize), w)
    }).collect()
}

fn mezcla(p: [i32; 4], w: &[f32; 4]) -> i32 {
    let mut v = [0f32; 4];
    for k in 0..4 { let c = canales(p[k]); for j in 0..4 { v[j] += w[k] * c[j] as f32 } }
    let [a, r, g, b] = v.map(|v| ((v + 0.5) as i32).clamp(0, 255));
    junta(a, r, g, b)
}

/// `px` (`w` × `h`) a `nw` × `nh`, bicúbico.
pub fn bicubica(px: &[i32], w: usize, h: usize, nw: usize, nh: usize) -> Vec<i32> {
    let (px_x, px_y) = (pesos(w, nw), pesos(h, nh));
    let mut medio = vec![0i32; nw * h];
    por_filas(&mut medio, nw, |y0, t| for (y, fila) in t.chunks_mut(nw).enumerate() {
        let de = &px[(y0 + y) * w..][..w];
        for (o, (i, p)) in fila.iter_mut().zip(&px_x) { *o = mezcla(i.map(|i| de[i]), p) }
    });
    let mut sale = vec![0i32; nw * nh];
    por_filas(&mut sale, nw, |y0, t| for (y, fila) in t.chunks_mut(nw).enumerate() {
        let (i, p) = &px_y[y0 + y];
        let [a, b, c, d] = i.map(|i| &medio[i * nw..][..nw]);
        for x in 0..nw { fila[x] = mezcla([a[x], b[x], c[x], d[x]], p) }
    });
    sale
}

/// Dividir entre `n` sin dividir: exacto mientras 255·n² quepa en 32 bits.
struct Entre { n: u32, m: u64 }
impl Entre {
    fn nuevo(n: u32) -> Self { Entre { n, m: if n < 4_000 { (1u64 << 32) / n as u64 + 1 } else { 0 } } }
    #[inline] fn de(&self, s: i32) -> i32 { if self.m != 0 { ((s as u64 * self.m) >> 32) as i32 } else { s / self.n as i32 } }
}

fn caja_x(de: &[i32], a: &mut [i32], w: usize, r: usize, n: &Entre) {
    por_filas(a, w, |y0, t| for (y, sale) in t.chunks_mut(w).enumerate() {
        let fila = &de[(y0 + y) * w..][..w];
        let en = |i: i64| canales(fila[i.clamp(0, w as i64 - 1) as usize]);
        let mut s = [0i32; 4];
        for k in -(r as i64)..=r as i64 { let c = en(k); for j in 1..4 { s[j] += c[j] } }
        for (i, o) in sale.iter_mut().enumerate() {
            *o = junta(255, n.de(s[1]), n.de(s[2]), n.de(s[3]));
            let (fuera, entra) = (en(i as i64 - r as i64), en((i + r + 1) as i64));
            for j in 1..4 { s[j] += entra[j] - fuera[j] }
        }
    });
}

/// Por filas, con una suma por columna: recorrer cada columna de arriba abajo salta por toda la memoria.
fn caja_y(de: &[i32], a: &mut [i32], w: usize, h: usize, r: usize, n: &Entre) {
    let en = |y: i64| &de[y.clamp(0, h as i64 - 1) as usize * w..][..w];
    por_filas(a, w, |y0, t| {
        let mut s = vec![[0i32; 3]; w];
        for k in y0 as i64 - r as i64..=(y0 + r) as i64 {
            for (s, &c) in s.iter_mut().zip(en(k)) { let c = canales(c); for j in 0..3 { s[j] += c[j + 1] } }
        }
        for (y, sale) in t.chunks_mut(w).enumerate() {
            let y = (y0 + y) as i64;
            let (fuera, entra) = (en(y - r as i64), en(y + r as i64 + 1));
            for x in 0..w {
                let s = &mut s[x];
                sale[x] = junta(255, n.de(s[0]), n.de(s[1]), n.de(s[2]));
                let (f, e) = (canales(fuera[x]), canales(entra[x]));
                for j in 0..3 { s[j] += e[j + 1] - f[j + 1] }
            }
        }
    });
}

/// `px` desenfocado con radio `r` (tres cajas seguidas); lo transparente se queda igual.
pub fn desenfoca(px: &[i32], w: usize, h: usize, r: usize) -> Vec<i32> {
    if r == 0 || w < 2 || h < 2 { return px.to_vec() }
    let n = Entre::nuevo(2 * r as u32 + 1);
    let (mut a, mut b) = (vec![0; px.len()], vec![0; px.len()]);
    for i in 0..3 {
        caja_x(if i == 0 { px } else { &a }, &mut b, w, r, &n);
        caja_y(&b, &mut a, w, h, r, &n);
    }
    for (a, p) in a.iter_mut().zip(px) { *a = (p & -0x100_0000) | (*a & 0xFF_FFFF) }
    a
}

/// «HD»: `px` a `nw` × `nh` y los bordes más marcados (`cuanto`). No inventa detalle.
pub fn amplia(px: &[i32], w: usize, h: usize, nw: usize, nh: usize, cuanto: f32) -> Vec<i32> {
    let mut sale = bicubica(px, w, h, nw, nh);
    if cuanto <= 0.0 { return sale }
    let suave = desenfoca(&sale, nw, nh, 1);
    por_filas(&mut sale, nw, |y0, t| for (o, &s) in t.iter_mut().zip(&suave[y0 * nw..]) {
        let (c, s) = (canales(*o), canales(s));
        let uno = |j: usize| { let v = c[j]; ((v as f32 + cuanto * (v - s[j]) as f32 + 0.5) as i32).clamp(0, 255) };
        *o = junta(c[0], uno(1), uno(2), uno(3));
    });
    sale
}
