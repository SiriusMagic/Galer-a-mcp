# Arquitectura de Luma

Carpeta = package (`android/app/src/main/java/app/luma/gallery/`):

| Carpeta | Qué hay |
|---|---|
| `data/` | `Media` y `Album` (modelos), `Library` (reglas puras: álbumes, búsqueda, favoritas; con pruebas), `MediaStoreSource` (lee MediaStore fuera del hilo principal), `Favorites` (preferencias locales), `MediaWriter` (copiar, mover, PDF, reemplazar y restaurar el original), `Originals` (1.1: el original guardado en la carpeta privada antes de reemplazar; reglas puras en `OriginalRules`), `Vault` (archivos ocultos: todo cifrado con `motor/src/boveda.rs`; ocultar usa solo la clave pública, abrir necesita la semilla), `VaultKey` (la semilla cerrada en AndroidKeyStore; se abre justo después del bloqueo del teléfono) y `Memories` (reglas de las memorias, con pruebas). Reglas puras con pruebas de 1.0: `Bursts` (ráfagas), `AlbumRules` (orden, «Otros», portadas, fusionar, nombres), `Places` (zonas por GPS; `PlaceIndex` guarda `places.tsv`), `Slideshow` (plan y Ken Burns), `VideoTrim` (límites del recorte), `MotionPhoto` (dónde empieza el video de una foto en movimiento) y `Featured` (foto y contenido del widget), `PdfPages` (páginas del PDF: límite y orden), `Secrets` y `Veil` (lo que se tapa de los nombres y de los QR antes de salir) y `Qr` (lee códigos QR con ZXing). Con Android: `AlbumSettings` (preferencias de álbumes y modo de guardado), `Exif` (`ExifReader` con `androidx.exifinterface`) y `Maker` (crea los archivos nuevos: collage, escaneo, GIF, recorte, video de foto en movimiento, edición). `MediaWriter` copia, mueve (o saca de un álbum), quita el movimiento y hace el PDF a través de `PdfSink` (Android `PdfDocument` en el teléfono, un sustituto en las pruebas). |
| `data/` (1.2) | `Twins` («Duplicadas y parecidas»: reglas, `TwinIndex` guarda `twins.bin` y `TwinScan` lee lo que falta) y `Motor` (llama al motor en Rust). |
| `data/` (1.3) | «Buscar por lo que se ve»: `Sight` (reglas: qué fotos se parecen más a la frase; `SightStore` guarda `sight.bin`; `SightScan` lee lo que falta, de lo más nuevo a lo más viejo), `SightLink` (habla con el complemento por IPC y lo suelta tras un minuto sin uso) y `SightDesk` (lo une todo para la pantalla, Arka y `SightJob`, que sigue mientras el teléfono carga). |
| `android/busqueda/` | El complemento «Búsqueda de Galería» (`app.luma.busqueda`), un APK aparte: ver su `README.md`. |
| `android/motor/` | El motor en Rust: `huella` (128 bytes de una miniatura), `parejas` (junta las que se parecen, con todos los núcleos), `contenido` (BLAKE3), `cercania` (cuánto se parece cada foto a una frase), `ampliar` («HD ×2» y el desenfoque del editor) y `puente` (JNI; un fallo sale como `null`). No abre archivos ni red. `examples/calibra.rs` y `mide.rs` miden aciertos y tiempo. |
| `index/` | Búsqueda por nombre y fecha: `ContentSearch` (nombre y álbum, sin acentos) y `Phrase` (entiende fechas, estaciones, tipo y favoritas en la frase; con pruebas). |
| `edit/` | El editor de fotos. Reglas puras con pruebas: `EditModel` (`Tool`, `Brush`, trazos, textos, marco de recorte, borrador, flechas) y `ColorMath` (ajustes, filtros y «Mejorar» como matrices de color; `Pixels`: histograma y nitidez). Desde 1.0, también puras: `Watermark`, `Collage` (diseños y celdas), `DocScan` (esquinas con Otsu, homografía y sombras), `Gif` (paleta median-cut y LZW propio), `Expand` («Ampliar» reflejando bordes), `Composition` (encuadre por tercios, centro o diagonal sobre un mapa de detalle) y `EditOps` (ediciones que pide Arka en JSON). Desde 1.1, también puras sobre `IntArray`/`FloatArray`: `Blur` (caja ×3), `Tone` (los ajustes que no son matriz: exposición, luces/sombras, punto negro, intensidad, ruido, definición, nitidez, viñeta y Auto), `Inpaint` (Telea) y `Masks` (polígono, cajas, engordar), `Bokeh` (sujeto por caras u óvalo, borde suave, desenfoque según número f), `Patterns` (patrones del mosaico), `Resample` (HD ×2: bicúbico y enfoque, en el motor) y `Looks` (la foto en números para `gallery_edit_analyze`). `Fill` (difusión) se quitó. `Render` dibuja con el Canvas de Android lo mismo en pantalla y al guardar (recorte, giro, enderezar, colores, trazos, mosaico, texto, desenfoque) y llama a `android.media.FaceDetector`. |
| `ui/edit/` | `EditorState` (único dueño del editor: foto actual, deshacer, borrador de cada apartado; ✓ lo pinta, ✕ lo descarta), `EditorScreen` (barra superior, foto y apartados), `EditCanvas` (foto ajustada, lo que se dibuja encima y los gestos), `DrawPanels` (Dibujar, Mosaico, grosor y colores), `ToolPanels` (Retoque, Recortar, Ajustes, Filtros, Texto, HD), `MarkPanels` (Marca de agua, Quitar objetos) y `MorePanels` (enderezar, intensidad, estilo de texto, estilos de mosaico, Desenfoque). `EditorState` también lleva la vista previa calculada (copia de 1080 px), «Comparar» y «Restaurar». |
| `ui/tools/` | Pantallas de Crear: `ToolFrame` (marco común), `CollageScreen`, `ScanScreen`, `VideoToolsScreen` (recortar, GIF) y `SlideshowScreen` (con `SlideshowControls`: tema y forma) y `PdfScreen` (ordenar páginas). Solo pintan; el trabajo va a `Maker` o `MediaWriter`. |
| `widget/` | `FeaturedWidget` (widget «Foto destacada», `RemoteViews`). |
| `mcp/` | Herramientas para Arka por IPC firmado (`HubLinkProvider` sobre `familia` › hub, `FAMILIA.md` §3; `McpMode` las responde): `Tokens` (solo en memoria), `GalleryTools` (las herramientas `gallery_*`), `StudioTools` (ráfagas, portadas, orden y «Otros», lugares, papelera, memorias, filtros, editar, collage, GIF, recorte, escáner, foto en movimiento y presentación), `AlbumTools` (copiar, mover, renombrar, fusionar, quitar álbum, PDF, quitar de una memoria, encuadre, QR y quitar movimiento; lo que cambia solo pregunta: `Plan`), `EditTools` (1.1: opciones del editor, análisis en números, originales guardados y pedir restaurar, que solo pregunta), `McpHandler` (JSON-RPC, tokens, límites), `Plan` (qué haría cada petición, foto a foto), `Asks` (las que esperan), `AskNotes` (su notificación), `McpMode` (`LiveData`: la galería real, sin nada que cambie lo que existe) y `HubLinkProvider` (enlace para Gateway Hub con firma). |
| `ui/` | `GalleryState` (único dueño del estado: página, álbum, búsqueda, visor) `LumaApp` (barra superior, barra inferior, navegación hacia atrás), `AlbumsPage` (Álbumes y sus diálogos) `Overlays` (Crear y presentación encima de todo) y `AskDesk` (abre y decide lo que pide la IA). |
| `ui/` (cont.) | `Chrome` (título grande, píldora de acciones, barra flotante y barra de selección) y `Actions` (lo que necesita Android). |
| `ui/screens/` | `MediaGrid` (por días), `AlbumsScreen`, `AlbumPicker`, `MemoriesScreen`, `VaultScreen`, `VaultCodeScreen` (el código de rescate), `SearchScreen`, `SettingsScreen`, `BurstsScreen`, `TwinsScreen`, `PlacesScreen`, `YearsScreen` (deslizar cambia la portada), `AlbumDialogs`, `QrDialog`, `AskScreen` (lo que pide la IA), `Viewer` (zoom y giro con `ZoomableBox`, reglas en `data/ViewerZoom`; botones con `liquidGlass`), `DetailsDialog` y `PermissionScreen`. Solo pintan y avisan. |
| `ui/theme/` | Colores del concepto, claro y oscuro. |
| `ui/VaultDesk.kt` | Los pasos de la Bóveda: código de rescate la primera vez, abrir, pedir el código si el teléfono perdió la clave, y cerrar al salir. |
| `VaultLock.kt` | Pide el bloqueo del teléfono (BiometricPrompt) antes de abrir la Bóveda. |
| `MainActivity.kt` | Permisos, carga, compartir, editar, reproducir, mover y borrar (con la confirmación del sistema; también lo que pide Arka, después de confirmarlo en Luma); `open` recibe lo que manda cualquier app y solo abre páginas. |
| `Sharing.kt` | El intent de «Compartir» (probado). |

Reglas:
- Duplicadas: solo se ofrecen de golpe las copias **exactas** (mismo contenido, comprobado entero) y siempre queda una; las parecidas
  se eligen a mano. Todo va a la papelera con la confirmación de Android. Lo leído caduca si cambia el tamaño o la fecha del archivo.
- Buscar por lo que se ve: el modelo no está en Luma. Luma manda al complemento una copia de 256 × 256 de cada foto y recibe 768 números; el
  complemento no guarda nada ni tiene permisos. Luma solo le habla si lleva su misma firma, y él solo responde a Luma. Nada se
  lee hasta que la persona toca «Preparar»; lo que sale de la galería (borrado o a la Bóveda) se olvida también del archivo.
- Texto visible en `res/values/strings.xml` (español) y `values-en`.
- Archivos de pantalla de unas 150 líneas como mucho; si crece, se divide.
- «Editar» guarda de fábrica una copia nueva («… editada») en la misma carpeta; «Reemplazar original» (solo JPEG) pide
  antes la confirmación de Android (`createWriteRequest`) y guarda el original en `files/originals` para «Restaurar
  original», que también pide la confirmación. Borrar va siempre a la papelera del sistema con su
  confirmación. Las herramientas MCP nunca borran ni reemplazan. Retoque se
  calcula en el teléfono con la propia foto (sin internet ni modelos externos).
- La IA nunca cambia lo que existe: lo que está en `GalleryTools.ASKING` solo deja una pregunta (`mcp/Asks.kt`: 3 a la vez, 5
  cada diez minutos, 15 minutos, un solo uso), y la notificación solo abre `MainActivity` con `EXTRA_ASK`. `ui/AskDesk.kt`
  recalcula el `Plan` al aceptar y, si no es lo que se vio, no hace nada. Mover y restaurar pasan además por la
  confirmación de Android. `GalleryData` no tiene ninguna función para cambiar algo.
- Los archivos que crea la IA llevan « · Arka» en el nombre (`MediaWriter.mark`) y son como mucho 20 cada diez minutos.
- Todo nombre de foto o álbum y todo QR que sale a Arka pasa por `data/Veil.kt`; se busca sobre lo ya tapado, y un álbum con
  el nombre tapado responde igual que uno que no existe.
- Nada sale del teléfono salvo a Arka por IPC firmado; sin permiso de internet. Permisos: leer fotos y videos y
  `ACCESS_MEDIA_LOCATION` (solo GPS de las fotos, se pide en Lugares).

## Ajustes compartidos (módulo `familia/`)
`android/familia` trae los Ajustes que toda la familia copia de Stone: Temas y personalización (`LookPage`: vista previa,
tema, acento con «Mío», tamaño de letra, icono), Pantalla inmersiva, Idioma, Conexión IPC con Gateway Hub, Opiniones y sugerencias (con
«Agitar para reportar» y captura) y «Sobre Galería». El tema de la app lo envuelve con `FamiliaHost` y le pasa sus colores;
Ajustes pinta `FamiliaSettingsRows` y abre `FamiliaPageScreen`. **No se edita aquí**: el original vive en Inicio
(`laucher-mcp/android/familia`) y se copia con `python3 tools/sync_familia.py`. Sus pruebas corren con
`:app:testDebugUnitTest`.
