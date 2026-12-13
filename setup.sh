#!/bin/bash
set -euo pipefail
sdk="$ANDROID_HOME/cmdline-tools/latest"
if [[ ! -x "$sdk/bin/sdkmanager" ]]; then
  temp=$(mktemp -d)
  trap 'rm -rf "$temp"' EXIT
  curl -fL https://dl.google.com/android/repository/commandlinetools-mac-14742923_latest.zip -o "$temp/tools.zip"
  echo "cc27cca4b84bfdbc7df17e3d0a01d0c640d8ee71  $temp/tools.zip" | shasum -a 1 -c -
  unzip -q "$temp/tools.zip" -d "$temp"
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  mv "$temp/cmdline-tools" "$sdk"
fi
"$sdk/bin/sdkmanager" --sdk_root="$ANDROID_HOME" 'platforms;android-36' 'build-tools;36.0.0' 'platform-tools'
