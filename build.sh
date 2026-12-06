#!/bin/bash
# Compila el APK de Ol Producciones desde esta carpeta plana (sin subcarpetas).
# Necesita: JDK 17, Android SDK (platform android-34 y build-tools 34.0.0), zip. ImageMagick es opcional (iconos).
# Variables: SDK_ROOT (por defecto $HOME/sdk), OL_KEYSTORE (por defecto $HOME/.ol-producciones/clave.jks).
# La clave de firma NO va en este repositorio. Si no existe, se crea una nueva en tu carpeta personal.
set -e
cd "$(dirname "$0")"
SRC=$(pwd)
SDK_ROOT=${SDK_ROOT:-$HOME/sdk}; B=$SDK_ROOT/build-tools/34.0.0; AJ=$SDK_ROOT/platforms/android-34/android.jar
KS=${OL_KEYSTORE:-$HOME/.ol-producciones/clave.jks}
PASSFILE=$(dirname "$KS")/clave.txt
mkdir -p "$(dirname "$KS")"
if [ ! -f "$KS" ]; then
  head -c 18 /dev/urandom | base64 | tr -d '/+=' > "$PASSFILE"; chmod 600 "$PASSFILE"
  keytool -genkeypair -keystore "$KS" -alias olp -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$(cat "$PASSFILE")" -keypass "$(cat "$PASSFILE")" -dname "CN=Ol Producciones"
fi
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
mkdir -p "$W/src/com/olproducciones/radio" "$W/assets" "$W/res/values" "$W/obj"
cp "$SRC"/*.java "$W/src/com/olproducciones/radio/"
cp "$SRC/AndroidManifest.xml" "$W/"
cp "$SRC/stations.json" "$SRC/reflexiones.txt" "$W/assets/"
cp "$SRC/terminos.txt" "$SRC/licencia.txt" "$W/assets/"
echo '<resources><string name="app_name">Ol Producciones</string></resources>' > "$W/res/values/strings.xml"
for d in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
  n=${d%%:*}; s=${d##*:}; mkdir -p "$W/res/mipmap-$n"
  if command -v magick >/dev/null; then magick "$SRC/logo.png" -resize ${s}x${s} "$W/res/mipmap-$n/ic_launcher.png"
  elif command -v convert >/dev/null; then convert "$SRC/logo.png" -resize ${s}x${s} "$W/res/mipmap-$n/ic_launcher.png"
  else cp "$SRC/logo.png" "$W/res/mipmap-$n/ic_launcher.png"; fi
done
cd "$W"
"$B/aapt2" compile --dir res -o res.zip
"$B/aapt2" link -o base.apk -I "$AJ" --manifest AndroidManifest.xml res.zip --min-sdk-version 24 --target-sdk-version 34
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$AJ" -d obj src/com/olproducciones/radio/*.java
"$B/d8" --lib "$AJ" --min-api 24 --output . $(find obj -name '*.class')
cp base.apk app.apk; zip -q app.apk classes.dex; zip -qr app.apk assets
"$B/zipalign" -f 4 app.apk aligned.apk
"$B/apksigner" sign --ks "$KS" --ks-pass "pass:$(cat "$PASSFILE")" --out "$SRC/OL-Producciones.apk" aligned.apk
"$B/apksigner" verify "$SRC/OL-Producciones.apk" && echo "LISTO: $SRC/OL-Producciones.apk"
