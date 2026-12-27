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
- 1.1.0: editor completo sin modelos: 15 ajustes con Auto, intensidad de filtros, enderezar y formas 3:2/2:3/original,
  comparar y restaurar (también tras reemplazar), mosaico, texto y marca de agua más ricos, quitar objetos con Telea y
  rodeando, desenfoque de retrato o fondo con el detector de caras de Android o sujeto pintado.
- 1.1.1: la IA propone y la persona confirma dentro de Luma; conexión firmada y con caducidad; códigos tapados.
- 1.2.0: «Duplicadas y parecidas» con motor en Rust.
- 1.3.0: «Buscar por lo que se ve», con el modelo en un complemento aparte (Búsqueda de Galería).
- 1.4.0: la Bóveda, cifrada de verdad, con código de rescate.

## Pendiente
- Medir «Preparar» en teléfonos reales: segundos por foto, calor y batería (el modelo solo se ha medido en un ordenador).
- Medir en un teléfono real cuánto tarda la primera búsqueda de duplicadas (la mayor parte debería ser leer las miniaturas).
- Probar 1.1.1 en un teléfono real: notificaciones de lo que pide Arka, su confirmación seguida de la de Android, y la
  conexión que caduca.

## Fuera por ahora (y por qué)

**Necesitan otro modelo en el teléfono, o que las memorias usen el complemento Búsqueda de Galería:**
- memorias de comida y de retratos;
- texto de la imagen (OCR);
- personas y mascotas por caras.

**Editor con IA que no entró en 1.1.0** (no hay internet ni forma de revisar licencias de pesos aquí; los modelos
abiertos tendrían que revisar la licencia de sus pesos e ir incluidos, sin descargas):
- **Ampliar con relleno generativo** (en la nube en otras apps): local solo con LaMa o MI-GAN; hoy se reflejan bordes.
- **HD con IA / super-resolución:** Real-ESRGAN por mosaicos; hoy HD ×2 es bicúbico y máscara de enfoque.
- **Arte con IA** (estilos, ropa, fondos): solo existe en la nube; como mucho, efectos clásicos (posterizado, boceto, óleo).
- **Recortar el sujeto y desenfoque por segmentación:** MODNet o MobileSAM; hoy el sujeto son caras de Android u óvalo pintado.
- **Desenfoque por profundidad:** Depth Anything V2 Small o MiDaS small.
- **Quitar objetos generativo y «rodear» inteligente:** LaMa / MI-GAN para rellenar, MobileSAM o EfficientSAM para seleccionar; hoy Telea y polígono.
- **Composición con detector de sujeto:** D-FINE o YuNet; hoy el mapa de detalle con tercios, centro y diagonales.
- **Quitar sombras en fotos (`deshadow`):** se puede hacer sin modelo (A, limitado): estimar la luz con un desenfoque
  muy amplio y dividir, como ya hace el escáner con documentos. En fotos normales oscurece o aplana lo que no es
  sombra, así que queda para una versión que pueda probarse con fotos reales en un teléfono.
- **Quitar destellos y reflejos:** sin método clásico fiable; como mucho, marcarlos a mano y usar «Quitar objetos».
- **Editor de memorias (portada, renombrar, filtro):** las memorias se calculan cada vez desde las fechas y no tienen
  dónde guardar nombre, portada ni filtro propios; hace falta un almacén de memorias editadas (como el de álbumes) y
  su herramienta MCP. Hoy se puede quitar fotos de una memoria y exportarla.
- **Ampliar con giro y bordes libres:** es geometría sencilla (A), pero sin relleno generativo las esquinas que deja el
  giro y los bordes grandes solo se pueden reflejar, y el resultado se ve repetido; se deja junto al relleno con
  LaMa / MI-GAN. Hoy «Ampliar» crece por igual o a una forma.
- **Rotar el texto con dos dedos** sobre la foto: hoy se mueve y cambia de tamaño, sin girar.
- **Foto en movimiento (elegir portada, crear desde video), cámara lenta y exportar memorias a video:** necesitan
  MediaCodec y probarlo en un teléfono.

**No tienen una alternativa local fiable:**
- quitar reflejos y destellos;
- arreglar ojos cerrados y caras de grupo;
- arte con IA;
- foto 3D;
- el relleno generativo de «Ampliar» y del borrador.

«Ampliar» refleja los bordes y «Quitar objetos» reconstruye desde los bordes (Telea), sin inventar contenido.

**Otras razones:**
- **Nombres de lugares (ciudad, país):** necesitan internet o una base de datos grande; Lugares agrupa por
  coordenadas.
- **Exportar la presentación como video y videos de varios clips con subtítulos:** codificar con MediaCodec no se puede
  probar sin teléfono; la presentación se ve en Luma.
- **Pasar fotos por NFC o al ordenador:** necesitan red o permisos amplios.
- **Paginación para bibliotecas muy grandes.**
