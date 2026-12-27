use luma_motor::{contenido::contenido, huella::*, parejas::parecidas};
use std::sync::atomic::AtomicBool;

/// Azar repetible.
struct Dado(u64);
impl Dado { fn tira(&mut self) -> u64 { self.0 ^= self.0 << 13; self.0 ^= self.0 >> 7; self.0 ^= self.0 << 17; self.0 } fn de(&mut self, n: u64) -> u64 { (self.tira() >> 8) % n } }

/// Una «foto»: manchas de color suaves, distintas para cada semilla.
fn foto(semilla: u64, w: usize, h: usize, dx: f32, luz: f32) -> Vec<i32> {
    let mut d = Dado(semilla.wrapping_mul(0x9E3779B97F4A7C15) | 1);
    for _ in 0..8 { d.tira(); }
    let m: Vec<[f32; 6]> = (0..14).map(|_| [d.de(1000) as f32 / 1000., d.de(1000) as f32 / 1000., 0.05 + d.de(250) as f32 / 1000., d.de(256) as f32, d.de(256) as f32, d.de(256) as f32]).collect();
    (0..w * h).map(|i| {
        let (x, y) = ((i % w) as f32 / w as f32 + dx, (i / w) as f32 / h as f32);
        let mut c = [90f32; 3]; 
        for q in &m { let p = (-((x - q[0]).powi(2) + (y - q[1]).powi(2)) / (q[2] * q[2])).exp(); for k in 0..3 { c[k] += (q[3 + k] - c[k]) * p } }
        let c = c.map(|v| (v * luz).clamp(0., 255.) as u32);
        (0xFF00_0000 | c[0] << 16 | c[1] << 8 | c[2]) as i32
    }).collect()
}
fn junta(h: &[[u8; LARGO]], ms: &[i64], cap: &[bool]) -> Vec<i32> { parecidas(&h.concat(), ms, cap, &AtomicBool::new(false)).unwrap() }

#[test] fn la_misma_foto_a_otro_tamano_y_con_otra_luz_se_reconoce() {
    let h = [huella(&foto(7, 256, 192, 0., 1.), 256, 192), huella(&foto(7, 128, 96, 0., 1.), 128, 96), huella(&foto(7, 200, 150, 0.005, 1.08), 200, 150), huella(&foto(8, 256, 192, 0., 1.), 256, 192)].map(Option::unwrap);
    let g = junta(&h, &[0; 4], &[false; 4]);
    assert!(g[0] >= 0 && g[0] == g[1] && g[1] == g[2], "{g:?}");
    assert_eq!(-1, g[3]);
}
#[test] fn fotos_distintas_no_se_juntan() {
    let h: Vec<_> = (1..=600).map(|s| huella(&foto(s, 64, 48, 0., 1.), 64, 48).unwrap()).collect();
    assert!(junta(&h, &vec![0; 600], &vec![false; 600]).iter().all(|g| *g == -1));
    // Ni hechas en el mismo minuto.
    assert!(junta(&h, &(1..=600).map(|i| 1_700_000_000_000 + i).collect::<Vec<_>>(), &vec![false; 600]).iter().all(|g| *g == -1));
}
#[test] fn lisas_negras_y_capturas_no_se_juntan_por_parecerse() {
    let liso = |c: u32| huella(&vec![(0xFF00_0000 | c) as i32; 64 * 64], 64, 64).unwrap();
    assert!(junta(&[liso(0), liso(0), liso(0xFFFFFF), liso(0xFFFFFF)], &[0; 4], &[false; 4]).iter().all(|g| *g == -1));
    let (a, b) = (huella(&foto(3, 128, 256, 0., 1.), 128, 256).unwrap(), huella(&foto(3, 128, 256, 0.02, 1.), 128, 256).unwrap());
    assert_eq!(vec![0, 0], junta(&[a, b], &[0; 2], &[false; 2]));
    assert_eq!(vec![-1, -1], junta(&[a, b], &[0; 2], &[true, false]), "una captura solo con otra casi igual");
    assert_eq!(vec![0, 0], junta(&[a, a], &[0; 2], &[true; 2]));
}
#[test] fn cada_una_se_parece_a_la_central_y_no_hay_grupos_de_una() {
    // Una escena que se desplaza poco a poco: la primera y la última ya no se parecen.
    let h: Vec<_> = (0..40).map(|i| huella(&foto(5, 96, 72, i as f32 * 0.012, 1.), 96, 72).unwrap()).collect();
    let g = junta(&h, &[0; 40], &[false; 40]);
    assert_ne!(g[0], g[39]);
    for (i, c) in g.iter().enumerate() { if *c >= 0 {
        assert_eq!(*c, g[*c as usize]);
        assert!(g.iter().filter(|x| *x == c).count() > 1);
        assert!(*c as usize == i || junta(&[h[*c as usize], h[i]], &[0; 2], &[false; 2])[0] == 0);
    } }
}
#[test] fn medidas_falsas_y_bytes_al_azar_no_rompen_nada() {
    assert!(huella(&[], 0, 0).is_none()); assert!(huella(&[1, 2, 3], 2, 2).is_none()); assert!(huella(&[0; 4], usize::MAX, 4).is_none());
    for (w, h) in [(1, 1), (1, 500), (500, 1), (3, 7), (16, 17), (17, 17), (18, 400), (4096, 2)] { assert!(huella(&vec![-1; w * h], w, h).is_some(), "{w}x{h}"); }
    let mut d = Dado(99);
    for _ in 0..300 { let (w, h) = (1 + d.de(60) as usize, 1 + d.de(60) as usize); let px: Vec<i32> = (0..w * h).map(|_| d.tira() as i32).collect(); huella(&px, w, h).unwrap(); }
    let no = AtomicBool::new(false);
    assert!(parecidas(&[0; 100], &[0], &[false], &no).is_none()); assert!(parecidas(&[0; 128], &[0], &[], &no).is_none());
    assert_eq!(Some(vec![]), parecidas(&[], &[], &[], &no));
    for _ in 0..50 { let n = d.de(80) as usize; let h: Vec<u8> = (0..n * LARGO).map(|_| d.tira() as u8).collect(); let ms: Vec<i64> = (0..n).map(|_| d.tira() as i64).collect();
        assert_eq!(n, parecidas(&h, &ms, &vec![false; n], &no).unwrap().len()); }
    assert!(parecidas(&[0; 128], &[0], &[false], &AtomicBool::new(true)).is_none(), "cancelado");
}
#[test] fn el_contenido_es_blake3_y_respeta_el_tope() {
    let v: Vec<u8> = (0..1_000_000u32).map(|i| (i % 251) as u8).collect();
    let (h, n) = contenido(&v[..], u64::MAX).unwrap();
    assert_eq!((*blake3::hash(&v).as_bytes(), 1_000_000), (h, n));
    assert_eq!((*blake3::hash(&v[..70_000]).as_bytes(), 70_000), contenido(&v[..], 70_000).unwrap());
    assert_eq!((*blake3::hash(b"").as_bytes(), 0), contenido(&b""[..], u64::MAX).unwrap());
}

#[test]
fn cercania_ordena_por_direccion() {
    use luma_motor::cercania::{cercania, LARGO};
    let a: Vec<i8> = (0..LARGO).map(|i| (i % 251) as i8).collect();
    let mitad: Vec<i8> = a.iter().map(|x| x / 2).collect();
    let al_reves: Vec<i8> = a.iter().map(|x| x.saturating_neg()).collect();
    let r = cercania(&a, &[&a[..], &mitad, &al_reves, &vec![0; LARGO], &vec![-128; LARGO]].concat()).unwrap();
    assert!((r[0] - 1.0).abs() < 1e-5 && r[1] > 0.99 && r[2] < -0.99 && r[3] == 0.0 && r[4].is_finite());
    assert_eq!(cercania(&a, &[]).unwrap().len(), 0);
    assert!(cercania(&a[1..], &a).is_none() && cercania(&a, &a[1..]).is_none());
}
