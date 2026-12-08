"""Печатает упавшие тесты из surefire-отчётов аннотациями CI."""
import os
import sys

directory = sys.argv[1] if len(sys.argv) > 1 else "core/target/surefire-reports"

if not os.path.isdir(directory):
    print("::error::нет каталога отчётов: %s" % directory)
    sys.exit(0)

for name in sorted(os.listdir(directory)):
    if not name.endswith(".txt"):
        continue

    path = os.path.join(directory, name)
    text = open(path, encoding="utf-8", errors="replace").read()
    flat = " ".join(text.split())

    if "FAILURE!" in text or "ERROR!" in text or "Tests run: 0" in text:
        print("::error title=%s::%s" % (name, flat[:900]))
    else:
        print("%s: %s" % (name, flat[:200]))
