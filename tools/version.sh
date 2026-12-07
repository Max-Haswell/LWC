#!/usr/bin/env bash
#
# Управление релизной версией LWC.
#
# Версия хранится в одном месте (файл VERSION) и распространяется на все
# pom-файлы проекта. Релизная версия НИКОГДА не содержит -SNAPSHOT.
#
# Использование:
#   tools/version.sh get              # показать текущую версию
#   tools/version.sh bump             # поднять патч (4.5.1 -> 4.5.2) и записать
#   tools/version.sh set 4.6.0        # установить конкретную версию
#   tools/version.sh ensure-release   # убрать -SNAPSHOT из всех pom-файлов
#   tools/version.sh check            # проверить, что везде релизная версия
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION_FILE="$ROOT/VERSION"
POM_FILES=("$ROOT/pom.xml" "$ROOT/core/pom.xml" "$ROOT/modules/economy/pom.xml")

get_version() {
    if [ ! -f "$VERSION_FILE" ]; then
        echo "Не найден файл VERSION" >&2
        exit 1
    fi
    tr -d ' \t\r\n' < "$VERSION_FILE"
}

# Версия проекта, объявленная в конкретном pom-файле
pom_version() {
    case "$1" in
        */core/pom.xml|*/economy/pom.xml)
            # первая 8-пробельная <version> — это блок <parent>
            perl -ne 'if (/^ {8}<version>([^<]+)<\/version>/) { print $1; exit }' "$1"
            ;;
        *)
            # корневой pom: 4-пробельная <version>
            perl -ne 'if (/^ {4}<version>([^<]+)<\/version>/) { print $1; exit }' "$1"
            ;;
    esac
}

# Записать версию во все pom-файлы (затрагиваются только версии самого проекта,
# версии зависимостей не меняются)
write_version() {
    local new="$1"

    # корневой pom.xml
    NEW="$new" perl -pi -e 's/^( {4}<version>)[^<]+(<\/version>)/$1$ENV{NEW}$2/' "$ROOT/pom.xml"

    # дочерние модули: версия родителя + зависимость на lwc (только economy)
    for pom in "$ROOT/core/pom.xml" "$ROOT/modules/economy/pom.xml"; do
        NEW="$new" perl -0777 -pi -e '
            s/(<parent>.*?<version>)[^<]+(<\/version>)/$1$ENV{NEW}$2/s;
            s/(<artifactId>lwc<\/artifactId>\s*<version>)[^<]+(<\/version>)/$1$ENV{NEW}$2/s;
        ' "$pom"
    done

    printf '%s\n' "$new" > "$VERSION_FILE"
}

# Запомнить версию, установленную этим скриптом (используется git-хуком,
# чтобы не поднимать версию дважды: например, при `git commit --amend`).
mark_managed() {
    if git -C "$ROOT" rev-parse --git-dir >/dev/null 2>&1; then
        printf '%s\n' "$1" > "$(git -C "$ROOT" rev-parse --git-path lwc-version)"
    fi
}

bump_version() {
    local current="$1"
    local base="${current%%-*}"
    local major minor patch

    IFS='.' read -r major minor patch <<< "$base"

    if ! [[ "$major" =~ ^[0-9]+$ && "$minor" =~ ^[0-9]+$ && "${patch:-}" =~ ^[0-9]+$ ]]; then
        echo "Некорректная версия: $current (ожидается X.Y.Z)" >&2
        exit 1
    fi

    printf '%s.%s.%s\n' "$major" "$minor" "$((patch + 1))"
}

case "${1:-}" in
    get)
        get_version
        ;;
    bump)
        current="$(get_version)"
        next="$(bump_version "$current")"
        write_version "$next"
        mark_managed "$next"
        echo "Версия: $current -> $next"
        ;;
    set)
        if [ -z "${2:-}" ]; then
            echo "Использование: tools/version.sh set <X.Y.Z>" >&2
            exit 1
        fi
        current="$(get_version)"
        write_version "$2"
        mark_managed "$2"
        echo "Версия: $current -> $2"
        ;;
    ensure-release)
        current="$(get_version)"
        release="${current%%-*}"
        if [ "$current" != "$release" ]; then
            write_version "$release"
            mark_managed "$release"
            echo "Версия $current -> релизная $release"
        else
            # pom-файлы могли остаться со старой/-SNAPSHOT версией
            write_version "$release"
            echo "Версия уже релизная: $release"
        fi
        ;;
    mark-version)
        # служебная команда для git-хука
        mark_managed "$(get_version)"
        ;;
    check)
        current="$(get_version)"
        status=0

        if [[ "$current" == *SNAPSHOT* ]]; then
            echo "ОШИБКА: версия $current содержит SNAPSHOT — нужна релизная версия" >&2
            status=1
        fi

        if ! [[ "$current" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
            echo "ОШИБКА: версия $current не соответствует формату X.Y.Z" >&2
            status=1
        fi

        for pom in "${POM_FILES[@]}"; do
            declared="$(pom_version "$pom")"

            if [ "$declared" != "$current" ]; then
                echo "ОШИБКА: $pom объявляет версию '$declared', а VERSION = '$current'" >&2
                status=1
            fi
        done

        if [ "$status" -eq 0 ]; then
            echo "OK: релизная версия $current во всех pom-файлах"
        fi

        exit "$status"
        ;;
    *)
        sed -n '2,16p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
        exit 1
        ;;
esac
