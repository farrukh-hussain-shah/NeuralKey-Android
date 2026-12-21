#!/bin/bash
# Installs the APKs, runs every UI test on the running emulator, and collects pictures and logs.
sleep 20
adb shell locksettings set-disabled true; adb shell wm dismiss-keyguard; adb shell svc power stayon true
# A busy emulator's own apps stop answering; the box Android then shows would take the taps meant for the keyboard.
adb shell settings put global hide_error_dialogs 1
adb logcat -G 16M
# Emulators have a physical keyboard; Android then hides on-screen keyboards unless this is on.
echo "HARDKB show_ime_with_hard_keyboard was: $(adb shell settings get secure show_ime_with_hard_keyboard) config: $(adb shell am get-config | head -1 | cut -c1-160)" | tee hardkb.txt
adb shell settings put secure show_ime_with_hard_keyboard 1
adb install -r "$(find apks -name 'app-debug.apk')" && adb install -r -t "$(find apks -name 'app-debug-androidTest.apk')" || exit 1
adb logcat -c
# Kept while the tests run: the newest emulators can crash and take their files with them.
adb logcat > logcat.txt & 
( while sleep 45; do timeout 40 adb pull /data/local/tmp/nkshots shots >/dev/null 2>&1; done ) &
# A new emulator updates Google Play services while the tests run. Android then also stops every app that is
# reading a font from it, which Google's ad page does for a few seconds. Only that logged reason repeats the tests.
gms_stops() { grep -c "Killing .*:com.neuralkey.aikeyboard/.*depends on provider com.google.android.gms/" logcat.txt; }
for attempt in 1 2 3; do
  before=$(gms_stops)
  timeout 1320 adb shell am instrument -w -e class com.neuralkey.aikeyboard.$1 com.neuralkey.aikeyboard.test/androidx.test.runner.AndroidJUnitRunner | tee tests.txt
  sleep 3
  if grep -q "Process crashed" tests.txt && [ "$(gms_stops)" -gt "$before" ]; then
    echo "Attempt $attempt was stopped by a Google Play services update; running the tests again."
    sleep 20
  else
    break
  fi
done
timeout 90 adb pull /data/local/tmp/nkshots shots || true
kill %1 %2 2>/dev/null
grep NKSIZE logcat.txt | sed 's/.*NKSIZE *: //' || true
grep -A30 "FATAL EXCEPTION" logcat.txt | grep -A12 neuralkey | head -60 || true
# With those boxes hidden, our own app not answering must still fail the run.
grep "ANR in com.neuralkey" logcat.txt && ANR=1
grep -E "NKTEST" logcat.txt | cut -c32-240 | head -150 || true
[ -z "$ANR" ] && grep -q "^OK (" tests.txt
