#!/usr/bin/env python3
"""Install the built WeatherWidget priv-app, permission XML and launcher overlay on DHU1."""
import argparse
import hashlib
from ipaddress import AddressValueError, IPv4Address
import os
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET

PROJECT = Path(__file__).resolve().parent
WIDGET = "me.elizarov.weather"
OVERLAY = WIDGET + ".overlay"
LAUNCHER = "com.flyme.auto.launcher"
STOCK_WEATHER = "com.flyme.auto.weather"
SYSTEM_APK = "/system/priv-app/WeatherWidget/WeatherWidget.apk"
SYSTEM_OVERLAY = "/system/app/WeatherWidgetOverlay/WeatherWidgetOverlay.apk"
SYSTEM_PERMISSIONS = "/system/etc/permissions/privapp-permissions-weather.xml"
PERMISSIONS = ("android.car.permission.CAR_VENDOR_EXTENSION", "android.permission.WRITE_SECURE_SETTINGS")
FILES = {
    "weather-widget.apk": (PROJECT / "widget/build/outputs/apk/release/widget-release.apk", SYSTEM_APK),
    "weather-overlay.apk": (PROJECT / "overlay/build/weather-overlay.apk", SYSTEM_OVERLAY),
    "privapp-permissions-weather.xml": (PROJECT / "tools/privapp-permissions-weather.xml", SYSTEM_PERMISSIONS),
}


def log(message):
    print(message, flush=True)


def run(command, *, capture=False, timeout=30, input_text=None, progress=None):
    with subprocess.Popen(list(map(str, command)), text=True,
                          stdout=subprocess.PIPE if capture else None,
                          stderr=subprocess.STDOUT,
                          stdin=subprocess.PIPE if input_text is not None else None) as process:
        started = time.monotonic()
        try:
            while True:
                remaining = timeout - (time.monotonic() - started)
                if remaining <= 0:
                    raise RuntimeError(f"Команда не завершилась за {timeout} с")
                try:
                    output, _ = process.communicate(input_text, timeout=min(remaining, 5) if progress else remaining)
                    break
                except subprocess.TimeoutExpired:
                    input_text = None
                    if progress:
                        log(f"  {progress} ({int(time.monotonic() - started)} с)")
        finally:
            if process.poll() is None:
                process.kill()
                process.communicate()
        if process.returncode:
            detail = (output or "").strip()
            hints = {
                "unauthorized": "Подтвердите разрешение ADB на устройстве.",
                "INSTALL_FAILED_UPDATE_INCOMPATIBLE": "Подписи отличаются: восстановите прежний каталог signing/.",
                "INSTALL_FAILED_VERSION_DOWNGRADE": "На устройстве установлена более новая версия.",
                "INSTALL_FAILED_INSUFFICIENT_STORAGE": "Недостаточно места на устройстве.",
            }
            hint = next((value for key, value in hints.items() if key.lower() in detail.lower()), "")
            raise RuntimeError(f"Код завершения {process.returncode}. {hint}\n{detail}".strip())
    return output.strip() if capture else None


def wifi_serial():
    if sys.platform != "darwin":
        raise RuntimeError("Автоопределение Wi-Fi поддерживается на macOS. Укажите --serial.")
    ports = run(["/usr/sbin/networksetup", "-listallhardwareports"], capture=True, timeout=8)
    wifi = re.search(r"(?m)^Hardware Port: (?:Wi-Fi|AirPort)\nDevice: (en\d+)\s*$", ports)
    if not wifi:
        raise RuntimeError("Не найден интерфейс Wi-Fi. Подключитесь к Wi-Fi автомобиля или укажите --serial.")
    # A VPN can own the global default route; use the route scoped to Wi-Fi.
    route = run(["/sbin/route", "-n", "get", "-ifscope", wifi[1], "-inet", "default"], capture=True, timeout=5)
    gateway = re.search(r"(?m)^\s*gateway:\s*([0-9.]+)\s*$", route)
    if not gateway:
        raise RuntimeError("У сети Wi-Fi нет IPv4-шлюза. Укажите --serial.")
    return f"{IPv4Address(gateway[1])}:5555"


def normalize_serial(value):
    try:
        return f"{IPv4Address(value)}:5555"
    except AddressValueError:
        if not value or value.startswith("-") or any(c.isspace() for c in value):
            raise ValueError("Некорректный ADB serial")
        return value


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def package_flags(dump):
    # Updated system apps also have a hidden factory entry: inspect the active package only.
    return dump.split("Hidden system packages:", 1)[0]


def has_flag(dump, flag):
    return bool(re.search(r"(?:pkgFlags|flags|privateFlags|privatePkgFlags)=\[[^\]]*\b"
                          + re.escape(flag) + r"\b", package_flags(dump)))


def version_code(dump):
    match = re.search(r"(?m)^\s*versionCode=(\d+)\b", package_flags(dump))
    if not match:
        raise RuntimeError("Package Manager не сообщил versionCode установленного пакета")
    return int(match[1])


def granted(dump, permission, user):
    active = package_flags(dump)
    sections = re.split(r"(?m)^\s*User (\d+):", active)
    selected = sections[0]
    for index in range(1, len(sections), 2):
        if sections[index] == str(user):
            selected += sections[index + 1]
    result = False
    for line in selected.splitlines():
        match = re.match(r"\s*" + re.escape(permission) + r": granted=(true|false)\b", line)
        owner = re.search(r"\buserId=(\d+)\b", line)
        if match and (not owner or owner[1] == str(user)):
            result = match[1] == "true"
    return result


def enabled_state(dump, user):
    section = re.search(r"(?m)^\s*User " + re.escape(str(user)) + r":([^\n]*)", package_flags(dump))
    state = re.search(r"\benabled=([0-4])\b", section[1]) if section else None
    if not state:
        raise RuntimeError(f"Package Manager не сообщил состояние AutoWeather в профиле {user}")
    return int(state[1])


class Device:
    def __init__(self, adb, serial):
        self.adb, self.serial = str(adb), serial
        self.step, self.number = "подготовка", 0

    def stage(self, message):
        self.step = message
        self.number += 1
        log(f"\n[{self.number}] {message}")

    def command(self, *args, serial=None, **kwargs):
        return run([self.adb, "-s", serial or self.serial, *args], **kwargs)

    def shell(self, *args, **kwargs):
        return self.command("shell", "-T", shlex.join(map(str, args)), capture=True, **kwargs)

    def root(self, script, *, init_mounts=False, **kwargs):
        if init_mounts:
            quoted = shlex.quote(script)
            script = ('set -e; if [ "$(readlink /proc/1/ns/mnt)" = "$(readlink /proc/self/ns/mnt)" ]; '
                      'then exec /system/bin/sh -c ' + quoted +
                      '; else exec nsenter -t 1 -m -- /system/bin/sh -c ' + quoted + '; fi')
        return self.shell("su", "0", "sh", "-c", script, **kwargs)

    def prop(self, name):
        return self.shell("getprop", name, timeout=5)

    def probe(self, *args, serial=None):
        try:
            return self.command(*args, serial=serial, capture=True, timeout=5)
        except RuntimeError:
            return ""

    def connect(self, serial):
        return run([self.adb, "connect", serial], capture=True, timeout=8)

    def identity(self):
        identity = (self.prop("ro.serialno"), self.prop("ro.build.fingerprint"))
        if not all(identity):
            raise RuntimeError("Не удалось определить серийный номер и прошивку DHU1")
        return identity

    def user(self):
        user = self.shell("am", "get-current-user", timeout=8)
        if not re.fullmatch(r"[1-9]\d*", user):
            raise RuntimeError(f"Не найден активный профиль водителя: {user!r}. Дождитесь загрузки рабочего экрана.")
        return user

    def package_path(self, package, user, *, fallback=False):
        result = ""
        for profile in dict.fromkeys([user, "0"] if fallback else [user]):
            try:
                result = self.shell("pm", "path", "--user", profile, package)
            except RuntimeError:
                if not fallback:
                    raise
                continue
            paths = [line.removeprefix("package:") for line in result.splitlines() if line.startswith("package:")]
            if len(paths) == 1:
                return paths[0]
        raise RuntimeError(f"Ожидался один APK пакета {package} в профиле {user}: {result}")

    def disable_stock_weather(self, user):
        if self.user() != user:
            raise RuntimeError("Активный профиль сменился; штатный AutoWeather не отключён. Повторите установку.")
        installed = self.shell("pm", "list", "packages", "--user", user, STOCK_WEATHER)
        if f"package:{STOCK_WEATHER}" not in installed.splitlines():
            log(f"  {STOCK_WEATHER}: не установлен в профиле {user}; отключение не требуется.")
            return
        previous = enabled_state(self.shell("dumpsys", "package", STOCK_WEATHER), user)
        if previous in (2, 3):
            log(f"  {STOCK_WEATHER}: уже отключён в профиле {user} (enabled={previous}); состояние сохранено.")
            return
        # disabled-until-used (4) can be awakened by an explicit client; use disabled-user (3).
        restore = "default-state" if previous == 0 else "enable" if previous == 1 else "disable-until-used"
        log(f"  Исходное состояние {STOCK_WEATHER}: enabled={previous}, профиль {user}.")
        log(f"  Восстановление исходного состояния: pm {restore} --user {user} {STOCK_WEATHER}")
        if self.user() != user:
            raise RuntimeError("Активный профиль сменился; штатный AutoWeather не отключён. Повторите установку.")
        log("  " + self.shell("pm", "disable-user", "--user", user, STOCK_WEATHER))
        if enabled_state(self.shell("dumpsys", "package", STOCK_WEATHER), user) != 3:
            raise RuntimeError(f"Package Manager не подтвердил disabled-user для {STOCK_WEATHER} в профиле {user}")
        log(f"  {STOCK_WEATHER}: отключён через disable-user только в профиле {user}; APK и данные сохранены.")

    def launcher_pids(self):
        pids = self.root("pidof " + LAUNCHER + " || true")
        if pids and not re.fullmatch(r"\d+(?: \d+)*", pids):
            raise RuntimeError(f"Неожиданный PID лаунчера: {pids!r}")
        return set(pids.split())

    def restart_launcher(self, user):
        old = self.launcher_pids()
        if old:
            self.root("kill -TERM " + " ".join(sorted(old)))
            deadline = time.monotonic() + 15
            while self.launcher_pids() & old:
                if time.monotonic() >= deadline:
                    raise RuntimeError("Прежний процесс Flyme Launcher не завершился после TERM")
                time.sleep(0.5)
            log("  Прежний процесс лаунчера завершён.")
        result = self.shell("am", "start", "-W", "--user", user, "-a", "android.intent.action.MAIN",
                            "-c", "android.intent.category.HOME", "-p", LAUNCHER,
                            timeout=45, progress="Запускаем домашний экран Flyme")
        if not re.search(r"(?m)^Status: ok\s*$", result):
            raise RuntimeError(f"Android не подтвердил запуск лаунчера:\n{result}")
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            current = self.launcher_pids()
            if current and not current & old:
                log(f"  Flyme Launcher запущен: PID {' '.join(sorted(current))}, профиль {user}.")
                return
            time.sleep(0.5)
        raise RuntimeError("Не найден новый процесс Flyme Launcher после запуска HOME")

    def restart_framework(self, identity, timeout):
        previous = self.shell("pidof", "zygote64", "zygote")
        if not re.fullmatch(r"\d+(?: \d+)*", previous):
            raise RuntimeError("Не удалось определить процесс zygote перед перезапуском")
        log("Перезапуск Android framework прервёт интерфейс и может отключить ADB/Wi-Fi.")
        try:
            self.root("setprop ctl.restart zygote", timeout=10)
        except RuntimeError as error:
            log(f"Связь прервалась при запросе перезапуска: {error}. Ожидаем новый zygote.")
        started = time.monotonic()
        next_report = started
        while time.monotonic() - started < timeout:
            candidates = [self.serial]
            if ":" in self.serial:
                try:
                    candidates.insert(0, wifi_serial())
                except (RuntimeError, ValueError, OSError):
                    pass
            for endpoint in dict.fromkeys(candidates):
                if self.probe("get-state", serial=endpoint) != "device":
                    if ":" not in endpoint:
                        continue
                    try:
                        self.connect(endpoint)
                    except RuntimeError:
                        continue
                info = self.probe("shell", "getprop ro.vendor.dhu; getprop ro.serialno; getprop ro.build.fingerprint",
                                  serial=endpoint).splitlines()
                if info != ["1", *identity]:
                    continue
                current = self.probe("shell", "pidof zygote64 zygote", serial=endpoint)
                user = self.probe("shell", "am get-current-user", serial=endpoint)
                if not current or current == previous or not re.fullmatch(r"[1-9]\d*", user):
                    continue
                if not self.probe("shell", f"pm path --user {user} {LAUNCHER}", serial=endpoint).startswith("package:"):
                    continue
                self.serial = endpoint
                log(f"Android framework запущен, DHU1 и прошивка совпадают; ADB: {endpoint}, профиль {user}.")
                return
            if time.monotonic() >= next_report:
                log(f"  Ждём новый zygote, ADB и профиль водителя ({int(time.monotonic() - started)} с)")
                next_report = time.monotonic() + 10
            time.sleep(2)
        raise RuntimeError(f"Android framework не вернулся за {timeout} с. Проверьте Wi-Fi и повторите установку.")


def apk_info(sdk, path, expected, *, require_permissions=False):
    tools = sdk / "build-tools/36.0.0"
    badging = run([tools / "aapt2", "dump", "badging", path], capture=True)
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)'", badging, re.M)
    certs = run([tools / "apksigner", "verify", "--print-certs", path], capture=True)
    cert = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})", certs)
    if not package or package[1] != expected or not cert:
        raise RuntimeError(f"Неожиданный пакет или подпись в {path.name}; ожидается {expected}")
    if require_permissions and any(f"uses-permission: name='{name}'" not in badging for name in PERMISSIONS):
        raise RuntimeError("APK виджета не запрашивает оба системных разрешения из README; пересоберите приложение")
    return int(package[2]), cert[1]


def require_privileged_install(dump, package):
    if not has_flag(dump, "SYSTEM") or (package == WIDGET and not has_flag(dump, "PRIVILEGED")):
        raise RuntimeError(f"{package}: найдена обычная установка. Этот скрипт устанавливает только системный комплект; "
                           "переход из /data/app в priv-app не выполняется.")
    expected = str(Path(SYSTEM_APK if package == WIDGET else SYSTEM_OVERLAY).parent)
    for path in re.findall(r"(?m)^\s*codePath=(\S+)", dump):
        if path != expected and not path.startswith("/data/app/"):
            raise RuntimeError(f"Неожиданный системный путь {package}: {path}; ожидается {expected}")


def install(device, sdk, args):
    device.stage("Проверка готового комплекта сборки")
    for name, (path, target) in FILES.items():
        if not path.is_file() or not path.stat().st_size:
            raise RuntimeError(f"Нет {path}. Подготовьте APK по разделу «Сборка» README: ./tools/build.sh")
        log(f"  {name} → {target}")
    allowlist = ET.parse(FILES["privapp-permissions-weather.xml"][0]).getroot()
    allowed = {entry.get("name") for group in allowlist.findall("privapp-permissions")
               if group.get("package") == WIDGET for entry in group.findall("permission")}
    if not set(PERMISSIONS) <= allowed:
        raise RuntimeError("XML priv-app не содержит оба обязательных разрешения WeatherWidget")
    app_info = apk_info(sdk, FILES["weather-widget.apk"][0], WIDGET, require_permissions=True)
    overlay_info = apk_info(sdk, FILES["weather-overlay.apk"][0], OVERLAY)
    if app_info[1] != overlay_info[1]:
        raise RuntimeError("Виджет и overlay должны быть подписаны одним release-ключом")
    hashes = {name: digest(path) for name, (path, _) in FILES.items()}

    device.stage(f"Подключение к {device.serial} и проверка DHU1")
    if device.probe("get-state") != "device" and ":" in device.serial:
        log(device.connect(device.serial))
    if device.prop("ro.vendor.dhu") != "1":
        raise RuntimeError("Выбранное устройство не является передним блоком DHU1")
    identity = device.identity()
    if device.root("id -u") != "0":
        raise RuntimeError("Для установки priv-app нужен доступ root через su 0")
    user = device.user()
    device.package_path(LAUNCHER, user)
    log(f"  DHU1: {identity[0]}\n  Прошивка: {identity[1]}\n  Активный профиль: {user}\n  Root: доступен")

    device.stage("Проверка существующих системных пакетов и подписей")
    registered = set(re.findall(r"(?m)^package:(\S+)$", device.shell("pm", "list", "packages", "-u", WIDGET)))
    needs_scan = not {WIDGET, OVERLAY} <= registered
    with tempfile.TemporaryDirectory(prefix="weather-install-") as temporary:
        temp = Path(temporary)
        for package, info in ((WIDGET, app_info), (OVERLAY, overlay_info)):
            if package in registered:
                dump = device.shell("dumpsys", "package", package)
                require_privileged_install(dump, package)
                # Files may already have been copied by an interrupted installer while
                # Package Manager still describes the APK from before the framework scan.
                managed_version = version_code(dump)
                if managed_version > info[0]:
                    raise RuntimeError(f"{package}: Android зарегистрировал более новую версию {managed_version}")
                needs_scan |= managed_version != info[0]
                if package == WIDGET and not all(granted(dump, permission, user) for permission in PERMISSIONS):
                    needs_scan = True
                remote = device.package_path(package, user, fallback=True)
                apk = temp / (package + ".apk")
                device.command("pull", remote, apk, timeout=90, progress=f"Проверяем {package}")
                version, certificate = apk_info(sdk, apk, package)
                if certificate != info[1]:
                    raise RuntimeError(f"Подпись {package} отличается от сборки. Восстановите прежний signing/.")
                if version > info[0]:
                    raise RuntimeError(f"{package}: установлен versionCode={version}, сборка={info[0]}; понижение не выполняется")
                log(f"  {package}: системная установка, подпись совпадает")
            else:
                log(f"  {package}: первая системная установка")

        device.stage("Сверка трёх файлов в /system")
        changed = False
        for name, (_, target) in FILES.items():
            state = device.root('if [ -f ' + shlex.quote(target) + ' ]; then sha256sum ' + shlex.quote(target)
                                + '; else echo missing; fi', init_mounts=True)
            equal = state.split()[0] == hashes[name] if state else False
            changed |= not equal
            log(f"  {'совпадает' if equal else 'будет установлен'}: {target}")

        if changed:
            device.stage("Размещение APK, overlay и XML разрешений в /system")
            remote = device.shell("mktemp", "-d", "/data/local/tmp/weather-install.XXXXXXXX")
            if not re.fullmatch(r"/data/local/tmp/weather-install\.[A-Za-z0-9]+", remote):
                raise RuntimeError(f"Не удалось создать временный каталог: {remote!r}")
            try:
                for name, (path, _) in FILES.items():
                    log(f"  Передача {name}: {path.stat().st_size:,} байт, SHA-256 {hashes[name]}")
                    device.command("push", path, remote + "/" + name, timeout=90, progress=f"Передаём {name}")
                checksums = temp / "SHA256SUMS"
                checksums.write_text("".join(f"{value}  {name}\n" for name, value in hashes.items()))
                device.command("push", checksums, remote + "/SHA256SUMS")
                log(device.root("exec /system/bin/sh -s -- " + shlex.quote(remote), init_mounts=True,
                                input_text=(PROJECT / "tools/install-system.sh").read_text(), timeout=120,
                                progress="Размещаем файлы и выставляем права"))
            finally:
                try:
                    device.shell("rm", "-rf", remote)
                except RuntimeError as error:
                    log(f"  Временный каталог {remote} не удалён: {error}")
        else:
            log("  Все системные файлы уже совпадают со сборкой.")

        if changed or needs_scan:
            device.stage("Перезапуск Android framework для обнаружения системных файлов")
            device.restart_framework(identity, args.boot_timeout)
            user = device.user()

        device.stage(f"Регистрация и проверка пакетов в профиле {user}")
        for package, name in ((WIDGET, "weather-widget.apk"), (OVERLAY, "weather-overlay.apk")):
            log(device.shell("pm", "install-existing", "--user", user, package))
            require_privileged_install(device.shell("dumpsys", "package", package), package)
            path = device.package_path(package, user)
            if device.shell("sha256sum", path).split()[0] != hashes[name]:
                # This is an update of an already privileged package, never a user-app migration.
                device.command("install", "--no-incremental", "-r", "--user", user, FILES[name][0],
                               timeout=120, progress=f"Android обновляет {package}")
                path = device.package_path(package, user)
                if device.shell("sha256sum", path).split()[0] != hashes[name]:
                    raise RuntimeError(f"Установленный {package} отличается от сборки")
            log(f"  {package}: APK проверен по SHA-256")
            expected_version = app_info[0] if package == WIDGET else overlay_info[0]
            if version_code(device.shell("dumpsys", "package", package)) != expected_version:
                raise RuntimeError(f"Package Manager не зарегистрировал новую версию {package}")
        dump = device.shell("dumpsys", "package", WIDGET)
        for permission in PERMISSIONS:
            if not granted(dump, permission, user):
                raise RuntimeError(f"Системное разрешение не выдано: {permission}. Проверьте XML и системный статус пакета.")
            log(f"  Выдано {permission}")

        device.stage("Выдача разрешений геолокации")
        for permission in ("ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION"):
            full = "android.permission." + permission
            device.shell("pm", "grant", "--user", user, WIDGET, full)
            log(f"  Выдано {full}")

        device.stage("Включение overlay и обновление Flyme Launcher")
        device.shell("cmd", "overlay", "enable", "--user", user, OVERLAY)
        overlays = device.shell("cmd", "overlay", "list", "--user", user, LAUNCHER)
        if not re.search(r"(?m)^\s*\[x\]\s+" + re.escape(OVERLAY) + r"\s*$", overlays):
            raise RuntimeError(f"Overlay не активен:\n{overlays}")
        log(f"  Overlay {OVERLAY}: включён")
        device.shell("am", "broadcast", "--user", user, "-a", "me.elizarov.weather.UPDATE_MINUTE",
                     "-n", WIDGET + "/.WeatherWidgetProvider")
        device.restart_launcher(user)
        device.stage(f"Отключение штатного AutoWeather в профиле {user}")
        device.disable_stock_weather(user)
    log(f"\nГотово. WeatherWidget установлен как priv-app; overlay и разрешения проверены. ADB: {device.serial}")


def main(argv=None):
    parser = argparse.ArgumentParser(description="Установка готовой сборки WeatherWidget в priv-app DHU1")
    target = parser.add_mutually_exclusive_group()
    target.add_argument("--serial", help="ADB serial, IPv4 или IP:порт; для IPv4 используется порт 5555")
    target.add_argument("--auto", action="store_true", help="Шлюз Wi-Fi на Mac (режим по умолчанию)")
    parser.add_argument("--adb", type=Path, help="Путь к adb")
    parser.add_argument("--boot-timeout", type=int, default=240, help="Ожидание framework и Wi-Fi после перезапуска, секунды")
    args = parser.parse_args(argv)
    if args.boot_timeout <= 0:
        parser.error("--boot-timeout должен быть больше нуля")
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path.home() / "Library/Android/sdk")
    adb = args.adb or (sdk / "platform-tools/adb" if (sdk / "platform-tools/adb").is_file() else shutil.which("adb"))
    if not adb:
        parser.error("Не найден adb; укажите --adb или ANDROID_HOME")
    studio = Path("/Applications/Android Studio.app/Contents/jbr/Contents/Home")
    if not os.environ.get("JAVA_HOME") and studio.is_dir():
        os.environ["JAVA_HOME"] = str(studio)
        os.environ["PATH"] = str(studio / "bin") + os.pathsep + os.environ.get("PATH", "")
    device = None
    try:
        serial = normalize_serial(args.serial) if args.serial else wifi_serial()
        log(f"{'Выбранное устройство' if args.serial else 'Шлюз Wi-Fi'}: {serial}")
        device = Device(adb, serial)
        install(device, sdk, args)
    except (RuntimeError, OSError, ValueError, IndexError, ET.ParseError) as error:
        stage = f"«{device.step}» [{device.serial}]" if device else "автоопределения адреса"
        print(f"\nОшибка на этапе {stage}:\n{error}", file=sys.stderr, flush=True)
        return 1
    except KeyboardInterrupt:
        print("\nУстановка прервана пользователем.", file=sys.stderr, flush=True)
        return 130
    return 0


if __name__ == "__main__":
    sys.exit(main())
