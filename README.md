# Galería MCP · Luma

**Luma** es una galería Android local, privada y sin publicidad. La meta del proyecto es que una IA (Claude,
ChatGPT…) pueda **buscar y ordenar tus fotos sin verlas**, a través de Arka, igual que Stone ofrece su música por MCP.

## Estado (1.4.0)

- **Organizar:** fotos por día, meses y años (con portada por año), selección múltiple, álbumes del sistema (Cámara,
  Videos, Capturas, Favoritos, Grabaciones, Descargas, Bluetooth, Collages, Escaneos, Recortes) y los tuyos: copiar sin
  duplicar, mover, renombrar, fusionar, quitar solo el álbum o eliminarlo con sus fotos, ordenar, portada y «Otros
  álbumes». **Duplicadas y parecidas** (copias exactas y fotos que se ven casi igual). Ráfagas, Lugares (GPS de la foto, sin internet), Memorias, Bóveda con el
  bloqueo del teléfono y Eliminado recientemente con los días que quedan.
- **Buscar por frase** en el teléfono: «capturas del mes pasado», «videos de verano de 2023», más nombre y álbum.
- **Buscar por lo que se ve** («perro en la playa»), con el complemento **Búsqueda de Galería**, que se instala aparte. Todo en el
  teléfono y sin internet. Hay que leer las fotos una vez; se detiene si el teléfono se calienta.
- **Editar:** recortar (formas libre, original, 1:1, 4:3, 3:4, 3:2, 2:3, 16:9, 9:16; enderezar ±45°; encuadre
  sugerido por tercios y «Ampliar» reflejando los bordes), 15 ajustes (con Auto: niveles y balance de blancos), 22
  filtros con intensidad, dibujar, texto (negrita, cursiva, sombra y plantillas), mosaico (seis estilos y borrador),
  marca de agua (con lugar), quitar objetos (pincel o rodear; método de Telea), desenfoque de retrato o fondo (caras
  del detector de Android o sujeto pintado, número f), HD ×2 y Retoque. Comparar con el original y restaurarlo. Nada
  de esto usa modelos de IA. Se guarda como copia nueva de fábrica; reemplazar el original pide siempre la
  confirmación de Android y Luma guarda antes el original para poder restaurarlo.
- **Crear:** collage, presentación (tema, forma y música), PDF con páginas ordenables, escáner de documentos
  (imágenes o PDF), recortar video, GIF y video de las fotos en movimiento. Leer códigos QR de una foto. Widget «Foto
  destacada» con interruptor en Ajustes.
- **Herramientas para Arka (IPC firmado):** tu IA busca en tus fotos sin verlas (`gallery_*`), con los códigos y claves de
  los nombres y de los QR tapados, y crea archivos nuevos que llevan «Arka» en el nombre. Favoritas, portadas, orden,
  memorias, copiar, mover, álbumes y restaurar **solo lo propone:** lo ves completo y lo confirmas dentro de Luma; sin
  notificaciones, no pasa nada. Solo tú enciendes la conexión, por 1, 7 o 30 días.
- Permisos: **leer fotos y videos**, **ubicación de las fotos** (solo para Lugares) y **notificaciones** (solo si enciendes
  la conexión con Arka). Sin permiso de internet. Sin anuncios.

APK: [`android/Luma-1.4.0.apk`](android/Luma-1.4.0.apk) (`app.luma.gallery`, 64 bits, firmado como Stone y Gateway Hub) y, si quieres
buscar por lo que se ve, [`android/busqueda/Luma-Busqueda-1.0.0.apk`](android/busqueda/Luma-Busqueda-1.0.0.apk) ([qué es](android/busqueda/README.md)).

## Licencias de terceros

La Bóveda (1.4.0) usa bibliotecas de cifrado de RustCrypto y dalek (MIT, Apache 2.0 o BSD). Las del complemento (el modelo SigLIP 2 de Google, Apache 2.0, y `rten`) están en su pantalla «Licencias».

1.2.0 añade el motor en Rust (`android/motor`), con `jni` y `blake3` (Apache 2.0) y lo que traen; la idea de comparar por
gradiente es de czkawka e `image_hasher` (MIT) y el código es propio.

1.1.1 y 1.1.0 no añaden librerías: los algoritmos de edición (Telea, desenfoque, niveles) están escritos en Luma y el detector
de caras es el de Android.

Añadidas en 1.0

Las dos son Apache 2.0 y no usan la red:
- `androidx.exifinterface` (The Android Open Source Project).
- `com.google.zxing:core` 3.5.4 (ZXing authors).

Los avisos de la app están en `android/app/src/main/assets/familia/licenses_*.md`, que sustituyen a los del módulo `familia`.

## Compilar y probar

Hace falta Rust (`rustup target add aarch64-linux-android`, `cargo install cargo-ndk`) y el NDK 27.3; Gradle compila y prueba el
motor solo. El modelo del complemento sale del APK publicado (`android/busqueda/modelo/saca.sh`; Gradle lo hace solo).

```bash
cd android
./gradlew :familia:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
./gradlew :busqueda:testDebugUnitTest :busqueda:lintDebug :busqueda:assembleRelease   # el complemento
```

Las capturas de las pantallas quedan en `android/app/build/screenshots/`.

## Siguiente

Ver [ROADMAP.md](ROADMAP.md): lo que queda fuera y por qué.
