# Arquitectura de Luma

Carpeta = package (`android/app/src/main/java/app/luma/gallery/`):

| Carpeta | Qué hay |
|---|---|
| `data/` | `Media` y `Album` (modelos), `Library` (reglas puras: álbumes, búsqueda, favoritas; con pruebas), `MediaStoreSource` (lee MediaStore fuera del hilo principal), `Favorites` (preferencias locales), `MediaWriter` (copiar, mover, PDF, reemplazar y restaurar el original), `Originals` (1.1: el original guardado en la carpeta privada antes de reemplazar; reglas puras en `OriginalRules`), `Vault` (archivos ocultos privados) y `Memories` (reglas de las memorias, con pruebas). Reglas puras con pruebas de 1.0: `Bursts` (ráfagas), `AlbumRules` (orden, «Otros», portadas, fusionar, nombres), `Places` (zonas por GPS; `PlaceIndex` guarda `places.tsv`), `Slideshow` (plan y Ken Burns), `VideoTrim` (límites del recorte), `MotionPhoto` (dónde empieza el video de una foto en movimiento) y `Featured` (foto y contenido del widget), `PdfPages` (páginas del PDF: límite y orden) y `Qr` (lee códigos QR con ZXing). Con Android: `AlbumSettings` (preferencias de álbumes y modo de guardado), `Exif` (`ExifReader` con `androidx.exifinterface`) y `Maker` (crea los archivos nuevos: collage, escaneo, GIF, recorte, video de foto en movimiento, edición). `MediaWriter` copia, mueve (o saca de un álbum), quita el movimiento y hace el PDF a través de `PdfSink` (Android `PdfDocument` en el teléfono, un sustituto en las pruebas). |
| `index/` | Búsqueda: `ContentSearch` (nombre y álbum, sin acentos) y `Phrase` (entiende fechas, estaciones, tipo y favoritas en la frase; con pruebas). |
| `edit/` | El editor de fotos. Reglas puras con pruebas: `EditModel` (`Tool`, `Brush`, trazos, textos, marco de recorte, borrador, flechas) y `ColorMath` (ajustes, filtros y «Mejorar» como matrices de color; `Pixels`: histograma y nitidez). Desde 1.0, también puras: `Watermark`, `Collage` (diseños y celdas), `DocScan` (esquinas con Otsu, homografía y sombras), `Gif` (paleta median-cut y LZW propio), `Expand` («Ampliar» reflejando bordes), `Composition` (encuadre por tercios, centro o diagonal sobre un mapa de detalle) y `EditOps` (ediciones que pide Arka en JSON). Desde 1.1, también puras sobre `IntArray`/`FloatArray`: `Blur` (caja ×3), `Tone` (los ajustes que no son matriz: exposición, luces/sombras, punto negro, intensidad, ruido, definición, nitidez, viñeta y Auto), `Inpaint` (Telea) y `Masks` (polígono, cajas, engordar), `Bokeh` (sujeto por caras u óvalo, borde suave, desenfoque según número f), `Patterns` (patrones del mosaico), `Resample` (bicúbico y enfoque para HD ×2) y `Looks` (la foto en números para `gallery_edit_analyze`). `Fill` (difusión) se quitó. `Render` dibuja con el Canvas de Android lo mismo en pantalla y al guardar (recorte, giro, enderezar, colores, trazos, mosaico, texto, desenfoque) y llama a `android.media.FaceDetector`. |
| `ui/edit/` | `EditorState` (único dueño del editor: foto actual, deshacer, borrador de cada apartado; ✓ lo pinta, ✕ lo descarta), `EditorScreen` (barra superior, foto y apartados), `EditCanvas` (foto ajustada, lo que se dibuja encima y los gestos), `DrawPanels` (Dibujar, Mosaico, grosor y colores), `ToolPanels` (Retoque, Recortar, Ajustes, Filtros, Texto, HD), `MarkPanels` (Marca de agua, Quitar objetos) y `MorePanels` (enderezar, intensidad, estilo de texto, estilos de mosaico, Desenfoque). `EditorState` también lleva la vista previa calculada (copia de 1080 px), «Comparar» y «Restaurar». |
| `ui/tools/` | Pantallas de Crear: `ToolFrame` (marco común), `CollageScreen`, `ScanScreen`, `VideoToolsScreen` (recortar, GIF) y `SlideshowScreen` (con `SlideshowControls`: tema y forma) y `PdfScreen` (ordenar páginas). Solo pintan; el trabajo va a `Maker` o `MediaWriter`. |
| `widget/` | `FeaturedWidget` (widget «Foto destacada», `RemoteViews`). |
| `mcp/` | Herramientas para Arka por IPC firmado (`HubLinkProvider` sobre `familia` › hub, `FAMILIA.md` §3; `McpMode` las responde): `Tokens` (solo en memoria), `GalleryTools` (las herramientas `gallery_*`), `StudioTools` (ráfagas, portadas, orden y «Otros», lugares, papelera, memorias, filtros, editar, collage, GIF, recorte, escáner, foto en movimiento y presentación), `AlbumTools` (copiar, mover, renombrar, fusionar, quitar álbum, PDF, quitar de una memoria, encuadre, QR y quitar movimiento; mover espera la confirmación en el teléfono: `McpMode.MoveRequest`), `EditTools` (1.1: opciones del editor, análisis en números, originales guardados y pedir restaurar, que espera la confirmación en el teléfono: `McpMode.askRestore`), `McpHandler` (JSON-RPC, tokens, límites), `McpMode` (estado e interruptores) y `HubLinkProvider` (enlace para Gateway Hub con firma). |
| `ui/` | `GalleryState` (único dueño del estado: página, álbum, búsqueda, visor) `LumaApp` (barra superior, barra inferior, navegación hacia atrás), `AlbumsPage` (Álbumes y sus diálogos) y `Overlays` (Crear y presentación encima de todo). |
| `ui/` (cont.) | `Chrome` (título grande, píldora de acciones, barra flotante y barra de selección) y `Actions` (lo que necesita Android). |
| `ui/screens/` | `MediaGrid` (por días), `AlbumsScreen`, `AlbumPicker`, `MemoriesScreen`, `VaultScreen`, `SearchScreen`, `SettingsScreen`, `BurstsScreen`, `PlacesScreen`, `YearsScreen` (deslizar cambia la portada), `AlbumDialogs`, `QrDialog`, `Viewer` (zoom y giro con `ZoomableBox`, reglas en `data/ViewerZoom`; botones con `liquidGlass`), `DetailsDialog` y `PermissionScreen`. Solo pintan y avisan. |
| `ui/theme/` | Colores del concepto, claro y oscuro. |
| `VaultLock.kt` | Pide el bloqueo del teléfono (BiometricPrompt) antes de abrir la Bóveda. |
| `MainActivity.kt` | Permisos, carga, compartir, editar, reproducir, mover y borrar (con la confirmación del sistema; también los movimientos que pide Arka). |
| `Sharing.kt` | El intent de «Compartir» (probado). |

Reglas:
- Texto visible en `res/values/strings.xml` (español) y `values-en`.
- Archivos de pantalla de unas 150 líneas como mucho; si crece, se divide.
- «Editar» guarda de fábrica una copia nueva («… editada») en la misma carpeta; «Reemplazar original» (solo JPEG) pide
  antes la confirmación de Android (`createWriteRequest`) y guarda el original en `files/originals` para «Restaurar
  original», que también pide la confirmación. Borrar va siempre a la papelera del sistema con su
  confirmación. Las herramientas MCP nunca borran ni reemplazan; las que mueven solo
  lo piden, y el archivo se mueve después de que la persona confirma en el teléfono. Retoque se
  calcula en el teléfono con la propia foto (sin internet ni modelos externos).
- Nada sale del teléfono salvo a Arka por IPC firmado; sin permiso de internet. Permisos: leer fotos y videos y
  `ACCESS_MEDIA_LOCATION` (solo GPS de las fotos, se pide en Lugares).

## Ajustes compartidos (módulo `familia/`)
`android/familia` trae los Ajustes que toda la familia copia de Stone: Temas y personalización (`LookPage`: vista previa,
tema, acento con «Mío», tamaño de letra, icono), Pantalla inmersiva, Idioma, Conexión IPC con Gateway Hub, Opiniones y sugerencias (con
«Agitar para reportar» y captura) y «Sobre Galería». El tema de la app lo envuelve con `FamiliaHost` y le pasa sus colores;
Ajustes pinta `FamiliaSettingsRows` y abre `FamiliaPageScreen`. **No se edita aquí**: el original vive en Inicio
(`laucher-mcp/android/familia`) y se copia con `python3 tools/sync_familia.py`. Sus pruebas corren con
`:app:testDebugUnitTest`.
