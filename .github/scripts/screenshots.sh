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


# 1b) Inject a test subscription (fake nodes) via the lulaoshi:// scheme,
# served from the host so the emulator can fetch it at 10.0.2.2.
python3 - <<'PYEOF'
import base64, urllib.parse
nodes = []
for i, name in enumerate(["🍎 苹果 · 日本", "🍌 香蕉 · 美国", "🍇 葡萄 · 新加坡", "🍑 桃子 · 香港", "🍓 草莓 · 台湾"]):
    uuid = f"00000000-0000-4000-8000-00000000000{i+1}"
    link = (f"vless://{uuid}@example{i+1}.invalid:443?encryption=none&security=tls"
            f"&sni=example{i+1}.invalid&type=ws&host=example{i+1}.invalid&path=%2Fws"
            f"#{urllib.parse.quote(name)}")
    nodes.append(link)
open('/tmp/sub.txt', 'w').write(base64.b64encode("\n".join(nodes).encode()).decode())
print("test subscription written")
PYEOF
(cd /tmp && nohup python3 -m http.server 8765 >/tmp/subserver.log 2>&1 &)
sleep 2
SUBURL=$(python3 -c "import urllib.parse;print(urllib.parse.quote('http://10.0.2.2:8765/sub.txt', safe=''))")
adb shell am start -a android.intent.action.VIEW -d "lulaoshi://install-sub?url=$SUBURL" -n cc.lulaoshi.app/com.v2ray.ang.ui.UrlSchemeActivity || true
sleep 8
dump_last
tap_text "确定" || tap_text "导入" || tap_text "OK" || true
sleep 5
# select first node
dump_last
tap_text "苹果" || true
sleep 2
shot 04-main-nodes
dump_last

# 2) Navigation drawer: tap the hamburger. (Edge swipe triggers the
# system back gesture and exits the app, so don't swipe.)
dump_last
tap_text "打开导航菜单" || tap_text "菜单" || adb shell input tap 75 213
sleep 2
dump_last
shot 02-drawer
dump_last

# 3) About page via the drawer entry
if tap_text "关于"; then
  sleep 3
  shot 03-about
else
  echo "About entry not found in drawer; see 02-drawer.png/xml"
fi

pkill -f 'http.server 8765' || true
ls -l screenshots/
