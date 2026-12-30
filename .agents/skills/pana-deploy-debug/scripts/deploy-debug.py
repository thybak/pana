#!/usr/bin/env python3
"""Build, preview and install only the isolated Pana APK over USB."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[4]
OUTPUT = ROOT / "app/build/outputs/apk/debug"
BUILD_DIR = ROOT / "app/build"
OFFICIAL = "es.pana.local"
PACKAGE = "es.pana.local.validation"
LABEL = "Pana (pruebas)"


def pana(*arguments, capture=True):
    result = subprocess.run(
        ["bash", "pana.sh", *map(str, arguments)], cwd=ROOT,
        check=True, stdout=subprocess.PIPE if capture else None, text=True,
    )
    return result.stdout


def apk_info(apk):
    badging = pana("aapt2", "dump", "badging", apk)
    match = re.search(
        r"^package: name='([^']+)' versionCode='([1-9][0-9]*)' versionName='([^']+)'",
        badging, re.M,
    )
    lines = badging.splitlines()
    if (not match or match[1] != PACKAGE or f"application-label:'{LABEL}'" not in lines
            or "application-debuggable" not in lines):
        raise ValueError(f"Expected a debuggable APK for {PACKAGE} labeled {LABEL}")
    with apk.open("rb") as file:
        digest = hashlib.file_digest(file, "sha256").hexdigest()
    return {"package": PACKAGE, "label": LABEL, "versionCode": int(match[2]),
            "versionName": match[3], "sha256": digest}


def build():
    pana("gradle", "-PpanaSpeechEngine=tinyasr", "-PpanaTestInstall",
         ":app:assembleDebug", ":app:testDebugUnitTest", ":app:lintDebug", capture=False)
    metadata = json.loads((OUTPUT / "output-metadata.json").read_text())
    if metadata["applicationId"] != PACKAGE or metadata["variantName"] != "debug":
        raise ValueError("Gradle did not produce the isolated validation variant")
    element, = metadata["elements"]
    if element["outputFile"] != "app-debug.apk":
        raise ValueError("Unexpected Gradle APK output")
    directory = Path(tempfile.mkdtemp(prefix="pana-debug-", dir=BUILD_DIR))
    apk = directory / "app-debug.apk"
    try:
        shutil.copyfile(OUTPUT / element["outputFile"], apk)
        info = apk_info(apk)
        if (info["versionCode"], info["versionName"]) != (element["versionCode"], element["versionName"]):
            raise ValueError("APK disagrees with Gradle output metadata")
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError):
        shutil.rmtree(directory)
        raise
    return {"apk": str(apk), **info}


def usb_transport(serial):
    for line in pana("adb", "devices", "-l").splitlines():
        fields = line.split()
        if (len(fields) >= 2 and fields[:2] == [serial, "device"]
                and any(part.startswith("usb:") for part in fields[2:])):
            for part in fields[2:]:
                match = re.fullmatch(r"transport_id:([0-9]+)", part)
                if match:
                    return match[1]
    raise ValueError(f"{serial}: expected an authorized USB device with an ADB transport ID")


def installed(transport, user, package):
    result = pana("adb", "-t", transport, "shell", "pm", "list", "packages",
                  "--show-versioncode", "--user", user, package)
    for line in result.splitlines():
        match = re.fullmatch(r"package:(\S+) versionCode:([0-9]+)", line.strip())
        if not match:
            raise ValueError(f"Unrecognized package listing for Android user {user}")
        if match[1] == package:
            return int(match[2])
    return None


def current_user(transport):
    user = pana("adb", "-t", transport, "shell", "am", "get-current-user").strip()
    if not re.fullmatch(r"[0-9]+", user):
        raise ValueError("Cannot identify the active Android user")
    return user


def preview(serial, apk):
    info = apk_info(apk)
    transport = usb_transport(serial)
    user = current_user(transport)
    listing = pana("adb", "-t", transport, "shell", "pm", "list", "users")
    users = []
    for line in listing.splitlines():
        if not line.strip() or line.strip() == "Users:":
            continue
        match = re.fullmatch(r"\s*UserInfo\{([0-9]+):.*\}(?: running)?\s*", line)
        if not match:
            raise ValueError("Cannot interpret the Android user list")
        users.append(match[1])
    if user not in users:
        raise ValueError("Active Android user was not present in the user list")
    versions = {profile: installed(transport, profile, PACKAGE) for profile in users}
    existing = {profile: code for profile, code in versions.items() if code is not None}
    if any(code > info["versionCode"] for code in existing.values()):
        raise ValueError("Installed Pana (pruebas) has a higher versionCode; downgrades are disabled")
    plan = {
        **info, "serial": serial, "transport": transport, "user": user,
        "operation": "replace" if existing else "new", "testVersionsByUser": versions,
        "officialVersionCode": installed(transport, user, OFFICIAL),
    }
    plan["plan"] = hashlib.sha256(json.dumps(plan, sort_keys=True).encode()).hexdigest()
    return plan


def install(serial, apk, approved):
    # Install from a private copy of the exact bytes that are checked below.
    with tempfile.TemporaryDirectory(prefix="pana-install-", dir=BUILD_DIR) as directory:
        copy = Path(directory) / "app-debug.apk"
        shutil.copyfile(apk, copy)
        plan = preview(serial, copy)
        if approved != plan["plan"]:
            raise ValueError("APK, device or installation state changed; preview and confirm again")
        transport, user = plan["transport"], plan["user"]
        if current_user(transport) != user:
            raise ValueError("Active Android user changed; preview and confirm again")
        flag = "-r" if plan["operation"] == "replace" else "-R"
        result = pana("adb", "-t", transport, "install", "--user", user, flag, copy)
        if "Success" not in result.splitlines():
            raise ValueError("ADB did not report success; inspect the device before retrying")
        if (installed(transport, user, PACKAGE) != plan["versionCode"]
                or installed(transport, user, OFFICIAL) != plan["officialVersionCode"]):
            raise ValueError("ADB reported success but the package versions could not be verified")
        return {**plan, "installed": True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("build")
    for action in ("preview", "install"):
        command = commands.add_parser(action)
        command.add_argument("serial")
        command.add_argument("apk", type=Path)
        if action == "install":
            command.add_argument("--expect", required=True, metavar="PLAN")
    args = parser.parse_args()
    try:
        if args.action == "build":
            result = build()
        elif args.action == "preview":
            result = preview(args.serial, args.apk.resolve())
        else:
            result = install(args.serial, args.apk.resolve(), args.expect)
        print(json.dumps(result, indent=2))
    except subprocess.CalledProcessError as error:
        parser.exit(1, f"{error.stdout or ''}{error}\n")
    except (OSError, ValueError, KeyError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
