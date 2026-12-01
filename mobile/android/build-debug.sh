#!/bin/sh
set -eu
cd "$(dirname "$0")"
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
exec ./gradlew :app:assembleDebug "$@"
