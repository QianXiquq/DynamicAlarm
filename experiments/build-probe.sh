#!/usr/bin/env bash
set -euo pipefail

root=$1
package_name=$2
test_class=$3
apk_name=$4
expected_permissions=$5
output="$root/build"
sdk=${PROBE_SDK:?请将 PROBE_SDK 设为 Android SDK 目录}
jdk=${PROBE_JDK:?请将 PROBE_JDK 设为 JDK 17 目录}
tools=${PROBE_BUILD_TOOLS:-"$sdk/build-tools/35.0.0"}
platform="$sdk/platforms/android-35/android.jar"
export PATH="$jdk/bin:$PATH"

if [[ ! -f "$platform" || ! -x "$tools/aapt2" || ! -x "$jdk/bin/javac" ]]; then
    echo '需要 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0' >&2
    exit 1
fi

mkdir -p "$output"
staging=$(mktemp -d "$output/staging.XXXXXXXX")
trap 'rm -rf "$staging"' EXIT
mkdir -p "$staging/classes" "$staging/test" "$staging/dex"
package_dir=${package_name//./\/}

javac --release 11 -encoding UTF-8 -cp "$platform" -d "$staging/classes" "$root/src/$package_dir/"*.java
javac --release 17 -encoding UTF-8 -cp "$staging/classes" -d "$staging/test" "$root/test/$package_dir/"*.java
java -cp "$staging/test:$staging/classes" "$package_name.$test_class"
jar cf "$staging/classes.jar" -C "$staging/classes" .
"$tools/d8" --min-api 31 --lib "$platform" --output "$staging/dex" "$staging/classes.jar"
"$tools/aapt2" link -I "$platform" --manifest "$root/AndroidManifest.xml" -o "$staging/unsigned.apk"
zip -q -j "$staging/unsigned.apk" "$staging/dex/"*.dex
"$tools/zipalign" -f 4 "$staging/unsigned.apk" "$staging/aligned.apk"

if [[ ! -f "$output/probe-debug.jks" ]]; then
    keytool -genkeypair -keystore "$output/probe-debug.jks" -storetype JKS \
        -storepass android -keypass android -alias probe-debug -keyalg RSA -keysize 2048 \
        -validity 3650 -dname "CN=DynamicAlarm $apk_name Test"
fi
"$tools/apksigner" sign --ks "$output/probe-debug.jks" --ks-pass pass:android \
    --key-pass pass:android --out "$staging/$apk_name" "$staging/aligned.apk"
"$tools/apksigner" verify "$staging/$apk_name"
"$tools/zipalign" -c 4 "$staging/$apk_name"

permissions=$("$tools/aapt2" dump permissions "$staging/$apk_name")
printf '%s\n' "$permissions"
if [[ $(printf '%s\n' "$permissions" | sed -n "s/.*uses-permission: name='\([^']*\)'.*/\1/p") != "$expected_permissions" ]]; then
    echo 'APK 的权限与实验范围不一致' >&2
    exit 1
fi
mv -f "$staging/$apk_name" "$output/$apk_name"
printf 'APK: %s\n' "$output/$apk_name"
