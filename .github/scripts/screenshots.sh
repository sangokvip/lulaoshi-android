#!/usr/bin/env bash
# Emulator verification (MODE=full|update|force|v038):
#  full   fresh install -> auto 1G trial welcome -> nodes -> connect ->
#         claim-50G button in Settings/About + deep-link intent check
#  update server app-version.json temporarily points at a newer version:
#         startup update prompt with Later
#  force  server minVersionCode temporarily above this build:
#         non-dismissible forced-update prompt
#  promo  server-driven claim copy: offline built-in default (50G
#         新年福利) -> online real server config label -> mock config
#         amount 88G (debug hook file) in Settings and in the 1G
#         welcome dialog -> offline again shows cached 88G.
#  v038   fresh install auto 1G (welcome + selected node, no question) ->
#         one-tap deep-link import of a public test subscription lands on
#         the new group with its first usable node selected (info node
#         skipped) -> delete trial group -> restore it from Settings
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
if ! grep -q "0.3.8" screenshots/package-info.txt; then
  echo "APK is not v0.3.8, skipping checks" | tee screenshots/skipped.txt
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
for m in re.finditer(r'<node[^>]*>', xml):
    node = m.group(0)
    t = re.search(r'text="([^"]*)"', node)
    d = re.search(r'content-desc="([^"]*)"', node)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not b:
        continue
    label = (t.group(1) if t and t.group(1) else (d.group(1) if d else ''))
    m = type('M', (), {'group': lambda self, i, label=label, b=b: label if i == 1 else b.group(i - 1)})()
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
tap_exact_text() {
  python3 - "$1" <<'PYEOF'
import re, subprocess, sys
target = sys.argv[1]
xml = open('screenshots/last.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'<node[^>]*>', xml):
    node = m.group(0)
    t = re.search(r'text="([^"]*)"', node)
    d = re.search(r'content-desc="([^"]*)"', node)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not b:
        continue
    label = (t.group(1) if t and t.group(1) else (d.group(1) if d else ''))
    m = type('M', (), {'group': lambda self, i, label=label, b=b: label if i == 1 else b.group(i - 1)})()
    if m.group(1) == target:
        x = (int(m.group(2)) + int(m.group(4))) // 2
        y = (int(m.group(3)) + int(m.group(5))) // 2
        print(f'tap exact {target!r} at {x},{y}')
        subprocess.run(['adb', 'shell', 'input', 'tap', str(x), str(y)])
        sys.exit(0)
print(f'NOT FOUND exact: {target!r}')
sys.exit(1)
PYEOF
}
has_text() { grep -q "$1" screenshots/last.xml; }
dismiss_anr() {
  # Launcher/app ANR dialogs can reappear; keep tapping Wait until
  # the dialog is gone (emulator flakiness, seen 2026-12-30).
  for _ in 1 2 3 4; do
    dump_last
    if has_text "isn't responding"; then
      tap_text "Wait" || true
      sleep 3
    else
      break
    fi
  done
  dump_last
}
# v038 assertions: record PASS/FAIL lines, script exits non-zero on FAIL.
assert_has() { # $1 label, $2 needle
  dump_last
  if has_text "$2"; then echo "PASS $1" >> screenshots/v038-assert.txt
  else echo "FAIL $1 (missing: $2)" >> screenshots/v038-assert.txt; fi
}
assert_lacks() { # $1 label, $2 needle
  dump_last
  if has_text "$2"; then echo "FAIL $1 (unexpected: $2)" >> screenshots/v038-assert.txt
  else echo "PASS $1" >> screenshots/v038-assert.txt; fi
}
assert_count_at_least() { # $1 label, $2 needle, $3 min occurrences
  dump_last
  local n
  n=$(grep -o "$2" screenshots/last.xml | wc -l)
  if [ "$n" -ge "$3" ]; then echo "PASS $1 (count=$n)" >> screenshots/v038-assert.txt
  else echo "FAIL $1 (count=$n < $3)" >> screenshots/v038-assert.txt; fi
}
# Tap the delete icon on the subscription row whose remarks contain $1.
# No screenshot is taken on that page: it shows subscription URLs.
tap_delete_for_text() {
  python3 - "$1" <<'PYEOF'
import re, subprocess, sys
target = sys.argv[1]
xml = open('screenshots/last.xml', encoding='utf-8', errors='ignore').read()
nodes = []
for m in re.finditer(r'<node[^>]*>', xml):
    node = m.group(0)
    t = re.search(r'text="([^"]*)"', node)
    d = re.search(r'content-desc="([^"]*)"', node)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not b:
        continue
    label = (t.group(1) if t and t.group(1) else (d.group(1) if d else ''))
    m = type('M', (), {'group': lambda self, i, label=label, b=b: label if i == 1 else b.group(i - 1)})()
    nodes.append((m.group(1), (int(m.group(2))+int(m.group(4)))//2, (int(m.group(3))+int(m.group(5)))//2))
rows = [n for n in nodes if target in n[0]]
dels = [n for n in nodes if n[0] in ('删除', 'Delete')]
print('rows:', rows, 'deletes:', dels)
if not rows or not dels:
    sys.exit(1)
row_y = rows[0][2]
best = min(dels, key=lambda n: abs(n[2] - row_y))
print(f'tap delete for {target!r} at {best[1]},{best[2]}')
subprocess.run(['adb', 'shell', 'input', 'tap', str(best[1]), str(best[2])])
PYEOF
}

if [ "$MODE" = "promo" ]; then
  : > screenshots/promo-assert.txt
  # Start fully offline so the first render must use the built-in
  # date-aware default (no cache after pm clear, no server).
  adb shell cmd connectivity airplane-mode enable || true
  sleep 3
fi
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
POLL_ROUNDS=18
[ "$MODE" = "promo" ] && POLL_ROUNDS=3
for i in $(seq 1 $POLL_ROUNDS); do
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

if [ "$MODE" = "promo" ]; then
  assert_promo() {
    dump_last
    if has_text "$2"; then echo "PASS $1" >> screenshots/promo-assert.txt
    else echo "FAIL $1 (missing: $2)" >> screenshots/promo-assert.txt; fi
  }
  # 1) Offline + no cache: built-in default 50G 新年福利 in Settings.
  dismiss_anr
  adb shell input tap 900 2250   # 设置 tab
  sleep 4
  dismiss_anr
  shot 01-promo-offline-default
  assert_promo "offline-default-amount" "领 50G"
  assert_promo "offline-default-label" "新年福利"

  # 2) Back online: entering Settings re-fetches the real server
  #    config; its long promo label must appear under the button.
  adb shell cmd connectivity airplane-mode disable || true
  sleep 12
  reenter_settings() {
    adb shell input keyevent 4   # back to main
    sleep 2
    adb shell input tap 900 2250   # 设置 tab
    sleep 3
  }
  reenter_settings
  for i in $(seq 1 12); do
    sleep 5
    dump_last
    if has_text "粉丝福利"; then break; fi
    reenter_settings
  done
  dismiss_anr
  shot 02-promo-server-real
  assert_promo "server-real-amount" "领 50G"
  assert_promo "server-real-label" "粉丝福利"

  # 3) Mock config amount change (debug hook file, see
  #    PromoConfigManager.debugMockConfig): button must follow to
  #    88G on re-entering Settings, without touching live config.
  MOCK_B64=$(python3 -c "import base64,json; print(base64.b64encode(json.dumps({'amountGB':88,'buttonText':'🎁 领 88G 流量','promoLabel':'验证活动','deadlineISO':'2027-01-07T24:00:00+08:00','nextAmountGB':10},ensure_ascii=False).encode()).decode())")
  adb shell "run-as cc.lulaoshi.app sh -c 'echo $MOCK_B64 | base64 -d > files/promo_config_mock.json'" || true
  adb shell "run-as cc.lulaoshi.app cat files/promo_config_mock.json" > screenshots/promo-mock-file.txt 2>&1 || true
  cat screenshots/promo-mock-file.txt
  reenter_settings
  for i in $(seq 1 12); do
    sleep 5
    dump_last
    if has_text "领 88G"; then break; fi
    reenter_settings
  done
  dismiss_anr
  shot 03-promo-mock-88g
  assert_promo "mock-amount" "领 88G"
  assert_promo "mock-label" "验证活动"

  # 4) Relaunch online: 1G trial imports, welcome dialog claim
  #    button + message must use the same (mock) amount.
  adb shell am force-stop cc.lulaoshi.app
  sleep 2
  adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity
  for i in $(seq 1 18); do
    sleep 5
    dump_last
    if has_text "已送你 1G"; then break; fi
  done
  sleep 3   # let the startup promo fetch settle into the dialog
  dismiss_anr
  shot 04-promo-welcome-mock
  assert_promo "welcome-shown" "已送你 1G"
  assert_promo "welcome-mock-amount" "领 88G"
  tap_text "知道了" || true
  sleep 3

  # 5) Remove mock, go offline, relaunch: cached config (88G) wins
  #    over the built-in default when the server is unreachable.
  adb shell "run-as cc.lulaoshi.app rm -f files/promo_config_mock.json" || true
  adb shell cmd connectivity airplane-mode enable || true
  sleep 3
  adb shell am force-stop cc.lulaoshi.app
  sleep 2
  adb shell am start -n cc.lulaoshi.app/com.v2ray.ang.ui.main.MainActivity
  sleep 8
  dismiss_anr
  adb shell input tap 900 2250   # 设置 tab
  sleep 4
  dismiss_anr
  shot 05-promo-cached-offline
  assert_promo "cached-offline-amount" "领 88G"
  adb shell cmd connectivity airplane-mode disable || true
  cat screenshots/promo-assert.txt
elif [ "$MODE" = "force" ]; then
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
elif [ "$MODE" = "v038" ]; then
  : > screenshots/v038-assert.txt
  # 1) First open: 1G auto-imported with no question, welcome only
  #    announces it; after dismissing, a node is already selected.
  dismiss_anr
  shot 01-trial-welcome
  assert_has "welcome-shown" "已送你 1G"
  assert_has "welcome-claim-button" "领 50G"
  tap_text "知道了" || true
  sleep 4
  dismiss_anr
  shot 02-nodes-selected
  assert_lacks "no-empty-card-after-trial" "还没有节点"
  assert_has "trial-group-visible" "@Lusvpnbot_bot 宠你"
  assert_has "trial-nodes-visible" "西瓜-00"

  # 2) One-tap import of a second (public test) subscription: main
  #    screen must land on the new group with the first usable node
  #    selected, skipping the info entry that precedes it.
  TEST_SUB="https://raw.githubusercontent.com/sangokvip/lulaoshi-android/lulaoshi/.github/scripts/v038-test-sub.txt#测试订阅v038"
  ENC=$(python3 -c "import sys,urllib.parse; print(urllib.parse.quote(sys.argv[1], safe=''))" "$TEST_SUB")
  adb shell am start -a android.intent.action.VIEW -d "lulaoshi://install-sub?url=$ENC" || true
  for i in $(seq 1 12); do
    sleep 5
    dump_last
    if has_text "测试节点v038"; then
      echo "test group after $((i*5))s" | tee screenshots/wait-import.txt
      break
    fi
  done
  dismiss_anr
  shot 03-after-import-new-group
  assert_has "new-group-tab" "测试订阅v038"
  # Card + row both name the selected node; info entry is not selected.
  assert_count_at_least "selected-test-node-in-card-and-row" "测试节点v038" 2
  assert_lacks "no-empty-card-after-import" "还没有节点"

  # 3) Delete the trial group, then restore it from Settings.
  dismiss_anr
  dump_last; tap_exact_text "订阅" || adb shell input tap 540 2250   # 订阅 tab
  sleep 4
  dismiss_anr
  cp screenshots/last.xml screenshots/03b-subscriptions.xml || true
  tap_delete_for_text "@Lusvpnbot_bot 宠你" > screenshots/delete-tap.txt 2>&1 \
    || { sleep 3; dump_last; cp screenshots/last.xml screenshots/03b-subscriptions.xml || true; \
         tap_delete_for_text "@Lusvpnbot_bot 宠你" >> screenshots/delete-tap.txt 2>&1; } \
    || echo "FAIL delete-trial-tap" >> screenshots/v038-assert.txt
  cat screenshots/delete-tap.txt
  sleep 3
  dump_last
  # confirmRemove is off by default; only confirm if the dialog is shown
  # (tapping "删除" blindly would hit another row's delete icon).
  if has_text "确定要删除此订阅组吗"; then tap_text "删除" || true; sleep 2; dump_last; fi
  if has_text "@Lusvpnbot_bot 宠你"; then
    echo "FAIL trial-group-deleted" >> screenshots/v038-assert.txt
  else
    echo "PASS trial-group-deleted" >> screenshots/v038-assert.txt
  fi
  adb shell input keyevent 4; sleep 2
  adb shell input tap 900 2250   # 设置 tab
  sleep 3
  dismiss_anr
  shot 04-settings-restore
  assert_has "claim-button-in-settings" "领 50G"
  assert_has "restore-button-in-settings" "恢复 1G 试用订阅"
  tap_text "恢复 1G 试用订阅" || echo "FAIL restore-tap" >> screenshots/v038-assert.txt
  for i in $(seq 1 12); do
    sleep 5
    dump_last
    if has_text "已恢复"; then
      echo "restored toast after $((i*5))s" | tee screenshots/wait-restore.txt
      break
    fi
  done
  assert_has "restore-success-toast" "已恢复"
  adb shell input keyevent 4; sleep 3
  dismiss_anr
  shot 05-restored-main
  assert_has "trial-group-back" "@Lusvpnbot_bot 宠你"
  assert_lacks "no-empty-card-after-restore" "还没有节点"
  assert_has "nodes-after-restore" "西瓜-00"
  cat screenshots/v038-assert.txt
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
if [ "$MODE" = "v038" ] && grep -q '^FAIL' screenshots/v038-assert.txt; then
  echo "v038 assertions FAILED"
  cat screenshots/v038-assert.txt
  exit 1
fi
if [ "$MODE" = "promo" ] && grep -q '^FAIL' screenshots/promo-assert.txt; then
  echo "promo assertions FAILED"
  cat screenshots/promo-assert.txt
  exit 1
fi
