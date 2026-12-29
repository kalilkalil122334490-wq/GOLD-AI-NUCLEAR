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
echo "STAGE_3=WAIT_FOR_VALIDATED_PRICE"
REST_SEEN=0
for i in $(seq 1 60); do
  adb logcat -d -v time > "$DIAG/logcat.txt"
  if grep -q "SignalR connected; XAUUSD subscription accepted" "$DIAG/logcat.txt" && grep -q "First validated XAUUSD tick received" "$DIAG/logcat.txt"; then break; fi
  if grep -q "REST quote validated; XAUUSD" "$DIAG/logcat.txt"; then REST_SEEN=1; fi
  # Do not stop at the first REST quote: give SignalR time to finish its
  # connection/subscription retry so the smoke test can distinguish both paths.
  if [ "$REST_SEEN" = "1" ] && [ "$i" -ge 45 ]; then break; fi
  sleep 2
done
adb logcat -d -v time > "$DIAG/logcat.txt"
if grep -E "FATAL EXCEPTION|Process: com.goldainuclear.app" "$DIAG/logcat.txt"; then echo "APP_CRASH=FAIL"; exit 1; fi
if grep -q "SignalR connected; XAUUSD subscription accepted" "$DIAG/logcat.txt" && grep -q "First validated XAUUSD tick received" "$DIAG/logcat.txt"; then
  echo "SIGNALR_SUBSCRIPTION=PASS"
  echo "LIVE_TICK=PASS"
elif grep -q "REST quote validated; XAUUSD" "$DIAG/logcat.txt"; then
  echo "SIGNALR_SUBSCRIPTION=UNAVAILABLE"
  echo "REST_QUOTE=PASS"
  echo "PRICE_MODE=30_SECOND_REST_POLLING"
else
  echo "VALIDATED_PRICE=FAIL"
  grep -E "GoldLiveFeed|XausSpotFeed" "$DIAG/logcat.txt" | tail -n 80 || true
  exit 1
fi
echo "SIGNALR_DIAGNOSTICS_BEGIN"
grep -E "GoldLiveFeed|XausSpotFeed" "$DIAG/logcat.txt" | tail -n 120 || true
echo "SIGNALR_DIAGNOSTICS_END"
echo "ALL_EMULATOR_CHECKS=PASS"
