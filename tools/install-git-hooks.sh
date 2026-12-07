#!/usr/bin/env bash
#
# Устанавливает git-хуки проекта для текущего клона:
#   tools/install-git-hooks.sh
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
HOOKS_DIR="$(git -C "$ROOT" rev-parse --git-path hooks)"
HOOKS_TARGET="$(cd "$ROOT" && mkdir -p "$HOOKS_DIR" && cd "$HOOKS_DIR" && pwd)"

chmod +x "$ROOT/tools/version.sh" "$ROOT/tools/git-hooks/pre-commit" "$ROOT/tools/git-hooks/post-commit"

ln -sf "$ROOT/tools/git-hooks/pre-commit" "$HOOKS_TARGET/pre-commit"
ln -sf "$ROOT/tools/git-hooks/post-commit" "$HOOKS_TARGET/post-commit"

echo "Установлены хуки в $HOOKS_TARGET:"
echo "  pre-commit  — поднимает патч-версию релиза при изменениях плагина"
echo "  post-commit — сбрасывает отметку, чтобы следующий коммит снова поднял версию"
