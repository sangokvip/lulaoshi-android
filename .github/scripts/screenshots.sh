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

# System dark mode ON: v0.3.0 must stay light brand palette anyway.
adb shell cmd uimode night yes || adb shell settings put secure ui_night_mode 2 || true
sleep 2

# 1) Main screen (empty state)
adb shell pm grant cc.lulaoshi.app android.permission.POST_NOTIFICATIONS || true
adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity
sleep 10
adb shell dumpsys activity activities | grep -m1 -i "topResumedActivity\|ResumedActivity" || true
shot 01-main-empty
dump_last

# Dismiss a possible first-run dialog (e.g. notification permission) by
# tapping a neutral button if present, then re-shoot the main screen.
if tap_text "不允许" || tap_text "拒绝" || tap_text "确定" || tap_text "知道了"; then
  sleep 2
  shot 01-main-empty
  dump_last
fi


# 1b) Inject test nodes via ACTION_SEND with plain config links
# (local parse, no emulator network needed).
python3 - <<'PYEOF'
import shlex, subprocess, urllib.parse
nodes = []
for i, name in enumerate(["🍎 苹果 · 日本", "🍌 香蕉 · 美国", "🍇 葡萄 · 新加坡", "🍑 桃子 · 香港", "🍓 草莓 · 台湾"]):
    uuid = f"00000000-0000-4000-8000-00000000000{i+1}"
    link = (f"vless://{uuid}@example{i+1}.invalid:443?encryption=none&security=tls"
            f"&sni=example{i+1}.invalid&type=ws&host=example{i+1}.invalid&path=%2Fws"
            f"#{urllib.parse.quote(name)}")
    nodes.append(link)
text = "\n".join(nodes)
cmd = ("am start -a android.intent.action.SEND -t text/plain "
       "--es android.intent.extra.TEXT " + shlex.quote(text) +
       " -n cc.lulaoshi.app/com.v2ray.ang.ui.UrlSchemeActivity")
print(subprocess.run(["adb", "shell", cmd], capture_output=True, text=True).stdout)
PYEOF
sleep 8
adb shell am force-stop cc.lulaoshi.app || true
sleep 2
adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity || true
sleep 6
dump_last
tap_text "苹果" || true
sleep 2
adb shell input tap 1005 205 || true
sleep 2
dump_last
tap_text "TCP" || true
sleep 15
shot 04-main-nodes
dump_last
adb logcat -d > screenshots/logcat.txt 2>/dev/null || true


# 1c) DNS regression test (v0.3.1): run a real VLESS+WS Xray server on the
# runner host, connect the emulator to it, and verify DNS resolution works
# through the VPN (local DNS on by default -> DoH via proxy over TCP).
{
  echo "=== DNS check start ==="
  curl -sL -o /tmp/xray.zip https://github.com/XTLS/Xray-core/releases/latest/download/Xray-linux-64.zip &&   (cd /tmp && unzip -o -q xray.zip xray && chmod +x xray) && echo "xray downloaded"
  cat > /tmp/xray-server.json <<'JSON'
{"log":{"loglevel":"warning"},"inbounds":[{"port":18080,"listen":"0.0.0.0","protocol":"vless","settings":{"clients":[{"id":"11111111-2222-4333-8444-555555555555"}],"decryption":"none"},"streamSettings":{"network":"ws","wsSettings":{"path":"/ws"}}}],"outbounds":[{"protocol":"freedom","tag":"direct"}]}
JSON
  /tmp/xray run -c /tmp/xray-server.json > /tmp/xray-server.log 2>&1 &
  echo $! > /tmp/xray.pid
  sleep 3
  python3 - <<'PYEOF'
import shlex, subprocess, urllib.parse
link = ("vless://11111111-2222-4333-8444-555555555555@10.0.2.2:18080"
        "?encryption=none&security=none&type=ws&host=10.0.2.2&path=%2Fws#"
        + urllib.parse.quote("DNS测试节点"))
cmd = ("am start -a android.intent.action.SEND -t text/plain "
       "--es android.intent.extra.TEXT " + shlex.quote(link) +
       " -n cc.lulaoshi.app/com.v2ray.ang.ui.UrlSchemeActivity")
print(subprocess.run(["adb", "shell", cmd], capture_output=True, text=True).stdout)
PYEOF
  sleep 6
  adb shell am force-stop cc.lulaoshi.app || true
  sleep 2
  adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity || true
  sleep 6
  dump_last
  tap_text "DNS测试节点" || true
  sleep 2
  # Tap the connect switch (top card, right side)
  adb shell input tap 935 432 || true
  sleep 4
  dump_last
  tap_text "OK" || tap_text "确定" || tap_text "Allow" || tap_text "允许" || true
  sleep 10
  shot 08-dns-connected
  dump_last
  {
    echo "--- ping google.com ---"
    adb shell ping -c 2 -W 5 google.com || true
    echo "--- ping www.baidu.com ---"
    adb shell ping -c 2 -W 5 www.baidu.com || true
    echo "--- xray server log tail ---"
    tail -20 /tmp/xray-server.log || true
  } > screenshots/dns-check.txt 2>&1
  cat screenshots/dns-check.txt
  adb shell input tap 935 432 || true
  sleep 3
  kill "$(cat /tmp/xray.pid)" || true
  echo "=== DNS check end ==="
} || echo "DNS check block failed (see log)"


# 1d) v0.3.2 regression checks: clipboard prompt, TCPing scroll-to-top,
# duplicate subscription import must not create a second group.
{
  echo "=== v032 checks start ==="
  # --- clipboard: write a node link, reopen app, prompt must appear ---
  CLIP_LINK="vless://00000000-0000-4000-8000-000000000099@clip.example.invalid:443?encryption=none&security=tls&type=ws&host=clip.example.invalid&path=%2Fws#%E5%89%AA%E8%B4%B4%E6%9D%BF%E8%8A%82%E7%82%B9"
  # cmd clipboard is not implemented on this emulator image; build a tiny
  # helper activity that writes the clipboard from an intent extra.
  mkdir -p /tmp/cliphelper/src/com/example/clip /tmp/cliphelper/classes
  cat > /tmp/cliphelper/src/com/example/clip/Main.java <<'JAVA'
package com.example.clip;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
public class Main extends Activity {
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    String text = getIntent().getStringExtra("text");
    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
    cm.setPrimaryClip(ClipData.newPlainText("clip", text));
    finish();
  }
}
JAVA
  cat > /tmp/cliphelper/AndroidManifest.xml <<'XML'
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.clip">
  <application android:label="clip">
    <activity android:name=".Main" android:exported="true">
      <intent-filter><action android:name="android.intent.action.MAIN"/></intent-filter>
    </activity>
  </application>
</manifest>
XML
  BT=$(ls -d $ANDROID_HOME/build-tools/*/ | tail -1)
  AJAR=$(ls $ANDROID_HOME/platforms/*/android.jar | tail -1)
  javac -cp "$AJAR" -d /tmp/cliphelper/classes /tmp/cliphelper/src/com/example/clip/Main.java
  "$BT/d8" --lib "$AJAR" --output /tmp/cliphelper /tmp/cliphelper/classes/com/example/clip/Main.class
  "$BT/aapt2" link -o /tmp/cliphelper/clip-unsigned.apk -I "$AJAR" --manifest /tmp/cliphelper/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 35
  (cd /tmp/cliphelper && zip -q clip-unsigned.apk classes.dex)
  keytool -genkeypair -keystore /tmp/cliphelper/debug.keystore -storepass android -keypass android -alias debug -keyalg RSA -keysize 2048 -validity 365 -dname "CN=debug" >/dev/null 2>&1
  "$BT/zipalign" -f 4 /tmp/cliphelper/clip-unsigned.apk /tmp/cliphelper/clip-aligned.apk
  "$BT/apksigner" sign --ks /tmp/cliphelper/debug.keystore --ks-pass pass:android --key-pass pass:android --out /tmp/cliphelper/clip.apk /tmp/cliphelper/clip-aligned.apk
  adb install -r /tmp/cliphelper/clip.apk
  adb shell am start -n com.example.clip/.Main --es text "$CLIP_LINK"
  sleep 2
  adb shell am force-stop cc.lulaoshi.app || true
  sleep 2
  adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity || true
  sleep 6
  dump_last; tap_text "Wait" || true; sleep 1
  shot 09-clipboard-prompt
  dump_last
  grep -o "导入剪贴板内容" screenshots/last.xml > screenshots/v032-clipboard.txt || echo "PROMPT NOT FOUND" > screenshots/v032-clipboard.txt
  tap_text "取消" || true
  sleep 2

  # --- duplicate subscription: same URL twice + trailing-slash variant ---
  python3 - <<'PYEOF2'
import base64, urllib.parse
nodes=[]
for i,name in enumerate(["订阅节点甲","订阅节点乙","订阅节点丙"]):
    uuid=f"00000000-0000-4000-8000-00000000010{i+1}"
    nodes.append(f"vless://{uuid}@sub{i+1}.example.invalid:443?encryption=none&security=tls&type=ws&host=sub{i+1}.example.invalid&path=%2Fws#{urllib.parse.quote(name)}")
open('/tmp/sub-content.txt','w').write(base64.b64encode("\n".join(nodes).encode()).decode())
PYEOF2
  mkdir -p /tmp/subroot/sub
  cp /tmp/sub-content.txt /tmp/subroot/sub/testuuid
  (cd /tmp/subroot && python3 -m http.server 8765 >/tmp/sub-server.log 2>&1 & echo $! > /tmp/sub.pid)
  sleep 2
  for SUBURL in "http://10.0.2.2:8765/sub/testuuid" "http://10.0.2.2:8765/sub/testuuid" "http://10.0.2.2:8765/sub/testuuid/"; do
    adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "$SUBURL" -n cc.lulaoshi.app/com.v2ray.ang.ui.UrlSchemeActivity || true
    sleep 8
  done
  adb shell am force-stop cc.lulaoshi.app || true
  sleep 2
  adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity || true
  sleep 6
  dump_last; tap_text "Wait" || true; sleep 1
  shot 10-sub-groups
  dump_last
  cp screenshots/last.xml screenshots/v032-groups.xml || true
  grep -o "10.0.2.2" screenshots/last.xml | wc -l > screenshots/v032-group-count.txt || true
  kill "$(cat /tmp/sub.pid)" || true

  # --- TCPing scroll-to-top: many nodes, scroll to bottom, test, must return to top ---
  python3 - <<'PYEOF3'
import shlex, subprocess, urllib.parse
nodes=[]
for i in range(1,31):
    uuid=f"00000000-0000-4000-8000-{i:012d}"
    name=f"测速节点{i:02d}"
    nodes.append(f"vless://{uuid}@ping{i}.example.invalid:443?encryption=none&security=tls&type=ws&host=ping{i}.example.invalid&path=%2Fws#{urllib.parse.quote(name)}")
text="\n".join(nodes)
cmd=("am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "
     + shlex.quote(text) + " -n cc.lulaoshi.app/com.v2ray.ang.ui.UrlSchemeActivity")
print(subprocess.run(["adb","shell",cmd],capture_output=True,text=True).stdout)
PYEOF3
  sleep 8
  adb shell am force-stop cc.lulaoshi.app || true
  sleep 2
  adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity || true
  sleep 6
  for i in 1 2 3 4 5 6; do adb shell input swipe 540 1800 540 700 250; sleep 1; done
  shot 11-scrolled-bottom
  dump_last
  tap_text "TCP" || true
  sleep 25
  dump_last; tap_text "Wait" || true; sleep 1
  shot 12-after-tcping-top
  dump_last
  cp screenshots/last.xml screenshots/v032-after-tcping.xml || true
  echo "=== v032 checks end ==="
} || echo "v032 check block failed (see log)"

# 2) Bottom tabs: Settings, then back, then Subscriptions, then back
dump_last
adb shell input tap 900 2250
sleep 3
shot 05-settings
adb shell input keyevent 4
sleep 2
dump_last
adb shell input tap 540 2250
sleep 3
shot 06-subscriptions
adb shell input keyevent 4
sleep 2

# 3) Navigation drawer: tap the hamburger.
dump_last
tap_text "打开导航菜单" || tap_text "菜单" || adb shell input tap 75 213
sleep 2
dump_last
shot 02-drawer
dump_last

# 4) About page via the drawer entry
if tap_text "关于"; then
  sleep 3
  shot 03-about
else
  echo "About entry not found in drawer; see 02-drawer.png/xml"
fi

# Launcher label check + home screen
adb shell dumpsys package cc.lulaoshi.app | grep -iE "versionName|versionCode" | head -3 > screenshots/package-info.txt || true
adb shell input keyevent 3
sleep 2
adb shell input swipe 540 1800 540 700 300
sleep 2
shot 07-launcher
pkill -f 'http.server 8765' || true
ls -l screenshots/
