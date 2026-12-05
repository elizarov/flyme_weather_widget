#!/system/bin/sh
# Called by install.py as root in Android init's mount namespace.
set -eu
fail() { echo "Ошибка DHU1: $*" >&2; exit 1; }
[ "$(id -u)" = 0 ] || fail 'Нужен root'
[ "$(getprop ro.vendor.dhu)" = 1 ] || fail 'Ожидался передний блок DHU1'
[ "$#" = 1 ] || fail 'Укажите каталог установочного комплекта'
source_dir=$1
app_dir=/system/priv-app/WeatherWidget
overlay_dir=/system/app/WeatherWidgetOverlay
permissions_dir=/system/etc/permissions
app=$app_dir/WeatherWidget.apk
overlay=$overlay_dir/WeatherWidgetOverlay.apk
permissions=$permissions_dir/privapp-permissions-weather.xml
for path in "$app_dir" "$overlay_dir" "$permissions_dir"; do
    [ ! -L "$path" ] || fail "Каталог является ссылкой: $path"
    [ ! -e "$path" ] || [ -d "$path" ] || fail "Ожидался каталог: $path"
done
for path in "$app" "$overlay" "$permissions"; do
    [ ! -L "$path" ] || fail "Файл является ссылкой: $path"
    [ ! -e "$path" ] || [ -f "$path" ] || fail "Ожидался обычный файл: $path"
done
for path in "$app_dir" "$overlay_dir"; do
    for existing in "$path/"*.apk; do
        [ ! -e "$existing" ] || [ "$existing" = "$app" ] || [ "$existing" = "$overlay" ] \
            || fail "Неожиданный APK в системном каталоге: $existing"
    done
done
echo 'DHU1: сверка SHA-256 перед записью в /system'
(cd "$source_dir" && sha256sum -c SHA256SUMS)
options=$(awk '$2=="/system" {print $4; exit}' /proc/mounts)
[ -n "$options" ] || fail 'Не найдена точка монтирования /system'
filesystem=$(awk '$2=="/system" {print $3; exit}' /proc/mounts)
remount_system() {
    if [ "$filesystem" = overlay ]; then
        # OverlayFS also backs other bind mounts (for example APEX). Change this
        # mount's read-only flag without remounting the shared filesystem superblock.
        # Android 12 Toybox can lose the bind flag on remount; BusyBox preserves it.
        if command -v busybox >/dev/null 2>&1; then
            busybox mount -o "remount,bind,$1" /system
        else
            mount -o "remount,bind,$1" /system
        fi
    else
        mount -o "remount,$1" /system
    fi
    actual=$(awk '$2=="/system" {print $4; exit}' /proc/mounts)
    case ",$actual," in
        *,$1,*) :;;
        *) echo "DHU1: режим /system не изменился на $1: $actual" >&2; return 1;;
    esac
}
remounted=0
temp=
complete=0
step='подготовка монтирования'
cleanup() {
    result=$?
    trap - EXIT
    if [ "$complete" = 0 ] && [ -n "$temp" ]; then
        echo "DHU1: ошибка на этапе «${step}»; восстанавливаем файлы этой попытки." >&2
        for name in app overlay permissions; do
            case "$name" in app) target=$app;; overlay) target=$overlay;; permissions) target=$permissions;; esac
            if [ -e "$temp/$name.touched" ]; then
                if [ -f "$temp/$name.backup" ]; then
                    mv -f "$temp/$name.backup" "$target" || result=1
                    restorecon "$target" || result=1
                else
                    rm -f "$target" || result=1
                fi
            fi
        done
    fi
    if [ -n "$temp" ]; then rm -rf "$temp" || result=1; fi
    sync || result=1
    if [ "$remounted" = 1 ]; then
        echo 'DHU1: возврат /system в режим чтения'
        remount_system ro || result=1
    fi
    exit "$result"
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM
case ",$options," in
    *,rw,*) echo 'DHU1: /system уже доступен для записи';;
    *,ro,*) remount_system rw; remounted=1;;
    *) fail 'Не удалось определить режим монтирования /system';;
esac
temp=$(mktemp -d /system/.weather-install.XXXXXXXX)
mkdir -p "$app_dir" "$overlay_dir" "$permissions_dir"
chown 0:0 "$app_dir" "$overlay_dir"
chmod 0755 "$app_dir" "$overlay_dir"
# Publish the allowlist before the APK so an interrupted first install never exposes
# a new privileged package without its permission XML.
for name in permissions overlay app; do
    case "$name" in
        app) source_name=weather-widget.apk; target=$app;;
        overlay) source_name=weather-overlay.apk; target=$overlay;;
        permissions) source_name=privapp-permissions-weather.xml; target=$permissions;;
    esac
    step="размещение $source_name"
    if [ -f "$target" ]; then cp -p "$target" "$temp/$name.backup"; fi
    cp "$source_dir/$source_name" "$temp/$name.new"
    chown 0:0 "$temp/$name.new"
    chmod 0644 "$temp/$name.new"
    touch "$temp/$name.touched"
    mv -f "$temp/$name.new" "$target"
    restorecon "$target"
    cmp "$source_dir/$source_name" "$target"
    echo "DHU1: установлен $target (root:root, 0644)"
done
restorecon "$app_dir" "$overlay_dir"
complete=1
echo 'DHU1: все три файла, права и SELinux-контексты проверены'
