#!/bin/bash
# 编译 APK：用 JDK 17，按环境变量里的代理下载依赖
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME_17:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
echo "sdk.dir=$ANDROID_HOME" > local.properties
PROXY_ARGS=()
if [[ -n "${HTTPS_PROXY:-}" ]]; then
  hp="${HTTPS_PROXY#*://}"; hp="${hp%/}"; host="${hp%:*}"; port="${hp##*:}"
  PROXY_ARGS=(-Dhttps.proxyHost="$host" -Dhttps.proxyPort="$port" -Dhttp.proxyHost="$host" -Dhttp.proxyPort="$port")
fi
./gradlew "${PROXY_ARGS[@]}" --console=plain "${@:-assembleDebug}"
ls -lh app/build/outputs/apk/*/*.apk 2>/dev/null || true
