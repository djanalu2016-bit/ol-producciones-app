#!/usr/bin/env python3
"""Prepara los archivos para publicar una actualizacion de Ol Producciones.
Uso: python make-version.py Ol-Producciones.apk 1.10 11 "Texto corto de novedades"
Genera version.json y Ol-Producciones.apk.b64 en la carpeta actual.
Subir a la raiz del repo: version.json (siempre) y, segun el caso, Ol-Producciones.apk.b64
y/o el APK como archivo adjunto de una Release (nombre exacto Ol-Producciones.apk)."""
import sys, json, hashlib, base64
apk, name, code, notas = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4]
data = open(apk, "rb").read()
base = "djanalu2016-bit/ol-producciones-app"
json.dump({
    "versionCode": code, "versionName": name,
    "apk_url": "https://github.com/%s/releases/latest/download/Ol-Producciones.apk" % base,
    "apk_b64_url": "https://raw.githubusercontent.com/%s/main/Ol-Producciones.apk.b64" % base,
    "sha256": hashlib.sha256(data).hexdigest(), "notas": notas}, open("version.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
open("Ol-Producciones.apk.b64", "w").write(base64.b64encode(data).decode())
print("listo: version.json y Ol-Producciones.apk.b64")
