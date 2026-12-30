#!/usr/bin/env bash
# v0.3.3 emulator verification (MODE=full|update|force):
#  full   fresh install -> auto 1G trial welcome -> nodes -> connect ->
#         claim-50G button in Settings/About + deep-link intent check
#  update server app-version.json temporarily points at a newer version:
#         startup update prompt with Later
#  force  server minVersionCode temporarily above this build:
#         non-dismissible forced-update prompt
# A fixed CI android_id is set before first launch so every run reuses the
# same device-trial registration instead of consuming a new 1G grant.
set -x
MODE="${MODE:-full}"
mkdir -p screenshots
echo "MODE=$MODE" > screenshots/mode.txt

APK=$(ls apk/*.apk | head -1)
echo "APK: $APK"
adb install -r "$APK" || exit 1
adb shell dumpsys package cc.lulaoshi.app | grep -iE "versionName|versionCode" | head -3 > screenshots/package-info.txt || true
cat screenshots/package-info.txt
if ! grep -q "0.3.7" screenshots/package-info.txt; then
  echo "APK is not v0.3.7, skipping v033 checks" | tee screenshots/skipped.txt
  exit 0
fi

shot() {
  adb exec-out screencap -p > "screenshots/$1.png"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "screenshots/$1.xml" >/dev/null 2>&1 || true
  ls -l "screenshots/$1.png"
}
dump_last() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml screenshots/last.xml >/dev/null 2>&1
}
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
has_text() { grep -q "$1" screenshots/last.xml; }
dismiss_anr() {
  dump_last
  if has_text "isn't responding"; then tap_text "Wait" || true; sleep 2; dump_last; fi
}

# True fresh install: the cached AVD keeps app data between runs.
adb shell pm clear cc.lulaoshi.app | tee screenshots/pm-clear.txt || true
adb shell run-as cc.lulaoshi.app ls files/ > screenshots/after-clear-files.txt 2>&1 || true
cat screenshots/pm-clear.txt screenshots/after-clear-files.txt
# Fixed CI device identity (see header) + notification permission.
adb shell settings put secure android_id 1a2b3c4d5e6f7081 || true
adb shell pm grant cc.lulaoshi.app android.permission.POST_NOTIFICATIONS || true
adb logcat -c || true
adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity
# Trial register + subscription fetch can take a while (multi-domain
# failover timeouts); poll for the welcome dialog / nodes up to ~90s.
for i in $(seq 1 18); do
  sleep 5
  dump_last
  if has_text "已送你 1G" || has_text "请更新 LusVPN" || has_text "稍后"; then
    echo "prompt after $((i*5))s" | tee screenshots/wait-prompt.txt
    break
  fi
  if has_text "ms"; then
    echo "nodes after $((i*5))s" | tee screenshots/wait-prompt.txt
    break
  fi
done
dismiss_anr

if [ "$MODE" = "force" ]; then
  shot 01-force-update
  dump_last
  has_text "请更新 LusVPN" && echo "FORCE DIALOG SHOWN" > screenshots/v033-force.txt \
    || echo "FORCE DIALOG NOT FOUND" > screenshots/v033-force.txt
  # Back must not dismiss it.
  adb shell input keyevent 4; sleep 2
  dump_last; tap_text "Wait" || true; sleep 1
  shot 02-force-after-back
  dump_last
  has_text "请更新 LusVPN" && echo "FORCE DIALOG SURVIVES BACK" >> screenshots/v033-force.txt \
    || echo "FORCE DIALOG GONE AFTER BACK" >> screenshots/v033-force.txt
  has_text "稍后" && echo "LATER BUTTON PRESENT (BAD)" >> screenshots/v033-force.txt \
    || echo "NO LATER BUTTON (GOOD)" >> screenshots/v033-force.txt
elif [ "$MODE" = "update" ]; then
  shot 01-welcome-or-update
  dump_last
  if has_text "已送你 1G"; then
    echo "WELCOME SHOWN" > screenshots/v033-update.txt
    tap_text "知道了" || true; sleep 3; dump_last
  fi
  shot 02-update-prompt
  dump_last
  has_text "稍后" && echo "UPDATE PROMPT WITH LATER SHOWN" >> screenshots/v033-update.txt \
    || echo "UPDATE PROMPT NOT FOUND" >> screenshots/v033-update.txt
  tap_text "稍后" || true; sleep 2
  shot 03-after-later
else
  # ---- full ----
  dismiss_anr
  shot 01-trial-welcome
  dump_last
  has_text "已送你 1G" && echo "WELCOME SHOWN" > screenshots/v033-trial.txt \
    || echo "WELCOME NOT FOUND" > screenshots/v033-trial.txt
  dismiss_anr
  tap_text "知道了" || true
  sleep 4
  dismiss_anr
  shot 02-nodes
  dump_last
  cp screenshots/last.xml screenshots/v033-nodes.xml || true

  # Connect: select first node row (its ms label), then connect switch.
  dump_last
  tap_text "ms" || adb shell input tap 400 760 || true
  sleep 2
  adb shell input tap 935 432 || true
  sleep 4
  dump_last
  tap_text "OK" || tap_text "确定" || tap_text "Allow" || tap_text "允许" || true
  sleep 12
  shot 03-connected
  dump_last
  has_text "已连接" && echo "CONNECTED" >> screenshots/v033-trial.txt \
    || echo "NOT CONNECTED (see 03-connected)" >> screenshots/v033-trial.txt
  {
    echo "--- ping google.com ---"
    adb shell ping -c 2 -W 5 google.com || true
    echo "--- ping www.baidu.com ---"
    adb shell ping -c 2 -W 5 www.baidu.com || true
  } > screenshots/v033-ping.txt 2>&1
  cat screenshots/v033-ping.txt
  # Disconnect again.
  adb shell input tap 935 432 || true
  sleep 3

  # Settings tab: claim-50G button at top.
  dismiss_anr
  adb shell input tap 900 2250
  sleep 3
  shot 04-settings-claim50g
  dump_last
  has_text "领 50G" && echo "CLAIM BUTTON IN SETTINGS" >> screenshots/v033-trial.txt \
    || echo "CLAIM BUTTON MISSING IN SETTINGS" >> screenshots/v033-trial.txt

  # Tap it: verify the deep-link intent leaves the app (browser/Telegram),
  # without keeping a screenshot of the coded URL.
  tap_text "领 50G" || true
  sleep 6
  adb shell dumpsys activity activities 2>/dev/null \
    | grep -iE "topResumedActivity|ResumedActivity" | head -3 \
    > screenshots/v033-claim-intent.txt || true
  adb logcat -d 2>/dev/null | grep -iE "START.*claim50g|claim50g" | tail -5 \
    | sed -E 's/claim50g_[a-f0-9]+/claim50g_REDACTED/g' \
    >> screenshots/v033-claim-intent.txt || true
  cat screenshots/v033-claim-intent.txt
  adb shell input keyevent 4; sleep 2
  adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity || true
  sleep 4

  # About page via drawer: claim button there too.
  dismiss_anr
  tap_text "打开导航菜单" || tap_text "菜单" || adb shell input tap 75 213
  sleep 2
  dump_last
  if tap_text "关于"; then
    sleep 3
    shot 05-about-claim50g
    dump_last
    has_text "领 50G" && echo "CLAIM BUTTON IN ABOUT" >> screenshots/v033-trial.txt \
      || echo "CLAIM BUTTON MISSING IN ABOUT" >> screenshots/v033-trial.txt
  fi
fi

# Stored claim URL evidence (redacted) + trial log lines (redacted).
adb exec-out run-as cc.lulaoshi.app sh -c 'cat files/mmkv/* 2>/dev/null' 2>/dev/null \
  | grep -aoE 'https://t\.me/Lusvpnbot_bot\?start=claim50g(_[a-f0-9]+)?' | head -1 \
  | sed -E 's/claim50g_[a-f0-9]+/claim50g_<device-code-redacted>/' \
  > screenshots/v033-stored-claim-url.txt || true
cat screenshots/v033-stored-claim-url.txt || true
# MMKV diagnostics (redacted): subscription host/remarks + trial flags.
adb exec-out run-as cc.lulaoshi.app sh -c 'cat files/mmkv/* 2>/dev/null' 2>/dev/null \
  | grep -aoE 'https://[a-z0-9.-]+/sub/REDACTED|pref_device_trial_imported|pref_claim50g_url|露老师订阅' \
  | sort | uniq -c > screenshots/v033-mmkv-diag.txt || true
adb exec-out run-as cc.lulaoshi.app sh -c 'cat files/mmkv/* 2>/dev/null' 2>/dev/null \
  | sed -E 's#/sub/[A-Za-z0-9-]+#/sub/REDACTED#g; s/claim50g_[a-f0-9]+/claim50g_REDACTED/g' \
  | grep -aoE 'https://[a-z0-9.-]+/sub/REDACTED' | sort | uniq -c \
  >> screenshots/v033-mmkv-diag.txt || true
cat screenshots/v033-mmkv-diag.txt || true
adb logcat -d 2>/dev/null | grep -E "LulaoshiTrial|LulaoshiUpdate" | tail -20 \
  > screenshots/v033-log-lines.txt || true
cat screenshots/v033-log-lines.txt || true
# Full logcat + ui dumps, subscription URLs / device codes redacted
# (screenshots branch is public).
adb logcat -d 2>/dev/null \
  | sed -E 's#/sub/[A-Za-z0-9-]+#/sub/REDACTED#g; s/claim50g_[a-f0-9]+/claim50g_REDACTED/g' \
  > screenshots/logcat.txt || true
for f in screenshots/*.xml; do
  sed -i -E 's#/sub/[A-Za-z0-9-]+#/sub/REDACTED#g; s/claim50g_[a-f0-9]+/claim50g_REDACTED/g' "$f" || true
done
ls -l screenshots/
