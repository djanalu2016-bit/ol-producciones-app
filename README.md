# Ol Producciones, app de radio para Android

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
3. El APK queda en esta carpeta como `Ol-Producciones.apk`.

## Clave de firma
La clave de firma NO está en este repositorio y nunca debe subirse. `build.sh` crea una nueva en `~/.ol-producciones/` la primera vez. Un APK firmado con otra clave no se instala encima de uno firmado con una clave distinta: hay que desinstalar el anterior primero.

## Estado
Probado solo en compilación y con los enlaces de las emisoras. Probar en teléfono real y con TalkBack.

## Agregar emisoras dentro de la app (v1.8)
Botón "Agregar emisora": pide nombre y enlace, con los botones "Copiar enlace" y "Pegar enlace". "Quitar una emisora que agregué" quita solo las agregadas por el usuario. Usan el mismo reproductor de baja latencia.

## Actualización automática (v1.9)
Al abrir la app (y con el botón "Buscar actualización") se lee `version.json` de este repositorio. Si hay una versión más nueva, la app pregunta "¿Quieres actualizar ahora?"; si se acepta, descarga el APK, comprueba su huella SHA-256 contra `version.json` y se la entrega al instalador de Android, que pide confirmación. Android solo acepta la actualización si está firmada con la misma clave que la app instalada, y la clave de firma nunca se publica.
La primera vez Android pide permitir "Instalar apps desconocidas" a Ol Producciones.
Para publicar: `python make-version.py Ol-Producciones.apk 1.21.9 31 "novedades" v1.21.9-1.15.8`, y subir `version.json` y el APK (como archivo adjunto de una Release llamado `Ol-Producciones.apk`, o el archivo `Ol-Producciones.apk.b64` en la raíz). El último dato es la etiqueta de la Release: `version.json` apunta a esa publicación exacta y no a "latest", así la app nunca ofrece una compilación distinta de la anunciada. En Windows va el mismo dato al final de `make-version-windows.py`.

## Buscar emisoras y favoritos (v1.13)
"Buscar emisoras" consulta el directorio abierto radio-browser.info (solo MP3 y AAC); al tocar un resultado se agrega a la lista. "Favoritos" permite marcar emisoras; las favoritas salen primero. En cada emisora, TalkBack ofrece la acción "Marcar como favorita".

## Licencia

Este proyecto es propiedad de OL Producciones. OL Producciones y Ol Producciones son la misma empresa; a los efectos de esta licencia, las dos grafías se refieren al mismo titular. Todos los derechos reservados.

No se permite publicar, copiar, distribuir, modificar ni usar con fines comerciales sin permiso previo y por escrito de OL Producciones. El texto completo, en español y en inglés, está en [LICENSE](LICENSE).
