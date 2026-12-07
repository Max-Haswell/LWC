#!/usr/bin/env python3
"""Проверка сторонних jar-файлов из core/lib/plugins против API целевого ядра.

LWC подключает интеграции по имени плагина (Vault, Towny, WorldGuard, ...).
Если плагин не может загрузиться на ядре, интеграция молча не включается —
это и проверяется здесь: главный класс каждого jar-файла загружается в JVM
вместе с API ядра.

Usage:
    tools/check-integrations.py <api-classes-dir> [<lib-plugins-dir>]

По умолчанию lib-plugins-dir = core/lib/plugins рядом с репозиторием.
Код возврата 1, если хотя бы одна интеграция не загружается.
"""

import os
import subprocess
import sys
import tempfile
import zipfile

JAVA_SOURCE = """\
public class LoadOne {
    public static void main(String[] args) {
        for (String name : args) {
            try {
                Class<?> type = Class.forName(name, true, LoadOne.class.getClassLoader());
                type.getSuperclass().getName();
                System.out.println("OK   " + name);
            } catch (Throwable t) {
                Throwable root = t;
                while (root.getCause() != null) {
                    root = root.getCause();
                }
                System.out.println("FAIL " + name + " -> " + root.getClass().getSimpleName()
                        + ": " + root.getMessage());
            }
        }
    }
}
"""


def plugin_main_classes(jar_path):
    """Read the main class from plugin.yml inside a plugin jar."""
    try:
        with zipfile.ZipFile(jar_path) as archive:
            with archive.open("plugin.yml") as handle:
                for raw in handle.read().decode("utf-8", "replace").splitlines():
                    if raw.startswith("main:"):
                        return raw.split(":", 1)[1].strip()
    except (KeyError, zipfile.BadZipFile):
        return None
    return None


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2

    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    api_dir = argv[1]
    lib_dir = argv[2] if len(argv) > 2 else os.path.join(root, "core", "lib", "plugins")

    jars = sorted(
        os.path.join(lib_dir, name)
        for name in os.listdir(lib_dir)
        if name.endswith(".jar")
    )

    mains = []
    for jar in jars:
        main_class = plugin_main_classes(jar)
        if main_class:
            mains.append((os.path.basename(jar), main_class))

    if not mains:
        print("No plugin jars with plugin.yml found in %s" % lib_dir)
        return 1

    classpath = os.pathsep.join([api_dir, lib_dir] + jars)
    java = os.path.join(os.environ.get("JAVA_HOME", ""), "bin", "java") \
        if os.environ.get("JAVA_HOME") else "java"
    compiler = os.environ.get("JDT_JAR", "")

    with tempfile.TemporaryDirectory() as work:
        source = os.path.join(work, "LoadOne.java")
        with open(source, "w", encoding="utf-8") as handle:
            handle.write(JAVA_SOURCE)

        if compiler:
            compile_cmd = [java, "-cp", compiler,
                           "org.eclipse.jdt.internal.compiler.batch.Main",
                           "-proc:none", "-nowarn", "-source", "8", "-target", "8",
                           "-cp", classpath, "-d", work, source]
        else:
            compile_cmd = [java, "-cp", classpath, "-d", work, source]

        result = subprocess.run(compile_cmd, capture_output=True, text=True)
        if result.returncode != 0:
            print("Не удалось собрать загрузчик:\n" + result.stdout + result.stderr)
            return 1

        run_cmd = [java, "-cp", os.pathsep.join([work, classpath]), "LoadOne"]
        run_cmd.extend(main_class for _, main_class in mains)
        result = subprocess.run(run_cmd, capture_output=True, text=True)

    failures = {}
    for line in result.stdout.splitlines():
        if line.startswith("OK   "):
            print("  " + line[5:] + " -> загружается")
        elif line.startswith("FAIL "):
            payload = line[5:]
            main_class, _, reason = payload.partition(" -> ")
            failures[main_class] = reason
            print("  " + main_class + " -> ОШИБКА: " + reason)

    builtin = {
        "cosine.boseconomy.BOSEconomy":
            "плагин 2011 года; org.bukkit.event.player.PlayerListener удалён из Bukkit до 1.4.7",
        "com.earth2me.essentials.Essentials":
            "плагин 2011 года; org.bukkit.event.server.ServerListener удалён из Bukkit до 1.4.7",
        "com.platymuus.bukkit.permissions.PermissionsPlugin":
            "плагин 2011 года; org.bukkit.util.config.ConfigurationNode удалён из Bukkit до 1.4.7",
        "com.palmergames.bukkit.towny.Towny":
            "плагин 2011 года; getLogger() стал final в апстриме Bukkit 1.4.x (5bc7c5ad), набор final в ядре совпадает с 1.7.9-R0.2 — ограничение плагина, а не ядра",
    }

    if failures:
        print()
        print("Интеграции, которые не включатся на ядре: %d" % len(failures))
        for main_class, reason in sorted(failures.items()):
            print("  - %s" % main_class)
            print("    причина: %s" % reason)
            if main_class in builtin:
                print("    примечание: %s" % builtin[main_class])
        return 1

    print()
    print("OK: все интеграции из lib/plugins загружаются на целевом API")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
