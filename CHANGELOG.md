# Luma 1.0.0: herramientas para organizar, editar y crear

Todo se calcula en el teléfono, con código propio (sin internet, sin modelos externos ni librerías nuevas salvo
`androidx.exifinterface`). Para cambiar o borrar fotos se usan las peticiones de MediaStore: Android pide confirmación.

**Organizar**
- **Ráfagas:** fotos de la misma cámara con nombre en serie y menos de 1 s entre una y otra (3 o más) se agrupan en
  Álbumes › Ráfagas. Al abrir una se marcan las que valen: «Conservar solo estas» (las demás van a Eliminado recientemente) o «Conservar todas».
- **Álbumes del sistema:** además de Cámara, Videos, Capturas y Favoritos, aparecen Grabaciones de pantalla,
  Descargas, Bluetooth, Collages y Escaneos según la carpeta.
- **Álbumes a tu gusto** (mantener pulsado un álbum): Renombrar (avisa si el nombre es largo, repetido o con
  caracteres no válidos), Fusionar con otro álbum, Eliminar, Mover a «Otros álbumes» / sacarlo de ahí y quitar la
  portada elegida. «Ordenar» por número de fotos, nombre, más nuevo, más antiguo o a mano (flechas ↑ ↓).
- **Portadas:** desde el visor, ⋮ › «Usar como portada del álbum» o «… del año». Pellizcar en Fotos llega a una
  nueva vista por años, cada uno con su portada.
- **Lugares:** lee las coordenadas GPS del EXIF (pide el permiso estrecho `ACCESS_MEDIA_LOCATION` solo al entrar en
  Lugares) y agrupa las fotos por zona (~11 km), sin nombres de ciudad porque eso necesitaría internet.
- **Papelera:** cada foto muestra los días que le quedan antes de borrarse.
- **Detalles ampliados:** cámara, objetivo, apertura, exposición, ISO, distancia focal, flash, resolución y
  coordenadas.
- **Buscar por frase:** «fotos de la playa en verano de 2023», «videos de ayer», «capturas del mes pasado»,
  «favoritas de diciembre»: se entienden meses, estaciones, años, hoy/ayer, esta semana/mes/año, tipo y favoritas;
  el resto busca en nombre y álbum.
- **Memorias nuevas:** estaciones del año y fines de semana con muchas fotos, además de «Un día como hoy» y meses.
- **Widget «Foto destacada»** para la pantalla de inicio: una foto al día (de «Un día como hoy», si no de favoritas o de todas); tocarla abre Luma.

**Editar**
- **15 filtros nuevos con nombre propio** (Brisa, Ámbar, Bosque, Grafito, Lavanda, Coral, Menta, Ocaso, Nieve,
  Cobre, Medianoche, Desierto, Polar, Pétalo, Contraluz), hechos con matrices de color propias.
- **Marca de agua:** fecha y hora de la foto, solo la fecha o texto propio; cinco posiciones, cinco tamaños y color.
- **Quitar objetos:** se pinta sobre lo que sobra y se rellena difundiendo los bordes de alrededor (sin IA).
- **HD ×2:** duplica la resolución con escalado suave y un toque de nitidez.
- **Guardar:** «Copia nueva» (como antes) o «Reemplazar original» (solo JPEG, con confirmación de Android). Se
  recuerda en Ajustes › Galería.

**Crear** (desde «Más» en la selección o el visor)
- **Collage** de 2 a 9 fotos con varios diseños y fondo blanco o negro; se guarda en Pictures/Collages.
- **Presentación:** pase de fotos a pantalla completa con Fundido, Deslizar o Acercar (Ken Burns), segundos por foto
  y música elegida del teléfono. Desde la selección, el visor o la barra de un álbum.
- **Escanear documento:** encuentra las esquinas de la hoja (se pueden arrastrar), endereza la perspectiva y da
  Color, Documento (sin sombras) o B/N; guarda imágenes en Escaneos o un PDF.
- **Video:** recortar sin volver a codificar, exportar un tramo como **GIF** (hasta 5 s, 10 fps, paleta propia) y
  sacar el video de una **foto en movimiento**.

**Herramientas MCP nuevas** (R = lectura, W = crea archivos nuevos o guarda preferencias; ninguna mueve, reemplaza ni
borra): `gallery_bursts` (R), `gallery_burst_keep` (R, solo plan), `gallery_year_cover` (R), `gallery_album_cover`
(W), `gallery_album_set_visible` (W), `gallery_album_reorder` (W), `gallery_places` (R), `gallery_trash` (R, con días
restantes), `gallery_memories` (R), `gallery_filters` (R), `gallery_edit_apply` (W, copia nueva), `gallery_collage`
(W), `gallery_export_gif` (W), `gallery_video_trim` (W), `gallery_scan_document` (W), `gallery_motion_video` (W) y
`gallery_slideshow` (R, plan). `gallery_search` entiende frases (devuelve `understood`) y `gallery_info` trae el EXIF.

**Intenciones en Arka:** «muéstrame las ráfagas» → `gallery_bursts`; «qué fotos tengo en la papelera» →
`gallery_trash`; «fotos de mis viajes / por lugares» → `gallery_places`; «mis memorias» → `gallery_memories`; «pon esta
foto de portada» → `gallery_album_cover`; «oculta / muestra el álbum X» → `gallery_album_set_visible`; «ordena mis
álbumes» → `gallery_album_reorder`; «aplica el filtro Ámbar / ponle marca de agua» → `gallery_edit_apply`
(`gallery_filters` da los nombres); «haz un collage con estas» → `gallery_collage`; «hazme un GIF de este video» →
`gallery_export_gif`; «recorta este video» → `gallery_video_trim`; «escanea este documento» →
`gallery_scan_document`; «saca el video de esta foto» → `gallery_motion_video`; «haz una presentación» →
`gallery_slideshow`. Sin herramienta: el widget, los días en la papelera (ya en `gallery_trash`) y la vista por años
(ya en `gallery_year_cover`), porque son solo cómo se ve.

**Permisos:** nuevo `ACCESS_MEDIA_LOCATION` (solo para leer el GPS de tus fotos, se pide en Lugares). Sigue sin
permiso de internet.

**Probado** con pruebas unitarias, de Robolectric y capturas de pantalla. **No probado en un teléfono real:** recortar
video (MediaMuxer), GIF desde fotogramas de video, video de fotos en movimiento, widget, «Reemplazar original», GPS
con el permiso concedido, música de la presentación, escáner con fotos reales y guardar collages.

# Luma 0.13.5: estados y errores

- **Mientras lee tus fotos** se ve la silueta de la cuadrícula en vez de «Cargando tus fotos…».
- **Pantallas vacías que dicen qué hacer:** Fotos o un álbum sin fotos, una búsqueda sin coincidencias (con «Limpiar búsqueda»), la papelera, Memorias y la Bóveda vacías, con el diseño común de la familia.
- **Editar una foto que no se puede abrir:** ahora lo dice en pantalla, con «Volver» y «Reintentar», en vez de cerrarse con un aviso pasajero.
- **Nuevo álbum / Mover o copiar:** si el nombre lleva / \ : * ? " < > | o es solo puntos, lo dice bajo la caja y Mover / Copiar esperan.
- Sin aviso de «Sin conexión»: Luma no usa internet.

# Luma 0.13.4

- **Vista limpia en el visor:** un toque en la foto oculta todo lo que hay encima (atrás y fecha, la barra de
  compartir · corazón · editar · borrar · más, su menú abierto, el botón de reproducir y las barras del teléfono) para
  ver solo la imagen. Otro toque lo trae de vuelta. El doble toque sigue acercando y alejando.
- **Compilación en GitHub:** cada cambio a `main` y cada PR pasa por pruebas, lint y `assembleRelease` en GitHub
  Actions antes de fusionarse.
- Sin herramienta MCP ni intención en Arka: es solo cómo se ve y se toca el visor.

# Luma 0.13.3

- **Zoom y giro en el visor:** al abrir una foto se puede acercar con dos dedos (hasta 6×), arrastrar cuando hay zoom,
  girar con dos dedos (al soltar se acomoda a 90°, sin cambiar el archivo) y tocar dos veces para acercar o volver.
  Con un dedo y sin zoom sigue pasando de foto deslizando. Es solo para mirar: nada se guarda (para eso está Editar).
- **Botones de vidrio líquido:** atrás, fecha y la barra de compartir · corazón · editar · borrar · más pasan a un
  vidrio translúcido con brillo y borde de luz.
- Sin herramienta MCP ni intención en Arka: es solo cómo se ve y se toca el visor.

# Luma 0.13.2

- **Favorito con estallido:** en el visor, el corazón rebota al marcar una foto o un video y suelta corazoncitos.
- Sin herramienta MCP nueva: es solo dibujo (`gallery_favorite` ya marca favoritos).

# Luma 0.13.1: la selección abraza el check

- **Seleccionar se ve más claro:** al marcar una foto o un video, su esquina superior derecha se curva alrededor del
  check, con un borde del color de acento que sigue esa curva y esquinas redondeadas (con una animación corta). Las
  que no están marcadas muestran el círculo vacío en el mismo sitio. Igual en la Bóveda.
- Sin herramienta MCP ni intención en Arka: es solo dibujo, no cambia qué se puede hacer.

# Luma 0.13.0: sin ML Kit, APK casi cinco veces más pequeño

- **Adiós a ML Kit:** Luma ya no analiza las fotos en el teléfono ni lee el texto que tienen. Se quitan las librerías
  de reconocimiento (OCR y etiquetas), el trabajo en segundo plano que las usaba y la base de datos de análisis.
  El APK pasa de unos 33 MB a unos 6 MB.
- **Búsqueda por nombre o álbum:** Buscar encuentra fotos y videos por el nombre del archivo o de la carpeta, con
  acentos ignorados (todas las palabras deben aparecer). Ya no busca por lo que se ve ni por el texto de la imagen.
- **Memorias:** quedan «Un día como hoy» y los meses con muchas fotos; desaparecen las memorias por tema.
- **Detalles** ya no muestra «Galería ve» ni el texto de la imagen.
- **Herramientas MCP:** `gallery_search` busca por nombre o álbum; `gallery_info` y `gallery_stats` ya no traen
  etiquetas, texto ni fotos analizadas.
- **Ajustes:** se va «Búsqueda inteligente» (Analizar ahora, Detener, Borrar análisis).
- **Sin cambios de permisos:** sigue sin permiso de internet.

# Luma 0.12.0: conexión IPC con Gateway Hub

- **Sin Modo MCP, relay ni tokens:** las herramientas de Luma solo llegan a **Arka (Gateway Hub)** por IPC nativo de
  Android firmado (`FAMILIA.md` §3): solo el paquete oficial de Arka con la misma firma, cada petición firmada con
  HMAC-SHA256 por sesión y sin puertos ni enlace público.
- **Ajustes › «Conexión IPC con Gateway Hub»:** un interruptor (apagado de fábrica), «Ir al Hub» y las últimas llamadas
  (cuándo, qué herramienta, resultado; nunca argumentos ni respuestas). Si Arka deja de llegar a Luma, enciéndelo.
- Se borran del teléfono el token y la clave del relay que guardaba la versión anterior.
- **Sin permiso de internet:** Luma ya no lo necesita.

# Luma 0.11.0

- **Arreglo: mantener pulsada una foto la deja seleccionada.** Al levantar el dedo, el toque de la foto deshacía la
  selección recién hecha; ahora soltar tras una pulsación larga no cuenta como toque.
- **Historial de accesos del Modo MCP:** cada petición que llega por el enlace público, o desde otra app del
  teléfono, queda anotada: cuándo, desde qué dirección, la respuesta (401 token equivocado, 429 demasiadas…) y qué
  herramienta se pidió; nunca el token ni los argumentos. Las últimas 200, solo en el teléfono y fuera de copias.
  Solo Arka (misma firma) lo lee y lo muestra en MCP › Puertos, con aviso si alguien insiste. Esta app no abre
  ningún puerto: solo el hub, con su token, llega a ella por el relay.

# Luma 0.10.0

- **Ajustes de Stone, compartidos por toda la familia** (módulo `familia`, el mismo código en todas las apps): Ajustes
  suma **Personalización** (Temas y personalización, **Pantalla inmersiva**, Idioma), **Sistema** (Modo MCP, que abre Arka) y **Ayuda y
  acerca de Galería** (**Opiniones y sugerencias**, **Sobre Galería**).
- **Temas y personalización** en su propia página, como en Stone: vista previa en vivo, tema, color de acento con la
  paleta y el mezclador **«Mío»** (cualquier color), **tamaño de letra**, icono de la app y «Restablecer personalización».
- **Nueva: Pantalla inmersiva**: oculta las barras del sistema en toda la app (apagada de fábrica). Android las muestra
  un instante al deslizar desde el borde.
- **Nuevo: Idioma** dentro de la app (Español o English); se abre de nuevo en el elegido.
- **Nueva: Opiniones y sugerencias** (de Stone): reportar error (con categoría), sugerir función o enviar opinión, hasta
  4 capturas y, si quieres, versión, Android y pantalla. Nada se envía solo: eliges la app para compartirlo.
- **Nuevo: Agitar para reportar** (encendido de fábrica, se apaga en Opiniones y sugerencias): una sacudida deliberada
  abre «Reportar error» con la captura de lo que estabas viendo ya adjunta (queda en la memoria temporal de la app).
- **Nueva: Sobre Galería**: icono, versión, Calificarnos (GitHub), Política de privacidad, Términos de servicio y Licencias
  de código abierto.

