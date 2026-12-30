#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
box=pana-android
if [[ ${1:-} != --inside ]]; then
    case ${1:-check} in
        check|test|build|lint|shell|adb|aapt2|gradle) ;;
        *) echo "Uso: bash pana.sh [check|test|build|lint|shell|adb ...|aapt2 ...|gradle ...]" >&2; exit 2 ;;
    esac
    export DBX_CONTAINER_MANAGER=podman
    if ! podman container exists "$box"; then
        podman info >/dev/null
        distrobox create --yes --name "$box" --image docker.io/library/debian:bookworm \
            --additional-packages "openjdk-17-jdk-headless ca-certificates curl unzip libstdc++6 zlib1g libusb-1.0-0 patch" \
            --additional-flags "--label es.pana.android=1"
    fi
    if [[ $(podman inspect --type container --format '{{ index .Config.Labels "es.pana.android" }}' "$box") != 1 ]]; then
        echo "Ya existe otro contenedor llamado $box. Revisa podman ps -a." >&2
        exit 1
    fi
    exec distrobox enter --name "$box" --clean-path -- bash "$PWD/pana.sh" --inside "$@"
fi
shift
[[ ${CONTAINER_ID:-} == "$box" && $(uname -m) == x86_64 ]] || exit 1
base=$HOME/.local/share/pana-android
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$base/sdk" GRADLE_USER_HOME="$base/gradle-home" ANDROID_USER_HOME="$base/android"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$JAVA_HOME/bin:$base/gradle-9.1.0/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
mkdir -p "$ANDROID_HOME/cmdline-tools" "$ANDROID_USER_HOME" "$GRADLE_USER_HOME"
tmp=$(mktemp -d "$base/tmp.XXXXXXXX")
trap 'rm -rf "$tmp"' EXIT
download() {
    curl -fsSL --retry 3 --proto '=https' --proto-redir '=https' "$1" -o "$tmp/$2"
}
if [[ ! -x $base/gradle-9.1.0/bin/gradle ]]; then
    download https://services.gradle.org/distributions/gradle-9.1.0-bin.zip gradle.zip
    (cd "$tmp" && echo 'a17ddd85a26b6a7f5ddb71ff8b05fc5104c0202c6e64782429790c933686c806  gradle.zip' | sha256sum -c -)
    unzip -q "$tmp/gradle.zip" -d "$tmp"
    mv -T "$tmp/gradle-9.1.0" "$base/gradle-9.1.0"
fi
if [[ ! -x $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager ]]; then
    download https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip tools.zip
    (cd "$tmp" && echo '5fdcc763663eefb86a5b8879697aa6088b041e70  tools.zip' | sha1sum -c -)
    unzip -q "$tmp/tools.zip" -d "$tmp"
    mv -T "$tmp/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
if [[ ! -f $ANDROID_HOME/platforms/android-36/android.jar || ! -x $ANDROID_HOME/build-tools/36.0.0/aapt2 || ! -x $ANDROID_HOME/platform-tools/adb ]]; then
    sdkmanager --sdk_root="$ANDROID_HOME" 'platforms;android-36' 'build-tools;36.0.0' platform-tools
    [[ -f $ANDROID_HOME/platforms/android-36/android.jar && -x $ANDROID_HOME/build-tools/36.0.0/aapt2 && -x $ANDROID_HOME/platform-tools/adb ]] || {
        echo 'SDK incompleto. Revisa las licencias y la conexión.' >&2; exit 1
    }
fi
action=${1:-check}
if (( $# )); then shift; fi
case "$action" in
    shell) bash --norc -i; exit ;;
    adb) adb "$@"; exit ;;
    aapt2) "$ANDROID_HOME/build-tools/36.0.0/aapt2" "$@"; exit ;;
esac
# Match Gradle's last command-line property. Gradle validates the value.
engine=${ORG_GRADLE_PROJECT_panaSpeechEngine-tinyasr}
for arg in "$@"; do
    case "$arg" in
        -PpanaSpeechEngine=*) engine=${arg#*=} ;;
    esac
done
gradle_options=()
case "$engine" in
    vosk)
        bash model.sh
        gradle_options=(--project-cache-dir "$PWD/.gradle/vosk")
        ;;
esac
case "$action" in
    check) gradle "${gradle_options[@]}" :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --continue --stacktrace "$@" ;;
    test) gradle "${gradle_options[@]}" :app:testDebugUnitTest "$@" ;;
    build) gradle "${gradle_options[@]}" :app:assembleDebug "$@" ;;
    lint) gradle "${gradle_options[@]}" :app:lintDebug "$@" ;;
    gradle) gradle "${gradle_options[@]}" "$@" ;;
    *) exit 2 ;;
esac
