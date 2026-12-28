//! Motor de Luma: dice qué fotos son iguales o se parecen. Kotlin lee la galería, pide las miniaturas a Android y hace las
//! pantallas; aquí se hace lo que cuesta. No abre archivos ni conexiones: solo mira los píxeles y el archivo ya abierto que
//! le da Kotlin.
//!
//! - [`huella`]: 128 bytes que resumen cómo se ve una foto.
//! - [`parejas`]: junta las huellas que se parecen, con todos los núcleos.
//! - [`contenido`]: la huella BLAKE3 de un archivo, para las copias exactas.
//! - [`boveda`]: cierra y abre lo que se guarda en la Bóveda.
//! - [`cercania`]: qué fotos se parecen más a una frase.
//! - [`ampliar`]: «HD ×2» y el desenfoque del editor de fotos.
//! - `puente`: lo que llama Kotlin (`data/Motor.kt`).
//!
//! La idea (gradiente doble sobre una reducción de la foto, y distancia de Hamming) es la de czkawka e image_hasher (MIT);
//! el código es propio. Lo que añade: comprobar también el color y no fiarse de fotos casi lisas.

pub mod ampliar;
pub mod boveda;
pub mod cercania;
pub mod contenido;
pub mod huella;
pub mod parejas;
mod puente;
