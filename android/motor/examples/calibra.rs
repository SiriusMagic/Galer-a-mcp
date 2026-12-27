//! Con qué límites se separan las fotos iguales de las distintas. Lee miniaturas ya hechas (ancho, alto y ARGB): 11 por foto.
use luma_motor::huella::*;
fn main() {
    let v: usize = 11; let nom = ["base","jpeg30","mitad","whatsapp","brillo","contraste","sello","recorte2","recorte5","recorte10","byn"];
    for f in std::env::args().skip(1) {
        let b = std::fs::read(&f).unwrap(); let mut p = 0; let mut hs = vec![];
        while p < b.len() { let (w, h) = (u32::from_le_bytes(b[p..p+4].try_into().unwrap()) as usize, u32::from_le_bytes(b[p+4..p+8].try_into().unwrap()) as usize); p += 8;
            let px: Vec<i32> = b[p..p+w*h*4].chunks(4).map(|c| i32::from_le_bytes(c.try_into().unwrap())).collect(); p += w*h*4; hs.push(huella(&px, w, h).unwrap()) }
        let n = hs.len() / v; println!("== {f} {n}");
        let ham = |a: &[u8;128], b: &[u8;128]| (0..64).map(|i| (a[i]^b[i]).count_ones()).sum::<u32>();
        let lum = |a: &[u8;128], b: &[u8;128]| (0..16).map(|i| a[64+i*3].abs_diff(b[64+i*3]) as u32).max().unwrap();
        let col = |a: &[u8;128], b: &[u8;128]| (0..16).map(|i| a[65+i*3].abs_diff(b[65+i*3]).max(a[66+i*3].abs_diff(b[66+i*3])) as u32).max().unwrap();
        for k in 1..v { let mut d: Vec<_> = (0..n).map(|i| ham(&hs[i*v], &hs[i*v+k])).collect(); let mut l: Vec<_> = (0..n).map(|i| lum(&hs[i*v], &hs[i*v+k])).collect(); let mut c: Vec<_> = (0..n).map(|i| col(&hs[i*v], &hs[i*v+k])).collect();
            d.sort(); l.sort(); c.sort(); let q = |x: &Vec<u32>| [x[n/2], x[n*9/10], x[n*99/100], x[n-1]]; println!("{:10} ham {:?} luz {:?} color {:?}", nom[k], q(&d), q(&l), q(&c)) }
        let mut z = vec![]; for i in 0..n { for j in 0..i { let d = ham(&hs[i*v], &hs[j*v]); if d < 170 { z.push((d, i, j, lum(&hs[i*v], &hs[j*v]), col(&hs[i*v], &hs[j*v]), hs[i*v][113].min(hs[j*v][113]))) } } }
        z.sort(); println!("pares distintos <170: {} de {}", z.len(), n*(n-1)/2);
        for t in [40,60,80,100,120,140,160] { println!("  <= {t}: {}  con luz<=40 y color<=20: {}", z.iter().filter(|x| x.0 <= t).count(), z.iter().filter(|x| x.0 <= t && x.3 <= 40 && x.4 <= 20).count()) }
        // Con los límites de verdad: cuántas variantes acaban junto a su foto, y cuántas fotos con otra distinta.
        let no = std::sync::atomic::AtomicBool::new(false);
        for cap in [false, true] { for ms in [0i64, 1] {
            let junta = |hs: &[[u8;128]]| luma_motor::parejas::parecidas(&hs.concat(), &vec![ms; hs.len()], &vec![cap; hs.len()], &no).unwrap();
            let bases: Vec<_> = (0..n).map(|i| hs[i*v]).collect(); let g = junta(&bases);
            print!("  captura {cap} seguidas {ms}: distintas juntas {} |", g.iter().filter(|x| **x >= 0).count());
            for k in 1..v { let c = (0..n).filter(|i| junta(&[hs[i*v], hs[i*v+k]])[0] >= 0).count(); print!(" {} {:.1}%", nom[k], c as f64 * 100. / n as f64) } println!() } }
        for x in z.iter().take(0) { println!("  {:?}", x) }
    }
}
