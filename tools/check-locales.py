#!/usr/bin/env python3
"""Сравнение локальных файлов LWC с базовой английской локалью.

Проверяет:
  * ключи, которых нет в переводе;
  * ключи, которых нет в английской локали (мусор/опечатки);
  * расхождение %плейсхолдеров% (сломанные подстановки);
  * дубликаты ключей;
  * пустые значения;
  * значение, оставшееся на английском (не переведено).

Использование: tools/check-locales.py [код_языка ...]
Возвращает 1, если найдены ошибки.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
LANG_DIR = ROOT / "core/src/main/resources/lang"
BASE = LANG_DIR / "lwc_en.properties"

PLACEHOLDER = re.compile(r"%[a-zA-Z_][a-zA-Z0-9_]*%")

# Ключи, значение которых — сама команда (например "/cprivate"), переводить не нужно
COMMAND_KEYS = re.compile(r"^(c[a-z]+\.(basic|advanced)|climits\.(basic|advanced)|cstatus\.(basic|advanced))$")


def load(path):
    """Читает .properties с учётом продолжений строк через обратный слэш."""
    entries, order, dups = {}, [], []
    cur_key = cur_val = None
    for raw in path.read_text(encoding="utf-8").splitlines():
        if cur_key is not None:
            cur_val += raw
            if cur_val.endswith("\\"):
                cur_val = cur_val[:-1]
                continue
            entries[cur_key] = cur_val
            cur_key = None
            continue
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in raw:
            continue
        key, value = raw.split("=", 1)
        key = key.strip()
        if key in entries:
            dups.append(key)
        if value.endswith("\\") and not value.endswith("\\\\"):
            cur_key, cur_val = key, value[:-1]
            order.append(key)
            continue
        entries[key] = value
        order.append(key)
    return entries, order, dups


def main():
    codes = sys.argv[1:] or [p.stem.replace("lwc_", "") for p in sorted(LANG_DIR.glob("lwc_*.properties")) if p != BASE]
    base, base_order, _ = load(BASE)
    failed = False

    for code in codes:
        path = LANG_DIR / ("lwc_%s.properties" % code)
        if not path.exists():
            print("%s: файл не найден" % code)
            failed = True
            continue

        try:
            entries, order, dups = load(path)
        except UnicodeDecodeError as e:
            print("%s: НЕ UTF-8 (%s)" % (code, e))
            failed = True
            continue

        missing = [k for k in base_order if k not in entries]
        extra = [k for k in order if k not in base]
        broken_ph = []
        empty = []
        untranslated = []

        for key in base_order:
            if key not in entries:
                continue
            value = entries[key]
            if not value.strip():
                empty.append(key)
            if set(PLACEHOLDER.findall(base[key])) - set(PLACEHOLDER.findall(value)):
                broken_ph.append(key)
            if value.strip() == base[key].strip() and not COMMAND_KEYS.match(key):
                untranslated.append(key)

        problems = len(missing) + len(extra) + len(dups) + len(broken_ph) + len(empty)
        status = "OK" if problems == 0 else "ПРОБЛЕМЫ"
        print("== %s: %s (ключей %d/%d)" % (code, status, len(entries), len(base)))

        for title, items in (
            ("нет в переводе", missing),
            ("нет в английской локали", extra),
            ("дубликаты ключей", dups),
            ("сломаны плейсхолдеры", broken_ph),
            ("пустые значения", empty),
        ):
            if items:
                print("   %s (%d): %s" % (title, len(items), ", ".join(items)))
                failed = True

        if untranslated:
            print("   не переведено (%d): %s" % (len(untranslated), ", ".join(untranslated)))

    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
