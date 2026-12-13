#!/bin/bash
# Build both distribution channels locally. No private keys go to GitHub.
set -euo pipefail
cd "$(dirname "$0")/.."
keys="$HOME/.local/share/still/signing"
pass="$HOME/.config/still/signing"
tools="$ANDROID_HOME/build-tools/36.0.0"
export PATH="$tools:$PATH"
for alias in still repo; do
  test -r "$keys/$alias.p12" && test -r "$pass/$alias.pass" || { echo "Missing $alias signing credentials" >&2; exit 1; }
done
./gradlew testDebugUnitTest lintDebug assembleRelease
mkdir -p build/releases
out=$(mktemp -d "$PWD/build/releases/XXXXXXXX")
apk="$out/Still.apk"
apksigner sign --ks "$keys/still.p12" --ks-key-alias still --ks-pass "file:$pass/still.pass" \
  --out "$apk" app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose --print-certs "$apk" | tee "$out/certificate.txt"
grep -iq 'd3e1d3aa07ecec88a185fa5b1ca21fe0130027b7cad93c4faa0a638dd488f17e' "$out/certificate.txt"
badging=$(aapt dump badging "$apk")
version=$(sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p" <<< "$badging")
code=$(sed -n "s/^package: .*versionCode='\([0-9]*\)'.*/\1/p" <<< "$badging")
[[ -n $version && -n $code ]]
repo_cert=$(keytool -exportcert -alias repo -keystore "$keys/repo.p12" -storepass:file "$pass/repo.pass" | shasum -a 256 | cut -d' ' -f1)
grep -iq "$repo_cert" site/index.html || { echo 'Repository fingerprint mismatch' >&2; exit 1; }
cp -R distribution/metadata "$out/"
cp app/src/main/res/drawable-xxxhdpi/still.png "$out/icon.png"
mkdir -p "$out/metadata/co.horv.still/en-US"
cp "$out/icon.png" "$out/metadata/co.horv.still/en-US/icon.png"
cd "$out"
shasum -a 256 Still.apk > Still.apk.sha256
mkdir repo
cp Still.apk "repo/co.horv.still_$code.apk"
cat > config.yml <<YAML
repo_url: https://horv.co/still/fdroid/repo
repo_name: Still
repo_icon: icon.png
repo_description: Official Still releases from h0rv.
repo_keyalias: repo
keystore: '$keys/repo.p12'
keystorepass: {env: STILL_REPO_PASS}
keypass: {env: STILL_REPO_PASS}
sdk_path: '$ANDROID_HOME'
build_tools: '36.0.0'
apksigner: '$tools/apksigner'
YAML
chmod 600 config.yml
STILL_REPO_PASS=$(<"$pass/repo.pass") uvx --python 3.12 --from fdroidserver==2.4.6 fdroid update --clean
for jar in repo/entry.jar repo/index-v1.jar; do
  jarsigner -verify "$jar" >/dev/null
  grep -iq "$repo_cert" <<< "$(keytool -printcert -jarfile "$jar" | tr -d ':')"
done
jq -e --arg sha "$(cut -d' ' -f1 Still.apk.sha256)" --arg path "/co.horv.still_$code.apk" \
  '.packages["co.horv.still"].versions[$sha].file.name == $path' repo/index-v2.json
zip -qr fdroid.zip repo -x '*.apk' '*.apk.idsig' '*.DS_Store' 'repo/status/*'
echo "Release v$version ready at $out"
if [[ ${1:-} == --publish ]]; then
  [[ -z $(git status --porcelain) ]] || { echo 'Commit changes first.' >&2; exit 1; }
  gh release create "v$version" Still.apk Still.apk.sha256 fdroid.zip --target "$(git rev-parse HEAD)" \
    --title "Still $version" --notes 'Download Still.apk to install directly. For automatic update checks, add the Still repository in F-Droid at https://horv.co/still/#install.'
  gh workflow run pages.yml --ref main
fi
