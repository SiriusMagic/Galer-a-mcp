//! El puente con Kotlin (`app.luma.busqueda.Motor`). Un fallo del motor se atrapa y sale como `null` o `false`: nunca cierra la app.
#![allow(non_snake_case)]

use std::io::{Read, Seek, SeekFrom};
use std::mem::ManuallyDrop;
use std::os::fd::FromRawFd;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Mutex, MutexGuard};

use jni::objects::{JClass, JIntArray, JString};
use jni::sys::{jboolean, jbyteArray, jint, jlong};
use jni::JNIEnv;

use crate::modelo::{Modelo, LADO, SALEN};

/// 0: fotos. 1: frases. Se abren al hacer falta y se sueltan al terminar, porque ocupan unos 150 MB de memoria cada uno.
static MODELOS: [Mutex<Option<Modelo>>; 2] = [Mutex::new(None), Mutex::new(None)];

fn modelo(cual: jint) -> Option<MutexGuard<'static, Option<Modelo>>> {
    MODELOS.get(usize::try_from(cual).ok()?).map(|m| m.lock().unwrap_or_else(|e| e.into_inner()))
}
fn seguro<T>(hace: impl FnOnce() -> Option<T>) -> Option<T> { catch_unwind(AssertUnwindSafe(hace)).ok().flatten() }
fn bytes(env: &JNIEnv, v: Option<[i8; SALEN]>) -> jbyteArray {
    v.and_then(|v| env.byte_array_from_slice(&v.map(|x| x as u8)).ok()).map_or(std::ptr::null_mut(), |a| a.into_raw())
}

/// Abre un modelo si no lo estaba. El archivo lo abre y lo cierra Kotlin; el modelo empieza en `desde` y mide `largo`.
#[no_mangle]
pub extern "system" fn Java_app_luma_busqueda_Motor_abre(_: JNIEnv, _: JClass, cual: jint, fd: jint, desde: jlong, largo: jlong) -> jboolean {
    seguro(|| {
        let mut m = modelo(cual)?;
        if m.is_none() {
            if fd < 0 { return None }
            // Prestado: ManuallyDrop, para no cerrar el que cerrará Kotlin.
            let mut f = ManuallyDrop::new(unsafe { std::fs::File::from_raw_fd(fd) });
            f.seek(SeekFrom::Start(u64::try_from(desde).ok()?)).ok()?;
            // Cuatro hilos: los núcleos lentos de más solo hacen esperar y calientan.
            let hilos = std::thread::available_parallelism().map_or(2, |n| n.get().min(4));
            *m = Some(Modelo::abre((&mut *f).take(u64::try_from(largo).ok()?), hilos)?);
        }
        Some(())
    }).is_some() as jboolean
}

#[no_mangle]
pub extern "system" fn Java_app_luma_busqueda_Motor_suelta(_: JNIEnv, _: JClass, cual: jint) {
    seguro(|| { *modelo(cual)? = None; Some(()) });
}

/// Los números de una foto de 256 × 256 píxeles ARGB.
#[no_mangle]
pub extern "system" fn Java_app_luma_busqueda_Motor_foto(env: JNIEnv, _: JClass, pixeles: JIntArray) -> jbyteArray {
    let r = seguro(|| {
        if env.get_array_length(&pixeles).ok()? as usize != LADO * LADO { return None }
        let mut px = vec![0i32; LADO * LADO];
        env.get_int_array_region(&pixeles, 0, &mut px).ok()?;
        modelo(0)?.as_ref()?.foto(&px)
    });
    bytes(&env, r)
}

/// Los números de una frase.
#[no_mangle]
pub extern "system" fn Java_app_luma_busqueda_Motor_texto(mut env: JNIEnv, _: JClass, frase: JString) -> jbyteArray {
    let r = seguro(|| {
        let t: String = env.get_string(&frase).ok()?.into();
        modelo(1)?.as_ref()?.texto(&t)
    });
    bytes(&env, r)
}
