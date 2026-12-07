LWC
======

*The* chest (and other blocks) protection plugin.

Compilation
-----------

We use maven to handle our dependencies.

* Install [Maven 3](http://maven.apache.org/download.html)
* Check out this repo and: `mvn clean package`

The core LWC plugin will be found inside `core/target/LWC-v<version>.jar`

Releases
--------

Releases are built and published automatically by GitHub Actions
(`.github/workflows/release.yml`) on every push to `master`/`main` (and this
branch). Only the newest release is kept; it contains a single artifact:

* `LWC-v<version>.jar` — the core plugin

The release description is a "Внесённые изменения" table generated from
`changelog.md` by `tools/release-notes.sh <version>`, so every changelog entry
shows up in the release.

The workflow verifies the version, builds with JDK 8 and checks the artifact
(plugin.yml version, main class, bundled integrations, UTF-8 locales) before
publishing to https://github.com/Max-Haswell/LWC/releases.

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
