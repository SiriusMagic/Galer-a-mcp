//! Mide el motor entero (foto o frase → números) con unas fotos descritas: `mide <carpeta> <hilos>`.
//! `fotos.rgb`: fotos de 256 × 256 × 3 bytes seguidas. `frases.tsv`: número de foto, tabulador y frase.
use busqueda_motor::{modelo::{parecido, Modelo, LADO}, palabras};
use std::{fs, time::Instant};
fn memoria(q: &str) { let s = fs::read_to_string("/proc/self/status").unwrap(); println!("{q}: {}", s.lines().filter(|l| l.starts_with("VmHWM") || l.starts_with("VmRSS")).collect::<Vec<_>>().join(" ")); }
fn main() {
    let a: Vec<String> = std::env::args().collect(); let (d, hilos) = (&a[1], a[2].parse().unwrap());
    let abre = |n: &str| { let t = Instant::now(); let m = Modelo::abre(fs::File::open(format!("{}/../src/main/assets/{n}", env!("CARGO_MANIFEST_DIR"))).unwrap(), hilos).unwrap(); println!("abrir {n}: {:?}", t.elapsed()); m };
    let m = abre("foto.modelo"); let rgb = fs::read(format!("{d}/fotos.rgb")).unwrap(); let t = Instant::now();
    let v: Vec<_> = rgb.chunks(LADO * LADO * 3).map(|f| m.foto(&f.chunks(3).map(|p| (p[0] as i32) << 16 | (p[1] as i32) << 8 | p[2] as i32).collect::<Vec<_>>()).unwrap()).collect();
    println!("{} fotos, {:.1} ms cada una", v.len(), t.elapsed().as_secs_f64() * 1e3 / v.len() as f64); memoria("con fotos"); drop(m);
    let m = abre("texto.modelo"); memoria("con frases"); let s = fs::read_to_string(format!("{d}/frases.tsv")).unwrap(); let (mut n, mut ok, t) = (0, [0; 3], Instant::now()); let mut ids = String::new();
    for l in s.lines() { let (i, f) = l.split_once('\t').unwrap(); let i: usize = i.parse().unwrap(); let q = m.texto(f).unwrap(); let s: Vec<f32> = v.iter().map(|v| parecido(v, &q)).collect();
        let p = s.iter().filter(|x| **x > s[i]).count(); n += 1; for (k, t) in [1, 5, 10].iter().enumerate() { ok[k] += (p < *t) as i32 }
        ids += &format!("{:?}\n", palabras::numeros(f)); }
    fs::write(format!("{d}/ids.txt"), ids).unwrap();
    println!("{n} frases, {:.1} ms cada una; entre las 1/5/10 primeras: {:.1?}", t.elapsed().as_secs_f64() * 1e3 / n as f64, ok.map(|x| x as f32 * 100.0 / n as f32));
}
