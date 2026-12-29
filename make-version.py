#!/usr/bin/env python3
"""Prepara los archivos para publicar una actualizacion de Ol Producciones.
Uso: python make-version.py Ol-Producciones.apk 1.10 11 "Texto corto de novedades" v1.10-1.9.0
Genera version.json y Ol-Producciones.apk.b64 en la carpeta actual.
Subir a la raiz del repo: version.json (siempre) y, segun el caso, Ol-Producciones.apk.b64
y/o el APK como archivo adjunto de una Release (nombre exacto Ol-Producciones.apk).

El ultimo dato es la etiqueta (tag) de la Release, por ejemplo v1.21.9-1.15.8. Es obligatoria:
el enlace de version.json apunta a esa publicacion exacta y no a "latest", para que la app
no pueda ofrecer una compilacion distinta de la que se anuncio.
"""
import sys, json, hashlib, base64

if len(sys.argv) != 6:
    sys.exit('Uso: python make-version.py Ol-Producciones.apk 1.10 11 "novedades" v1.10-1.9.0')

apk, name, code, notas, tag = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4], sys.argv[5].strip()
if not tag or "/" in tag:
    sys.exit('La etiqueta de la Release no puede estar vacia ni llevar "/"')
data = open(apk, "rb").read()
base = "djanalu2016-bit/ol-producciones-app"
json.dump({
 "versionCode": code, "versionName": name,
 "apk_url": "https://github.com/%s/releases/download/%s/Ol-Producciones.apk" % (base, tag),
 "apk_b64_url": "https://raw.githubusercontent.com/%s/main/Ol-Producciones.apk.b64" % base,
 "sha256": hashlib.sha256(data).hexdigest(), "notas": notas}, open("version.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
open("Ol-Producciones.apk.b64", "w").write(base64.b64encode(data).decode())
print("listo: version.json y Ol-Producciones.apk.b64")
print("adjunto de la Release: Ol-Producciones.apk, en la publicacion %s" % tag)
