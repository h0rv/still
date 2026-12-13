#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
tools="$ANDROID_HOME/cmdline-tools/latest/bin"
if [[ ! -x "$tools/sdkmanager" || ! -f "$ANDROID_HOME/platforms/android-36/android.jar" || ! -x "$ANDROID_HOME/platform-tools/adb" || ! -x "$ANDROID_HOME/build-tools/36.0.0/aapt" ]]; then
  bash setup.sh
fi
case $(uname -m) in
  arm64) abi=arm64-v8a ;;
  x86_64) abi=x86_64 ;;
  *) echo 'Unsupported Mac architecture' >&2; exit 1 ;;
esac
image="system-images;android-36;default;$abi"
emulator="$ANDROID_HOME/emulator/emulator"
if [[ ! -x "$emulator" || ! -f "$ANDROID_HOME/system-images/android-36/default/$abi/system.img" ]]; then
  "$tools/sdkmanager" --sdk_root="$ANDROID_HOME" emulator "$image"
fi
if ! grep -Fxq Still <<< "$("$emulator" -list-avds)"; then
  "$tools/avdmanager" create avd --name Still --package "$image" --device pixel_6 <<<no
fi
# Never install on an attached phone or an unrelated virtual device.
serial='emulator-5580'
adb start-server
avd_name() { adb -s "$serial" emu avd name 2>/dev/null | head -1 | tr -d '\r'; }
if ! grep -q "^${serial}[[:space:]]" <<< "$(adb devices)"; then
  log="${TMPDIR:-/tmp}/still-emulator.log"
  nohup "$emulator" -avd Still -port 5580 -no-boot-anim </dev/null >"$log" 2>&1 &
  pid=$!
  echo "Starting Still. Emulator log: $log"
fi
for ((i=0;i<180;i++)); do
  if [[ -n ${pid:-} ]] && ! kill -0 "$pid" 2>/dev/null; then
    tail -30 "$log" >&2; exit 1
  fi
  if [[ $(adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true) == 1 ]]; then
    [[ $(avd_name) == Still ]] || { echo 'Emulator port 5580 is occupied.' >&2; exit 1; }
    if [[ ${1:-} == --boot-only ]]; then exit 0; fi
    ./gradlew assembleDebug
    adb -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk
    adb -s "$serial" shell input keyevent KEYCODE_WAKEUP
    adb -s "$serial" shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n co.horv.still/.MainActivity
    # adb focuses the Android activity, not the existing macOS window.
    window_pid=$(pgrep -f 'qemu-system-.* -avd Still -port 5580( |$)' | head -1 || true)
    if [[ -n "$window_pid" ]] && osascript -l JavaScript -e "
      ObjC.import('AppKit');
      const app = \$.NSRunningApplication.runningApplicationWithProcessIdentifier($window_pid);
      app.unhide;
      if (!app.activateWithOptions(3)) throw Error('Cannot activate emulator');
    "; then
      echo 'Still is open in the Android emulator.'
    else
      echo 'Select the Android emulator in the Dock to view Still.'
    fi
    exit 0
  fi
  sleep 1
done
echo 'Emulator did not finish booting within three minutes.' >&2
exit 1
