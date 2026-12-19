# Hoja de ruta de Luma

## Hecho
- 0.5.0–0.12.0: herramientas `gallery_*` para Arka (hoy por IPC firmado).
- 0.13.0: búsqueda por nombre y álbum, sin ML Kit (APK de 33 MB a 6 MB).
- 1.0.0: ráfagas, álbumes del sistema y a tu gusto, portadas, lugares por GPS, búsqueda por frase, filtros, marca de
  agua, quitar objetos, HD ×2, collage, presentación, escáner, recortar video, GIF, foto en movimiento y widget.

## Fuera por ahora (y por qué)
- **Texto de la imagen (OCR), personas por caras, recortar el sujeto / desenfoque de fondo y búsqueda por vectores
  densos:** necesitan ML Kit u otro modelo en el teléfono, y 0.13.0 lo quitó a propósito (tamaño del APK). Volver a
  meterlo es una decisión aparte.
- **Borrador, ampliar el fondo, arte con IA, reflejos, 3D y «mejor composición» generativos:** no hay modelo local fiable;
  «Quitar objetos» y «HD ×2» usan matemáticas propias.
- **Nombres de lugares (ciudad, país):** necesitan internet o una base de datos grande; Lugares agrupa por coordenadas.
- **Exportar la presentación como video y videos de varios clips con subtítulos:** codificar con MediaCodec no se puede
  probar sin teléfono; la presentación se ve en Luma.
- **Pasar fotos por NFC o al ordenador:** necesitan red o permisos amplios.
- Paginación para bibliotecas muy grandes.
