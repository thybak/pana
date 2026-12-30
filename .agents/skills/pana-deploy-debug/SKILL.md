---
name: pana-deploy-debug
description: >-
  Build or install Pana (pruebas), the isolated debug APK, on an Android phone
  through USB ADB. Use for "instala los cambios en el móvil", "actualiza Pana
  por ADB" or "genera el APK de pruebas". Never installs the official app.
---

# Deploy Pana (pruebas)

Use the existing Distrobox toolchain and the repository helper from the root
(Python 3.11+). The isolated package is `es.pana.local.validation`, labeled
**Pana (pruebas)**. The official `es.pana.local` can coexist with it. Android's
assistant selection and external apps like Clock are shared system integration
points.

## Build and preview

1. For an explicit USB deployment, start with `bash pana.sh adb devices -l`.
   Select an authorized device in `device` state with a `usb:` field. If
   multiple eligible devices are connected, ask which to use. If no eligible
   device exists, distinguish a missing cable/device, an unauthorized phone
   and an offline transport. Do not switch to wireless debugging.
2. Build the current local sources:

   ```sh
   python3 .agents/skills/pana-deploy-debug/scripts/deploy-debug.py build
   ```

   This builds TinyASR with `-PpanaTestInstall`, unit tests and lint. It checks
   Gradle metadata and inspects the actual APK with `aapt2`, then reports
   its path in a separate ignored build directory and its digest. The normal
   and isolated builds share Gradle's regular debug output path: always use
   the checked copy. A build-only request ends here.
3. Run `python3 .agents/skills/pana-deploy-debug/scripts/deploy-debug.py preview SERIAL APK`
   with the selected serial and exact copy. The helper verifies the artifact,
   USB transport, active Android user and package versions. If it cannot
   inspect the profiles, stop rather than guessing. In Spanish, show the
   device, profile, APK version and whether the operation is new or a
   replacement, then ask for explicit permission to install. If the test
   package exists for another user, explain that replacing its code can also
   affect those users; their app data remains separate.

## Install and verify

After consent, run `python3 .agents/skills/pana-deploy-debug/scripts/deploy-debug.py install SERIAL APK --expect PLAN`,
using the plan printed by `preview`. The plan checks that the reviewed state
still matches; it is not itself permission to install. If local source changes
after the build or the helper reports a changed plan, rebuild or preview again
as needed and renew consent.

The helper rechecks the exact install copy and uses the selected USB transport
and Android user. It disallows replacement for a new package and permits a
compatible update for an existing test package. Android enforces signature
compatibility. Never uninstall, clear data, grant permissions, change the
assistant, force a downgrade or retry against the official package. If a debug
key changed, report the rejection and leave both copies as they are.

Report the installed version, device and profile. Claim completion only if ADB
reported success, the test package version was verified and the official
package's version in the selected profile was unchanged. If post-install
verification fails or the connection drops, inspect state before retrying.
