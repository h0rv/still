#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
bash scripts/emulator.sh --boot-only
export ANDROID_SERIAL=emulator-5580
package=co.horv.still.visual
out=build/screenshots
./gradlew -PscreenTour :app:assembleVisual :app:assembleVisualAndroidTest
adb install -r -t app/build/outputs/apk/visual/app-visual.apk
cleanup() {
  adb uninstall "$package.test" >/dev/null || true
  adb uninstall "$package" >/dev/null || true
}
trap cleanup EXIT
adb install -r -t app/build/outputs/apk/androidTest/visual/app-visual-androidTest.apk
adb shell -T run-as "$package" tee lake.jpg < site/lake.jpg >/dev/null
adb exec-out run-as "$package" cat lake.jpg | cmp - site/lake.jpg
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
mkdir -p "$out"
adb shell am instrument -w -e live "${LIVE_SOURCES:-false}" -e class co.horv.still.ScreenTour "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/test.log"
grep -q 'OK (1 test)' "$out/test.log" || exit 1
cat > "$out/index.html" <<'HTML'
<!doctype html><html lang="en"><meta charset="utf-8"><title>Still · Android screens</title>
<style>body{background:#e1e2dc;color:#19281d;font:16px system-ui;margin:3vw}main{display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:32px}figure{margin:0}img{display:block;width:100%;border-radius:20px}figcaption{padding:12px 0;text-transform:capitalize}</style>
<main>
HTML
while read -r file; do
  [[ "$file" =~ ^[0-9]+-[a-z-]+\.png$ ]] || exit 1
  adb exec-out run-as "$package" cat "files/screens/$file" > "$out/$file"
  title=${file%.png}
  printf '<figure><a href="%s"><img src="%s" alt="%s"></a><figcaption>%s</figcaption></figure>\n' "$file" "$file" "$title" "${title//-/ }" >> "$out/index.html"
done < <(adb shell run-as "$package" ls files/screens | tr -d '\r' | sort)
grep -q '13-import.png' "$out/index.html" || { echo 'Missing screenshot output' >&2; exit 1; }
echo '</main></html>' >> "$out/index.html"
echo "$PWD/$out/index.html"
if [[ ${OPEN:-1} != 0 ]]; then open "$out/index.html"; fi
