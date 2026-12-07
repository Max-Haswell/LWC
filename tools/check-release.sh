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
echo "Артефакты сборки: core/target/LWC-release-${version}.jar"
echo "                  modules/economy/target/LWC-Economy-release-${version}.jar"
