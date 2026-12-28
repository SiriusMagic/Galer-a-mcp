# Luma 1.4.1: «HD ×2» y desenfoques mucho más rápidos

> **No probado en un teléfono real.** Tiempos de un ordenador; un teléfono irá más lento.

- **«HD ×2»** (de 2560×1920 a 4096×3072): de unos 3,5 s a **0,2 s**. Ahora lo hace el motor en Rust, con todos los núcleos.
- **Desenfocar** pasa también al motor: mosaico difuminado, «Nitidez», «Ruido» y «Definición».
- El resultado es **el mismo, píxel a píxel**: las pruebas lo comparan con las cuentas de antes.
- Sin bibliotecas nuevas. Sin funciones nuevas: Arka usa las mismas herramientas.

# Luma 1.4.0: la Bóveda, cifrada de verdad

> **No probado en un teléfono real.** Pasa las pruebas en el ordenador y se usó en un emulador de Android 11 con PIN. Falta probar la
> huella y los chips de seguridad de cada marca.

Hasta ahora la Bóveda guardaba las fotos en la carpeta privada de Luma, pero **sin cifrar**: la huella solo tapaba la pantalla.
- **Cifrado de verdad:** la foto, su miniatura, su nombre y su álbum. Quien copie los archivos no puede leer nada.
- **La clave la guarda el chip de seguridad del teléfono**, y solo la suelta justo después de tu huella, PIN, patrón o contraseña.
- **Código de rescate:** 28 letras y números para escribir en papel. Si quitas el bloqueo de pantalla, Android destruye la clave y solo
  ese código abre la Bóveda. Se puede volver a ver desde dentro. **Sin clave y sin código, lo oculto no se recupera.**
- **Lo que ya tenías oculto se cifra solo** la primera vez que abras la Bóveda, después de anotar el código.
- Antes de borrar el original, Luma vuelve a leer lo cifrado y comprueba que es igual.
- Sin capturas de pantalla dentro de la Bóveda, ni imagen suya en las apps recientes.
- Un desbloqueo facial sencillo ya no abre la Bóveda: Android solo entrega la clave con una huella o cara «fuerte», o con el PIN.

**Arreglado:** al ocultar dos fotos con el mismo nombre, si una no se podía copiar se borraban los dos originales. Al ocultar una foto
editada, la copia de antes de la edición se quedaba en Luma; ahora se borra.

**No protege** de quien sabe tu PIN o usa el teléfono con la Bóveda abierta. Si desinstalas Luma, lo oculto se borra.

**Cómo:** el formato es age v1, abierto y conocido (X25519 y ChaCha20-Poly1305), escrito en Rust; las pruebas lo abren con otra
biblioteca, `age`. En el ordenador, 50 MB se cifran y comprueban en 0,13 s.

**Arka:** sin herramienta ni intención, a propósito: lo que ocultas no se le cuenta a ninguna IA, ni siquiera cuántas son.

Mismo `applicationId` y misma firma que 1.3.0: se instala encima. Sin permisos nuevos.

# Luma 1.3.0: buscar por lo que se ve (con el complemento Búsqueda de Galería 1.0.0)

> **No probado en un teléfono real.** Pasa las pruebas en el ordenador y se abrió en un emulador de Android 11. Falta saber cuánto
> tarda cada foto en un teléfono y cuánto lo calienta.

**Nuevo en Buscar:** escribe «perro en la playa» o «pastel de cumpleaños» y Luma encuentra la foto, aunque se llame `IMG_1234.jpg`. Se
puede juntar con fechas y tipos: «videos de un concierto en 2023».
- Necesita el complemento **Búsqueda de Galería** (98 MB), que se instala aparte desde la Tienda. Sin él, Luma sigue igual que antes.
- La primera vez hay que tocar **Preparar**: el complemento lee todas las fotos y videos (de un video, solo su miniatura), de lo más nuevo
  a lo más viejo. Mientras tanto ya se puede buscar entre lo leído. Sigue con Luma abierta o con el teléfono cargando, y espera si se calienta.
- Primero salen las que coinciden por nombre; después, las que más se parecen a la frase. **Siempre hay una «más parecida»**: si no
  tienes ninguna foto así, saldrán otras.
- «mar» ya no se entiende como marzo, salvo que lleve el año («mar 2024»).

**Medido en el ordenador**, con 1.000 fotos y 2.398 frases en español escritas por personas (Crossmodal-3600): la foto descrita sale la
primera el 67 % de las veces, entre las cinco primeras el 90 % y entre las diez el 95 %. Sin tildes acierta algo menos (63 % la primera).
Esas frases son largas; con una sola palabra es menos preciso.

**Privacidad:** Luma sigue sin permiso de internet y el complemento **no tiene ningún permiso**. Luma le enseña una copia pequeña de cada
foto y guarda 768 números; el complemento no guarda nada. Solo se hablan si llevan la misma firma. Lo que borras o pasas a la Bóveda se
olvida.

**Arka:** `gallery_search_look` busca igual y da el número de la foto, la fecha, el álbum y cuánto se parece; nunca la imagen. Sin
intención propia en Arka: la IA usa la herramienta, como en el resto de Luma.

Mismo `applicationId` y misma firma que 1.2.0: se instala encima. Sin permisos nuevos.

# Luma 1.2.0: Duplicadas y parecidas, con motor en Rust

> **No probado en un teléfono real.** Pasa las pruebas en el ordenador. Falta medir cuánto tarda la primera búsqueda en un
> teléfono, donde Android tiene que preparar la miniatura de cada foto.

**Nuevo: Álbumes › Duplicadas y parecidas** (Android 11 o posterior)
- **Iguales:** el mismo archivo repetido, fotos y videos. «Dejar una de cada» manda las copias a Eliminado recientemente (500 como mucho
  cada vez). Se queda la favorita; si no, la de la cámara.
- **Parecidas:** la misma foto con otro tamaño, muy comprimida, con algo más de luz o un poco recortada, y las hechas en el
  mismo minuto a la misma escena. Se eligen a mano, grupo por grupo.
- Nada se elimina sin tu toque y la confirmación de Android, y siempre queda una de cada grupo.
- La primera búsqueda lee todas las fotos; las siguientes, solo las nuevas. Se puede cancelar y no pierde lo hecho.
- Las capturas de pantalla solo se juntan si son casi idénticas: dos conversaciones distintas se ven igual en pequeño. Las fotos casi
  lisas o negras solo se comparan como copias exactas. Las ráfagas siguen en «Ráfagas».

**Medido en el ordenador**
- 2.500 fotos distintas: ninguna se juntó con otra. Si todas fueran del mismo minuto, 9 de 2.500.
- Reconoce el 99,8 % de las reducidas a la mitad y muy comprimidas, el 99,9 % de las recortadas un 2 % y el 93 % de las recortadas un 5 %.
  **No reconoce** la mayoría de las recortadas un 10 % ni la mitad de las pasadas a blanco y negro. Las giradas no se buscan.
- Juntar 10.000 fotos ya leídas: 0,06 segundos; 50.000: 2,5.

**Motor en Rust** (`android/motor`): recibe la miniatura que da Android o el archivo ya abierto; no abre nada ni usa la red. Un fallo suyo
se atrapa sin cerrar Luma. Se guarda un resumen de 128 bytes por foto, nunca la foto, y en la siguiente búsqueda se olvida lo que
ya no está en la galería.

**Arka:** `gallery_duplicates` dice los grupos de la última búsqueda, solo con números de foto. No busca ni elimina: se elige en el
teléfono. Sin intención propia en Arka: se abre como el resto de Luma y la IA usa la herramienta.

**Además:** los títulos largos se hacen más pequeños en vez de cortarse. El APK pasa de 6,65 a 7,1 MB. Sin permisos nuevos.

Mismo `applicationId` y misma firma que 1.1.1: se instala encima.

# Luma 1.1.1: Arka propone, tú confirmas dentro de Luma

> **No probado en un teléfono real.** Pasa las pruebas en el ordenador, con fotos inventadas y ataques simulados.
>
> **Reduce el riesgo, no lo elimina.** Los códigos se reconocen por patrones: una clave que parece una palabra normal, sin nada
> que la anuncie («clave», «PIN»…), puede salir en el nombre de una foto. La cámara, la fecha y el **lugar (GPS)** de tus fotos
> salen tal cual si la IA los pide y diste ese permiso. Una app con permiso de **accesibilidad** puede leer la pantalla y tocar
> por ti, y una con permiso de **fotos** puede verlas sin pasar por aquí: contra eso Luma no puede hacer nada.

**Lo que pide la IA**
- **Todo lo que cambia algo tuyo se confirma dentro de Luma:** marcar favoritas, portadas, «Otros», orden de álbumes, quitar de
  una memoria, copiar, mover, renombrar, fusionar o quitar un álbum y restaurar un original. Antes, los cinco primeros y copiar
  pasaban solos.
- Ves cada foto afectada, con su nombre, álbum y día, y cómo quedará. Si algo cambia después de verlo, no se hace nada. Los
  caracteres invisibles se ven como «�».
- Mover y restaurar piden después la confirmación de Android, como antes. Antes esa era la única, y salía sola sobre Luma sin
  decir que lo pedía Arka.
- La notificación solo abre Luma: no tiene botones que actúen ni dice qué foto o álbum es. Como mucho 3 peticiones esperando y
  5 cada diez minutos (`TOO_MANY`); caducan en 15 minutos. Sin notificaciones, la IA no puede pedir nada (`CANNOT_ASK`).
- **Crear archivos nuevos sigue siendo inmediato** (editar una copia, collage, GIF, recorte, escáner, PDF, foto sin movimiento),
  porque no toca el original: ahora llevan « · Arka» en el nombre y como mucho son 20 cada diez minutos.
- La IA sigue sin poder eliminar, reemplazar ni compartir fotos: no hay herramienta.

**Lo que puede leer**
- **Nombres de fotos y álbumes pasan por el detector de códigos de SMS:** salen como `••••` y la respuesta lo dice (`hidden`).
  Dentro de un álbum llamado «Contraseñas» se tapa el nombre entero. Los nombres que pone la cámara no se tocan.
- **Un QR suele ser una llave:** la clave del Wi-Fi, los enlaces para entrar en una cuenta y las semillas de verificación salen
  tapados. En Luma los sigues viendo enteros.
- Buscar mira lo mismo que sale, así que probar cifras no sirve para adivinar un código. Un álbum con el nombre tapado
  responde igual que uno que no existe.
- Las fotos que pasaste a la Bóveda ya no cuentan en las favoritas ni en los lugares que ve la IA. Sus archivos y nombres
  nunca salieron.

**Fallos corregidos**
- El límite de 120 peticiones por minuto de Arka no llegaba a actuar.
- Se comprobó que ninguna app puede mover, borrar, compartir ni abrir la Bóveda sin tu toque.

**Conexión con Arka**
- **Solo tú la enciendes, dentro de Luma** (Ajustes › Conexión IPC con Gateway Hub). Arka solo puede pedirlo con una
  notificación que abre esa pantalla. Al encenderla, Luma pide una vez el permiso de **notificaciones** (nuevo).
- **Dura 1, 7 o 30 días** (7 de fábrica). **Al actualizar queda apagada** y la app lo explica una vez.
- **Toda petición va firmada**, siempre. Las versiones de Arka que no firman (0.8.3 y anteriores) dejan de funcionar.

Mismo `applicationId` y misma firma que 1.1.0: se instala encima. Sin librerías nuevas ni permiso de internet.

# Luma 1.1.0: editor completo y «IA» local sin modelos

Todo se calcula en el teléfono con código propio: sin internet, sin modelos de IA descargados ni incluidos y sin
librerías nuevas. La única ayuda del sistema es el detector de caras que trae Android (`android.media.FaceDetector`).
**Privacidad:** el texto de Ajustes dice ahora lo que de verdad puede hacer tu IA por Arka: consultar datos (nunca las
imágenes), crear copias editadas y pedir mover o restaurar, siempre con tu confirmación en el teléfono; no puede
reemplazar ni eliminar fotos.

Mismo `applicationId` y misma firma que 1.0.0 (certificado SHA-256 `63c0404f…f986cd`, comprobado con `apksigner`):
se instala encima, sin desinstalar. Permisos sin cambios.

**Editar › Ajustes** (de 4 a 15 controles). Auto (con intensidad), Exposición, Brillo, Contraste, Luces, Sombras,
Punto negro, Saturación, Intensidad (vibrance), Calidez, Tono (verde ↔ magenta), Ruido, Definición, Nitidez y Viñeta.
Matemáticas propias en `edit/Tone`: la exposición multiplica la luz en espacio lineal (±2 pasos), luces y sombras son
una curva según el brillo de cada píxel que conserva el color, la intensidad sube más los colores apagados, ruido es
un desenfoque que respeta los bordes, definición y nitidez son máscaras de enfoque de radio grande y pequeño, y la
viñeta oscurece hacia las esquinas. Los controles que son una matriz de color se ven al momento; los demás se
calculan sobre una copia pequeña mientras deslizas.
- **Auto:** niveles automáticos por canal (el 0,5 % más oscuro a negro, el más claro a blanco) y balance de blancos
  «mundo gris», con intensidad de 0 a 100.

**Filtros:** deslizador de **intensidad** (0–100) para los 22 filtros.

**Recortar:** formas **Original**, **3:2** y **2:3** además de las de antes; las formas fijas se agrandan o achican
desde una esquina sin perder la forma. Regla de **enderezar** de −45° a +45°: la foto crece lo justo para que no
quede ninguna esquina vacía.

**Comparar y restaurar.** Mantener pulsado el botón de comparar enseña la foto como se abrió. «Restaurar el original»
vuelve a ella dentro del editor (se puede deshacer). Y si una edición **reemplazó** la foto (siempre con la
confirmación de Android), Luma guarda antes el original en su carpeta privada: visor › ⋮ › **«Restaurar original»**
lo devuelve, otra vez con la confirmación de Android. Se guardan como mucho 40 originales y 300 MB; los más antiguos
se olvidan.

**Guardar:** en una instalación nueva, de fábrica **copia nueva**. Quien actualiza desde 1.0 sin haber elegido (1.0
preguntaba cada vez) sigue con «Preguntar»; una elección ya hecha se respeta. «Reemplazar original» solo si lo eliges
en Ajustes › Galería (o en «Preguntar»), y siempre tras la confirmación de Android; en Android 10 no se puede
reemplazar y el aviso lo dice («necesita Android 11 o superior») en vez de culpar al formato. Nunca se sobrescribe en
silencio.

**Quitar movimiento** reemplazando el original también guarda antes la foto en movimiento: «Restaurar original» la
devuelve con su video.

**HD ×2** (mejorado): bicúbico (núcleo de Keys) y máscara de enfoque, en `edit/Resample`, en vez del escalado suave de
Android y un filtro 3×3.

**Encuadre sugerido** (mejorado): además de la regla de tercios, propone recortes con el detalle centrado y a lo largo
de una diagonal; en el editor, tocar «Encuadre» va pasando por hasta cinco, y `gallery_crop_suggest` dice la regla de
cada uno (`thirds`, `center`, `diagonal`).

**Mosaico:** seis estilos (cuadros, cuadros grandes, desenfoque y tres patrones propios: rayas, lunares y cuadritos,
en el color elegido) y **borrador**.

**Texto:** negrita, cursiva y sombra, y seis plantillas propias (Simple, Etiqueta, Contorno, Brillo, Franja y
Máquina).

**Marca de agua:** «Añadir lugar» pone las coordenadas GPS de la foto (sin nombres de ciudad: eso necesitaría
internet). Solo aparece si la foto tiene GPS y Luma tiene el permiso de ubicación de las fotos.

**Quitar objetos** (mejorado): se pinta encima o se **rodea** el objeto con el dedo, y el hueco se reconstruye con el
método de *fast marching* de Telea (2004), escrito en Luma (`edit/Inpaint`), en vez de la difusión de 1.0. En zonas
grandes trabaja sobre una copia reducida de la parte afectada. Va bien con cables, manchas o cosas pequeñas sobre
fondos lisos o suaves; no inventa textura.

**Desenfoque** (retrato o fondo, nuevo apartado). Al abrirlo busca caras con el detector de Android; el sujeto es un
óvalo por cabeza y hombros, o el que eliges tocando la foto, y se puede **pintar** o **quitar** del sujeto con el dedo.
El borde se suaviza y el fondo se desenfoca según el **número f** (f/1 a f/16): menos cerca del sujeto y más lejos, y
sin que los colores del sujeto se salgan al fondo. No es segmentación por IA: en pelo o bordes finos hay que ayudar con
el pincel.

**Herramientas MCP nuevas** (R = solo lee; W = token de escritura). Ninguna reemplaza ni borra una foto.
- `gallery_edit_options` (R): todo lo que acepta `gallery_edit_apply` (operaciones, rangos de cada ajuste, filtros,
  formas, estilos de mosaico, plantillas de texto, números f).
- `gallery_edit_analyze` (R): mira la foto en el teléfono y responde solo con números (luz media, sombras y luces
  quemadas, contraste, dominante de color, qué haría «Auto», caras) y pistas (`dark`, `low_contrast`, `color_cast`,
  `portrait`…). La imagen no sale.
- `gallery_edit_originals` (R): fotos cuyo original guardó Luma antes de reemplazarlas.
- `gallery_edit_restore` (W): **solo pide** restaurar el original; Android pregunta en el teléfono antes de escribir
  nada.
- `gallery_edit_apply` (W, siempre copia nueva) acepta además: `adjust` con los 15 controles, `filter` con `strength`,
  `auto_adjust`, `straighten`, `erase_mask` con `polygons` (Telea), `blur_background` (`f_number`, punto de foco
  opcional), `mosaic` (cajas y estilo), `text` (estilo y plantilla) y `watermark` con `with_place`.

**Intenciones en Arka** (frases de ejemplo):
- «¿Qué le pasa a esta foto?» / «¿Está oscura la foto i123?» → `gallery_edit_analyze`.
- «Arregla la luz de esta foto» → `gallery_edit_apply` con `auto_adjust`.
- «Sube la exposición y pon una viñeta» → `gallery_edit_apply` con `adjust`.
- «Ponle el filtro Noir a la mitad» → `filter` con `strength: 0.5`.
- «Endereza la foto 3 grados» → `straighten`.
- «Desenfoca el fondo como en modo retrato» → `blur_background`.
- «Borra el cable de arriba a la izquierda» → `erase_mask` con cajas o polígonos.
- «Tapa la matrícula con mosaico» → `mosaic`.
- «Escribe "Feliz cumpleaños" abajo en una etiqueta» → `text` con `template: box`.
- «¿Qué fotos puedo devolver a como estaban?» → `gallery_edit_originals`.
- «Devuelve la foto original» → `gallery_edit_restore` (la persona confirma en el teléfono).
- «¿Qué ajustes puedo pedir?» → `gallery_edit_options`.
- «Recórtala centrada» → `gallery_crop_suggest` (elige una con `rule: center`) y luego `crop`.
- Sin herramienta propia, y por qué:
  - comparar: es mantener pulsado en pantalla; sin ver la foto no sirve;
  - los gestos de recorte con forma fija: Arka recorta con `crop` dando las fracciones;
  - pintar o quitar el sujeto del desenfoque: es un trazo a mano sobre la foto que la IA no ve; `blur_background`
    acepta el punto de foco y usa las caras;
  - el borrador del mosaico: solo corrige trazos a mano en pantalla; por MCP el mosaico son cajas exactas, que no hay
    que borrar;
  - «Restaurar» dentro del editor: deshace lo hecho antes de guardar, y por MCP no hay edición abierta; después de
    guardar encima está `gallery_edit_restore`.

**Pruebas:** 187 (antes 154), todas pasan; las nuevas cubren las matemáticas sobre `IntArray`/`FloatArray`
(`EditMathTest`), el editor y el dibujo (`EditOneOneTest`) las herramientas MCP (`McpEditToolsTest`) y guardar el original al quitar el movimiento (`MotionOriginalTest`).

**Sin probar en un teléfono real** (solo pruebas con Robolectric en el ordenador): el detector de caras de Android
(en las pruebas no encuentra ninguna), la velocidad de los ajustes de píxel, del desenfoque y de quitar objetos con
fotos de 2560 px, el aspecto de las plantillas de texto con las fuentes del teléfono, y el flujo completo de
reemplazar y restaurar el original con la confirmación de Android.

# Luma 1.0.0: herramientas para organizar, editar y crear

Todo se calcula en el teléfono con código propio: sin internet y sin modelos de IA. Las únicas librerías nuevas son
`androidx.exifinterface` (datos de la cámara) y `com.google.zxing:core` (leer códigos QR), las dos abiertas (Apache 2.0)
y sin red. Para mover, cambiar o borrar fotos se usan las peticiones de MediaStore: Android pide confirmación.

**Organizar**
- **Ráfagas:** fotos de la misma cámara con nombre en serie y menos de 1 s entre una y otra (3 o más) se agrupan en
  Álbumes › Ráfagas. Al abrir una se marcan las que valen: «Conservar solo estas» (las demás van a Eliminado
  recientemente) o «Conservar todas».
- **Álbumes del sistema:** además de Cámara, Videos, Capturas y Favoritos, aparecen Grabaciones de pantalla,
  Descargas, Bluetooth, Collages, Escaneos y **Recortes** (carpetas de recortes o stickers) según la carpeta.
- **Álbumes a tu gusto** (mantener pulsado un álbum): Renombrar (avisa si el nombre es largo, repetido o con
  caracteres no válidos), Fusionar con otro álbum, Mover a «Otros álbumes» / sacarlo de ahí, quitar la portada
  elegida y **Eliminar álbum**, que pregunta: «Quitar solo el álbum» (las fotos siguen en Fotos, fuera de cualquier
  álbum) o «Eliminar también las fotos» (a la papelera). La portada, el orden y «Otros» siguen al álbum renombrado o
  fusionado. «Ordenar» por número de fotos, nombre, más nuevo, más antiguo o a mano (flechas ↑ ↓).
- **Copiar a un álbum sin duplicar:** lo que ya está en ese álbum (misma carpeta, o mismo nombre y tamaño) no se copia
  otra vez; el aviso dice cuántas ya estaban.
- **Portadas:** desde el visor, ⋮ › «Usar como portada del álbum» o «… del año». Pellizcar en Fotos llega a una vista
  por años, cada uno con su portada; **deslizar una tarjeta de lado** pasa a la foto siguiente (o anterior) de ese año
  como portada.
- **Lugares:** lee las coordenadas GPS del EXIF (pide el permiso estrecho `ACCESS_MEDIA_LOCATION` solo al entrar en
  Lugares) y agrupa las fotos por zona (~11 km), sin nombres de ciudad porque eso necesitaría internet.
- **Papelera:** cada foto muestra los días que le quedan antes de borrarse.
- **Detalles ampliados:** cámara, objetivo, apertura, exposición, ISO, distancia focal, flash, resolución y
  coordenadas.
- **Buscar por frase:** «fotos de la playa en verano de 2023», «videos de ayer», «capturas del mes pasado»,
  «favoritas de diciembre»: se entienden meses, estaciones, años, hoy/ayer, esta semana/mes/año, tipo y favoritas;
  el resto busca en nombre y álbum.
- **Memorias:** estaciones del año y fines de semana con muchas fotos, además de «Un día como hoy» y meses. Dentro de
  una memoria: **«Quitar de esta memoria»** (la foto sigue en la galería) y **exportarla** como PDF o collage.
- **Widget «Foto destacada»** para la pantalla de inicio: una foto al día (de «Un día como hoy», si no de favoritas o
  de todas); tocarla abre Luma. **Ajustes › Galería** tiene su interruptor: apagado, el widget lo dice en vez de
  mostrar una foto.
- **Leer código QR** (visor › ⋮): encuentra el código en la foto con ZXing, en el teléfono. Enseña lo que dice, con
  «Abrir» para enlaces, correo y teléfono (en la app que elijas; Luma no se conecta) y «Copiar».

**Editar**
- **15 filtros nuevos con nombre propio** (Brisa, Ámbar, Bosque, Grafito, Lavanda, Coral, Menta, Ocaso, Nieve,
  Cobre, Medianoche, Desierto, Polar, Pétalo, Contraluz), hechos con matrices de color propias.
- **Marca de agua:** fecha y hora de la foto, solo la fecha o texto propio; cinco posiciones, cinco tamaños y color.
- **Quitar objetos:** se pinta sobre lo que sobra y se rellena difundiendo los bordes de alrededor. Es matemática
  simple, no IA: va bien en fondos lisos.
- **HD ×2:** duplica la resolución con escalado suave y un toque de nitidez. No inventa detalle.
- **Recortar › Encuadre:** sugiere recortes por la regla de los tercios. Toma como importante la zona con más detalle
  (bordes) y la pone en un punto de tercios; tocar otra vez da la siguiente sugerencia.
- **Recortar › Ampliar:** agranda el lienzo a la forma elegida (o un 10 % por lado) repitiendo los bordes como en un
  espejo. No inventa contenido.
- **«Estudio IA» pasa a llamarse «Retoque»:** «Mejorar», «Nitidez» y «HD» nunca usaron un modelo. Se calculan con el
  histograma, matrices de color y nitidez.
- **Guardar:** «Copia nueva» (como antes) o «Reemplazar original» (solo JPEG, con confirmación de Android). Se
  recuerda en Ajustes › Galería.
- **Fotos en movimiento:** al guardar una edición, Luma avisa antes de que el resultado queda como foto fija (sin el
  vídeo corto). En el visor, ⋮ › **«Quitar movimiento»** deja solo la foto: una copia nueva, o el original reemplazado
  si Ajustes › Cómo guardar dice «Reemplazar» (Android pregunta).

**Crear** (desde «Más» en la selección o el visor)
- **Collage** de 2 a 9 fotos con varios diseños y fondo blanco o negro; se guarda en Pictures/Collages.
- **Presentación:** pase de fotos con Fundido, Deslizar o Acercar (Ken Burns), segundos por foto, **tema** (Clásico,
  Claro, Película con fecha), **forma** (pantalla, 16:9, 9:16, 1:1) y música elegida del teléfono. Desde la selección,
  el visor o la barra de un álbum o memoria.
- **Exportar a PDF:** antes de crearlo se ordenan las páginas (mantener ≡ y arrastrar, o ↑ ↓), hasta 50 páginas;
  avisa si quedan fotos fuera.
- **Escanear documento:** encuentra las esquinas de la hoja (se pueden arrastrar), endereza la perspectiva y da
  Color, Documento (sin sombras) o B/N; guarda imágenes en Escaneos o un PDF.
- **Video:** recortar sin volver a codificar, exportar un tramo como **GIF** (hasta 5 s, 10 fps, paleta propia) y
  sacar el video de una **foto en movimiento**.

**Herramientas MCP nuevas.** R = solo lee; W = necesita un token de escritura. Las W crean archivos nuevos, cambian
los ajustes de álbumes y memorias de Luma o piden mover. Mover nunca ocurre sin la confirmación de Android en el
teléfono; la respuesta dice cuántos esperan esa confirmación. Ninguna borra.
- `gallery_bursts` (R), `gallery_burst_keep` (R, solo plan), `gallery_year_cover` (R).
- `gallery_album_cover`, `gallery_album_set_visible` y `gallery_album_reorder` (W, ajustes).
- `gallery_places` (R), `gallery_trash` (R, con días restantes), `gallery_memories` (R), `gallery_filters` (R).
- `gallery_edit_apply` (W, copia nueva). Además de filtros, ajustes, giro, recorte y marca de agua, acepta `erase_mask`
  (cajas a rellenar), `upscale` (HD ×2) y `expand` (Ampliar).
- `gallery_collage`, `gallery_export_gif`, `gallery_video_trim`, `gallery_scan_document` y `gallery_motion_video` (W).
- `gallery_slideshow` (R, plan con tema y forma).
- `gallery_copy` (W, sin duplicar) y `gallery_move` (W, espera confirmación).
- `gallery_album_rename`, `gallery_album_merge` y `gallery_album_delete` (W). Delete quita solo el álbum; las tres
  esperan confirmación.
- `gallery_export_pdf` (W), `gallery_memory_remove` (W, ajustes), `gallery_crop_suggest` (R), `gallery_qr_read` (R) y
  `gallery_motion_off` (W, copia sin movimiento).
- `gallery_search` entiende frases (devuelve `understood`) y `gallery_info` trae el EXIF.

**Intenciones en Arka.**
- «muéstrame las ráfagas» → `gallery_bursts`.
- «qué fotos tengo en la papelera» → `gallery_trash`.
- «fotos de mis viajes / por lugares» → `gallery_places`.
- «mis memorias» → `gallery_memories`; «quita esta foto de la memoria» → `gallery_memory_remove`.
- «pon esta foto de portada» → `gallery_album_cover`.
- «oculta / muestra el álbum X» → `gallery_album_set_visible`; «ordena mis álbumes» → `gallery_album_reorder`.
- «copia / mueve estas fotos a X» → `gallery_copy` / `gallery_move`.
- «renombra / fusiona / quita el álbum X» → `gallery_album_rename` / `gallery_album_merge` / `gallery_album_delete`.
- «aplica el filtro Ámbar / ponle marca de agua / amplía / quita esto» → `gallery_edit_apply` (`gallery_filters` da
  los nombres).
- «¿cómo la recorto?» → `gallery_crop_suggest`.
- «haz un collage con estas» → `gallery_collage`; «hazme un PDF con estas» → `gallery_export_pdf`.
- «hazme un GIF de este video» → `gallery_export_gif`; «recorta este video» → `gallery_video_trim`.
- «escanea este documento» → `gallery_scan_document`.
- «saca el video de esta foto» → `gallery_motion_video`; «quítale el movimiento» → `gallery_motion_off`.
- «qué dice el QR de esta foto» → `gallery_qr_read`.
- «haz una presentación» → `gallery_slideshow`.

Sin herramienta propia, porque solo cambian cómo se ve o ya están cubiertos:
- el widget y su interruptor;
- los días en la papelera (ya en `gallery_trash`);
- la vista por años y deslizar su portada (ya en `gallery_year_cover` y `gallery_album_cover` con `year:AAAA`);
- ordenar el PDF arrastrando (en `gallery_export_pdf` el orden es el de `ids`);
- el aviso de las fotos en movimiento.

**Permisos:** nuevo `ACCESS_MEDIA_LOCATION` (solo para leer el GPS de tus fotos, se pide en Lugares). Sigue sin
permiso de internet.

**Probado** con pruebas unitarias, de Robolectric y capturas de pantalla:
- copiar, mover, «quitar solo el álbum» y el PDF contra un MediaStore falso;
- la composición del PDF con un sustituto, porque Robolectric no tiene motor de PDF.

**No probado en un teléfono real:**
- recortar video (MediaMuxer), GIF desde fotogramas de video y video de fotos en movimiento;
- widget, «Reemplazar original» y «Quitar movimiento»;
- GPS con el permiso concedido y música de la presentación;
- escáner y QR con fotos reales, guardar collages y el PDF real (PdfDocument);
- la confirmación de Android al mover, renombrar, fusionar o quitar un álbum, y los movimientos pedidos por Arka.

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

