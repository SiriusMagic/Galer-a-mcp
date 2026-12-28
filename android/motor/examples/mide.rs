//! Cuánto tarda juntar una galería grande: `cargo run --release --example mide`.
use luma_motor::{ampliar, huella::*, parejas::parecidas};
use std::{sync::atomic::AtomicBool, time::Instant};
fn main() {
    let mut x = 1u64; let mut azar = move || { x ^= x << 13; x ^= x >> 7; x ^= x << 17; x };
    let px: Vec<i32> = (0..256 * 192).map(|_| azar() as i32).collect();
    let t = Instant::now(); for _ in 0..1000 { std::hint::black_box(huella(&px, 256, 192)); } println!("huella: {:?} cada una", t.elapsed() / 1000);
    for (n, clases) in [(10_000, 10_000), (50_000, 50_000), (50_000, 25_000), (50_000, 100), (50_000, 1)] {
        let base: Vec<[u8; LARGO]> = (0..clases).map(|_| { let mut a = [0u8; LARGO]; a.iter_mut().for_each(|b| *b = azar() as u8); a[112] = 100 + a[112] % 40; a[113] = 50; a[116] = VERSION; a }).collect();
        let h: Vec<u8> = (0..n).flat_map(|i| base[i % clases]).collect();
        let t = Instant::now(); let g = parecidas(&h, &vec![0; n], &vec![false; n], &AtomicBool::new(false)).unwrap();
        println!("{n} fotos, {clases} distintas: {:?}, {} en grupos", t.elapsed(), g.iter().filter(|x| **x >= 0).count());
    }
    let (w, h) = (2560, 1920);
    let foto: Vec<i32> = (0..w * h).map(|_| azar() as i32).collect();
    let t = Instant::now(); std::hint::black_box(ampliar::amplia(&foto, w, h, 4096, 3072, 0.6)); println!("HD {w}×{h} → 4096×3072: {:?}", t.elapsed());
    let t = Instant::now(); std::hint::black_box(ampliar::desenfoca(&foto, w, h, 9)); println!("desenfocar {w}×{h}: {:?}", t.elapsed());
}
