#!/usr/bin/env bash
set -euo pipefail
PROJECT=$(cd -- "$(dirname -- "$0")" && pwd)
TOOLS=${ANYPLAY_ANDROID_TOOLS:-"$PROJECT/../../.android-build-tools"}
export JAVA_HOME="$TOOLS/jdk-17.0.21+9" ANDROID_HOME="$TOOLS/sdk"
export GRADLE_USER_HOME="$TOOLS/gradle-home" ANDROID_USER_HOME="$TOOLS/android-user"
export JAVA_TOOL_OPTIONS="-Duser.home=$TOOLS/java-home"
export PATH="$JAVA_HOME/bin:$PATH"
exec "$TOOLS/gradle-8.11.1/bin/gradle" --no-daemon -p "$PROJECT" "$@"
