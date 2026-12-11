"""Installer control flow and filesystem rollback, without writing to an Android device."""
from contextlib import ExitStack
import hashlib
import importlib.util
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

PROJECT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("weather_install", PROJECT / "install.py")
installer = importlib.util.module_from_spec(spec)
spec.loader.exec_module(installer)


def dump(privileged=True, permission=True, version=10):
    flags = "SYSTEM HAS_CODE UPDATED_SYSTEM_APP" if privileged else "HAS_CODE"
    return (f"versionCode={version} minSdk=30 targetSdk=30\nflags=[ {flags} ]\nprivateFlags=[ {'PRIVILEGED' if privileged else ''} ]\n"
            "android.car.permission.CAR_VENDOR_EXTENSION: granted=true\n"
            f"android.permission.WRITE_SECURE_SETTINGS: granted={str(permission).lower()}\nUser 10: installed=true\n")


class FakeDevice:
    def __init__(self, *, present=True, privileged=True, permission=True, version=10,
                 stock_installed=True, stock_enabled=0):
        self.serial = "test:5555"
        self.present, self.privileged, self.permission = present, privileged, permission
        self.version = version
        self.stock_installed, self.stock_enabled = stock_installed, stock_enabled
        self.events = []
        self.hashes = {target: installer.digest(path) for path, target in installer.FILES.values()}

    def stage(self, message):
        self.events.append(("stage", message))

    def prop(self, key):
        return "1"

    def probe(self, *args):
        return "device"

    def identity(self):
        return "SERIAL", "FINGERPRINT"

    def user(self):
        return "10"

    def root(self, command, **kwargs):
        self.events.append(("root", command))
        if command == "id -u":
            return "0"
        if command.startswith("if [ -f"):
            if not self.present:
                return "missing"
            return next(value + "  " + target for target, value in self.hashes.items() if target in command)
        if command.startswith("exec /system/bin/sh -s"):
            self.events.append(("write-system", kwargs["input_text"]))
        return ""

    def shell(self, *args, **kwargs):
        self.events.append(tuple(args))
        if args[:3] == ("pm", "list", "packages"):
            if args[-1] == installer.STOCK_WEATHER:
                return f"package:{installer.STOCK_WEATHER}" if self.stock_installed else ""
            return f"package:{installer.WIDGET}\npackage:{installer.OVERLAY}" if self.present else ""
        if args[:2] == ("dumpsys", "package"):
            if args[-1] == installer.STOCK_WEATHER:
                return ("User 0: installed=true enabled=1\n"
                        f"User 10: installed=true enabled={self.stock_enabled}\n"
                        "User 12: installed=true enabled=1\n")
            return dump(self.privileged, self.permission, self.version)
        if args[:2] == ("pm", "disable-user"):
            self.stock_enabled = 3
            return f"Package {args[-1]} new state: disabled-user"
        if args[0] == "mktemp":
            return "/data/local/tmp/weather-install.TEST1234"
        if args[0] == "sha256sum":
            return self.hashes[args[1]] + "  " + args[1]
        if args[:3] == ("cmd", "overlay", "list"):
            return "[x] " + installer.OVERLAY
        return "Success"

    def command(self, *args, **kwargs):
        self.events.append(tuple(args))
        if args[0] == "pull":
            Path(args[2]).write_bytes(b"installed-apk")

    def package_path(self, package, user, **kwargs):
        return installer.SYSTEM_APK if package == installer.WIDGET else installer.SYSTEM_OVERLAY

    def restart_framework(self, identity, timeout):
        self.events.append(("restart",))
        self.present, self.permission = True, True
        self.version = 10

    def restart_launcher(self, user):
        self.events.append(("restart-launcher", user))

    def disable_stock_weather(self, user):
        installer.Device.disable_stock_weather(self, user)


class InstallerTests(unittest.TestCase):
    def test_wifi_gateway_uses_wifi_scope_instead_of_vpn_default(self):
        responses = ["Hardware Port: Wi-Fi\nDevice: en7\nEthernet Address: 00:11:22:33:44:55\n",
                     "   gateway: 192.168.9.1\n"]
        with patch.object(installer.sys, "platform", "darwin"), patch.object(installer, "run", side_effect=responses) as run:
            self.assertEqual(installer.wifi_serial(), "192.168.9.1:5555")
            self.assertEqual(run.call_args.args[0], ["/sbin/route", "-n", "get", "-ifscope", "en7", "-inet", "default"])

    def test_target_normalization_and_missing_wifi(self):
        self.assertEqual(installer.normalize_serial("192.168.1.1"), "192.168.1.1:5555")
        self.assertEqual(installer.normalize_serial("USB-SERIAL"), "USB-SERIAL")
        self.assertEqual(installer.normalize_serial("192.168.1.1:6666"), "192.168.1.1:6666")
        with patch.object(installer.sys, "platform", "darwin"), patch.object(installer, "run", return_value="Hardware Port: Ethernet\nDevice: en0\n"):
            with self.assertRaisesRegex(RuntimeError, "Wi-Fi"):
                installer.wifi_serial()

    def test_permissions_use_active_package_and_correct_user(self):
        permission = installer.PERMISSIONS[1]
        text = (f"{permission}: granted=false\n{permission}: granted=true, userId=11\n"
                f"User 10: installed=true\nHidden system packages:\n{permission}: granted=true\n")
        self.assertFalse(installer.granted(text, permission, "10"))
        self.assertTrue(installer.granted(text, permission, "11"))
        self.assertTrue(installer.granted(text.replace("userId=11", "userId=10"), permission, "10"))
        with self.assertRaises(RuntimeError):
            installer.require_privileged_install("flags=[ HAS_CODE ]\nHidden system packages:\n" + dump(), installer.WIDGET)

    def test_existing_privapp_apk_can_predate_the_new_permission(self):
        badging = f"package: name='{installer.WIDGET}' versionCode='9' versionName='0.3.0'\n"
        certificate = "Signer #1 certificate SHA-256 digest: " + "a" * 64
        with patch.object(installer, "run", side_effect=[badging, certificate]):
            self.assertEqual(installer.apk_info(Path('sdk'), Path('old.apk'), installer.WIDGET), (9, 'a' * 64))
        with patch.object(installer, "run", side_effect=[badging, certificate]):
            with self.assertRaisesRegex(RuntimeError, "системных разрешения"):
                installer.apk_info(Path('sdk'), Path('old.apk'), installer.WIDGET, require_permissions=True)

    def test_reconnect_never_switches_to_a_different_car_at_new_gateway(self):
        device = installer.Device("adb", "192.168.1.1:5555")
        def probe(*args, serial=None):
            if args[0] == "get-state":
                return "device"
            command = args[1]
            if command.startswith("getprop"):
                return "1\nWRONG\nFINGERPRINT" if serial == "192.168.2.1:5555" else "1\nSERIAL\nFINGERPRINT"
            if command.startswith("pidof"):
                return "200"
            if command.startswith("am "):
                return "10"
            return "package:/system/app/AutoLauncher/AutoLauncher.apk"
        with patch.object(device, "shell", return_value="100"), patch.object(device, "root"), \
                patch.object(device, "probe", side_effect=probe), patch.object(installer, "wifi_serial", return_value="192.168.2.1:5555"), \
                patch.object(installer, "log"):
            device.restart_framework(("SERIAL", "FINGERPRINT"), 5)
        self.assertEqual(device.serial, "192.168.1.1:5555")

    def test_launcher_restart_starts_home_and_waits_for_new_process(self):
        device = installer.Device("adb", "test:5555")
        with patch.object(device, "launcher_pids", side_effect=[{"100"}, set(), {"200"}]), \
                patch.object(device, "root") as root, patch.object(device, "shell", return_value="Status: ok\n") as shell, \
                patch.object(installer, "log"):
            device.restart_launcher("12")
            root.assert_called_once_with("kill -TERM 100")
            self.assertIn("android.intent.category.HOME", shell.call_args.args)
            self.assertIn(installer.LAUNCHER, shell.call_args.args)

    def test_stock_weather_disable_targets_only_active_profile_and_is_idempotent(self):
        device = FakeDevice()
        with patch.object(installer, "log") as output:
            device.disable_stock_weather("10")
            device.disable_stock_weather("10")
        commands = [event for event in device.events if event[:2] == ("pm", "disable-user")]
        self.assertEqual(commands, [("pm", "disable-user", "--user", "10", installer.STOCK_WEATHER)])
        self.assertEqual(device.stock_enabled, 3)
        self.assertTrue(any("pm default-state --user 10" in call.args[0] for call in output.call_args_list))

    def test_stock_weather_absent_or_disabled_needs_no_change(self):
        for options in ({"stock_installed": False}, {"stock_enabled": 2}, {"stock_enabled": 3}):
            with self.subTest(options=options), patch.object(installer, "log"):
                device = FakeDevice(**options)
                device.disable_stock_weather("10")
                self.assertFalse(any(event[:2] == ("pm", "disable-user") for event in device.events))

    def test_disabled_until_used_is_replaced_by_disabled_user_with_restore_command(self):
        device = FakeDevice(stock_enabled=4)
        with patch.object(installer, "log") as output:
            device.disable_stock_weather("10")
        self.assertEqual(device.stock_enabled, 3)
        self.assertTrue(any("pm disable-until-used --user 10" in call.args[0] for call in output.call_args_list))

    def test_profile_switch_prevents_stock_weather_disable(self):
        device = FakeDevice()
        with patch.object(device, "user", side_effect=["10", "12"]), patch.object(installer, "log"):
            with self.assertRaisesRegex(RuntimeError, "профиль сменился"):
                device.disable_stock_weather("10")
        self.assertEqual(device.stock_enabled, 0)
        self.assertFalse(any(event[:2] == ("pm", "disable-user") for event in device.events))

    def test_stock_weather_disable_requires_confirmed_package_state(self):
        device = FakeDevice()
        original = device.shell
        def shell(*args):
            if args[:2] == ("pm", "disable-user"):
                return "Success"  # Package Manager did not actually change the user setting.
            return original(*args)
        with patch.object(device, "shell", side_effect=shell), patch.object(installer, "log"):
            with self.assertRaisesRegex(RuntimeError, "не подтвердил disabled-user"):
                device.disable_stock_weather("10")

    def test_enabled_state_ignores_other_profiles_and_hidden_package(self):
        text = ("User 0: installed=true enabled=1\nUser 12: installed=true enabled=0\n"
                "Hidden system packages:\nUser 12: installed=true enabled=3\n")
        self.assertEqual(installer.enabled_state(text, "12"), 0)
        with self.assertRaisesRegex(RuntimeError, "не сообщил состояние"):
            installer.enabled_state(text, "10")

    def fixture(self, stack):
        root = Path(stack.enter_context(tempfile.TemporaryDirectory()))
        (root / "tools").mkdir()
        (root / "tools/install-system.sh").write_text((PROJECT / "tools/install-system.sh").read_text())
        files = {}
        for name, (original, target) in installer.FILES.items():
            local = root / name
            local.write_bytes(original.read_bytes() if name.endswith(".xml") else b"new-apk")
            files[name] = local, target
        stack.enter_context(patch.object(installer, "PROJECT", root))
        stack.enter_context(patch.object(installer, "FILES", files))
        stack.enter_context(patch.object(installer, "apk_info", return_value=(10, "certificate")))
        stack.enter_context(patch.object(installer, "log"))

    def test_first_install_stages_three_files_then_registers_after_framework_scan(self):
        with ExitStack() as stack:
            self.fixture(stack)
            device = FakeDevice(present=False)
            installer.install(device, Path("sdk"), SimpleNamespace(boot_timeout=10))
            self.assertEqual(len([event for event in device.events if event[0] == "write-system"]), 1)
            self.assertEqual(len([event for event in device.events if event[0] == "push"]), 4)
            restart = device.events.index(("restart",))
            registration = device.events.index(("pm", "install-existing", "--user", "10", installer.WIDGET))
            self.assertLess(restart, registration)
            self.assertFalse(any(event[0] == "install" for event in device.events))

    def test_repeated_privapp_install_avoids_system_write_and_framework_restart(self):
        with ExitStack() as stack:
            self.fixture(stack)
            device = FakeDevice()
            installer.install(device, Path("sdk"), SimpleNamespace(boot_timeout=10))
            self.assertFalse(any(event[0] in ("write-system", "restart", "install") for event in device.events))
            self.assertIn(("pm", "grant", "--user", "10", installer.WIDGET, "android.permission.ACCESS_BACKGROUND_LOCATION"), device.events)
            self.assertIn(("cmd", "overlay", "enable", "--user", "10", installer.OVERLAY), device.events)
            self.assertIn(("restart-launcher", "10"), device.events)
            disable = ("pm", "disable-user", "--user", "10", installer.STOCK_WEATHER)
            self.assertGreater(device.events.index(disable), device.events.index(("restart-launcher", "10")))
            for event in device.events:
                if event[:2] == ("pm", "install-existing") or event[0] == "install":
                    self.assertIn("--user", event)
                    self.assertEqual(event[event.index("--user") + 1], "10")

    def test_launcher_failure_leaves_stock_weather_enabled(self):
        with ExitStack() as stack:
            self.fixture(stack)
            device = FakeDevice()
            stack.enter_context(patch.object(device, "restart_launcher", side_effect=RuntimeError("HOME failed")))
            with self.assertRaisesRegex(RuntimeError, "HOME failed"):
                installer.install(device, Path("sdk"), SimpleNamespace(boot_timeout=10))
            self.assertEqual(device.stock_enabled, 0)
            self.assertFalse(any(event[:2] == ("pm", "disable-user") for event in device.events))

    def test_user_apk_is_rejected_without_writes_or_migration(self):
        with ExitStack() as stack:
            self.fixture(stack)
            device = FakeDevice(privileged=False)
            with self.assertRaisesRegex(RuntimeError, "обычная установка"):
                installer.install(device, Path("sdk"), SimpleNamespace(boot_timeout=10))
            self.assertFalse(any(event[0] in ("push", "install", "write-system", "restart") for event in device.events))

    def test_incomplete_permission_scan_is_recovered_by_framework_restart(self):
        with ExitStack() as stack:
            self.fixture(stack)
            device = FakeDevice(permission=False)
            installer.install(device, Path("sdk"), SimpleNamespace(boot_timeout=10))
            self.assertIn(("restart",), device.events)
            self.assertFalse(any(event[0] == "write-system" for event in device.events))

    def test_completed_copy_with_stale_package_metadata_still_restarts_framework(self):
        with ExitStack() as stack:
            self.fixture(stack)
            device = FakeDevice(version=9)
            installer.install(device, Path("sdk"), SimpleNamespace(boot_timeout=10))
            self.assertIn(("restart",), device.events)
            self.assertFalse(any(event[0] == "write-system" for event in device.events))

    def test_signature_conflict_stops_before_mutating_device(self):
        with ExitStack() as stack:
            self.fixture(stack)
            stack.enter_context(patch.object(installer, "apk_info", side_effect=[(10, "new"), (10, "new"), (10, "old")]))
            device = FakeDevice()
            with self.assertRaisesRegex(RuntimeError, "Подпись"):
                installer.install(device, Path("sdk"), SimpleNamespace(boot_timeout=10))
            self.assertFalse(any(event[0] in ("push", "install", "write-system", "restart") for event in device.events))


class SystemWorkerTests(unittest.TestCase):
    def execute_worker(self, root, *, fail_restore=False, bad_checksum=False, fresh=False, overlayfs=False):
        system, bundle, binary = root / "android", root / "bundle", root / "bin"
        bundle.mkdir(); binary.mkdir(); system.mkdir()
        targets = {"weather-widget.apk": system / "priv-app/WeatherWidget/WeatherWidget.apk",
                   "weather-overlay.apk": system / "app/WeatherWidgetOverlay/WeatherWidgetOverlay.apk",
                   "privapp-permissions-weather.xml": system / "etc/permissions/privapp-permissions-weather.xml"}
        for name, target in targets.items():
            if not fresh:
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(b"old-" + name.encode())
            (bundle / name).write_bytes(b"new-" + name.encode())
        (bundle / "SHA256SUMS").write_text("".join(f"{installer.digest(bundle / name)}  {name}\n" for name in targets))
        if bad_checksum:
            (bundle / "weather-widget.apk").write_bytes(b"corrupt")
        mounts = root / "mounts"
        mounts.write_text(f"none {system} {'overlay' if overlayfs else 'ext4'} ro,seclabel 0 0\n")
        commands = {
            "id": "echo 0", "getprop": "echo 1", "chown": ":", "sync": ":",
            "mount": ('echo "$*" >> "$TRACE"; '
                      'if [ "$OVERLAYFS" = 1 ] && [ "${BUSYBOX_ATTEMPT:-0}" != 1 ]; then echo busy >&2; exit 1; fi; '
                      'case "$*" in *,rw\ *) mode=rw;; *,ro\ *) mode=ro;; *) exit 1;; esac; '
                      'awk -v mode="$mode" \'{$4=mode",seclabel"; print}\' "$MOUNTS" > "$MOUNTS.new"; mv "$MOUNTS.new" "$MOUNTS"'),
            "restorecon": ('if [ "$1" = "$FAIL_TARGET" ] && [ ! -e "$FAILED_ONCE" ]; then '
                           'touch "$FAILED_ONCE"; exit 1; fi'),
        }
        for name, body in commands.items():
            path = binary / name; path.write_text("#!/bin/sh\n" + body + "\n"); path.chmod(0o755)
        if overlayfs:
            busybox = binary / "busybox"
            busybox.write_text('#!/bin/sh\necho "busybox $*" >> "$TRACE"\nshift\nexport BUSYBOX_ATTEMPT=1\nexec "$FAKE_MOUNT" "$@"\n')
            busybox.chmod(0o755)
        sha = binary / "sha256sum"
        sha.write_text("#!" + sys.executable + "\nimport hashlib,pathlib,sys\n"
                       "for line in pathlib.Path(sys.argv[2]).read_text().splitlines():\n"
                       " h,n=line.split(None,1)\n"
                       " if hashlib.sha256(pathlib.Path(n).read_bytes()).hexdigest()!=h:sys.exit(1)\n")
        sha.chmod(0o755)
        script = (PROJECT / "tools/install-system.sh").read_text().replace("/proc/mounts", str(mounts)).replace("/system", str(system))
        env = dict(os.environ, PATH=str(binary) + os.pathsep + os.environ.get("PATH", ""), TRACE=str(root / "trace"),
                   FAILED_ONCE=str(root / "failed-once"), FAIL_TARGET=str(targets["weather-overlay.apk"]) if fail_restore else "",
                   MOUNTS=str(mounts), OVERLAYFS=str(int(overlayfs)), FAKE_MOUNT=str(binary / "mount"))
        result = subprocess.run(["/bin/sh", "-s", "--", str(bundle)], input=script, text=True, capture_output=True, env=env)
        return result, targets, root / "trace"

    def test_verified_files_and_mount_mode_on_success(self):
        with tempfile.TemporaryDirectory() as temporary:
            result, targets, trace = self.execute_worker(Path(temporary))
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            for name, target in targets.items():
                self.assertEqual(target.read_bytes(), b"new-" + name.encode())
                self.assertEqual(target.stat().st_mode & 0o777, 0o644)
            self.assertIn("remount,ro", trace.read_text())

    def test_overlayfs_uses_busybox_bind_remount_and_restores_read_only(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            result, targets, trace = self.execute_worker(root, overlayfs=True)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("busybox mount -o remount,bind,rw", trace.read_text())
            self.assertIn("busybox mount -o remount,bind,ro", trace.read_text())
            self.assertIn(" ro,seclabel ", (root / "mounts").read_text())
            for name, target in targets.items():
                self.assertEqual(target.read_bytes(), b"new-" + name.encode())

    def test_mid_install_failure_restores_all_original_files_and_read_only_mount(self):
        with tempfile.TemporaryDirectory() as temporary:
            result, targets, trace = self.execute_worker(Path(temporary), fail_restore=True)
            self.assertNotEqual(result.returncode, 0)
            for name, target in targets.items():
                self.assertEqual(target.read_bytes(), b"old-" + name.encode())
            self.assertIn("remount,ro", trace.read_text())

    def test_corrupt_upload_never_remounts_or_overwrites_system(self):
        with tempfile.TemporaryDirectory() as temporary:
            result, targets, trace = self.execute_worker(Path(temporary), bad_checksum=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertFalse(trace.exists())
            for name, target in targets.items():
                self.assertEqual(target.read_bytes(), b"old-" + name.encode())

    def test_failed_first_install_removes_new_files(self):
        with tempfile.TemporaryDirectory() as temporary:
            result, targets, trace = self.execute_worker(Path(temporary), fail_restore=True, fresh=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertTrue(all(not path.exists() for path in targets.values()))
            self.assertIn("remount,ro", trace.read_text())


if __name__ == "__main__":
    unittest.main()
