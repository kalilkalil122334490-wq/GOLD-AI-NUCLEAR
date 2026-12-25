#!/usr/bin/env bash
set -euo pipefail
DIAG=".ci-diagnostics"
mkdir -p "$DIAG"
APK="android/app/build/outputs/apk/debug/app-debug.apk"
echo "STAGE_1=WAIT_FOR_DEVICE"
adb wait-for-device
for i in $(seq 1 60); do
  STATE="$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
  [ "$STATE" = "1" ] && break
  sleep 2
done
[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ] || { echo "EMULATOR_BOOT=FAIL"; exit 1; }
echo "EMULATOR_BOOT=PASS"
echo "STAGE_2=INSTALL_AND_LAUNCH"
adb install -r "$APK" | tee "$DIAG/install.txt"
adb logcat -c
adb shell am force-stop com.goldainuclear.app || true
adb shell monkey -p com.goldainuclear.app 1 | tee "$DIAG/launch.txt"
for i in $(seq 1 30); do
  adb shell pidof com.goldainuclear.app >/dev/null 2>&1 && break
  sleep 2
done
adb shell pidof com.goldainuclear.app > "$DIAG/app-pid.txt" || { echo "APP_LAUNCH=FAIL"; exit 1; }
echo "APP_LAUNCH=PASS"
echo "STAGE_3=WAIT_FOR_SIGNALR_AND_LIVE_TICK"
for i in $(seq 1 45); do
  adb logcat -d -v time > "$DIAG/logcat.txt"
  if grep -q "SignalR connected; XAUUSD subscription accepted" "$DIAG/logcat.txt" && grep -q "First validated XAUUSD tick received" "$DIAG/logcat.txt"; then break; fi
  sleep 2
done
adb logcat -d -v time > "$DIAG/logcat.txt"
if grep -E "FATAL EXCEPTION|Process: com.goldainuclear.app" "$DIAG/logcat.txt"; then echo "APP_CRASH=FAIL"; exit 1; fi
grep -F "SignalR connected; XAUUSD subscription accepted" "$DIAG/logcat.txt" || { echo "SIGNALR_SUBSCRIPTION=FAIL"; exit 1; }
echo "SIGNALR_SUBSCRIPTION=PASS"
grep -F "First validated XAUUSD tick received" "$DIAG/logcat.txt" || { echo "LIVE_TICK=FAIL"; exit 1; }
echo "LIVE_TICK=PASS"
echo "ALL_EMULATOR_CHECKS=PASS"
