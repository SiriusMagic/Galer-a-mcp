//! El puente con Kotlin (`app.luma.gallery.data.Motor`). Un fallo del motor se atrapa y sale como `null`: nunca cierra Luma.
#![allow(non_snake_case)]

use std::mem::ManuallyDrop;
use std::os::fd::FromRawFd;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::AtomicBool;

use jni::objects::{JByteArray, JClass, JIntArray, JLongArray};
use jni::sys::{jbyteArray, jfloat, jfloatArray, jint, jintArray, jlong};
use jni::JNIEnv;

use zeroize::Zeroizing;

use crate::{ampliar, boveda, cercania, contenido::contenido, huella, parejas};

fn seguro<T>(hace: impl FnOnce() -> Option<T>) -> Option<T> { catch_unwind(AssertUnwindSafe(hace)).ok().flatten() }
fn bytes(env: &JNIEnv, b: Option<Vec<u8>>) -> jbyteArray { b.and_then(|b| env.byte_array_from_slice(&b).ok()).map_or(std::ptr::null_mut(), |a| a.into_raw()) }

/// La huella de una miniatura (píxeles ARGB, fila a fila).
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_huella(env: JNIEnv, _: JClass, pixeles: JIntArray, ancho: jint, alto: jint) -> jbyteArray {
    let r = seguro(|| {
        let (w, h) = (usize::try_from(ancho).ok()?, usize::try_from(alto).ok()?);
        if w > huella::LADO || h > huella::LADO || env.get_array_length(&pixeles).ok()? as usize != w * h { return None }
        let mut px = vec![0i32; w * h];
        env.get_int_array_region(&pixeles, 0, &mut px).ok()?;
        huella::huella(&px, w, h).map(|x| x.to_vec())
    });
    bytes(&env, r)
}

/// Los píxeles que da Kotlin, si son `ancho` × `alto`.
fn foto(env: &JNIEnv, pixeles: &JIntArray, ancho: jint, alto: jint) -> Option<(Vec<i32>, usize, usize)> {
    let (w, h) = (usize::try_from(ancho).ok()?, usize::try_from(alto).ok()?);
    if w == 0 || h == 0 || w > ampliar::LADO || h > ampliar::LADO || env.get_array_length(pixeles).ok()? as usize != w * h { return None }
    let mut px = vec![0i32; w * h];
    env.get_int_array_region(pixeles, 0, &mut px).ok()?;
    Some((px, w, h))
}
fn enteros(env: &JNIEnv, v: Option<Vec<i32>>) -> jintArray {
    v.and_then(|v| { let a = env.new_int_array(v.len() as i32).ok()?; env.set_int_array_region(&a, 0, &v).ok()?; Some(a.into_raw()) }).unwrap_or(std::ptr::null_mut())
}

/// «HD»: la foto a `nw` × `nh`, con los bordes más marcados (`cuanto`).
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_amplia(env: JNIEnv, _: JClass, pixeles: JIntArray, ancho: jint, alto: jint, nw: jint, nh: jint, cuanto: jfloat) -> jintArray {
    let r = seguro(|| {
        let (nw, nh) = (usize::try_from(nw).ok()?, usize::try_from(nh).ok()?);
        if nw == 0 || nh == 0 || nw > ampliar::LADO || nh > ampliar::LADO { return None }
        let (px, w, h) = foto(&env, &pixeles, ancho, alto)?;
        Some(ampliar::amplia(&px, w, h, nw, nh, cuanto))
    });
    enteros(&env, r)
}

/// La foto desenfocada con radio `radio`.
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_desenfoca(env: JNIEnv, _: JClass, pixeles: JIntArray, ancho: jint, alto: jint, radio: jint) -> jintArray {
    let r = seguro(|| { let (px, w, h) = foto(&env, &pixeles, ancho, alto)?; Some(ampliar::desenfoca(&px, w, h, radio.clamp(0, ampliar::LADO as i32) as usize)) });
    enteros(&env, r)
}

/// BLAKE3 (32 bytes) y cuántos bytes se leyeron (8, big endian). El archivo lo abre y lo cierra Kotlin.
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_contenido(env: JNIEnv, _: JClass, fd: jint, tope: jlong) -> jbyteArray {
    let r = seguro(|| {
        if fd < 0 { return None }
        // Prestado: ManuallyDrop, para no cerrar el que cerrará Kotlin.
        let f = ManuallyDrop::new(unsafe { std::fs::File::from_raw_fd(fd) });
        let (h, n) = contenido(&*f, tope.max(0) as u64).ok()?;
        Some([&h[..], &n.to_be_bytes()].concat())
    });
    bytes(&env, r)
}

/// El grupo de cada foto, o -1 (`capturas`: un 1 si es una captura de pantalla).
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_parecidas(env: JNIEnv, _: JClass, huellas: JByteArray, ms: JLongArray, capturas: JByteArray) -> jintArray {
    let r = seguro(|| {
        let h = env.convert_byte_array(&huellas).ok()?;
        let mut t = vec![0i64; env.get_array_length(&ms).ok()? as usize];
        env.get_long_array_region(&ms, 0, &mut t).ok()?;
        let c: Vec<bool> = env.convert_byte_array(&capturas).ok()?.iter().map(|x| *x != 0).collect();
        parejas::parecidas(&h, &t, &c, &AtomicBool::new(false))
    });
    r.and_then(|g| { let a = env.new_int_array(g.len() as i32).ok()?; env.set_int_array_region(&a, 0, &g).ok()?; Some(a.into_raw()) }).unwrap_or(std::ptr::null_mut())
}

/// Cuánto se parece cada foto a la frase.
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_cercania(env: JNIEnv, _: JClass, frase: JByteArray, fotos: JByteArray) -> jfloatArray {
    let r = seguro(|| {
        let lee = |a: &JByteArray| { let mut v = vec![0i8; env.get_array_length(a).ok()? as usize]; env.get_byte_array_region(a, 0, &mut v).ok()?; Some(v) };
        cercania::cercania(&lee(&frase)?, &lee(&fotos)?)
    });
    r.and_then(|g| { let a = env.new_float_array(g.len() as i32).ok()?; env.set_float_array_region(&a, 0, &g).ok()?; Some(a.into_raw()) }).unwrap_or(std::ptr::null_mut())
}

// La Bóveda. Los archivos los abre y los cierra Kotlin; -1 o `null` si no se pudo.

fn clave<const N: usize>(env: &JNIEnv, a: &JByteArray) -> Option<Zeroizing<[u8; N]>> {
    if env.get_array_length(a).ok()? as usize != N { return None }
    let mut b = Zeroizing::new([0i8; N]);
    env.get_byte_array_region(a, 0, &mut b[..]).ok()?;
    let mut k = Zeroizing::new([0u8; N]);
    k.iter_mut().zip(b.iter()).for_each(|(x, y)| *x = *y as u8);
    Some(k)
}
fn prestado(fd: jint) -> Option<ManuallyDrop<std::fs::File>> { (fd >= 0).then(|| ManuallyDrop::new(unsafe { std::fs::File::from_raw_fd(fd) })) }

/// Cierra el archivo, lo guarda en el disco y comprueba leyéndolo que quedó bien (`a` tiene que poder leerse).
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_sella(env: JNIEnv, _: JClass, de: jint, a: jint, publica: JByteArray) -> jlong {
    seguro(|| {
        let (de, a, p) = (prestado(de)?, prestado(a)?, clave(&env, &publica)?);
        boveda::sella_seguro(&mut &*de, &mut &*a, &p, |_| a.sync_all()).ok()
    }).map_or(-1, |n| n as jlong)
}

#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_abre(env: JNIEnv, _: JClass, de: jint, a: jint, semilla: JByteArray) -> jlong {
    seguro(|| {
        let (de, a, s) = (prestado(de)?, prestado(a)?, clave(&env, &semilla)?);
        let n = boveda::abre(&mut &*de, &mut &*a, &s).ok()?;
        a.sync_all().ok()?;
        Some(n)
    }).map_or(-1, |n| n as jlong)
}

#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_sellaBytes(env: JNIEnv, _: JClass, claro: JByteArray, publica: JByteArray) -> jbyteArray {
    let r = seguro(|| {
        let (d, p) = (Zeroizing::new(env.convert_byte_array(&claro).ok()?), clave(&env, &publica)?);
        let mut v = Vec::with_capacity(d.len() + 256);
        boveda::sella(&mut &d[..], &mut v, &p).ok()?;
        Some(v)
    });
    bytes(&env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_abreBytes(env: JNIEnv, _: JClass, cerrado: JByteArray, semilla: JByteArray) -> jbyteArray {
    let r = seguro(|| {
        let (d, s) = (env.convert_byte_array(&cerrado).ok()?, clave(&env, &semilla)?);
        let mut v = Vec::with_capacity(d.len());
        boveda::abre(&mut &d[..], &mut v, &s).ok()?;
        Some(v)
    });
    bytes(&env, r)
}

#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_publica(env: JNIEnv, _: JClass, semilla: JByteArray) -> jbyteArray {
    let r = seguro(|| clave(&env, &semilla).map(|s| boveda::publica(&s).to_vec()));
    bytes(&env, r)
}

/// El código de rescate (ASCII) de una semilla.
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_codigo(env: JNIEnv, _: JClass, semilla: JByteArray) -> jbyteArray {
    let r = seguro(|| clave(&env, &semilla).map(|s| boveda::codigo(&s).into_bytes()));
    bytes(&env, r)
}

/// La semilla de un código escrito a mano (UTF-8), o `null` si está mal copiado.
#[no_mangle]
pub extern "system" fn Java_app_luma_gallery_data_Motor_semilla(env: JNIEnv, _: JClass, codigo: JByteArray) -> jbyteArray {
    let r = seguro(|| { let c = Zeroizing::new(env.convert_byte_array(&codigo).ok()?); boveda::semilla(std::str::from_utf8(&c).ok()?).map(|s| s.to_vec()) });
    bytes(&env, r)
}
