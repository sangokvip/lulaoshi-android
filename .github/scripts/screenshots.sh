#!/usr/bin/env bash
# Install the debug APK in the emulator, launch it, and capture real UI
# screenshots: main screen, navigation drawer, About page.
set -x
mkdir -p screenshots

APK=$(ls apk/*.apk | head -1)
echo "APK: $APK"
adb install -r "$APK" || exit 1

shot() {
  adb exec-out screencap -p > "screenshots/$1.png"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "screenshots/$1.xml" >/dev/null 2>&1 || true
  ls -l "screenshots/$1.png"
}

# Tap the center of the first UI element whose text or content-desc
# contains the given string, based on the last uiautomator dump.
tap_text() {
  python3 - "$1" <<'PYEOF'
import re, subprocess, sys
target = sys.argv[1]
xml = open('screenshots/last.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'(?:text|content-desc)="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
    if target in m.group(1):
        x = (int(m.group(2)) + int(m.group(4))) // 2
        y = (int(m.group(3)) + int(m.group(5))) // 2
        print(f'tap {target!r} at {x},{y}')
        subprocess.run(['adb', 'shell', 'input', 'tap', str(x), str(y)])
        sys.exit(0)
print(f'NOT FOUND: {target!r}')
sys.exit(1)
PYEOF
}

dump_last() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml screenshots/last.xml >/dev/null 2>&1
}

# 1) Main screen
adb shell pm grant cc.lulaoshi.app android.permission.POST_NOTIFICATIONS || true
adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity
sleep 10
adb shell dumpsys activity activities | grep -m1 -i "topResumedActivity\|ResumedActivity" || true
shot 01-main
dump_last

# Dismiss a possible first-run dialog (e.g. notification permission) by
# tapping a neutral button if present, then re-shoot the main screen.
if tap_text "不允许" || tap_text "拒绝" || tap_text "确定" || tap_text "知道了"; then
  sleep 2
  shot 01-main
  dump_last
fi

# 2) Navigation drawer: swipe in from the left edge, fall back to tapping
# the hamburger (content-desc usually contains 菜单 / navigation).
adb shell input swipe 0 1200 800 1200 300
sleep 2
dump_last
if ! grep -q '关于' screenshots/last.xml; then
  tap_text "菜单" || tap_text "navigation" || adb shell input tap 70 150
  sleep 2
  dump_last
fi
shot 02-drawer
dump_last

# 3) About page via the drawer entry
if tap_text "关于"; then
  sleep 3
  shot 03-about
else
  echo "About entry not found in drawer; see 02-drawer.png/xml"
fi

ls -l screenshots/
