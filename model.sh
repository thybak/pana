#!/usr/bin/env bash
set -euo pipefail
name=vosk-model-small-es-0.42.zip
if [[ ! -s "$name" ]]; then
    trap 'rm -f "$name.part"' EXIT
    curl -fL --retry 3 --proto '=https' --proto-redir '=https' -o "$name.part" "https://alphacephei.com/vosk/models/$name"
    unzip -tq "$name.part"
    mv "$name.part" "$name"
fi
sha256sum "$name"
