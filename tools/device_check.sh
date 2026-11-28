#!/usr/bin/env bash
# Installs the x86_64 APK on the emulator, puts the test episode where a person keeps theirs,
# walks through the app (tools/device_walk.py) and fails if the app crashes.
# Usage: tools/device_check.sh <api level>   (the test episode is expected in device-files/)
set -u
API="$1"
PKG=app.lainwords
APK=$(ls apk/*.apk | head -1)
OUT="device-report/api-$API"
mkdir -p "$OUT"

echo "Android API $API: installing $APK"
adb install -r -g "$APK" || { echo "install failed"; exit 1; }
if [ "$API" -ge 30 ]; then
  adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow || true
fi

adb shell mkdir -p /sdcard/Lain/repliki
adb push device-files/*.mkv /sdcard/Lain/ > /dev/null
adb push device-files/repliki/SEL_01.txt /sdcard/Lain/repliki/ > /dev/null
adb shell ls -la /sdcard/Lain /sdcard/Lain/repliki

adb logcat -c || true
adb logcat -v threadtime > "$OUT/logcat-live.txt" 2>/dev/null &
LOGCAT=$!

python3 -u tools/device_walk.py "$API"
walk=$?

kill "$LOGCAT" 2>/dev/null || true
timeout 120 adb logcat -d > "$OUT/logcat.txt" || cp "$OUT/logcat-live.txt" "$OUT/logcat.txt"

failed=$walk
if grep -A2 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: $PKG"; then
  echo "::error::Android API $API: the app crashed"
  grep -A40 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -120
  failed=1
fi
if grep -q "ANR in $PKG" "$OUT/logcat.txt"; then
  echo "::warning::Android API $API: the app was not responding for a while (emulator)"
fi
if grep -q "video output creation failed" "$OUT/logcat.txt"; then
  echo "::warning::Android API $API: VLC could not make a video output (the picture), only the sound played"
fi
echo "  what VLC said:"
grep -iE "VLC|libvlc|avcodec" "$OUT/logcat.txt" | tail -n 25 | cut -c1-220 | sed 's/^/    /'
exit $failed
