#!/usr/bin/env bash
# Screenshots every Lazarus screen, menu and dialog.   usage: emulator-test.sh <apk> <outdir>
set -u
APK="$1"; OUT="$2"; mkdir -p "$OUT"; rm -f "$OUT"/*.png
PKG=com.binaryimage.lazarus
MAIN="$PKG/.MainActivity"
log() { echo "[$(date +%T)] $*"; }
sh_() { adb shell "$@" | tr -d '\r'; }
shot() { sleep 1; clear_dialogs; adb exec-out screencap -p > "$OUT/$1.png"; log "screenshot $1"; }
dump() { sh_ uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml > /dev/null 2>&1; }
bounds_of() {   # match text or content-desc; "prefix:" for a prefix match. prints x1 y1 x2 y2
  dump
  python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[1]
try:
    root = ET.parse('/tmp/ui.xml').getroot()
except Exception:
    sys.exit(0)
for n in root.iter('node'):
    for t in ((n.get('text') or ''), (n.get('content-desc') or '')):
        ok = t.lower().startswith(want[7:].lower()) if want.startswith('prefix:') else t.lower() == want.lower()
        if ok and t:
            print(*map(int, re.findall(r'\d+', n.get('bounds'))))
            sys.exit(0)
PY
}
center_of() { local b; b=$(bounds_of "$1"); [ -n "$b" ] && set -- $b && echo $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); }
clear_dialogs() { local w; w=$(center_of "Wait"); [ -n "$w" ] && { sh_ input tap $w; log "dismissed system ANR dialog"; sleep 2; }; }
tap_on() { clear_dialogs; local c; c=$(center_of "$1"); if [ -n "$c" ]; then sh_ input tap $c; log "tapped $1"; return 0; else log "NOT FOUND: $1"; echo "$1" >> "$OUT/not-found.txt"; return 1; fi; }
texts() { dump; grep -o -E '(text|content-desc)="[^"]+"' /tmp/ui.xml > "$OUT/$1.txt"; }
main() { sh_ am start -S -n "$MAIN" "$@" > /dev/null; sleep 4; }
back() { sh_ input keyevent KEYCODE_BACK; sleep 1; }

adb wait-for-device
until [ "$(sh_ getprop sys.boot_completed)" = "1" ]; do sleep 2; done
sleep 20
sh_ settings put global hide_error_dialogs 1
sh_ settings put system screen_off_timeout 1800000
sh_ input keyevent KEYCODE_WAKEUP; sh_ wm dismiss-keyguard 2>/dev/null
sleep 5
adb logcat -c
adb install -r "$APK" || exit 1
rm -f "$OUT/not-found.txt" "$OUT/checks.txt"

# ---- first launch, no permission yet: tap record -> system permission prompt
main --ez ci_seed true
shot 01-home; texts 01-home
REC=$(center_of "Record button")   # remembered: while recording the screen never sits still, so uiautomator can't read it
tap_on "Record button"; sleep 3; shot 02-permission-prompt
sh_ pm grant $PKG android.permission.RECORD_AUDIO
sh_ pm grant $PKG android.permission.POST_NOTIFICATIONS
main
tap_on "Stereo button"; sleep 1; shot 02b-stereo-picked
tap_on "Mono button"; sleep 1; shot 02c-mono-picked

# ---- record a real take (emulator mic)
REC=$(center_of "Record button")
sh_ input tap $REC; sleep 6; shot 03-recording
sh_ cmd statusbar expand-notifications; sleep 2; shot 04-notification; sh_ cmd statusbar collapse; sleep 1
sh_ input tap $REC; log "tapped stop"; sleep 4; shot 05-new-take-editor; texts 05-new-take-editor
tap_on "Name field" && { sleep 1; sh_ input text "test%sforklift"; sleep 1; shot 06-typing-name; texts 06-typing-name
  grep -q 'content-desc="Save button"' "$OUT/06-typing-name.txt" && echo "save visible with keyboard: yes" >> "$OUT/checks.txt" || echo "save visible with keyboard: NO" >> "$OUT/checks.txt"; back; }
tap_on "Tag metal"; tap_on "Tag loud"; sleep 1; shot 07-tags-picked; texts 07-tags-picked
tap_on "Play button"; sleep 1; shot 08-editor-playing
tap_on "Stop button"; sleep 1
# drag the in-handle a bit to the right
b=$(bounds_of "Waveform with trim handles")
if [ -n "$b" ]; then set -- $b; y=$(( ($2 + $4) / 2 )); sh_ input swipe $(( $1 + 50 )) $y $(( $1 + ($3 - $1) / 5 )) $y 400; sleep 1; shot 09-trim-dragged; texts 09-trim-dragged; fi
tap_on "Boost on"; sleep 1; shot 09b-boost-off; tap_on "Boost off"; sleep 1; shot 09c-boost-on
tap_on "Save button"; sleep 3; shot 10-home-after-save; texts 10-home-after-save

# ---- list actions
main --ez ci_menu true
shot 11-row-menu; texts 11-row-menu
tap_on "Edit / trim"; sleep 4; shot 12-edit-existing; texts 12-edit-existing
main --ez ci_edit true
sleep 3; shot 13-edit-trimmed
main --ez ci_edit true --ez ci_loop true
sleep 4; shot 13b-looping; texts 13b-looping
b=$(bounds_of "Waveform with trim handles")
if [ -n "$b" ]; then set -- $b; y=$(( ($2 + $4) / 2 )); sh_ input swipe $(( $1 + ($3 - $1) * 78 / 100 )) $y $(( $1 + ($3 - $1) * 6 / 10 )) $y 400; sleep 2; shot 13c-loop-moved-while-playing; fi
tap_on "Loop on"; sleep 2; shot 13d-loop-off
tap_on "Stop button"; sleep 1
tap_on "Reset trim button"; sleep 1; shot 14-trim-reset
tap_on "Delete button"; sleep 1; shot 15-editor-delete-dialog; tap_on "Cancel"
main --ez ci_select true
shot 16-select-mode; texts 16-select-mode
tap_on "Send selected to PC button"; sleep 3; shot 17-share-sheet-multi; texts 17-share-sheet-multi; back
main
tap_on "prefix:Send rain gutter"; sleep 3; shot 18-share-sheet-one; back
main --es ci_search drip
shot 19-search
main
tap_on "prefix:Play rain gutter"; sleep 1; shot 20-row-playing
main --ez ci_delete true
sleep 1; shot 21-delete-dialog; texts 21-delete-dialog; tap_on "Cancel"
# ---- rename from the menu
main --ez ci_menu true
tap_on "Rename"; sleep 2; shot 23-rename-dialog; texts 23-rename-dialog
sh_ input keyevent KEYCODE_MOVE_END; for i in $(seq 1 30); do sh_ input keyevent KEYCODE_DEL; done
sh_ input text "renamed%schair"; sleep 1; shot 24-rename-typed
tap_on "Rename"; sleep 2; shot 25-after-rename; texts 25-after-rename
grep -q 'renamed chair' "$OUT/25-after-rename.txt" && echo "rename worked: yes" >> "$OUT/checks.txt" || echo "rename worked: NO" >> "$OUT/checks.txt"

# ---- big fonts (Samsung-style): every editor button must still be on screen
sh_ settings put system font_scale 1.3
main --ez ci_edit true
sleep 3; shot 26-editor-big-font; texts 26-editor-big-font
for b in "Play button" "Loop off" "Reset trim button" "Boost on" "Name field" "Tags field" "Delete button" "Save button"; do
  grep -q "content-desc=\"$b\"" "$OUT/26-editor-big-font.txt" && echo "big font, $b: yes" >> "$OUT/checks.txt" || echo "big font, $b: NOT ON SCREEN" >> "$OUT/checks.txt"
done
tap_on "Tags field"; sleep 2; shot 27-big-font-keyboard; texts 27-big-font-keyboard
grep -q 'content-desc="Save button"' "$OUT/27-big-font-keyboard.txt" && echo "big font + keyboard, save: yes" >> "$OUT/checks.txt" || echo "big font + keyboard, save: NO" >> "$OUT/checks.txt"
back
main; sleep 2; shot 28-home-big-font; texts 28-home-big-font
grep -q 'text="LAZARUS"' "$OUT/28-home-big-font.txt" && echo "big font title: yes" >> "$OUT/checks.txt"
sh_ settings put system font_scale 1.0

# empty state check with a search that matches nothing
main --es ci_search zzzz
shot 22-search-nothing

ls -la "$OUT"
adb logcat -d | grep -i -E "lazarus|AndroidRuntime|FATAL|AudioRecord" | tail -300 > "$OUT/logcat.txt"
grep -c "FATAL EXCEPTION" "$OUT/logcat.txt" > "$OUT/crashes.txt" || true
