# Ol Producciones para Windows

Versión de escritorio de la radio Ol Producciones. Hecha para lectores de pantalla (NVDA, JAWS, Narrador) y para usarse solo con teclado.

## Qué hace
- Lista de 15 emisoras (`estaciones.txt`). Flechas para elegir, Enter reproduce o detiene, Escape detiene.
- Poco retraso: descarta la ráfaga de audio que mandan los servidores al conectar y deja unos 0.8 s por delante. MP3 con decodificador propio (NLayer); AAC con Windows Media Foundation.
- Reflexión corta al abrir (`reflexiones.txt`), con casilla para apagarla. Avisos hablados opcionales.
- Sigue sonando si se minimiza la ventana.

## Agregar emisoras
Una por línea en `estaciones.txt`: `Nombre|enlace` (enlace directo al audio, https, MP3 o AAC).

## Compilar
Requiere el SDK de .NET 8 (funciona en Windows, Linux o macOS; el resultado corre en Windows 10 y 11 con .NET Framework 4.8).

    dotnet build -c Release

El programa queda en `bin/Release/net48/OlProducciones.exe`. Copia toda esa carpeta para usarlo.

## Archivos
- `Program.cs`: ventana y controles accesibles.
- `RadioPlayer.cs`: reproductor y reconexión.
- `Core.cs`: lector de tramas MP3, cola corta y flujo.
- `OlProducciones.csproj`, `app.ico`, `estaciones.txt`, `reflexiones.txt`.

## Estado
Versión de prueba. Compila, y el lector de tramas y el decodificador MP3 se probaron con los flujos reales en Linux. La ventana, el audio de salida, el modo AAC y los lectores de pantalla NO se han probado en Windows.

## Agregar emisoras dentro de la app (v1.1)
Botón "Agregar emisora" con "Copiar enlace" y "Pegar enlace"; las agregadas se guardan en `%APPDATA%\OlProducciones\mis-emisoras.txt`.

## Orden y búsqueda (v1.2)
La lista se ordena alfabéticamente por nombre de emisora. El botón "Buscar emisoras" consulta el directorio abierto radio-browser.info (solo MP3 y AAC) y permite agregar resultados a la lista del usuario.

## Favoritas (v1.7)
Control+D o el botón "Favorita" marcan o quitan la emisora seleccionada. Las favoritas salen primero, luego el resto en orden alfabético. Se guardan en `%APPDATA%\OlProducciones\ajustes.txt`.
