#!/bin/bash
# Installs the APKs, runs every UI test on the running emulator, and collects pictures and logs.
sleep 20
adb shell locksettings set-disabled true; adb shell wm dismiss-keyguard; adb shell svc power stayon true
adb logcat -G 16M
adb install -r "$(find apks -name 'app-debug.apk')" && adb install -r -t "$(find apks -name 'app-debug-androidTest.apk')" || exit 1
adb logcat -c
timeout 2100 adb shell am instrument -w com.neuralkey.aikeyboard.test/androidx.test.runner.AndroidJUnitRunner | tee tests.txt
adb pull /data/local/tmp/nkshots shots || true
adb logcat -d > logcat.txt || true
grep NKSIZE logcat.txt | sed 's/.*NKSIZE *: //' || true
grep -A30 "FATAL EXCEPTION" logcat.txt | grep -A12 neuralkey | head -60 || true
grep -E "NKTEST" logcat.txt | cut -c32-240 | head -150 || true
grep -q "^OK (" tests.txt
