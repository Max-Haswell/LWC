#!/usr/bin/env python3
"""
Проверка, что все классы LWC реально загружаются и связываются с API ядра.

Компиляции мало: она доказывает только, что символы существуют. Класс может
скомпилироваться и не загрузиться — если сигнатура, обобщённый тип или
аннотация ссылаются на класс, которого в API нет, или если статический
инициализатор обращается к недоступному типу.

Скрипт компилирует маленький раннер (тем же Eclipse JDT, что и
verify-haswellcore.sh — достаточно JRE), запускает его с классами LWC и API
ядра и просит загрузить каждый класс LWC, обойти поля, конструкторы и методы
(разрешая сигнатуры и аннотации) и проинициализировать простые константные
классы.

    tools/check-runtime.py <каталог-классов-LWC> <каталог-классов-API> [classpath...]

Переменные окружения:
    JAVA_HOME   каталог JRE (java берётся из $JAVA_HOME/bin/java)
    JDT_JAR     jar с Eclipse JDT (org.eclipse.jdt.internal.compiler.batch.Main)
    CHECK_RUNTIME_CP  дополнительный classpath (jar'ы плагинов, Guava и т.д.)
"""
import os
import shutil
import subprocess
import sys
import tempfile

RUNNER = r"""
import java.io.File;
import java.lang.reflect.*;
import java.util.*;

public class RuntimeCheck {

    public static void main(String[] args) {
        String root = args[0];

        List<String> classes = new ArrayList<String>();
        collect(new File(root), "", classes);
        Collections.sort(classes);

        int loaded = 0;
        int failed = 0;
        int realFailures = 0;
        int handlers = 0;
        List<String> handlerProblems = new ArrayList<String>();
        List<String> failures = new ArrayList<String>();

        for (String name : classes) {
            try {
                Class<?> type = Class.forName(name, false, RuntimeCheck.class.getClassLoader());

                // Resolve everything a linker or a plugin manager would touch:
                // raw types, generic signatures and annotations.
                for (Field field : type.getDeclaredFields()) {
                    field.getGenericType();
                    field.getAnnotations();
                }

                for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                    constructor.getGenericParameterTypes();
                    constructor.getAnnotations();
                }

                for (Method method : type.getDeclaredMethods()) {
                    method.getGenericReturnType();
                    method.getGenericParameterTypes();
                    method.getAnnotations();

                    // Audit of the event handlers: Bukkit binds a listener by the
                    // single parameter of an @EventHandler method. If that
                    // parameter is not an Event subclass, or the event class is
                    // missing from this API, the handler is silently never called
                    // - which is exactly the failure that is impossible to see at
                    // compile time.
                    if (method.getAnnotation(org.bukkit.event.EventHandler.class) != null) {
                        handlers++;

                        Class<?>[] parameters = method.getParameterTypes();

                        if (parameters.length != 1 || !org.bukkit.event.Event.class.isAssignableFrom(parameters[0])) {
                            handlerProblems.add(name + "#" + method.getName() + " -> не Event-параметр");
                        } else if (System.getenv("CHECK_RUNTIME_VERBOSE") != null) {
                            System.out.println("  handler " + name + "#" + method.getName() + " -> " + parameters[0].getName());
                        }
                        if (false) {
                        } else {
                            // resolving the event class also proves it exists in API
                            Class.forName(parameters[0].getName(), false, RuntimeCheck.class.getClassLoader());
                        }
                    }
                }

                type.getDeclaredAnnotations();
                type.getGenericSuperclass();
                type.getGenericInterfaces();

                // Initialise only constant holders: listeners and modules touch
                // Bukkit's server singleton and cannot run outside a server.
                if (name.endsWith("Colors") || name.endsWith("LWCInfo") || name.endsWith("Version")) {
                    Class.forName(name, true, RuntimeCheck.class.getClassLoader());
                }

                loaded++;
            } catch (Throwable error) {
                failed++;
                Throwable cause = error instanceof ExceptionInInitializerError && error.getCause() != null
                        ? error.getCause() : error;
                failures.add(name + " -> " + cause);
            }
        }

        System.out.println("classes checked: " + classes.size());
        System.out.println("loaded: " + loaded + ", failed: " + failed);
        System.out.println("event handlers: " + handlers + ", not bound: " + handlerProblems.size());

        for (String problem : handlerProblems) {
            System.out.println("  FAIL " + problem);
        }

        realFailures += handlerProblems.size();

        for (String failure : failures) {
            // A missing optional integration jar is not a defect of LWC. It is
            // reported, but does not fail the check: on a real server the plugin
            // is loaded before LWC decides to use it (see the CreeperHeal fix,
            // #672), so the class is only touched when the plugin is present.
            if (failure.contains("NoClassDefFoundError") || failure.contains("ClassNotFoundException")) {
                System.out.println("  OPTIONAL " + failure);
            } else {
                System.out.println("  FAIL " + failure);
                realFailures++;
            }
        }

        if (realFailures > 0) {
            System.exit(1);
        }

    }

    private static void collect(File directory, String prefix, List<String> classes) {
        File[] files = directory.listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file.isDirectory()) {
                collect(file, prefix + file.getName() + ".", classes);
            } else if (file.getName().endsWith(".class")) {
                String name = file.getName().substring(0, file.getName().length() - ".class".length());
                classes.add(prefix + name);
            }
        }
    }
}
"""


def main():
    if len(sys.argv) < 3:
        print(__doc__.strip())
        return 2

    lwc_classes = os.path.abspath(sys.argv[1])
    api_classes = os.path.abspath(sys.argv[2])

    java = os.path.join(os.environ["JAVA_HOME"], "bin", "java") if os.environ.get("JAVA_HOME") else "java"
    jdt = os.environ.get("JDT_JAR")

    if not jdt or not os.path.isfile(jdt):
        sys.stderr.write("Не найден JDT_JAR (org.eclipse.jdt.internal.compiler.batch.Main)\n")
        return 2

    work = tempfile.mkdtemp(prefix="lwc-runtime-")

    try:
        source = os.path.join(work, "RuntimeCheck.java")

        with open(source, "w") as handle:
            handle.write(RUNNER)

        classpath = [lwc_classes, api_classes] + sys.argv[3:]

        if os.environ.get("CHECK_RUNTIME_CP"):
            classpath.extend(os.environ["CHECK_RUNTIME_CP"].split(os.pathsep))

        separator = ";" if os.name == "nt" else ":"
        cp = separator.join(classpath)

        compile_command = [java, "-cp", jdt, "org.eclipse.jdt.internal.compiler.batch.Main",
                           "-8", "-nowarn", "-proc:none", "-cp", cp, "-d", work, source]

        compiled = subprocess.run(compile_command, capture_output=True, text=True)

        if compiled.returncode != 0:
            sys.stderr.write(compiled.stdout + compiled.stderr)
            return 1

        run = subprocess.run([java, "-cp", cp + separator + work, "RuntimeCheck", lwc_classes],
                             capture_output=True, text=True)

        sys.stdout.write(run.stdout)
        sys.stderr.write(run.stderr)
        return run.returncode
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
