#!/usr/bin/env bash
# Launch the actual ARM64 APK on a Google APIs image with ARM translation.
set -euo pipefail
sdk="$ANDROID_HOME"
export PATH="$sdk/emulator:$sdk/platform-tools:$sdk/cmdline-tools/latest/bin:$PATH"
image="system-images;android-35;google_apis;x86_64"
sdkmanager "$image" "emulator" >/dev/null
echo no | avdmanager create avd -f -n tege -k "$image" -d pixel_6
emulator -avd tege -no-audio -no-window -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 4096 >out/emulator.log 2>&1 &
pid=$!
trap 'kill "$pid" || true' EXIT
for attempt in $(seq 1 120); do
    kill -0 "$pid" || { tail -40 out/emulator.log; exit 1; }
    if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]]; then break; fi
    sleep 2
done
adb shell getprop ro.product.cpu.abilist
adb shell input keyevent 82
adb install out/TeGe-Suara.apk
adb shell am start -W -n id.tege.suara.fix/id.tege.suara.Studio
sleep 6
adb logcat -d -b crash
adb shell uiautomator dump /sdcard/ui.xml
adb exec-out cat /sdcard/ui.xml >out/ui.xml
python3 - <<'PY'
import xml.etree.ElementTree as ET
nodes=list(ET.parse('out/ui.xml').iter('node'))
labels=[x.get('text','') for x in nodes if x.get('text')]
print(labels)
assert 'Unduh model' in labels and 'Siapkan model' in labels
assert not any('gagal dimuat' in x for x in labels)
PY
python3 tests/export.py
