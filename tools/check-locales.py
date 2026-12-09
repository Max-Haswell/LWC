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


def check_console():
    """Проверяет консольные сообщения (lang/console_*.properties).

    Это отдельный словарь от игровых локалей: строки пишутся только в лог
    сервера (запуск, миграции схемы, резервные копии), плейсхолдеры у них
    свои. Ошибка здесь видна только по логу, поэтому набор ключей должен
    совпадать с английским файлом так же строго, как и в lwc_*.properties.

    Возвращает True, если всё в порядке.
    """
    base_path = LANG_DIR / "console_en.properties"

    if not base_path.exists():
        print("== console: нет %s" % base_path.name)
        return False

    base, base_order, _ = load(base_path)
    failed = False
    files = sorted(LANG_DIR.glob("console_*.properties"))

    for path in files:
        code = path.stem.replace("console_", "")

        try:
            entries, order, dups = load(path)
        except UnicodeDecodeError as e:
            print("== console %s: НЕ UTF-8 (%s)" % (code, e))
            failed = True
            continue

        missing = [k for k in base_order if k not in entries]
        extra = [k for k in order if k not in base]
        broken_ph = [k for k in base_order
                     if k in entries and set(PLACEHOLDER.findall(base[k])) != set(PLACEHOLDER.findall(entries[k]))]
        empty = [k for k in base_order if k in entries and not entries[k].strip()]
        problems = len(missing) + len(extra) + len(dups) + len(broken_ph) + len(empty)

        print("== console %s: %s (ключей %d/%d)" % (code, "OK" if problems == 0 else "ПРОБЛЕМЫ",
                                                    len(entries), len(base)))

        for title, items in (
            ("нет в файле", missing),
            ("лишние ключи", extra),
            ("дубликаты", sorted(set(dups))),
            ("сломаны плейсхолдеры", broken_ph),
            ("пустые значения", empty),
        ):
            if items:
                print("   %s (%d): %s" % (title, len(items), ", ".join(items)))
                failed = True

    return not failed


def check_ru_templates():
    """Проверяет, что у каждого английского шаблона есть русский.

    Шаблоны конфигов (config/*.yml) достаются из jar и копируются в папку
    плагина: пропавший config/ru/<файл>.yml не ломает сборку, а просто
    молча оставляет сервер с английскими пояснениями.
    """
    english = ROOT / "core/src/main/resources/config"
    russian = english / "ru"
    failed = False

    for path in sorted(english.glob("*.yml")):
        translated = russian / path.name

        if not translated.exists():
            print("== config/ru: нет %s" % translated.name)
            failed = True
            continue

        try:
            translated.read_text(encoding="utf-8")
        except UnicodeDecodeError as e:
            print("== config/ru/%s: НЕ UTF-8 (%s)" % (translated.name, e))
            failed = True

    return not failed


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

    # the two checks below print their own result; a failure there is a failure
    # of the run just like a broken game locale
    if not check_console():
        failed = True

    if not check_ru_templates():
        failed = True

    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
