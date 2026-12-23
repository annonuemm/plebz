#!/bin/bash
# Builds the signed release APKs and puts them into apk/ under the names people know from Plebz 2.x
# (…-arm64-modern-tv-and-phones, …-arm32-older-devices). The app's updater picks by the arm64 / arm32 in the name
# (PlebzReleases.assetFor).
# usage: scripts/plebz/build_apk.sh [--no-build]   (--no-build: only take over what Gradle built last)
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
[[ $# == 0 || $* == --no-build ]] || { echo "usage: $0 [--no-build]" >&2; exit 2; }

if [[ $# == 0 ]]; then
  # AGP's lint needs Gradle itself on Java 27.
  JAVA_HOME="$(ls -d ~/.gradle/jdks/eclipse_adoptium-27-*/jdk-27*/Contents/Home | head -1)" \
    ./gradlew -q --parallel -Pplezy.abiSplits=true :app-android:assembleRelease
fi

value() { sed -n "s/^$1 = //p" version.xcconfig; }
label="Plebz-$(value MARKETING_VERSION)-build$(value CURRENT_PROJECT_VERSION)"
apksigner=$(ls -1 ~/Library/Android/sdk/build-tools/*/apksigner | sort -V | tail -1)
built=android/app/build/outputs/apk/release

# Both checked before the previous ones go.
for abi in arm64-v8a armeabi-v7a; do
  certs=$("$apksigner" verify --print-certs "$built/app-android-$abi-release.apk") || { echo "$abi is not signed" >&2; exit 1; }
  if /usr/bin/grep -q "CN=Android Debug" <<<"$certs"; then echo "$abi is signed with the debug key, not Plebz's own" >&2; exit 1; fi
done
# The profile Android compiles Plebz by as it installs it (PlebzReleases.profileOf): one for every processor, made with
# these very APKs and of no use to any other build.
profile=$built/baselineProfiles/0/app-android-arm64-v8a-release.dm
cmp "$profile" "$built/baselineProfiles/0/app-android-armeabi-v7a-release.dm" || { echo "the profiles differ" >&2; exit 1; }
mkdir -p apk
rm -f apk/Plebz-*.apk apk/Plebz-*.dm
cp "$profile" "apk/$label.dm"
cp "$built/app-android-arm64-v8a-release.apk" "apk/$label-arm64-modern-tv-and-phones.apk"
cp "$built/app-android-armeabi-v7a-release.apk" "apk/$label-arm32-older-devices.apk"
ls -lh apk/*.apk apk/*.dm
