#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

toolchain="$HOME/.local/share/bquote-toolchain"
export JAVA_HOME="${JAVA_HOME:-$toolchain/jdk17}"
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$toolchain/android-sdk}}"
if [[ -z "${ANDROID_AVD_HOME:-}" && -d "$toolchain/avd" ]]; then
    export ANDROID_AVD_HOME="$toolchain/avd"
fi
adb="$ANDROID_HOME/platform-tools/adb"
emulator="$ANDROID_HOME/emulator/emulator"
if [[ ! -x "$JAVA_HOME/bin/java" || ! -x "$adb" || ! -x "$emulator" ]]; then
    echo "Atur JAVA_HOME (JDK 17) dan ANDROID_HOME (Android SDK) terlebih dahulu." >&2
    exit 1
fi

serial="$("$adb" devices | awk '$1 ~ /^emulator-/ && ($2 == "device" || $2 == "offline") { print $1; exit }')"
if [[ -z "$serial" ]]; then
    avd="${SAHAYA_AVD:-$("$emulator" -list-avds | head -n 1)}"
    if [[ -z "$avd" ]]; then
        echo "Belum ada Android Virtual Device. Buat AVD lewat Android Studio Device Manager." >&2
        exit 1
    fi
    # Use a fixed port so installation never targets a connected physical phone.
    serial="emulator-5554"
    log="$(mktemp /tmp/sahaya-emulator.XXXXXX.log)"
    echo "Membuka emulator $avd. Log: $log"
    # Detach from the task's process group so task cleanup cannot close the emulator.
    nohup setsid -f "$emulator" -avd "$avd" -port 5554 -gpu swiftshader -no-snapshot-save >"$log" 2>&1 < /dev/null &
fi

echo "Menunggu emulator $serial siap…"
ready=false
for ((i = 0; i < 90; i++)); do
    if [[ "$("$adb" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]]; then
        ready=true
        break
    fi
    sleep 2
done
if [[ "$ready" != true ]]; then
    echo "Emulator belum siap setelah 3 menit. Periksa jendela atau log emulator." >&2
    exit 1
fi

./gradlew :app:assembleDebug
"$adb" -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk
"$adb" -s "$serial" shell am start -S -n id.sahaya.app.test/id.sahaya.app.MainActivity
