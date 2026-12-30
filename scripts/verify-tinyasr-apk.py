#!/usr/bin/env python3
"""Verify that an APK contains the TinyASR models and native libraries."""

import argparse
from pathlib import Path
from zipfile import BadZipFile, ZipFile


ABIS = {"arm64-v8a", "x86_64"}
REQUIRED = {
    "assets/tinyasr/en-es-it-pt.tzf",
    "assets/tinyasr/silero_vad.onnx",
    "assets/tinyasr/revision",
    "assets/licenses/TinyASR.txt",
    "assets/licenses/TinyASR-Apache-2.0.txt",
    "assets/licenses/Silero-VAD-MIT.txt",
    "assets/licenses/Rust/COPYRIGHT-library.html",
} | {f"lib/{abi}/libpana_tinyasr.so" for abi in ABIS}


def verify(apk: Path) -> None:
    with ZipFile(apk) as archive:
        entries = {entry.filename: entry.file_size for entry in archive.infolist()}

    missing = sorted(path for path in REQUIRED if not entries.get(path))
    if missing:
        raise ValueError(f"Missing or empty TinyASR entries: {', '.join(missing)}")

    unexpected = sorted(
        path for path in entries
        if path.startswith("assets/vosk-model-")
        or path == "assets/licenses/Vosk.txt"
        or (path.startswith("lib/") and path.endswith(".so")
            and (path.split("/", 2)[1] not in ABIS
                 or path.rsplit("/", 1)[-1] in {"libvosk.so", "libjnidispatch.so"}))
    )
    if unexpected:
        raise ValueError(f"Unexpected APK entries: {', '.join(unexpected)}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    try:
        verify(args.apk)
    except (OSError, BadZipFile, ValueError) as error:
        parser.exit(1, f"{args.apk}: {error}\n")


if __name__ == "__main__":
    main()
