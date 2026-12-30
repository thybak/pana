#!/usr/bin/env bash
# Invoked by Gradle for TinyASR builds.
set -euo pipefail
cd "$(dirname "$0")"
sdk=$1
output=$2
native=$PWD/app/src/tinyasr/native
engine=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
models=0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239
rust=1.95.0
ndk=28.2.13676358
cache=${GRADLE_USER_HOME:-$HOME/.gradle}/pana-tinyasr
mkdir -p "$cache"
tmp=$(mktemp -d "$cache/tmp.XXXXXXXX")
trap 'rm -rf "$tmp"' EXIT

fetch() {
    local url=$1 hash=$2 file=$3 staged
    if [[ -f $file ]] && printf '%s  %s\n' "$hash" "$file" | sha256sum --status -c -; then return; fi
    staged=$(mktemp "$tmp/download.XXXXXXXX")
    curl -fsSL --retry 3 --proto '=https' --proto-redir '=https' "$url" -o "$staged"
    printf '%s  %s\n' "$hash" "$staged" | sha256sum --status -c -
    mkdir -p "$(dirname "$file")"
    mv -f "$staged" "$file"
}

# Serialize shared caches and SDK installs across checkouts.
exec 9>"$cache/lock"
flock 9
if [[ $(uname -sm) != 'Linux x86_64' ]]; then
    echo 'La compilación de TinyASR requiere Linux x86_64.' >&2
    exit 1
fi
if ! command -v patch >/dev/null; then
    echo 'Instala patch dentro del contenedor pana-android para compilar TinyASR.' >&2
    exit 1
fi
toolchain=$sdk/ndk/$ndk/toolchains/llvm/prebuilt/linux-x86_64
if [[ ! -x $toolchain/bin/clang ]]; then
    sdkmanager="$sdk/cmdline-tools/latest/bin/sdkmanager"
    if [[ ! -x $sdkmanager ]]; then sdkmanager=$(command -v sdkmanager); fi
    "$sdkmanager" --sdk_root="$sdk" "ndk;$ndk"
fi
rustup=${CARGO_HOME:-$HOME/.cargo}/bin/rustup
if [[ ! -x $rustup ]]; then
    export CARGO_HOME="$cache/cargo" RUSTUP_HOME="$cache/rustup"
    rustup=$CARGO_HOME/bin/rustup
    if [[ ! -x $rustup ]]; then
        installer=$cache/rustup-init-1.29.0
        fetch https://static.rust-lang.org/rustup/archive/1.29.0/x86_64-unknown-linux-gnu/rustup-init \
            4acc9acc76d5079515b46346a485974457b5a79893cfb01112423c89aeb5aa10 "$installer"
        chmod +x "$installer"
        "$installer" -y --no-modify-path --default-toolchain none
    fi
fi
for target in aarch64-linux-android x86_64-linux-android; do
    if ! "$rustup" target list --installed --toolchain "$rust" | grep -Fxq "$target"; then
        "$rustup" toolchain install "$rust" --profile minimal --target "$target"
    fi
done

source=$tmp/source
while read -r hash path; do
    file=$cache/source/$engine/$path
    fetch "https://raw.githubusercontent.com/dkaraush/tinyasr/$engine/$path" "$hash" "$file"
    install -D -m 644 "$file" "$source/$path"
done < "$native/source.sha256"
patch --batch --fuzz=0 -d "$source" -p1 < "$native/turn-boundary.patch"

assets=$tmp/out/assets/tinyasr
mkdir -p "$assets"
model_url=https://huggingface.co/TelegramMessenger/TinyASR/resolve/$models/models
fetch "$model_url/en-es-it-pt.tzf.gz" 7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20 \
    "$cache/$models/en-es-it-pt.tzf.gz"
fetch "$model_url/silero_vad.onnx.gz" 4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13 \
    "$cache/$models/silero_vad.onnx.gz"
for model in en-es-it-pt.tzf silero_vad.onnx; do
    gzip -dc "$cache/$models/$model.gz" > "$assets/$model"
done
printf '%s-%s\n' "$engine" "$models" > "$assets/revision"

build_native() {
    local abi=$1 target=$2 api31_clang=$3
    local cargo_target="$tmp/target" lib="$tmp/out/jniLibs/$abi/libpana_tinyasr.so"
    mkdir -p "$(dirname "$lib")"
    export CARGO_TARGET_DIR="$cargo_target"
    export RUSTFLAGS="--remap-path-prefix=$source=tinyasr"
    "$rustup" run "$rust" cargo build --manifest-path "$source/Cargo.toml" --offline \
        --release --features c-api --target "$target" --lib
    "$toolchain/bin/$api31_clang" -shared -O2 -Wall -Wextra -Werror -fvisibility=hidden \
        -Wl,--exclude-libs,ALL,-z,max-page-size=16384,-z,common-page-size=16384 -Wl,--no-undefined \
        -I "$source/include" "$native/pana_tinyasr.c" "$cargo_target/$target/release/libtinyasr.a" \
        -ldl -lm -llog -o "$lib"
}
build_native arm64-v8a aarch64-linux-android aarch64-linux-android31-clang
build_native x86_64 x86_64-linux-android x86_64-linux-android31-clang

licenses=$tmp/out/assets/licenses
mkdir -p "$licenses"
cp "$source/LICENSE" "$licenses/TinyASR-Apache-2.0.txt"
rust_licenses=$("$rustup" run "$rust" rustc --print sysroot)/share/doc/rust
mkdir -p "$licenses/Rust"
cp "$rust_licenses/COPYRIGHT-library.html" "$licenses/Rust/"
cp -r "$rust_licenses/licenses" "$licenses/Rust/"

mkdir -p "$(dirname "$output")"
if [[ -d $output ]]; then mv "$output" "$tmp/previous"; fi
mv "$tmp/out" "$output"
