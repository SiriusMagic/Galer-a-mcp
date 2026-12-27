# Búsqueda de Galería 1.0.0

Complemento de [Luma](../../README.md): encuentra fotos por lo que se ve en ellas. Va en un APK aparte (98 MB) para que Luma siga pesando 7.
Se instala, se abre Luma › Buscar y se toca «Preparar».

- **Sin permisos:** no puede ver la galería ni usar internet. Luma le pasa una copia de 256 × 256 de cada foto, o la frase, y recibe 768
  números. No guarda nada. `BusquedaService` comprueba en cada llamada que es Luma y con la misma firma.
- **Modelo:** SigLIP 2 base patch32-256 (Google, Apache 2.0), de 1.500 a 96 MB. `modelo/hacer.py` lo rehace desde los originales y explica
  cómo; `modelo/huellas.sha256` dice cuál es. No está suelto en git: `modelo/saca.sh` lo saca del APK publicado (Gradle lo hace solo).
- **Motor:** Rust (`motor/`): `palabras` (parte la frase como el original), `modelo` (lo abre y lo ejecuta con `rten`) y `puente` (JNI).
- **Memoria:** unos 155 MB mientras trabaja; se suelta un minuto después. Con menos de 5 GB de RAM, solo un modelo abierto a la vez.

| Medido en un ordenador (4 hilos) | |
|---|---|
| La foto descrita sale la 1.ª / entre 5 / entre 10 (1.000 fotos, 2.398 frases en español) | 66,7 % / 90,2 % / 95,0 % |
| Lo mismo con el modelo original, sin reducir | 74,6 % / 94,0 % / 97,5 % |
| Leer una foto / una frase | unos 55 ms |

**No probado en un teléfono real:** falta saber cuánto tarda ahí y cuánto calienta.

Al cambiar el modelo: `huellas.sha256`, `Motor.MODELO` (Luma vuelve a leer las fotos) y la versión.
