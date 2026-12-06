#!/usr/bin/env python3
"""Prepara los archivos para publicar una actualizacion de Windows.
Uso: python make-version-windows.py Instalar-Ol-Producciones.exe 1.9.0 "novedades"
Genera version-windows.json e Instalar-Ol-Producciones.exe.b64 en la carpeta actual.
Subir primero el instalador (Release con adjunto Instalar-Ol-Producciones.exe, o el .b64 en la raiz) y DESPUES version-windows.json."""
import sys, json, hashlib, base64
exe, name, notas = sys.argv[1], sys.argv[2], sys.argv[3]
data = open(exe, "rb").read()
base = "djanalu2016-bit/ol-producciones-app"
json.dump({"versionName": name,
    "installer_url": "https://github.com/%s/releases/latest/download/Instalar-Ol-Producciones.exe" % base,
    "installer_b64_url": "https://raw.githubusercontent.com/%s/main/Instalar-Ol-Producciones.exe.b64" % base,
    "sha256": hashlib.sha256(data).hexdigest(), "notas": notas}, open("version-windows.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
open("Instalar-Ol-Producciones.exe.b64", "w").write(base64.b64encode(data).decode())
print("listo: version-windows.json e Instalar-Ol-Producciones.exe.b64")
