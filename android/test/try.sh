#!/bin/bash
# Runs on the workflow's computer once the emulator is up: try.sh steps | pictures | old-phone
set -u
WHAT=$1; S=/tmp/shots; mkdir -p $S
adb wait-for-device; adb root >/dev/null; sleep 3; adb wait-for-device
adb logcat -G 8M; adb logcat -c
adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter; demo clock -e hhmm 0941; demo battery -e level 100 -e plugged false; demo network -e wifi show -e level 4 -e mobile show -e datatype none -e level 4; demo notifications -e visible false
run() { # class#method…, more arguments
  local which=$1; shift
  timeout 900 adb shell am instrument -w -r -e class "$which" "$@" com.mivoo.app.test/androidx.test.runner.AndroidJUnitRunner > /tmp/run.txt 2>&1
  cat /tmp/run.txt >> $S/result-full.txt
  grep -E "^(OK|FAILURES|Tests run|INSTRUMENTATION_(FAILED|RESULT: shortMsg))|AssertionError|Exception|MivoTest.kt" /tmp/run.txt | sort -u | head -30 | tee -a $S/result.txt
  grep -q "^OK" /tmp/run.txt
}
T=com.mivoo.app.MivoTest; R=0
case $WHAT in
steps)
  adb install -r -g try/app.apk && adb install -r try/test.apk || exit 1
  # the barcode hangs on the wall that the emulator's camera looks at
  adb emu virtualscene-image wall "$PWD/android/app/src/androidTest/assets/ean13.png"
  for t in t1_FirstOpenWithoutInternet t2_SignInAndBack t3_Scan t4_Print; do run $T#$t || R=1; done
  adb shell locksettings set-pin 1234
  run $T#t5_Lock || R=1
  adb pull /data/data/com.mivoo.app/cache/files $S/files >/dev/null 2>&1
  # the app people get (made small, trusting only real certificates) on the live site: opens and shows the sign-in
  ;;
pictures)
  adb install -r -g try/app.apk && adb install -r try/test.apk || exit 1
  adb shell wm size 1080x1600; adb shell wm density 400; sleep 3
  run $T#p1_Arabic,$T#p2_English -e dir phone || R=1
  adb shell wm size 1080x1920; adb shell wm density 288; sleep 3
  run $T#p1_Arabic -e dir tablet7 || R=1
  adb shell settings put system user_rotation 0; adb shell wm size 2560x1440; adb shell wm density 272; sleep 3
  run $T#p1_Arabic -e dir tablet10 || R=1
  ;;
old-phone)
  adb install -r -g try/mivo-try.apk || exit 1
  adb shell am start -W -n com.mivoo.app/.MainActivity; sleep 25
  adb exec-out screencap -p > $S/try-api28.png
  adb shell pidof com.mivoo.app || { echo "the app closed itself" | tee -a $S/result.txt; R=1; }
  adb shell dumpsys package com.google.android.webview | grep -m1 versionName | tee -a $S/result.txt
  ;;
esac
adb pull /sdcard/Android/data/com.mivoo.app/files/shots $S/shots >/dev/null 2>&1
adb logcat -d | grep -E "AndroidRuntime|FATAL|chromium.*(ERROR|Uncaught)|mivoo" | tail -150 > $S/log.txt
exit $R
