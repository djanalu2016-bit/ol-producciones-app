# OL Producciones, app de radio para Android

App sencilla para escuchar emisoras en vivo. Hecha para usarse con TalkBack (lector de pantalla):
botones grandes, etiquetas claras y estado anunciado en voz.

## Qué hace
- Lista de emisoras con un botón grande por emisora y botón "Detener la radio".
- Sigue sonando con la pantalla apagada (servicio en primer plano con notificación).
- Poco retraso: descarta la ráfaga de audio que mandan los servidores al conectar y mantiene una cola corta (MP3 y AAC). Si ese modo falla, usa el reproductor normal de Android.
- Lee una reflexión corta al abrir la app (con TalkBack o con la voz del teléfono), con un interruptor para apagarla. Las frases están en `reflexiones.txt`.

## Emisoras
Están en `stations.json` (nombre y enlace). Para agregar una, añade una línea con su nombre y el enlace directo al audio, https, MP3 o AAC.
Actuales: ASHX, Región Latina, Radio Atómica, Límite FM Nacional, Límite FM Guadalajara, Onda Digital FM Costa Rica, Onda Digital FM Guadalajara, Onda Digital FM Nacional, La Más Querida, Quiteña Stereo, Vanidad Plus, Radio Toquilla Plus, Radio Cristo del Consuelo, La Voz de Crucita, Radio Centro Stereo Digital.

## Archivos
Todo está en una sola carpeta, sin subcarpetas:
- `MainActivity.java`, `RadioService.java`, `LivePlayer.java`, `Mp3FrameReader.java`: código.
- `AndroidManifest.xml`: permisos y datos de la app.
- `stations.json`, `reflexiones.txt`, `logo.png`: datos y logo.
- `build.sh`: compila y firma el APK.

## Cómo compilar (Linux o macOS, en una computadora)
1. Instala JDK 17 y el Android SDK con `platforms;android-34` y `build-tools;34.0.0`.
2. Ejecuta `SDK_ROOT=/ruta/al/sdk ./build.sh`
3. El APK queda en esta carpeta como `OL-Producciones.apk`.

## Clave de firma
La clave de firma NO está en este repositorio y nunca debe subirse. `build.sh` crea una nueva en `~/.ol-producciones/` la primera vez. Un APK firmado con otra clave no se instala encima de uno firmado con una clave distinta: hay que desinstalar el anterior primero.

## Estado
Probado solo en compilación y con los enlaces de las emisoras. Probar en teléfono real y con TalkBack.

## Versión de Windows
La versión de Windows está en la carpeta `windows/`. Mira `windows/LEEME.md`.
