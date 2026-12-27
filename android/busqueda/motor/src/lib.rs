//! Motor de Búsqueda de Galería: pone una foto y una frase en el mismo «mapa» de 768 números; cuanto más cerca caen, más se parece lo
//! que se ve a lo que se dice. Kotlin da los píxeles o la frase; aquí se hace lo que cuesta. Sin red.
//!
//! - [`palabras`]: parte la frase en los trozos que conoce el modelo.
//! - [`modelo`]: abre un modelo comprimido y lo ejecuta (con `rten`, también en Rust).
//! - `puente`: lo que llama Kotlin (`Motor.kt`).
//!
//! El modelo es SigLIP 2 (Google, Apache 2.0), reducido con `busqueda/modelo/hacer.py`.

pub mod modelo;
pub mod palabras;
mod puente;
