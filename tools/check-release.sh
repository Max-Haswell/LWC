#!/usr/bin/env bash
#
# Проверка релизной версии LWC (для CI и локально):
#   tools/check-release.sh
#
# Падает, если версия содержит -SNAPSHOT либо VERSION и pom-файлы разошлись.
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

"$ROOT/tools/version.sh" check

version="$(cat "$ROOT/VERSION" | tr -d ' \t\r\n')"

echo "Релизная версия: ${version}"
echo "Артефакт сборки: core/target/LWC-v${version}.jar"
