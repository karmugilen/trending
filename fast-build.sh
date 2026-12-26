#!/usr/bin/env bash
# Targeted fast build.
# Builds one native ABI for the connected device, installs it, and launches.
# Debug uses the devopt Rust profile (opt-level 3, no LTO) so rebuilds stay fast.
# Release keeps thin LTO. A physical phone defaults to release so a debug key
# does not replace a release install.
set -euo pipefail

MODE="${1:-auto}"
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"

if [[ "$MODE" == "bundle" ]]; then
    echo "[Targeted Build] Building Play App Bundle (arm64-v8a, armeabi-v7a, x86_64)..."
    ./gradlew :app:bundleRelease --daemon -Dorg.gradle.parallel=true -Dorg.gradle.caching=true
    echo "[Targeted Build] Upload: app/build/outputs/bundle/release/app-release.aab"
    exit 0
fi

declare -a SERIALS=()
while IFS= read -r serial; do
    [[ -n "$serial" ]] && SERIALS+=("$serial")
done < <(adb devices 2>/dev/null | awk 'NR>1 && $2=="device" { print $1 }')

declare -A ABI_FOR=()
declare -A KIND_FOR=()
declare -a UNIQUE_ABIS=()
PHYSICAL=0

abi_known() {
    case "$1" in
        arm64-v8a|armeabi-v7a|x86_64|x86) return 0 ;;
        *) return 1 ;;
    esac
}

for serial in "${SERIALS[@]+"${SERIALS[@]}"}"; do
    abi="$(adb -s "$serial" shell getprop ro.product.cpu.abi | tr -d '\r')"
    qemu="$(adb -s "$serial" shell getprop ro.boot.qemu | tr -d '\r')"
    if ! abi_known "$abi"; then
        echo "[Targeted Build] Skipping $serial, unknown ABI '$abi'."
        continue
    fi
    ABI_FOR["$serial"]="$abi"
    if [[ "$serial" == emulator-* || "$qemu" == "1" ]]; then
        KIND_FOR["$serial"]="emulator"
    else
        KIND_FOR["$serial"]="phone"
        PHYSICAL=1
    fi
    seen=0
    for have in "${UNIQUE_ABIS[@]+"${UNIQUE_ABIS[@]}"}"; do
        [[ "$have" == "$abi" ]] && seen=1
    done
    [[ "$seen" == "0" ]] && UNIQUE_ABIS+=("$abi")
done

if [[ "$MODE" == "auto" ]]; then
    if [[ "$PHYSICAL" -gt 0 || ${#SERIALS[@]} -eq 0 ]]; then
        MODE="release"
    else
        MODE="debug"
    fi
fi

if [[ "$MODE" != "debug" && "$MODE" != "release" ]]; then
    echo "[Targeted Build] Use: ./fast-build.sh [auto|debug|release|bundle]"
    exit 1
fi

GRADLE_ARGS=(--daemon -Dorg.gradle.parallel=true -Dorg.gradle.caching=true)
if [[ ${#UNIQUE_ABIS[@]} -eq 0 ]]; then
    UNIQUE_ABIS=("arm64-v8a")
    echo "[Targeted Build] No device. Building arm64-v8a $MODE."
    GRADLE_ARGS+=(-Pabi=arm64-v8a)
elif [[ ${#UNIQUE_ABIS[@]} -eq 1 ]]; then
    echo "[Targeted Build] One ABI: ${UNIQUE_ABIS[0]} ($MODE)."
    GRADLE_ARGS+=("-Pabi=${UNIQUE_ABIS[0]}")
else
    echo "[Targeted Build] Mixed ABIs (${UNIQUE_ABIS[*]}). Building all."
    GRADLE_ARGS+=(-PallAbis)
fi

if [[ "$MODE" == "release" ]]; then
    echo "[Targeted Build] Release assemble (thin LTO native library)."
    ./gradlew :app:assembleRelease "${GRADLE_ARGS[@]}"
    VARIANT="release"
else
    echo "[Targeted Build] Debug assemble (devopt native library, no LTO)."
    ./gradlew :app:assembleDebug "${GRADLE_ARGS[@]}"
    VARIANT="debug"
fi

apk_for() {
    local abi="$1"
    local dir="app/build/outputs/apk/${VARIANT}"
    if [[ -f "${dir}/app-${abi}-${VARIANT}.apk" ]]; then
        echo "${dir}/app-${abi}-${VARIANT}.apk"
    elif [[ -f "${dir}/app-${abi}-${VARIANT}-unsigned.apk" ]]; then
        echo "${dir}/app-${abi}-${VARIANT}-unsigned.apk"
    fi
}

if [[ ${#SERIALS[@]} -eq 0 ]]; then
    echo "[Targeted Build] Built. Connect a device to install."
    exit 0
fi

installed=0
for serial in "${SERIALS[@]+"${SERIALS[@]}"}"; do
    abi="${ABI_FOR[$serial]:-}"
    [[ -z "$abi" ]] && continue
    apk="$(apk_for "$abi" || true)"
    if [[ -z "$apk" || ! -f "$apk" ]]; then
        echo "[Targeted Build] No APK for $serial ($abi)."
        continue
    fi
    echo "[Targeted Build] Installing $apk on $serial (${KIND_FOR[$serial]})."
    if ! adb -s "$serial" install -r "$apk"; then
        echo "[Targeted Build] Install failed on $serial. A debug/release signature change needs an uninstall, which wipes app data. Not uninstalling."
        continue
    fi
    # A browser custom tab left in this app's task swallows the next launch.
    adb -s "$serial" shell am force-stop app.omalauncher.trending
    tab_pkg="$(adb -s "$serial" shell dumpsys activity activities | sed -n 's/.* \([A-Za-z0-9._]*\)\/[^ ]*[Cc]ustom[Tt]ab[^ ]*.*/\1/p' | head -1 | tr -d '\r')"
    if [[ -n "$tab_pkg" ]]; then
        adb -s "$serial" shell am force-stop "$tab_pkg"
    fi
    adb -s "$serial" shell am start -n app.omalauncher.trending/app.karmugil.trending.MainActivity
    installed=1
done

if [[ "$installed" == "1" ]]; then
    echo "[Targeted Build] Complete."
else
    echo "[Targeted Build] Build finished. Nothing new was installed."
    exit 1
fi
