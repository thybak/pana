import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch


SKILLS = Path(__file__).resolve().parents[1] / "skills"
RELEASE = SKILLS / "pana-release/scripts/release-version.py"
GRADLE = b'android {\r\n    versionCode = 12 // keep\r\n    versionName = "1.2.3"\r\n}\r\n'


def load_script(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


release = load_script("release_version", RELEASE)
deploy = load_script("deploy_debug", SKILLS / "pana-deploy-debug/scripts/deploy-debug.py")


class ReleaseTest(unittest.TestCase):
    def test_patch_minor_major_and_exact_targets(self):
        for target, name in (("patch", "1.2.4"), ("minor", "1.3.0"),
                             ("major", "2.0.0"), ("3.5.1", "3.5.1")):
            with self.subTest(target=target):
                plan, updated = release.prepare(GRADLE, target, 12)
                self.assertEqual((plan["tag"], plan["versionCode"]), (f"v{name}", 13))
                self.assertEqual(updated, GRADLE.replace(b"12 //", b"13 //")
                                 .replace(b"1.2.3", name.encode()))

    def test_invalid_or_inconsistent_release_inputs(self):
        for source, target, published in (
            (GRADLE, "1.2.3", 12), (GRADLE, "1.0.0", 12),
            (GRADLE, "1.2.04", 12), (GRADLE, "1.2.4-beta", 12),
            (GRADLE, "patch", 13), (GRADLE, "patch", -1),
            (GRADLE.replace(b"12 //", b"2147483647 //"), "patch", 12),
            (GRADLE.replace(b'"1.2.3"', b"currentVersion"), "patch", 0),
            (GRADLE + b"\nversionCode = 14\n", "patch", 0),
        ):
            with self.subTest(target=target, published=published, source=source):
                with self.assertRaises(ValueError):
                    release.prepare(source, target, published)

    def test_local_estimate_has_no_published_code(self):
        plan, _ = release.prepare(GRADLE, "patch", None)
        self.assertEqual(plan["tag"], "v1.2.4")
        self.assertIsNone(plan["publishedVersionCode"])

    def test_cli_preview_apply_and_stale_plan_in_another_checkout(self):
        with tempfile.TemporaryDirectory() as directory:
            build_file = Path(directory) / "app/build.gradle.kts"
            build_file.parent.mkdir()
            build_file.write_bytes(GRADLE)
            command = [sys.executable, RELEASE, "patch", "--published-code", "12"]
            result = subprocess.run(command, cwd=directory, check=True, capture_output=True)
            plan = json.loads(result.stdout)["plan"]
            self.assertEqual(build_file.read_bytes(), GRADLE)
            build_file.write_bytes(GRADLE + b"// user edit\n")
            result = subprocess.run([*command, "--apply", plan], cwd=directory, capture_output=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertEqual(build_file.read_bytes(), GRADLE + b"// user edit\n")
            build_file.write_bytes(GRADLE)
            subprocess.run([*command, "--apply", plan], cwd=directory, check=True, capture_output=True)
            self.assertEqual(build_file.read_bytes(), release.prepare(GRADLE, "patch", 12)[1])


class DeployTest(unittest.TestCase):
    def setUp(self):
        directory = self.enterContext(tempfile.TemporaryDirectory())
        self.apk = Path(directory) / "checked.apk"
        self.apk.write_bytes(b"APK fixture")
        self.enterContext(patch.object(deploy, "BUILD_DIR", self.apk.parent))
        self.enterContext(patch.object(deploy, "pana", side_effect=self.pana))
        self.badging = (
            "package: name='es.pana.local.validation' versionCode='12' versionName='1.2.3'\n"
            "application-label:'Pana (pruebas)'\napplication-debuggable\n"
        )
        self.user = "0"
        self.devices = "List of devices attached\npixel device usb:1-1 transport_id:5\n"
        self.test_versions = {}
        self.install_error = None
        self.install_calls = []

    def pana(self, *args):
        if args[:3] == ("aapt2", "dump", "badging"):
            return self.badging
        if args == ("adb", "devices", "-l"):
            return self.devices
        self.assertEqual(args[:3], ("adb", "-t", "5"))
        command = args[3:]
        if command == ("shell", "am", "get-current-user"):
            return f"{self.user}\n"
        if command == ("shell", "pm", "list", "users"):
            return "Users:\n\tUserInfo{0:Owner:c13} running\n\tUserInfo{10:Private:410}\n"
        if command[:6] == ("shell", "pm", "list", "packages", "--show-versioncode", "--user"):
            user, package = command[6:]
            if package == deploy.PACKAGE:
                code = self.test_versions.get(user)
                return f"package:{package} versionCode:{code}\n" if code else ""
            self.assertEqual(package, deploy.OFFICIAL)
            # The test package also matches the official package's filter.
            return f"package:{deploy.PACKAGE} versionCode:12\npackage:{package} versionCode:11\n"
        self.assertEqual(command[:2], ("install", "--user"))
        user, flag, apk = command[2:]
        self.install_calls.append((user, flag))
        self.assertEqual(apk.read_bytes(), self.apk.read_bytes())
        if self.install_error:
            raise self.install_error
        self.test_versions[user] = 12
        return "Performing Streamed Install\nSuccess\n"

    def preview(self):
        return deploy.preview("pixel", self.apk)

    def test_first_install_and_update_different_user(self):
        plan = self.preview()
        self.assertEqual(plan["officialVersionCode"], 11)
        self.assertEqual(plan["operation"], "new")
        self.assertTrue(deploy.install("pixel", self.apk, plan["plan"])["installed"])
        self.user = "10"
        plan = self.preview()
        self.assertEqual(plan["testVersionsByUser"], {"0": 12, "10": None})
        self.assertEqual(plan["operation"], "replace")
        deploy.install("pixel", self.apk, plan["plan"])
        self.assertEqual(self.install_calls, [("0", "-R"), ("10", "-r")])

    def test_official_or_unverified_debug_apk_never_installs(self):
        original = self.badging
        for badging in (original.replace(".validation", ""),
                        original.replace(" (pruebas)", ""),
                        original.replace("application-debuggable\n", "")):
            self.badging = badging
            with self.assertRaisesRegex(ValueError, "debuggable APK"):
                deploy.install("pixel", self.apk, "unapproved")
        self.assertFalse(self.install_calls)

    def test_changed_apk_profile_or_package_state_requires_a_new_plan(self):
        self.assert_plan_rejected(lambda: self.apk.write_bytes(b"Different build"))
        self.assert_plan_rejected(lambda: setattr(self, "user", "10"))
        self.assert_plan_rejected(lambda: self.test_versions.update({"0": 11}))

    def assert_plan_rejected(self, change):
        plan = self.preview()["plan"]
        change()
        with self.assertRaisesRegex(ValueError, "preview and confirm again"):
            deploy.install("pixel", self.apk, plan)
        self.assertFalse(self.install_calls)

    def test_rejects_missing_unauthorized_offline_or_wireless_transport(self):
        for entry in ("", "pixel unauthorized usb:1-1 transport_id:5",
                      "pixel offline usb:1-1 transport_id:5", "pixel device transport_id:5"):
            self.devices = f"List of devices attached\n{entry}\n"
            with self.assertRaisesRegex(ValueError, "authorized USB"):
                self.preview()
        self.assertFalse(self.install_calls)

    def test_downgrade_and_signature_mismatch_stop(self):
        self.test_versions["10"] = 13
        with self.assertRaisesRegex(ValueError, "downgrades are disabled"):
            self.preview()
        self.assertFalse(self.install_calls)
        self.test_versions["10"] = 12
        plan = self.preview()
        self.install_error = subprocess.CalledProcessError(1, ["adb", "install"],
                                                           stderr="INSTALL_FAILED_UPDATE_INCOMPATIBLE")
        with self.assertRaises(subprocess.CalledProcessError):
            deploy.install("pixel", self.apk, plan["plan"])
        self.assertEqual(self.install_calls, [("0", "-r")])


if __name__ == "__main__":
    unittest.main()
