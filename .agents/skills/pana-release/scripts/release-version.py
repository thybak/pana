#!/usr/bin/env python3
"""Preview or apply Pana's stable Android version bump from the repository root."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import tempfile


BUILD_FILE = Path("app/build.gradle.kts")
STABLE_VERSION = re.compile(r"(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)")
MAX_CODE = 2_147_483_647


def version_parts(version):
    match = STABLE_VERSION.fullmatch(version)
    if not match:
        raise ValueError(f"Expected a stable X.Y.Z version, got {version!r}")
    return tuple(map(int, match.groups()))


def assignment(source, key, literal):
    declarations = list(re.finditer(rf"^[ \t]*{key}[ \t]*=[^\r\n]*", source, re.M))
    if len(declarations) == 1:
        match = re.fullmatch(rf"[ \t]*{key}[ \t]*=[ \t]*({literal})[ \t]*(?://.*)?",
                             declarations[0][0])
        if match:
            start = declarations[0].start()
            return match[1], (start + match.start(1), start + match.end(1))
    raise ValueError(f"Expected one literal {key} assignment in {BUILD_FILE}")


def prepare(original, target, published_code):
    source = original.decode("utf-8")
    old_name, name_span = assignment(source, "versionName", r'"[^"]+"')
    old_name = old_name[1:-1]
    old_code, code_span = assignment(source, "versionCode", r"[1-9][0-9]*")
    old_code = int(old_code)
    if old_code >= MAX_CODE or (published_code is not None and not 0 <= published_code <= old_code):
        raise ValueError("Gradle versionCode must be at least the last published code and allow an increment")
    current = version_parts(old_name)
    if target in ("major", "minor", "patch"):
        index = ("major", "minor", "patch").index(target)
        parts = (*current[:index], current[index] + 1, *(0 for _ in current[index + 1:]))
    else:
        parts = version_parts(target)
    if parts <= current:
        raise ValueError("New versionName must be greater than Gradle's current versionName")
    name = ".".join(map(str, parts))
    code = old_code + 1
    for (start, end), value in sorted([(name_span, f'"{name}"'), (code_span, str(code))], reverse=True):
        source = source[:start] + value + source[end:]
    updated = source.encode("utf-8")
    preview = {
        "oldVersionName": old_name, "versionName": name,
        "oldVersionCode": old_code, "versionCode": code,
        "tag": f"v{name}", "publishedVersionCode": published_code,
        "plan": hashlib.sha256(original + b"\0" + updated + b"\0" + str(published_code).encode()).hexdigest(),
    }
    return preview, updated


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", help="patch, minor, major or an exact stable X.Y.Z")
    parser.add_argument("--published-code", type=int,
                        help="Last published versionCode, or 0 if no stable release exists")
    parser.add_argument("--apply", metavar="PLAN", help="Apply the matching plan printed by preview")
    args = parser.parse_args()
    if args.apply is not None and args.published_code is None:
        parser.error("--apply requires --published-code")
    try:
        if BUILD_FILE.is_symlink() or not BUILD_FILE.is_file():
            raise ValueError(f"Expected a regular {BUILD_FILE} in the repository root")
        original = BUILD_FILE.read_bytes()
        preview, updated = prepare(original, args.target, args.published_code)
        if args.apply is not None:
            if args.apply != preview["plan"]:
                raise ValueError("Version plan changed; preview again")
            with tempfile.NamedTemporaryFile(dir=BUILD_FILE.parent, delete=False) as temporary:
                temporary_path = Path(temporary.name)
                try:
                    temporary.write(updated)
                    temporary.close()
                    temporary_path.chmod(stat.S_IMODE(BUILD_FILE.stat().st_mode))
                    if BUILD_FILE.read_bytes() != original:
                        raise ValueError("Gradle file changed during apply; preview again")
                    os.replace(temporary_path, BUILD_FILE)
                finally:
                    temporary_path.unlink(missing_ok=True)
        print(json.dumps(preview, indent=2))
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
