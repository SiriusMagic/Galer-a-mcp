//! Cuánto se parece cada foto a una frase, con los números que da Búsqueda de Galería (768 de 8 bits por foto).

/// Números de una foto o de una frase.
pub const LARGO: usize = 768;

fn por(a: &[i8], b: &[i8]) -> f32 { a.iter().zip(b).map(|(x, y)| *x as i32 * *y as i32).sum::<i32>() as f32 }

/// Una cifra por foto: 1 es la misma dirección, 0 nada que ver. `fotos` va seguido, foto tras foto.
pub fn cercania(frase: &[i8], fotos: &[i8]) -> Option<Vec<f32>> {
    if frase.len() != LARGO || fotos.len() % LARGO != 0 { return None }
    let n = por(frase, frase);
    Some(fotos.chunks_exact(LARGO).map(|f| { let d = (n * por(f, f)).sqrt(); if d > 0.0 { por(frase, f) / d } else { 0.0 } }).collect())
}
