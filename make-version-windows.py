#!/usr/bin/env python3
"""Prepara los archivos para publicar una actualizacion de Windows.
Uso: python make-version-windows.py Instalar-Ol-Producciones-1.15.8.exe 1.15.8 "novedades" v1.21.9-1.15.8
Genera version-windows.json e Instalar-Ol-Producciones.exe.b64 en la carpeta actual.
Subir primero el instalador (Release con adjunto Instalar-Ol-Producciones-<version>.exe, o el .b64 en la raiz) y DESPUES version-windows.json.

El ultimo dato es la etiqueta (tag) de la Release, por ejemplo v1.21.9-1.15.8. Es obligatoria:
el enlace de version-windows.json apunta a esa publicacion exacta y no a "latest", para que la app
no pueda ofrecer una compilacion distinta de la que se anuncio.
"""
import sys, json, hashlib, base64

if len(sys.argv) != 5:
    sys.exit('Uso: python make-version-windows.py Instalar-Ol-Producciones-1.15.8.exe 1.15.8 "novedades" v1.21.9-1.15.8')

exe, name, notas, tag = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4].strip()
if not tag or "/" in tag:
    sys.exit('La etiqueta de la Release no puede estar vacia ni llevar "/"')
data = open(exe, "rb").read()
base = "djanalu2016-bit/ol-producciones-app"
json.dump({"versionName": name,
 "installer_url": "https://github.com/%s/releases/download/%s/Instalar-Ol-Producciones-%s.exe" % (base, tag, name),
 "installer_b64_url": "https://raw.githubusercontent.com/%s/main/Instalar-Ol-Producciones.exe.b64" % base,
 "sha256": hashlib.sha256(data).hexdigest(), "notas": notas}, open("version-windows.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
open("Instalar-Ol-Producciones.exe.b64", "w").write(base64.b64encode(data).decode())
print("listo: version-windows.json e Instalar-Ol-Producciones.exe.b64")
print("adjunto de la Release: Instalar-Ol-Producciones-%s.exe, en la publicacion %s" % (name, tag))
