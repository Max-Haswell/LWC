#!/usr/bin/env python3
"""Bytecode-level check that LWC only uses API present in a target server jar.

The compiler run proves the plugin compiles against a given API. This script goes
one step further: it reads every reference from LWC class files (methods, fields)
that points at a class provided by the server, resolves the member through the
class hierarchy, and verifies that it really exists in the reference API. That
catches members that exist in the compile classpath but are missing on an older
server (the 1.7.10 case).

Usage:
    tools/check-api-compat.py <plugin-classes-dir> <api-classes-dir> [more api dirs]

Exit code 0 means every referenced member resolved inside the target API.
"""

import os
import struct
import sys

HEADER = struct.Struct(">4sHH")

# constant pool tags (JVMS 4.4)
UTF8, INTEGER, FLOAT = 1, 3, 4
LONG, DOUBLE = 5, 6
CLASSPTR, STRINGPTR, FIELDPTR, METHODPTR, IMFMETHODPTR = 7, 8, 9, 10, 11
NAMEANDTYPE, METHODHANDLE, METHODTYPE = 12, 15, 16
DYNAMIC, INVOKEDYNAMIC, MODULE, PACKAGE = 17, 18, 19, 20

# packages delivered by the server itself; everything else comes from the plugin
# jar or from java.*, and is not the subject of this check
SERVER_PACKAGES = ("org/bukkit/", "org/spigotmc/", "net/minecraft/")

# members inherited from java.lang.Object / java.lang.Enum, i.e. always present
JAVA_OBJECT_METHODS = {
    "toString", "ordinal", "equals", "hashCode", "getClass", "clone", "finalize",
    "compareTo", "name", "notify", "notifyAll", "wait", "values", "valueOf",
}


class ClassFile:
    """Minimal class file reader: constant pool, references, hierarchy, members."""

    def __init__(self, path):
        self.path = path
        with open(path, "rb") as handle:
            self.data = data = handle.read()

        magic, _, _ = HEADER.unpack_from(data, 0)
        if magic != b"\xca\xfe\xba\xbe":
            raise ValueError("%s is not a class file" % path)

        self.utf8 = {}
        self.class_index = {}
        self.fieldrefs = {}
        self.methodrefs = {}
        self.name_and_types = {}

        offset = HEADER.size
        (pool_count,) = struct.unpack_from(">H", data, offset)
        offset += 2

        index = 1
        while index < pool_count:
            tag = data[offset]
            offset += 1

            if tag == UTF8:
                (length,) = struct.unpack_from(">H", data, offset)
                offset += 2
                self.utf8[index] = data[offset:offset + length].decode("utf-8", "replace")
                offset += length
            elif tag in (INTEGER, FLOAT):
                offset += 4
            elif tag in (LONG, DOUBLE):
                offset += 8
                index += 1  # occupies two slots
            elif tag == CLASSPTR:
                (name_index,) = struct.unpack_from(">H", data, offset)
                offset += 2
                self.class_index[index] = name_index
            elif tag in (STRINGPTR, METHODTYPE, MODULE, PACKAGE):
                offset += 2
            elif tag in (FIELDPTR, METHODPTR, IMFMETHODPTR):
                class_index, nat_index = struct.unpack_from(">HH", data, offset)
                offset += 4
                target = self.fieldrefs if tag == FIELDPTR else self.methodrefs
                target[index] = (class_index, nat_index)
            elif tag == NAMEANDTYPE:
                name_index, desc_index = struct.unpack_from(">HH", data, offset)
                offset += 4
                self.name_and_types[index] = (name_index, desc_index)
            elif tag == METHODHANDLE:
                offset += 3
            elif tag in (DYNAMIC, INVOKEDYNAMIC):
                offset += 4
            else:
                raise ValueError("unknown constant pool tag %d in %s" % (tag, path))

            index += 1

        self.this_class = self.class_name(
            struct.unpack_from(">H", data, offset + 2)[0])
        self.super_class = self.class_name(
            struct.unpack_from(">H", data, offset + 4)[0])

        offset += 6
        (interfaces,) = struct.unpack_from(">H", data, offset)
        offset += 2
        self.interfaces = []
        for _ in range(interfaces):
            self.interfaces.append(self.class_name(
                struct.unpack_from(">H", data, offset)[0]))
            offset += 2

        self.fields, self.methods = self._members(data, offset)

    def class_name(self, pool_index):
        return self.utf8.get(self.class_index.get(pool_index, 0), "")

    def _members(self, data, offset):
        """Read the field and method blocks; returns (field names, method names)."""
        fields, methods = set(), set()

        for kind in (0, 1):
            (count,) = struct.unpack_from(">H", data, offset)
            offset += 2
            for _ in range(count):
                _, name_index, _, attributes = struct.unpack_from(">HHHH", data, offset)
                offset += 8
                (fields if kind == 0 else methods).add(self.utf8.get(name_index, ""))
                for _ in range(attributes):
                    _, length = struct.unpack_from(">HI", data, offset)
                    offset += 6 + length

        return fields, methods

    def references(self):
        for pool, kind in ((self.fieldrefs, "field"), (self.methodrefs, "method")):
            for class_index, nat_index in pool.values():
                owner = self.class_name(class_index)
                name_index, _ = self.name_and_types.get(nat_index, (0, 0))
                yield kind, owner, self.utf8.get(name_index, "")


class Api:
    def __init__(self, roots):
        self.roots = roots
        self._cache = {}

    def load(self, internal_name):
        internal_name = internal_name.replace(".", "/")
        if internal_name in self._cache:
            return self._cache[internal_name]

        parsed = None
        relative = internal_name + ".class"
        for root in self.roots:
            candidate = os.path.join(root, relative)
            if os.path.isfile(candidate):
                parsed = ClassFile(candidate)
                break

        self._cache[internal_name] = parsed
        return parsed

    def has_member(self, internal_name, kind, member, seen=None):
        """Resolve a member through the superclass/interface chain."""
        if seen is None:
            seen = set()

        internal_name = internal_name.replace(".", "/")
        if internal_name in seen:
            return False
        seen.add(internal_name)

        parsed = self.load(internal_name)
        if parsed is None:
            return False

        members = parsed.methods if kind == "method" else parsed.fields
        if member in members:
            return True

        # every enum is a java.lang.Enum, and every class is an Object: toString(),
        # ordinal(), equals() and friends are inherited from the JDK, not the API
        if kind == "method" and member in JAVA_OBJECT_METHODS:
            return True

        for parent in [parsed.super_class] + parsed.interfaces:
            if parent and self.has_member(parent, kind, member, seen):
                return True

        return False


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2

    plugin_dir = argv[1]
    api = Api(argv[2:])

    checked = 0
    problems = []

    for root, _, files in os.walk(plugin_dir):
        for name in sorted(files):
            if not name.endswith(".class"):
                continue

            parsed = ClassFile(os.path.join(root, name))

            for kind, owner, member in parsed.references():
                if not owner.startswith(SERVER_PACKAGES):
                    continue

                checked += 1

                if api.load(owner) is None:
                    problems.append("%s: %s.%s -> class missing on server" % (name, owner, member))
                    continue

                if not api.has_member(owner, kind, member):
                    problems.append("%s: %s %s.%s -> member missing on server"
                                    % (name, kind, owner, member))

    print("server references checked: %d" % checked)

    if problems:
        print("PROBLEMS (%d):" % len(problems))
        for problem in problems:
            print("  " + problem)
        return 1

    print("OK: every referenced member exists in the target API")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
