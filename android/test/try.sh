#!/bin/bash
# Runs on the workflow's computer once the emulator is up: try.sh steps-… | pictures-… | old-phone | live
set -u
WHAT=$1; S=/tmp/shots; mkdir -p $S
adb wait-for-device; adb root >/dev/null; sleep 3; adb wait-for-device
adb logcat -G 8M; adb logcat -c
adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell settings put global sysui_demo_allowed 1
adb shell settings put global private_dns_mode off
adb shell ping -c1 -W3 mivoo.cloud 2>&1 | head -2 | tee -a $S/result.txt # where the emulator thinks the site is
adb shell settings put secure icon_blacklist wifi,mobile,ethernet,vpn,airplane # the emulator's own signs, not a shop's
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter; demo clock -e hhmm 0941; demo battery -e level 100 -e plugged false; demo notifications -e visible false
run() { # class#method…, more arguments
  local which=$1; shift
  timeout ${LIMIT:-300} adb shell am instrument -w -r -e class "$which" "$@" $PKG/androidx.test.runner.AndroidJUnitRunner > /tmp/run.txt 2>&1
  cat /tmp/run.txt >> $S/result-full.txt
  [ -s /tmp/run.txt ] && grep -q '^OK\|^FAILURES' /tmp/run.txt || echo "$which did not end" | tee -a $S/result.txt
  grep -E "^(OK|FAILURES|Tests run|INSTRUMENTATION_(FAILED|RESULT: shortMsg))|AssertionError|Exception|MivoTest.kt" /tmp/run.txt | sort -u | head -30 | tee -a $S/result.txt
  grep -q "^OK" /tmp/run.txt
}
# a film of an opening, with the phone's motion on: film name speed (4 is four times slower, to see every step)
film() {
  adb shell settings put global animator_duration_scale $2; adb shell am force-stop com.mivoo.app; sleep 3
  adb shell "screenrecord --size ${SIZE:-540x1200} --bit-rate 8000000 --time-limit 18 /sdcard/$1.mp4" & sleep 2.5
  adb shell am start -W -n com.mivoo.app/.MainActivity | grep TotalTime | sed "s/^/$1 /" | tee -a $S/result.txt; wait $!
  adb pull /sdcard/$1.mp4 $S/$1.mp4 >/dev/null
}
ctl() { curl -sk --resolve mivoo.cloud:443:127.0.0.1 "https://mivoo.cloud/__ctl/$1" >/dev/null; }
T=com.mivoo.tries.MivoTest; PKG=com.mivoo.tries; R=0
case $WHAT in
steps-*|pictures-*)
  adb install -r -g try/app.apk && adb install -r try/test.apk && adb install -r -g try/tries.apk || exit 1 ;;&
steps-open)
  for t in t1_FirstOpenWithoutInternet t2_SignInAndBack; do run $T#$t || R=1; done
  adb shell pm revoke com.mivoo.app android.permission.POST_NOTIFICATIONS; adb shell pm clear-permission-flags com.mivoo.app android.permission.POST_NOTIFICATIONS user-set user-fixed
  run $T#t9_Alerts || R=1
  timeout 60 adb shell locksettings set-pin 1234
  run $T#t5_Lock || R=1 ;;
steps-store)
  # what the store costs the phone, looked at from outside first
  curl -sk --resolve mivoo.cloud:443:127.0.0.1 https://mivoo.cloud/__ctl/shop; timeout 20 adb shell am start -n com.mivoo.app/.MainActivity
  for i in 1 2 3 4; do sleep 6; timeout 15 adb exec-out screencap -p > $S/store-$i.png; timeout 15 adb shell top -b -n1 -m 8 > $S/top-$i.txt; done
  timeout 20 adb shell dumpsys meminfo com.mivoo.app > $S/mem.txt; timeout 20 adb shell cat /proc/meminfo | head -4 >> $S/mem.txt; timeout 20 adb logcat -d -t 400 > $S/all.txt
  LIMIT=280
  for t in t6_Customer t8_FirstChoice; do run $T#$t || R=1; done ;;
opening) # the logo that draws itself, then lands on the page's own (first opening) or gives way to the page (someone signed in)
  adb install -r -g try/app.apk || exit 1; ctl out; ctl light; adb shell cmd uimode night no
  adb shell wm size 540x1200; adb shell wm density 210; sleep 3 # a small screen: without a graphics card a large one stands still for seconds
  film warm 1; film first-day 1; film first-day-slow 4
  ctl dark; adb shell cmd uimode night yes; adb shell pm clear com.mivoo.app >/dev/null; film first-night 1; film first-night-slow 4
  ctl in; ctl light; adb shell cmd uimode night no; adb shell pm clear com.mivoo.app >/dev/null; film signed-warm 1; film signed-in 1
  ctl down; film no-answer 1; ctl up; ctl out
  film still 0; adb logcat -d | grep -E "mivoo +: opening|TotalTime" > $S/steps.txt ;;
steps-sideways)
  # a phone with a camera hole and round corners, turned
  adb shell cmd overlay enable --user 0 com.android.internal.display.cutout.emulation.hole; sleep 5
  run $T#t7_Sideways || R=1 ;;
steps-scan)
  # the barcode hangs on the wall that the emulator's camera looks at
  adb emu virtualscene-image wall "$PWD/android/app/src/androidTest/assets/ean13.png"
  PKG=com.mivoo.app.test; run com.mivoo.app.PartsTest || R=1; PKG=com.mivoo.tries
  run $T#t3_Scan || R=1 ;;
steps-print)
  run $T#t4_Print || R=1
  adb pull /data/data/com.mivoo.app/cache/files $S/files >/dev/null 2>&1
  F=$(find $S/files -name "*.pdf" -size +4k | head -1); head -c 4 "$F" | grep -q PDF || { echo "no real PDF" | tee -a $S/result.txt; R=1; }
  [ "$(grep -c "^receipt" printer.log)" -ge 3 ] && ! grep -q BAD printer.log || { echo "the printer did not get its receipts" | tee -a $S/result.txt; R=1; } ;;
pictures-ar|pictures-en)
  adb shell wm size 1080x2000; adb shell wm density 400; sleep 3
  case $WHAT in *ar) run $T#p1_Arabic -e dir phone;; *) run $T#p2_English -e dir phone;; esac || R=1 ;;
pictures-tablet7)
  adb shell wm size 1080x1920; adb shell wm density 288; sleep 3
  run $T#p1_Arabic -e dir tablet7 || R=1 ;;
pictures-tablet10)
  adb shell settings put system user_rotation 0; adb shell wm size 2560x1440; adb shell wm density 272; sleep 3
  run $T#p1_Arabic -e dir tablet10 || R=1 ;;
old-phone|live|live-store) # the app people get, made small and trusting only real certificates, on the live site: it opens and shows the sign-in
  adb install -r -g try/mivo-try.apk || exit 1
  adb shell am start -W -n com.mivoo.app/.MainActivity; sleep 25; [ $WHAT = live-store ] && sleep 35
  adb exec-out screencap -p > $S/try-$WHAT.png
  if [ $WHAT = live-store ]; then # the customer's side, with the real shops
    set -- $(adb shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1 | tr x ' ')
    adb shell input tap $(($1 * 74 / 100)) $(($2 * 58 / 100)); for i in 1 2 3; do sleep 8; timeout 15 adb exec-out screencap -p > $S/live-store-$i.png; done
    timeout 15 adb shell top -b -n1 -m 8 > $S/live-top.txt; timeout 20 adb shell dumpsys meminfo com.mivoo.app > $S/live-mem.txt
  fi
  # how long a cold opening takes until the first drawing, five times
  [ $WHAT = live-store ] || for i in 1 2 3 4 5; do adb shell am force-stop com.mivoo.app; sleep 2; adb shell am start -W -n com.mivoo.app/.MainActivity | grep TotalTime; sleep 8; done | tr -d '\r' | tee -a $S/result.txt
  if [ $WHAT = live ]; then # the real app with the real Firebase project: does Google give this phone its alerts number? (said as yes or no; the number stays on the emulator)
    D=/data/data/com.mivoo.app/shared_prefs; adb shell am force-stop com.mivoo.app; adb shell ls $D > $S/prefs.txt 2>&1
    U=$(adb shell stat -c %U /data/data/com.mivoo.app)
    printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n<boolean name="alerts" value="true" />\n<boolean name="alerts.asked" value="true" />\n</map>\n' > /tmp/mivo.xml
    adb push /tmp/mivo.xml $D/mivo.xml >/dev/null; adb shell "chown $U:$U $D/mivo.xml; chmod 660 $D/mivo.xml; restorecon $D/mivo.xml"
    adb shell am start -W -n com.mivoo.app/.MainActivity >/dev/null; N=0
    for i in 1 2 3 4 5 6 7 8; do sleep 10; N=$(adb shell "grep -c 'token' $D/com.google.android.gms.appid.xml 2>/dev/null" | tr -d '\r'); [ "${N:-0}" -gt 0 ] && break; done
    if [ "${N:-0}" -gt 0 ]; then echo "alerts number from Google: yes"; else echo "alerts number from Google: no"; adb logcat -d | grep -E " (Firebase-Installations|FirebaseMessaging|FirebaseApp)" | sed -E 's/AIza[0-9A-Za-z_-]+/(key)/g; s/[0-9]{9,}/(number)/g' | cut -c1-400 | head -15; fi | tee -a $S/result.txt
  fi
  timeout 30 adb shell pidof com.mivoo.app || { echo "the app closed itself" | tee -a $S/result.txt; R=1; }
  adb shell dumpsys package com.google.android.webview | grep -m1 versionName | tee -a $S/result.txt
  ;;
esac
timeout 60 adb pull /sdcard/Android/data/com.mivoo.tries/files/shots $S/shots >/dev/null 2>&1
# when Android said the app isn't responding: what its main thread was waiting for
for f in $(adb shell ls /data/anr 2>/dev/null | tr -d '\r'); do adb shell cat "/data/anr/$f" | tr -d '\r' > /tmp/anr.txt; grep -q "Cmd line: com.mivoo.app" /tmp/anr.txt || continue
  { echo "== $f"; grep -m1 "^Subject" /tmp/anr.txt; awk '/^"(main|RenderThread|hwuiTask|Firebase|pool-)/{p=1} /^$/{if(p)print ""; p=0} p' /tmp/anr.txt | head -150; } >> $S/anr.txt; done
timeout 60 adb logcat -d | grep -E "AndroidRuntime|FATAL|chromium.*(ERROR|Uncaught)|mivoo" | tail -150 > $S/log.txt
exit $R
