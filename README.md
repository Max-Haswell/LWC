LWC
======

*The* chest (and other blocks) protection plugin.

Compilation
-----------

We use maven to handle our dependencies.

* Install [Maven 3](http://maven.apache.org/download.html)
* Check out this repo and: `mvn clean package`

The core LWC plugin will be found inside `core/target/LWC-release-<version>.jar`

Release versions
----------------

LWC is **always** built as a release (never `-SNAPSHOT`). The version lives in
the `VERSION` file and is mirrored into every `pom.xml`.

Every change to the plugin bumps the patch version automatically:

* commit hook: run `tools/install-git-hooks.sh` once per clone — every commit that
  touches the plugin (`core/src`, `modules/*/src`, pom files) increases the
  version, e.g. `4.5.1` → `4.5.2`.
* manual: `tools/version.sh bump` (or `tools/version.sh set 4.6.0`).
* verify: `tools/version.sh check` (also refuses to build with `SNAPSHOT`).
