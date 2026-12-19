# Galería MCP · Luma

**Luma** es una galería Android local, privada y sin publicidad. La meta del proyecto es que una IA (Claude,
ChatGPT…) pueda **buscar y ordenar tus fotos sin verlas**, a través de Arka, igual que Stone ofrece su música por MCP.

## Estado (1.0.0)

- **Organizar:** fotos por día, meses y años (con portada por año), selección múltiple, álbumes del sistema (Cámara,
  Videos, Capturas, Favoritos, Grabaciones, Descargas, Bluetooth, Collages, Escaneos, Recortes) y los tuyos: copiar sin
  duplicar, mover, renombrar, fusionar, quitar solo el álbum o eliminarlo con sus fotos, ordenar, portada y «Otros
  álbumes». Ráfagas, Lugares (GPS de la foto, sin internet), Memorias, Bóveda con el
  bloqueo del teléfono y Eliminado recientemente con los días que quedan.
- **Buscar por frase** en el teléfono: «capturas del mes pasado», «videos de verano de 2023», más nombre y álbum.
- **Editar:** recortar (con encuadre sugerido por tercios y «Ampliar» reflejando los bordes), ajustes, 22 filtros,
  dibujar, texto, mosaico, marca de agua, quitar objetos (relleno desde los bordes), HD ×2 (escalado y nitidez) y
  Retoque (histograma y matrices de color). Nada de esto usa IA ni modelos. Se guarda como copia o reemplazando el
  original (con confirmación de Android); avisa antes de quitar el movimiento a una foto en movimiento.
- **Crear:** collage, presentación (tema, forma y música), PDF con páginas ordenables, escáner de documentos
  (imágenes o PDF), recortar video, GIF y video de las fotos en movimiento. Leer códigos QR de una foto. Widget «Foto
  destacada» con interruptor en Ajustes.
- **Herramientas para Arka (IPC firmado):** tu IA busca y crea en tus fotos sin verlas (`gallery_*`), solo a través
  de Arka.
- Permisos: **leer fotos y videos** y **ubicación de las fotos** (solo para Lugares). Sin permiso de internet. Sin
  anuncios.

APK: [`android/Luma-1.0.0.apk`](android/Luma-1.0.0.apk) (`app.luma.gallery`, 64 bits, firmado como Stone y Gateway Hub).

## Licencias de terceros añadidas en 1.0

Las dos son Apache 2.0 y no usan la red:
- `androidx.exifinterface` (The Android Open Source Project).
- `com.google.zxing:core` 3.5.4 (ZXing authors).

Los avisos de la app viven en el módulo compartido `familia` (`licenses_*.md`), que se edita en Inicio y no aquí. Hay
que añadirlas allí.

## Compilar y probar

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

Las capturas de las pantallas quedan en `android/app/build/screenshots/`.

## Siguiente

Ver [ROADMAP.md](ROADMAP.md): lo que queda fuera y por qué.
