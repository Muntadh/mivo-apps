#!/bin/bash
# The app in a window on a Mac, by hand as it were: each screen opened, the window made narrow and wide, typed into. Pictures in /tmp/shots.
APP="$1"; S=/tmp/shots; mkdir -p $S; ctl() { curl -s "https://mivoo.cloud/__ctl/$1" >/dev/null; }
run() { pkill -x Mivo; sleep 1; "$APP/Contents/MacOS/Mivo" -AppleLanguages "(ar)" -AppleLocale ar_IQ -ApplePersistenceIgnoreState YES ${1:+-go $1} >>/tmp/mac.log 2>&1 & sleep ${2:-14}; osascript -e 'tell application "System Events" to set frontmost of process "Mivo" to true'; }
ui() { osascript -e "tell application \"System Events\" to tell process \"Mivo\" to $1" 2>&1 | sed 's/^/UI /'; sleep 2; }
shot() { screencapture -x "$S/$1.png" && echo "SHOT $1 $(osascript -e 'tell application "System Events" to tell process "Mivo" to get size of window 1' 2>&1)"; }
ctl up; ctl ar; ctl light; ctl out; ctl fresh
run "" 18; shot mac-1-ask
ctl in; for x in dash cash items w_fs w_shoporders; do run $x; shot "mac-$x"; done
run cash; ui 'set position of window 1 to {20, 40}'
for z in "760, 620" "1000, 700" "1500, 860"; do ui "set size of window 1 to {$z}"; shot "mac-cash-${z%%,*}"; done
ui 'keystroke "f" using command down'; pgrep -x Mivo >/dev/null && echo "ALIVE" || { echo "CRASHED"; tail -20 /tmp/mac.log; ls ~/Library/Logs/DiagnosticReports | tail -3; exit 1; }
