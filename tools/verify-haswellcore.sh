#!/usr/bin/env bash
#
# Полная проверка совместимости LWC с ядром 1.7.10 (HaswellCore).
#
#   tools/verify-haswellcore.sh [путь-к-HaswellCore]
#
# Что делает:
#   1. скачивает HaswellCore (если путь не передан) во временный каталог;
#   2. компилирует API ядра (bukkit/src/main/java);
#   3. компилирует LWC против этого API, а не против spigot-api 1.8.8;
#   4. проверяет по байткоду, что каждый вызов org.bukkit.* реально есть в ядре.
#
# Требуется java (8+). Компилятор берётся из JDT (org.eclipse.jdt), поэтому
# достаточно JRE: стабы для Guava/commons-lang/snakeyaml строятся на месте.
#
# Скрипт рассчитан на CI/локальную проверку, а не на обычную сборку плагина.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE_DIR="${1:-}"

WORK="${VERIFY_WORK_DIR:-$(mktemp -d)}"
mkdir -p "$WORK"
if [ -z "${VERIFY_WORK_DIR:-}" ]; then
    trap 'rm -rf "$WORK"' EXIT
else
    echo "==> Рабочий каталог сохранён: $WORK"
fi

if [ -z "$CORE_DIR" ]; then
    echo "==> Клонирую HaswellCore"
    git clone --depth 1 https://github.com/Max-Haswell/HaswellCore.git "$WORK/HaswellCore" >/dev/null 2>&1
    CORE_DIR="$WORK/HaswellCore"
fi

echo "==> Исходники ядра: $CORE_DIR"
test -d "$CORE_DIR/bukkit/src/main/java" || { echo "Не найден bukkit/src/main/java" >&2; exit 1; }

# --- компилятор: Eclipse JDT (работает на любой JRE, без rt.jar)
JDT_JAR="${JDT_JAR:-}"
if [ -z "$JDT_JAR" ]; then
    if [ -d /tmp/ctxo/package/jar ]; then
        JDT_JAR="$(ls /tmp/ctxo/package/jar/*.jar 2>/dev/null | head -1)"
    fi
fi
if [ -z "$JDT_JAR" ] || [ ! -f "$JDT_JAR" ]; then
    echo "Не найден jar Eclipse JDT. Укажите JDT_JAR=/путь/к/ecj.jar" >&2
    exit 1
fi

JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"

# --- минимальные стабы сторонних библиотек: нужны только сигнатуры, чтобы
#     API ядра собралось. В самом LWC они берутся из списка зависимостей.
STUBS="$WORK/stubs"
mkdir -p "$STUBS"

stub() {  # stub <путь/к/Класс.java> <<'EOF' ... EOF
    mkdir -p "$STUBS/$(dirname "$1")"
    cat > "$STUBS/$1"
}

stub com/google/common/base/Charsets.java <<'EOF'
package com.google.common.base;
public final class Charsets { public static final java.nio.charset.Charset UTF_8 = java.nio.charset.Charset.forName("UTF-8"); }
EOF
stub com/google/common/collect/Maps.java <<'EOF'
package com.google.common.collect;
import java.util.*;
public final class Maps {
    public static <K,V> HashMap<K,V> newHashMap() { return new HashMap<K,V>(); }
    public static <K,V> HashMap<K,V> newHashMap(Map<? extends K, ? extends V> m) { return new HashMap<K,V>(m); }
    public static <K,V> LinkedHashMap<K,V> newLinkedHashMap() { return new LinkedHashMap<K,V>(); }
    public static <K extends Enum<K>,V> EnumMap<K,V> newEnumMap(Class<K> c) { return new EnumMap<K,V>(c); }
}
EOF
stub com/google/common/collect/Lists.java <<'EOF'
package com.google.common.collect;
import java.util.ArrayList;
public final class Lists {
    public static <E> ArrayList<E> newArrayList() { return new ArrayList<E>(); }
    public static <E> ArrayList<E> newArrayList(Iterable<? extends E> e) { return new ArrayList<E>(); }
    public static <E> ArrayList<E> newArrayList(E... e) { return new ArrayList<E>(); }
}
EOF
stub com/google/common/collect/Sets.java <<'EOF'
package com.google.common.collect;
import java.util.*;
public final class Sets {
    public static <E> HashSet<E> newHashSet() { return new HashSet<E>(); }
    public static <E> HashSet<E> newHashSet(Iterable<? extends E> e) { return new HashSet<E>(); }
    public static <E> HashSet<E> newHashSet(E... e) { return new HashSet<E>(); }
    public static <E> LinkedHashSet<E> newLinkedHashSet() { return new LinkedHashSet<E>(); }
    public static <E> TreeSet<E> newTreeSet() { return new TreeSet<E>(); }
}
EOF
stub com/google/common/collect/ImmutableList.java <<'EOF'
package com.google.common.collect;
import java.util.*;
public class ImmutableList<E> extends ArrayList<E> {
    public static <E> ImmutableList<E> of() { return new ImmutableList<E>(); }
    public static <E> ImmutableList<E> of(E e1) { return new ImmutableList<E>(); }
    public static <E> ImmutableList<E> of(E e1, E e2) { return new ImmutableList<E>(); }
    public static <E> ImmutableList<E> of(E... e) { return new ImmutableList<E>(); }
    public static <E> ImmutableList<E> copyOf(Collection<? extends E> c) { return new ImmutableList<E>(); }
    public static <E> Builder<E> builder() { return new Builder<E>(); }
    public static class Builder<E> {
        public Builder<E> add(E e) { return this; }
        public Builder<E> addAll(Iterable<? extends E> e) { return this; }
        public ImmutableList<E> build() { return new ImmutableList<E>(); }
    }
}
EOF
stub com/google/common/collect/ImmutableSet.java <<'EOF'
package com.google.common.collect;
import java.util.*;
public class ImmutableSet<E> extends LinkedHashSet<E> {
    public static <E> ImmutableSet<E> of() { return new ImmutableSet<E>(); }
    public static <E> ImmutableSet<E> of(E e1) { return new ImmutableSet<E>(); }
    public static <E> ImmutableSet<E> of(E e1, E e2) { return new ImmutableSet<E>(); }
    public static <E> ImmutableSet<E> of(E... e) { return new ImmutableSet<E>(); }
    public static <E> ImmutableSet<E> copyOf(Collection<? extends E> c) { return new ImmutableSet<E>(); }
    public static <E> Builder<E> builder() { return new Builder<E>(); }
    public static class Builder<E> {
        public Builder<E> add(E e) { return this; }
        public Builder<E> addAll(Iterable<? extends E> e) { return this; }
        public ImmutableSet<E> build() { return new ImmutableSet<E>(); }
    }
}
EOF
stub com/google/common/collect/ImmutableMap.java <<'EOF'
package com.google.common.collect;
import java.util.*;
public class ImmutableMap<K,V> extends LinkedHashMap<K,V> {
    public static <K,V> ImmutableMap<K,V> of() { return new ImmutableMap<K,V>(); }
    public static <K,V> ImmutableMap<K,V> of(K k, V v) { return new ImmutableMap<K,V>(); }
    public static <K,V> ImmutableMap<K,V> of(K k1, V v1, K k2, V v2) { return new ImmutableMap<K,V>(); }
    public static <K,V> ImmutableMap<K,V> of(K k1, V v1, K k2, V v2, K k3, V v3) { return new ImmutableMap<K,V>(); }
    public static <K,V> ImmutableMap<K,V> of(K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4) { return new ImmutableMap<K,V>(); }
    public static <K,V> ImmutableMap<K,V> of(K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4, K k5, V v5) { return new ImmutableMap<K,V>(); }
    public static <K,V> ImmutableMap<K,V> copyOf(Map<? extends K, ? extends V> m) { return new ImmutableMap<K,V>(); }
    public static <K,V> Builder<K,V> builder() { return new Builder<K,V>(); }
    public static class Builder<K,V> {
        public Builder<K,V> put(K k, V v) { return this; }
        public Builder<K,V> putAll(Map<? extends K, ? extends V> m) { return this; }
        public ImmutableMap<K,V> build() { return new ImmutableMap<K,V>(); }
    }
}
EOF
stub com/google/common/io/Files.java <<'EOF'
package com.google.common.io;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.*;
public final class Files {
    public static List<String> readLines(File f, Charset c) throws IOException { return new ArrayList<String>(); }
    public static String toString(File f, Charset c) throws IOException { return ""; }
    public static void write(CharSequence c, File f, Charset cs) throws IOException {}
    public static byte[] toByteArray(File f) throws IOException { return new byte[0]; }
    public static void createParentDirs(File f) throws IOException {}
    public static void copy(File from, File to) throws IOException {}
    public static File createTempDir() throws IOException { return null; }
}
EOF
stub com/google/common/io/ByteStreams.java <<'EOF'
package com.google.common.io;
import java.io.*;
public final class ByteStreams {
    public static byte[] toByteArray(InputStream in) throws IOException { return new byte[0]; }
    public static long copy(InputStream in, OutputStream out) throws IOException { return 0L; }
}
EOF
stub com/google/common/base/Joiner.java <<'EOF'
package com.google.common.base;
public class Joiner {
    public static Joiner on(char c) { return new Joiner(); }
    public static Joiner on(String s) { return new Joiner(); }
    public Joiner skipNulls() { return this; }
    public String join(Iterable<?> parts) { return ""; }
    public String join(Object[] parts) { return ""; }
}
EOF

stub org/apache/commons/lang/Validate.java <<'EOF'

package org.apache.commons.lang;
public class Validate {
    public static void notNull(Object o, String m) {}
    public static void notNull(Object o) {}
    public static void notEmpty(Object o, String m) {}
    public static void isTrue(boolean b, String m) {}
    public static void isTrue(boolean b, String m, Object v) {}
    public static void isTrue(boolean b, String m, long v) {}
    public static void isTrue(boolean b, String m, double v) {}
    public static void noNullElements(Object[] o, String m) {}
    public static void noNullElements(java.util.Collection<?> o, String m) {}
    public static void inclusiveBetween(long a, long b, long v) {}
}
EOF
stub org/apache/commons/lang/StringUtils.java <<'EOF'
package org.apache.commons.lang;
public class StringUtils {
    public static boolean isBlank(CharSequence s) { return false; }
    public static boolean isNotBlank(CharSequence s) { return false; }
    public static boolean isEmpty(CharSequence s) { return false; }
    public static boolean isNotEmpty(CharSequence s) { return false; }
    public static boolean equals(String a, String b) { return false; }
    public static boolean contains(String a, String b) { return false; }
    public static String replace(String t, String r, String w) { return t; }
    public static String remove(String t, String r) { return t; }
    public static String[] split(String s, String sep) { return new String[0]; }
    public static String join(Object[] a, String sep) { return ""; }
    public static String join(Object[] a, char sep) { return ""; }
    public static String join(Object[] a, char sep, int start, int end) { return ""; }
    public static String join(Object[] a, String sep, int start, int end) { return ""; }
    public static String join(Iterable<?> a, String sep) { return ""; }
    public static String join(Iterable<?> a, char sep) { return ""; }
    public static String capitalize(String s) { return s; }
    public static String lowerCase(String s) { return s; }
    public static String upperCase(String s) { return s; }
    public static String trimToNull(String s) { return s; }
    public static String[] split(String s, char sep) { return new String[0]; }
}
EOF
stub org/apache/commons/lang/ArrayUtils.java <<'EOF'
package org.apache.commons.lang;
public class ArrayUtils {
    public static boolean contains(Object[] a, Object o) { return false; }
    public static <T> T[] addAll(T[] a, T... b) { return a; }
    public static int[] addAll(int[] a, int... b) { return a; }
    public static boolean isEmpty(Object[] a) { return true; }
    public static boolean isEmpty(int[] a) { return true; }
    public static boolean isEmpty(byte[] a) { return true; }
    public static <T> T[] clone(T[] a) { return a; }
    public static java.util.Map<Object,Object> toMap(Object[] a) { return null; }
    public static <T> T[] subarray(T[] a, int start, int end) { return a; }
}
EOF
stub org/apache/commons/lang/BooleanUtils.java <<'EOF'
package org.apache.commons.lang;
public class BooleanUtils {
    public static boolean toBoolean(Boolean b) { return false; }
    public static boolean toBoolean(String s) { return false; }
    public static Boolean toBooleanObject(String s) { return null; }
    public static String toString(boolean b, String t, String f) { return t; }
}
EOF
stub org/apache/commons/lang/WordUtils.java <<'EOF'
package org.apache.commons.lang;
public class WordUtils {
    public static String capitalize(String s) { return s; }
    public static String capitalizeFully(String s, char... d) { return s; }
    public static String wrap(String s, int l) { return s; }
}
EOF
stub org/apache/commons/lang/math/NumberUtils.java <<'EOF'
package org.apache.commons.lang.math;
public class NumberUtils {
    public static final Integer INTEGER_ZERO = Integer.valueOf(0);
    public static int toInt(String s, int d) { return d; }
    public static boolean isNumber(String s) { return false; }
    public static boolean isDigits(String s) { return false; }
    public static long toLong(String s, long d) { return d; }
    public static Integer createInteger(String s) { return null; }
    public static Long createLong(String s) { return null; }
    public static Number createNumber(String s) { return null; }
    public static int compare(int a, int b) { return 0; }
}
EOF
stub org/apache/commons/lang3/Validate.java <<'EOF'
package org.apache.commons.lang3;
public class Validate {
    public static <T> T notNull(T o, String m) { return o; }
    public static void isTrue(boolean b, String m, Object... v) {}
}
EOF
for iface in EbeanServer config/ServerConfig internal/api/SpiEbeanServer; do
    case "$iface" in
        EbeanServer) pkg="package com.avaje.ebean;"; body="public interface EbeanServer {}";;
        config/ServerConfig) pkg="package com.avaje.ebean.config;"; body="";;
        internal/api/SpiEbeanServer) pkg="package com.avaje.ebeaninternal.api;"; body="public interface SpiEbeanServer extends com.avaje.ebean.EbeanServer { com.avaje.ebeaninternal.server.ddl.DdlGenerator getDdlGenerator(); }";;
    esac
    stub "com/avaje/ebean/$iface.java" <<EOF
$pkg
$body
EOF
done
stub com/avaje/ebean/config/ServerConfig.java <<'EOF'
package com.avaje.ebean.config;
public class ServerConfig {
    public void setDefaultServer(boolean b) {}
    public void setRegister(boolean b) {}
    public void setClasses(java.util.List<Class<?>> c) {}
    public void setName(String n) {}
    public void setDatabaseUrl(String u) {}
    public void setUsername(String u) {}
    public void setPassword(String p) {}
    public void setDataSourceConfig(DataSourceConfig c) {}
    public void addClass(Class<?> c) {}
    public DataSourceConfig getDataSourceConfig() { return new DataSourceConfig(); }
}
EOF
stub com/avaje/ebean/config/DataSourceConfig.java <<'EOF'
package com.avaje.ebean.config;
public class DataSourceConfig {
    public String getUrl() { return ""; }
    public void setUrl(String u) {}
    public String getUsername() { return ""; }
    public void setUsername(String u) {}
    public String getPassword() { return ""; }
    public void setPassword(String p) {}
    public String getDriver() { return ""; }
    public void setDriver(String d) {}
}
EOF
stub com/avaje/ebean/EbeanServerFactory.java <<'EOF'
package com.avaje.ebean;
public class EbeanServerFactory { public static EbeanServer create(com.avaje.ebean.config.ServerConfig c) { return null; } }
EOF
stub com/avaje/ebeaninternal/server/ddl/DdlGenerator.java <<'EOF'
package com.avaje.ebeaninternal.server.ddl;
public class DdlGenerator {
    public String generateCreateDdl() { return ""; }
    public String generateDropDdl() { return ""; }
    public void runScript(boolean create, String ddl) {}
}
EOF
stub org/jetbrains/annotations/NotNull.java <<'EOF'
package org.jetbrains.annotations;
@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS)
public @interface NotNull { String value() default ""; }
EOF
stub org/jetbrains/annotations/Nullable.java <<'EOF'
package org.jetbrains.annotations;
@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS)
public @interface Nullable { String value() default ""; }
EOF
stub org/jetbrains/annotations/ApiStatus.java <<'EOF'
package org.jetbrains.annotations;
public @interface ApiStatus { @interface Internal {} }
EOF
stub org/yaml/snakeyaml/Yaml.java <<'EOF'
package org.yaml.snakeyaml;
public class Yaml {
    public Yaml() {}
    public Yaml(org.yaml.snakeyaml.representer.Representer r) {}
    public Yaml(org.yaml.snakeyaml.constructor.BaseConstructor c) {}
    public Yaml(org.yaml.snakeyaml.constructor.BaseConstructor c, org.yaml.snakeyaml.representer.Representer r, DumperOptions o) {}
    public <T> T load(String s) { return null; }
    public <T> T load(java.io.InputStream s) { return null; }
    public <T> T load(java.io.Reader r) { return null; }
    public <T> T loadAs(String s, Class<T> c) { return null; }
    public String dump(Object o) { return ""; }
    public void dump(Object o, java.io.Writer w) {}
    public Iterable<Object> loadAll(java.io.Reader r) { return null; }
}
EOF
stub org/yaml/snakeyaml/LoaderOptions.java <<'EOF'
package org.yaml.snakeyaml;
public class LoaderOptions {}
EOF
stub org/yaml/snakeyaml/DumperOptions.java <<'EOF'
package org.yaml.snakeyaml;
public class DumperOptions {
    public enum FlowStyle { BLOCK, FLOW, AUTO }
    public void setDefaultFlowStyle(FlowStyle f) {}
    public void setIndent(int i) {}
    public void setAllowUnicode(boolean b) {}
    public void setWidth(int w) {}
    public void setPrettyFlow(boolean b) {}
}
EOF
stub org/yaml/snakeyaml/constructor/BaseConstructor.java <<'EOF'
package org.yaml.snakeyaml.constructor;
import java.util.Map;
public class BaseConstructor {
    protected final Map<org.yaml.snakeyaml.nodes.Tag, Construct> yamlConstructors = null;
    protected final Map<String, Construct> yamlMultiConstructors = null;
}
EOF
stub org/yaml/snakeyaml/constructor/Construct.java <<'EOF'
package org.yaml.snakeyaml.constructor;
import org.yaml.snakeyaml.nodes.Node;
public interface Construct {
    Object construct(Node node);
    void construct2ndStep(Node node, Object object);
}
EOF
stub org/yaml/snakeyaml/constructor/AbstractConstruct.java <<'EOF'
package org.yaml.snakeyaml.constructor;
import org.yaml.snakeyaml.nodes.Node;
public abstract class AbstractConstruct implements Construct {
    public abstract Object construct(Node n);
    public void construct2ndStep(Node node, Object object) {}
}
EOF
stub org/yaml/snakeyaml/constructor/ConstructYamlMap.java <<'EOF'
package org.yaml.snakeyaml.constructor;
import org.yaml.snakeyaml.nodes.Node;
public class ConstructYamlMap implements Construct {
    public Object construct(Node node) { return null; }
    public void construct2ndStep(Node node, Object object) {}
}
EOF
stub org/yaml/snakeyaml/constructor/SafeConstructor.java <<'EOF'
package org.yaml.snakeyaml.constructor;
public class SafeConstructor extends BaseConstructor {
    public static final Construct undefinedConstructor = null;
    public SafeConstructor() {}
    public SafeConstructor(org.yaml.snakeyaml.LoaderOptions o) {}
    public Object construct(org.yaml.snakeyaml.nodes.Node node) { return null; }
}
EOF
stub org/yaml/snakeyaml/constructor/Constructor.java <<'EOF'
package org.yaml.snakeyaml.constructor;
public class Constructor extends SafeConstructor {}
EOF
stub org/yaml/snakeyaml/nodes/Node.java <<'EOF'
package org.yaml.snakeyaml.nodes;
public abstract class Node {
    public Tag getTag() { return null; }
    public boolean isTwoStepsConstruction() { return false; }
    public void setTwoStepsConstruction(boolean b) {}
}
EOF
stub org/yaml/snakeyaml/nodes/Tag.java <<'EOF'
package org.yaml.snakeyaml.nodes;
public class Tag {
    public static final Tag MAP = new Tag();
    public static final Tag SEQ = new Tag();
    public static final Tag STR = new Tag();
    public Tag() {}
    public Tag(String value) {}
    public boolean startsWith(String prefix) { return false; }
    public String getValue() { return ""; }
}
EOF
stub org/yaml/snakeyaml/representer/Represent.java <<'EOF'
package org.yaml.snakeyaml.representer;
import org.yaml.snakeyaml.nodes.Node;
public interface Represent { Node representData(Object data); }
EOF
stub org/yaml/snakeyaml/representer/RepresentMap.java <<'EOF'
package org.yaml.snakeyaml.representer;
import org.yaml.snakeyaml.nodes.Node;
public class RepresentMap implements Represent { public Node representData(Object data) { return null; } }
EOF
stub org/yaml/snakeyaml/representer/Representer.java <<'EOF'
package org.yaml.snakeyaml.representer;
import java.util.Map;
public class Representer {
    protected final Map<Class<?>, Represent> multiRepresenters = null;
    protected final Map<Class<?>, Represent> representers = null;
    public void setDefaultFlowStyle(org.yaml.snakeyaml.DumperOptions.FlowStyle f) {}
}
EOF
stub org/yaml/snakeyaml/representer/SafeRepresenter.java <<'EOF'
package org.yaml.snakeyaml.representer;
public class SafeRepresenter extends Representer {}
EOF
stub org/yaml/snakeyaml/reader/UnicodeReader.java <<'EOF'
package org.yaml.snakeyaml.reader;
import java.io.InputStream;
import java.io.Reader;
public class UnicodeReader extends Reader {
    public UnicodeReader(InputStream in) {}
    public int read(char[] cbuf, int off, int len) { return -1; }
    public void close() {}
}
EOF
stub org/yaml/snakeyaml/error/YAMLException.java <<'EOF'
package org.yaml.snakeyaml.error;
public class YAMLException extends RuntimeException {
    public YAMLException(String m) { super(m); }
    public YAMLException(String m, Throwable t) { super(m, t); }
    public YAMLException(Throwable t) { super(t); }
}
EOF
stub org/yaml/snakeyaml/external/biz/base64Coder/Base64Coder.java <<'EOF'
package org.yaml.snakeyaml.external.biz.base64Coder;
public class Base64Coder {
    public static String encodeString(String s) { return s; }
    public static String decodeString(String s) { return s; }
    public static String encode(byte[] b) { return ""; }
    public static byte[] decode(String s) { return new byte[0]; }
}
EOF

# --- Vault (provided-зависимость, на CI берётся из jitpack)
stub net/milkbowl/vault/economy/Economy.java <<'EOF'
package net.milkbowl.vault.economy;
public interface Economy {
    String getName();
    boolean isEnabled();
    String format(double amount);
    String currencyNameSingular();
    String currencyNamePlural();
    double getBalance(String playerName);
    boolean has(String playerName, double amount);
    boolean withdrawPlayer(String playerName, double amount);
    boolean depositPlayer(String playerName, double amount);
}
EOF
stub net/milkbowl/vault/permission/Permission.java <<'EOF'
package net.milkbowl.vault.permission;
public abstract class Permission {
    public abstract String getName();
    public abstract boolean isEnabled();
    public abstract boolean has(String world, String player, String permission);
    public abstract boolean has(String player, String permission);
    public abstract boolean playerHas(String world, String player, String permission);
    public abstract String[] getPlayerGroups(String world, String player);
    public abstract String[] getPlayerGroups(org.bukkit.entity.Player player);
    public abstract String getPrimaryGroup(String world, String player);
}
EOF

# --- json-simple: приходит транзитивно из spigot-api, здесь только сигнатуры
stub org/json/simple/JSONObject.java <<'EOF'
package org.json.simple;
public class JSONObject extends java.util.HashMap<String,Object> {
    public String toJSONString() { return ""; }
    public static String toJSONString(java.util.Map<?,?> m) { return ""; }
}
EOF
stub org/json/simple/JSONArray.java <<'EOF'
package org.json.simple;
public class JSONArray extends java.util.ArrayList<Object> {
    public String toJSONString() { return ""; }
    public static String toJSONString(java.util.List<?> l) { return ""; }
}
EOF
stub org/json/simple/parser/JSONParser.java <<'EOF'
package org.json.simple.parser;
public class JSONParser {
    public Object parse(String s) throws ParseException { return null; }
    public Object parse(java.io.Reader r) throws ParseException { return null; }
}
EOF
stub org/json/simple/parser/ParseException.java <<'EOF'
package org.json.simple.parser;
public class ParseException extends Exception { public ParseException(String m) { super(m); } }
EOF

find "$STUBS" -name '*.java' > "$WORK/stubs.txt"

echo "==> API ядра"
find "$CORE_DIR/bukkit/src/main/java" -name '*.java' \
    | grep -v -e 'BoundingBox.java' -e 'RayTraceResult.java' > "$WORK/api.txt"
mkdir -p "$WORK/api-classes"
"$JAVA_BIN" -cp "$JDT_JAR" org.eclipse.jdt.internal.compiler.batch.Main \
    -proc:none -nowarn -source 1.8 -target 1.8 \
    -d "$WORK/api-classes" @"$WORK/stubs.txt" @"$WORK/api.txt" > "$WORK/api.log" 2>&1 || true

classes=$(find "$WORK/api-classes" -name '*.class' | wc -l)
if [ "$classes" -lt 100 ]; then
    echo "Не удалось собрать API ядра:" >&2
    tail -20 "$WORK/api.log" >&2
    exit 1
fi
echo "    классов API: $classes"

echo "==> LWC против API ядра"
# JDT не раскрывает wildcard в -cp, поэтому список jar-файлов собирается явно
PLUGIN_JARS="$(find "$ROOT/core/lib/plugins" -name '*.jar' | tr '\n' ':')"
find "$ROOT/core/src/main/java" -name '*.java' > "$WORK/lwc.txt"
mkdir -p "$WORK/lwc-classes"
"$JAVA_BIN" -cp "$JDT_JAR" org.eclipse.jdt.internal.compiler.batch.Main \
    -proc:none -nowarn -source 1.7 -target 1.7 \
    -cp "$WORK/api-classes:${PLUGIN_JARS%:}" \
    -d "$WORK/lwc-classes" @"$WORK/lwc.txt" @"$WORK/stubs.txt" > "$WORK/lwc.log" 2>&1 || true

if grep -qE "^[0-9]+\. ERROR" "$WORK/lwc.log"; then
    echo "LWC не компилируется против API ядра:" >&2
    grep -A3 -E "^[0-9]+\. ERROR" "$WORK/lwc.log" | head -40 >&2
    exit 1
fi

# Классы с собственными зависимостями (org.json и т.п.) собираются следующим шагом,
# когда classpath уже содержит собранный код плагина.
find "$ROOT/core/src/main/java" -name '*.java' > "$WORK/lwc-all.txt"
"$JAVA_BIN" -cp "$JDT_JAR" org.eclipse.jdt.internal.compiler.batch.Main \
    -proc:none -nowarn -source 1.7 -target 1.7 \
    -cp "$WORK/api-classes:$WORK/lwc-classes:${PLUGIN_JARS%:}" \
    -d "$WORK/lwc-classes" @"$WORK/lwc-all.txt" > "$WORK/lwc2.log" 2>&1 || true

if grep -qE "^[0-9]+\. ERROR" "$WORK/lwc2.log"; then
    echo "LWC не компилируется против API ядра (второй проход):" >&2
    grep -A3 -E "^[0-9]+\. ERROR" "$WORK/lwc2.log" | head -40 >&2
    exit 1
fi
echo "    классов LWC: $(find "$WORK/lwc-classes" -name '*.class' | wc -l)"

echo "==> Байткод-проверка ссылок"
"$ROOT/tools/check-api-compat.py" "$WORK/lwc-classes" "$WORK/api-classes"

# Компиляция доказывает, что символы совпали. Этот шаг проверяет, что каждый
# класс LWC действительно ЗАГРУЖАЕТСЯ с этим API: сигнатуры, обобщённые типы
# и аннотации разрешаются. Отсутствие необязательного плагина (WorldGuard,
# Towny и т.п.) не считается ошибкой — так же, как на живом сервере.
echo "==> Рантайм-загрузка классов LWC"
JAVA_HOME="$JAVA_HOME" JDT_JAR="$JDT_JAR" CHECK_RUNTIME_CP="$STUBS" \
    "$ROOT/tools/check-runtime.py" "$WORK/lwc-classes" "$WORK/api-classes"
