# VidGrid by DSK

**Crea mosaicos de vídeo en Android: graba cada celda mientras se reproducen las demás, en perfecta sincronía.**

[English](README.md)

## Funciones
- Mosaicos de 2 a 4 celdas (6 experimental) en muchos diseños y relaciones de aspecto (9:16, 1:1, 16:9, 21:9).
- **Grabación sincronizada:** las demás celdas se reproducen como guía (vídeo y/o sonido) con cuenta atrás y offset de sincronización por celda para la latencia Bluetooth.
- Edición por celda: recorte, zoom y desplazamiento, voltear, girar, velocidad, volumen, filtros GLSL en vivo y ajustes.
- Diseño: fondo sólido / degradado / imagen, bordes, esquinas redondeadas, separación, sombra o glow, animaciones de entrada, presets de estilo guardables y un dado de estilo aleatorio.
- Pantallas de inicio y final con **más de 200 plantillas de texto animadas** (categorías, vistas previas en vivo, fondo propio).
- Música de fondo y título superpuesto.
- Exportación a MP4 (H.264/AAC, 720p/1080p, 30 fps) en `Movies/VidGrid`, en segundo plano con notificación.
- Proyectos con autoguardado, miniaturas, duplicar / renombrar / papelera y administrador completo.
- Español / inglés, temas claro / oscuro / OLED y color de acento personalizable. Sin anuncios ni rastreo.

## Capturas
<p align="center">
  <img src="docs/screenshots/01_home.jpg" width="180" />
  <img src="docs/screenshots/02_new_project.jpg" width="180" />
  <img src="docs/screenshots/03_design.jpg" width="180" />
  <img src="docs/screenshots/04_decor.jpg" width="180" />
  <img src="docs/screenshots/05_extras.jpg" width="180" />
  <img src="docs/screenshots/06_shapes.jpg" width="180" />
  <img src="docs/screenshots/07_stickers.jpg" width="180" />
</p>

## Compilar
Abre la carpeta en Android Studio y pulsa ▶, o ejecuta `./gradlew assembleDebug`.
`local.properties` lo genera el IDE (`sdk.dir`). Las claves de API opcionales van en `local.properties` (mira `local.properties.example`); ese archivo nunca se sube. Sin claves la app funciona igual; el usuario puede poner las suyas en Ajustes → Claves de API.

## Release
GitHub → Actions → **Build release APK** → Run workflow. Compila un APK firmado (secretos `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) y lo publica como `VidGrid.apk`.

## Arquitectura
Kotlin + Jetpack Compose (Material 3), MVVM. `ui` pantallas · `camera` guías y grabación · `player` ExoPlayer por celda · `render` compositor OpenGL ES (shaders en `assets/shaders`) compartido por la vista previa y la exportación · `export` MediaCodec + EGL + MediaMuxer · `data` modelo y proyectos · `settings` ajustes.

## Licencia
Apache 2.0 — mira [LICENSE](LICENSE) y [NOTICE](NOTICE). Hecho con ❤️ por [DSK](https://www.dskmusic.com/dsk_dev_redirect.php) · dskmusicapps@gmail.com




