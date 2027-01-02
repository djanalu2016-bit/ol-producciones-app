# Instalador de Ol Producciones para Windows

Programa de instalación sencillo, hecho con cuadros de mensaje estándar de Windows (accesibles con teclado y lector de pantalla). Instala solo para el usuario actual, sin permisos de administrador, en `%LOCALAPPDATA%\Programs\Ol Producciones`. Crea accesos en el menú Inicio y, si se elige, en el escritorio. Añade la entrada en "Aplicaciones instaladas" y un desinstalador (`Desinstalar.exe`). Con `/S` instala o desinstala sin preguntar.

## Cómo compilarlo
1. Compila la app: en la carpeta `windows`, `dotnet publish`/`dotnet build -c Release`.
2. Crea `payload.zip` en esta carpeta con el contenido de la carpeta de salida (OlProducciones.exe, las DLL, OlProducciones.exe.config, estaciones.txt, reflexiones.txt) y el LEEME.txt, todos en la raíz del zip (sin subcarpetas).
3. `dotnet build -c Release` en esta carpeta. Sale `Instalar-Ol-Producciones.exe`.

`payload.zip` y el .exe no se suben al repositorio.
