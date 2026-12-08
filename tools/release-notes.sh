#!/usr/bin/env bash
#
# Формирует описание релиза (markdown) из changelog.md.
#
#   tools/release-notes.sh <версия> [output-file]
#
# По умолчанию печатает в stdout. Если для версии нет раздела changelog,
# используется последний (самый свежий) раздел.
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CHANGELOG="$ROOT/changelog.md"

version="${1:-}"
output="${2:-}"

if [ ! -f "$CHANGELOG" ]; then
    echo "Не найден changelog.md" >&2
    exit 1
fi

notes="$(VERSION="$version" REPO="${GITHUB_REPOSITORY:-Max-Haswell/LWC}" ROOT="$ROOT" python3 - "$CHANGELOG" <<'PY'
import os
import re
import subprocess
import sys

version = os.environ.get("VERSION", "").strip()
lines = open(sys.argv[1], encoding="utf-8").read().splitlines()

# Раздел changelog начинается с "### <version>" и заканчивается следующим "### "
sections = []
current = None
for line in lines:
    m = re.match(r"^###\s+(\S+)\s*$", line)
    if m:
        current = {"version": m.group(1), "body": []}
        sections.append(current)
        continue
    if current is not None:
        current["body"].append(line)

section = None
if version:
    for candidate in sections:
        if candidate["version"] == version:
            section = candidate
            break
if section is None and sections:
    section = sections[0]

items = []
if section is not None:
    for line in section["body"]:
        line = line.strip()
        # "### 4.5.2" followed by "# 4.5.2" heading - skip the heading
        if line.startswith("#"):
            continue
        if line.startswith("* "):
            items.append(line[2:].strip())

def kind(item):
    """Короткая категория изменения для колонки таблицы."""
    upper = item.upper()
    for tag, label in (
        ("**NEW**", "Добавлено"),
        ("**FIX**", "Исправлено"),
        ("**OPT**", "Оптимизация"),
        ("**BUG**", "Исправлено"),
        ("**REMOVE**", "Удалено"),
        ("**BREAKING**", "Несовместимо"),
    ):
        if tag in upper:
            return label
    return "Изменено"

def clean(item):
    # убираем **TAG** / **NEW**/core: из текста, оставляя читаемое описание
    text = re.sub(r"\*\*[A-Z]+\*\*/?[a-zA-Z]*:\s*", "", item)
    text = re.sub(r"\*\*([A-Z]+)\*\*", "", text)
    # markdown-ссылки и обратные кавычки сохраняем, экранируем только "|"
    text = text.replace("|", "\\|").strip()
    return text

if not items:
    print("*Изменения не указаны.*")
    sys.exit(0)

def release_commit():
    """Коммит, который внёс этот раздел changelog (то есть сам выпуск).

    Каждый раздел changelog появляется в одном коммите вместе с кодом выпуска,
    поэтому он же является коммитом каждого перечисленного изменения. Ссылка на
    него кликабельна в описании релиза, и SHA не нужен отдельной строкой внизу.
    """
    if not version:
        return None

    try:
        result = subprocess.run(
            ["git", "log", "--format=%H", "-S### " + version, "--", "changelog.md"],
            cwd=os.environ.get("ROOT") or os.getcwd(),
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            timeout=60,
        )
    except (OSError, subprocess.SubprocessError):
        return None

    if result.returncode != 0:
        return None

    hashes = [line.strip() for line in result.stdout.decode("utf-8", "replace").splitlines() if line.strip()]
    # git печатает от новых к старым: раздел впервые появился в самом старом из них
    return hashes[-1] if hashes else None


repo = os.environ.get("REPO", "").strip() or "Max-Haswell/LWC"
commit = release_commit()

if commit:
    link = "[`%s`](https://github.com/%s/commit/%s)" % (commit[:7], repo, commit)
    rows = ["| # | Тип | Описание изменения | Коммит |", "|---|-----|--------------------|--------|"]
    for index, item in enumerate(items, 1):
        rows.append("| %d | %s | %s | %s |" % (index, kind(item), clean(item), link))
else:
    rows = ["| # | Тип | Описание изменения |", "|---|-----|--------------------|"]
    for index, item in enumerate(items, 1):
        rows.append("| %d | %s | %s |" % (index, kind(item), clean(item)))

print("\n".join(rows))
PY
)"

if [ -n "$output" ]; then
    printf '%s\n' "$notes" > "$output"
else
    printf '%s\n' "$notes"
fi
