#!/bin/sh
set -e
cd "$(dirname "$0")"
SDK=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out && mkdir -p out/classes out/assets/icons
cp ../index.html out/assets/
cp ../icons/icon-192.png out/assets/icons/
mkdir -p out/gen && aapt package -f -m -J out/gen -M AndroidManifest.xml -S res -I "$SDK"
javac -nowarn -Xlint:-options --release 8 -cp "$SDK" -d out/classes $(find src out/gen -name '*.java')
dalvik-exchange --dex --output=out/classes.dex out/classes
aapt package -f -M AndroidManifest.xml -S res -A out/assets -I "$SDK" -F out/unsigned.apk
(cd out && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -f 4 out/unsigned.apk out/aligned.apk
apksigner sign --ks "$KS" --ks-pass env:KSPASS --min-sdk-version 23 --out out/Gymsheet.apk out/aligned.apk
apksigner verify --verbose out/Gymsheet.apk | head -4
