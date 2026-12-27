//! Con el modelo de verdad (busqueda/modelo/saca.sh).
//! `frases.tsv`: frases de Crossmodal-3600 (Thapliyal y otros, Google; CC-BY 4.0).
use busqueda_motor::modelo::{parecido, Modelo, LADO};
use busqueda_motor::palabras::{numeros, LARGO};
use std::fs::{self, File};

fn ruta(n: &str) -> String { format!("{}/../src/main/assets/{n}", env!("CARGO_MANIFEST_DIR")) }
fn abre(n: &str) -> Modelo { Modelo::abre(File::open(ruta(n)).expect("falta el modelo: busqueda/modelo/saca.sh"), 4).unwrap() }
fn pinta(f: impl Fn(i32, i32) -> i32) -> Vec<i32> { (0..LADO * LADO).map(|i| f((i % LADO) as i32, (i / LADO) as i32)).collect() }

#[test]
fn parte_las_frases_como_el_original() {
    // Los números que da el partidor de Google, pasados al vocabulario recortado (modelo/hacer.py).
    for l in include_str!("frases.tsv").lines() {
        let (n, frase) = l.split_once('\t').unwrap();
        let n: Vec<i32> = n.split(' ').map(|x| x.parse().unwrap()).collect();
        assert_eq!(&numeros(frase)[..n.len()], &n[..], "{frase}");
        assert!(numeros(frase)[n.len()..].iter().all(|x| *x == 0));
    }
}

#[test]
fn cualquier_frase_da_numeros_validos() {
    let larga = "perro ".repeat(5000);
    for f in ["", "   ", "🐶🎂", "日本の海", "\0\t\n", "ÁRBOL", "a\u{301}rbol", larga.as_str(), "<eos><pad>"] {
        let n = numeros(f);
        assert_eq!(n.len(), LARGO);
        assert!(n.iter().all(|x| (0..48186).contains(x)), "{f}");
        assert_eq!(n.iter().filter(|x| **x == 1).count(), 1, "un solo final: {f}");
    }
    assert_eq!(numeros("PERRO en la  Playa "), numeros("perro en la playa"));
}

#[test]
fn encuentra_lo_que_se_describe() {
    let azul = |_: i32, y: i32| if y < 128 { 0xff87ceeb_u32 as i32 } else { 0xff2e8b57_u32 as i32 };
    let circulo = pinta(|x, y| if (x - 128).pow(2) + (y - 128).pow(2) < 80 * 80 { 0xffe01010_u32 as i32 } else { -1 });
    let cuadro = pinta(|x, y| if (60..196).contains(&x) && (60..196).contains(&y) { 0xff1030e0_u32 as i32 } else { -1 });
    let campo = pinta(azul);
    let foto = abre("foto.modelo");
    let v = [circulo, cuadro, campo].map(|p| foto.foto(&p).unwrap());
    assert!(foto.foto(&[0; 10]).is_none());
    drop(foto);
    let texto = abre("texto.modelo");
    for (i, frases) in [["un círculo rojo", "a red circle"], ["un cuadrado azul", "a blue square"]].iter().enumerate() {
        for f in frases {
            let q = texto.texto(f).unwrap();
            let s: Vec<f32> = v.iter().map(|v| parecido(v, &q)).collect();
            assert!((0..3).all(|k| k == i || s[k] < s[i]), "{f}: {s:?}");
        }
    }
    assert_eq!(texto.texto("un gato"), texto.texto("Un  GATO"));
}

#[test]
fn un_modelo_danado_no_se_abre() {
    let b = fs::read(ruta("foto.modelo")).unwrap();
    assert!(Modelo::abre(&b[..0], 1).is_none());
    assert!(Modelo::abre(&b[..b.len() / 2], 1).is_none());
    assert!(Modelo::abre(&[b"XXXX", &b[4..]].concat()[..], 1).is_none());
    assert!(Modelo::abre(&[b"LBM1", &[255; 4][..], &b[8..5000]].concat()[..], 1).is_none());
    assert!(Modelo::abre(&[b"LBM1", &10u32.to_le_bytes()[..], &b[8..]].concat()[..], 1).is_none());
}
