#!/usr/bin/env bash
set -euo pipefail
name=vosk-model-small-es-0.42.zip
sha256=09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f
if [[ ! -s "$name" ]]; then
    trap 'rm -f "$name.part"' EXIT
    curl -fL --retry 3 --proto '=https' --proto-redir '=https' -o "$name.part" "https://alphacephei.com/vosk/models/$name"
    printf '%s  %s\n' "$sha256" "$name.part" | sha256sum --check
    mv "$name.part" "$name"
else
    printf '%s  %s\n' "$sha256" "$name" | sha256sum --check
fi
