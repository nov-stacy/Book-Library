#!/bin/bash
set -euo pipefail
sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
options=()
if [[ "${1:-}" == '--headless' ]]; then options+=(-no-window); fi
exec "$sdk_root/emulator/emulator" -avd Livelib_QA_API36 \
    -gpu swiftshader -no-audio -no-boot-anim -no-snapshot \
    -camera-back emulated -camera-front emulated -cores 4 -port 5554 "${options[@]}"
