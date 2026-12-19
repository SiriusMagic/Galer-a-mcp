# Hoja de ruta de Luma

## Hecho
- 0.5.0–0.12.0: herramientas `gallery_*` para Arka (hoy por IPC firmado).
- 0.13.0: búsqueda por nombre y álbum, sin ML Kit (APK de 33 MB a 6 MB).
- 1.0.0:
  - **Organizar:** ráfagas; álbumes del sistema (con Recortes) y a tu gusto (copiar sin duplicar, mover, renombrar,
    fusionar, quitar solo el álbum); portadas con deslizar por año; lugares por GPS; búsqueda por frase; memorias
    (quitar y exportar).
  - **Editar:** filtros, marca de agua, quitar objetos, HD ×2, encuadre por tercios y ampliar por reflejo.
  - **Crear:** collage, presentación con tema y forma, PDF ordenable, escáner, recortar video, GIF y foto en
    movimiento (extraer y quitar).
  - **Además:** leer códigos QR y widget con interruptor.

## Fuera por ahora (y por qué)

**Necesitan ML Kit u otro modelo en el teléfono.** 0.13.0 los quitó a propósito por el tamaño del APK, y volver a
meterlos es una decisión aparte:
- búsqueda por categorías (gato, perro, comida, cielo…);
- memorias de comida y de retratos;
- texto de la imagen (OCR);
- personas y mascotas por caras;
- recortar el sujeto y desenfoque de fondo;
- búsqueda por vectores densos.

Sin etiquetas de lo que aparece en la foto no hay con qué agruparlas.

**No tienen una alternativa local fiable:**
- quitar reflejos, sombras y destellos;
- arreglar ojos cerrados y caras de grupo;
- arte con IA;
- foto 3D;
- el relleno generativo de «Ampliar» y del borrador.

«Ampliar» refleja los bordes y «Quitar objetos» rellena desde los bordes, sin inventar contenido.

**Otras razones:**
- **Nombres de lugares (ciudad, país):** necesitan internet o una base de datos grande; Lugares agrupa por
  coordenadas.
- **Exportar la presentación como video y videos de varios clips con subtítulos:** codificar con MediaCodec no se puede
  probar sin teléfono; la presentación se ve en Luma.
- **Pasar fotos por NFC o al ordenador:** necesitan red o permisos amplios.
- **Paginación para bibliotecas muy grandes.**
