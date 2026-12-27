//! Un modelo ONNX comprimido (`LBM1`, tamaño en 4 bytes y deflate) y su ejecución.

use std::io::Read;
use std::sync::Arc;

use rten::{Model, ModelOptions, RunOptions, ThreadPool, ValueOrView};
use rten_tensor::prelude::*;
use rten_tensor::{NdTensor, NdTensorView};

use crate::palabras;

/// Lado de la foto que mira el modelo: se le da entera, estirada a un cuadrado.
pub const LADO: usize = 256;
/// Números que salen, de una foto o de una frase.
pub const SALEN: usize = 768;
/// Más que esto no es un modelo nuestro: no se reserva memoria por un archivo dañado.
const TOPE: usize = 200 << 20;

pub struct Modelo { red: Model, hilos: Arc<ThreadPool> }

impl Modelo {
    pub fn abre(mut de: impl Read, hilos: usize) -> Option<Modelo> {
        let mut c = [0; 8];
        de.read_exact(&mut c).ok()?;
        let n = u32::from_le_bytes(c[4..].try_into().ok()?) as usize;
        if &c[..4] != b"LBM1" || n > TOPE { return None }
        let mut d = Vec::with_capacity(n);
        flate2::read::DeflateDecoder::new(std::io::BufReader::with_capacity(1 << 16, de)).take(n as u64 + 1).read_to_end(&mut d).ok()?;
        if d.len() != n { return None }
        Some(Modelo { red: ModelOptions::with_all_ops().load(d).ok()?, hilos: Arc::new(ThreadPool::with_num_threads(hilos.max(1))) })
    }

    /// Los 768 números en 8 bits: basta para comparar direcciones y ocupa cuatro veces menos.
    fn corre(&self, entra: ValueOrView) -> Option<[i8; SALEN]> {
        let o = RunOptions::default().with_thread_pool(Some(self.hilos.clone()));
        let y: NdTensor<f32, 2> = self.red.run_one(entra, Some(o)).ok()?.try_into().ok()?;
        let y = y.to_vec();
        let m = y.iter().fold(0f32, |m, x| m.max(x.abs()));
        if y.len() != SALEN || !m.is_finite() || m <= 0.0 || y.iter().any(|x| !x.is_finite()) { return None }
        Some(std::array::from_fn(|i| (y[i] / m * 127.0).round() as i8))
    }

    /// `px`: 256 × 256 píxeles ARGB, fila a fila.
    pub fn foto(&self, px: &[i32]) -> Option<[i8; SALEN]> {
        if px.len() != LADO * LADO { return None }
        let mut x = vec![0f32; 3 * LADO * LADO];
        for (c, plano) in x.chunks_exact_mut(LADO * LADO).enumerate() {
            for (v, p) in plano.iter_mut().zip(px) { *v = ((p >> (16 - 8 * c)) & 255) as f32 / 127.5 - 1.0 }
        }
        self.corre(NdTensorView::from_data([1, 3, LADO, LADO], &x[..]).into())
    }

    pub fn texto(&self, frase: &str) -> Option<[i8; SALEN]> {
        self.corre(NdTensorView::from_data([1, palabras::LARGO], &palabras::numeros(frase)[..]).into())
    }
}

/// Cuánto se parecen: 1 es la misma dirección. Entre una foto y su frase suele dar 0,08–0,13.
pub fn parecido(a: &[i8], b: &[i8]) -> f32 {
    let p = |a: &[i8], b: &[i8]| a.iter().zip(b).map(|(x, y)| *x as i32 * *y as i32).sum::<i32>() as f32;
    let n = (p(a, a) * p(b, b)).sqrt();
    if n > 0.0 { p(a, b) / n } else { 0.0 }
}
