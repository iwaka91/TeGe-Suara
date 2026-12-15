#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
bt=$(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 -type d | grep -E '/[0-9]+\.[0-9]+\.[0-9]+$' | sort -V | tail -1)
android="$sdk/platforms/android-35/android.jar"
test -f "$android"
ndk="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
mkdir -p out/{classes,dex,lib/arm64-v8a,tests}
javac -encoding UTF-8 -d out/tests src/{Engine,Models,Sound}.java tests/Probe.java
java -ea -cp out/tests id.tege.suara.Probe
"$bt/aapt2" compile --dir res -o out/res.zip
mkdir -p out/assets/suara
cp -r "../Aplikasi Windows/app/suara/." out/assets/suara/
test "$(find out/assets/suara -name kunci_suara.wav | wc -l)" = 12
"$bt/aapt2" link -I "$android" --manifest AndroidManifest.xml -A out/assets -o out/base.apk out/res.zip
javac --release 11 -encoding UTF-8 -cp "$android" -d out/classes src/*.java
"$bt/d8" --release --lib "$android" --min-api 29 --output out/dex out/classes/id/tege/suara/*.class
cp out/arm64/libtege.so out/lib/arm64-v8a/
"$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded out/lib/arm64-v8a/libtege.so
cd out
readelf -lW lib/arm64-v8a/libtege.so | grep LOAD
readelf -d lib/arm64-v8a/libtege.so | grep NEEDED
test "$(nm -D lib/arm64-v8a/libtege.so | grep -c 'Java_id_tege_suara_Engine_')" = 4
cp dex/classes.dex .
zip -q base.apk classes.dex lib/arm64-v8a/libtege.so
"$bt/zipalign" -P 16 -f 4 base.apk aligned.apk
if [[ ! -e test.jks ]]; then
  keytool -genkeypair -keystore test.jks -alias tege -keyalg RSA -keysize 3072 -validity 3650 \
    -storepass android -keypass android -dname 'CN=TeGe Suara Test'
fi
"$bt/apksigner" sign --ks test.jks --ks-pass pass:android --out TeGe-Suara.apk aligned.apk
"$bt/apksigner" verify --verbose --print-certs TeGe-Suara.apk
"$bt/zipalign" -c -P 16 4 TeGe-Suara.apk
"$bt/aapt" dump badging TeGe-Suara.apk | grep -E 'package:|launchable-activity|native-code'
sha256sum TeGe-Suara.apk
