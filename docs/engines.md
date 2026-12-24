# Engines

An engine is Socket Forge compiled against one Forge, laid out so an app can run it with a Java
runtime of its own: no git, Maven or Forge checkout needed to run it. An app can build engines ahead
of time and ship them, and build others on its player's computer when they choose another Forge.
`scripts/build-engine.mjs` builds one.

## Building one

From any public fork of Forge on GitHub, at a branch, tag or commit:

```bash
node scripts/build-engine.mjs --repo Card-Forge/forge --ref master
```

It asks GitHub which commit the ref names, downloads that commit's source as an archive (no git
needed) and unpacks the root project and the modules Socket Forge uses. It installs Forge's modules
into the Maven repository under a version of their own (`<version code>-<commit12>`, as
`build-fork.mjs` does), builds Socket Forge against them with Adventure's patch (`adventure.mjs`),
copies every jar it needs, and keeps Forge's `res/`. It packs Forge's 34,500 card files into
`res/cardsfolder/cardsfolder.zip`, which Forge reads as it is and faster than the files. Forge's source is deleted once it is built.

The engine goes into the builds folder (`SOCKET_FORGE_FORGE_FORKS`, default `vendor/forge-forks/`)
as `<owner>__<name>__<commit12>/`, and a commit built already is left as it is. `--out <dir>` puts it
elsewhere. `--forge-src <dir> --version <v>` builds from a Forge checkout whose modules are installed
already (the pinned Forge, which `build-forge.mjs` installs) instead of downloading one.

It needs Node, Maven 3.9 or newer (`mvn` on the PATH) and a Java 17 or newer JDK (`JAVA_HOME`).
`--m2 <dir>` names the Maven repository. A first build with an empty Maven repository downloads
about 250 MB of Forge's source and 150 MB of libraries, and takes a minute or two.

Socket Forge must compile against the Forge chosen. A fork near the pinned commit does; one far from
it may not, and the build stops with the compiler's errors ([`forge-forks.md`](forge-forks.md), What
a fork needs). A Forge whose Adventure files differ from what the patch expects, or whose Adventure
modules don't build, gets an engine without Adventure.

Lines starting `@@ ` say how far the build is, as JSON: `{ step, steps, label }`, then `{ done, id }`
or `{ error }`.

## What's inside

```
engine.json      what the engine is
build.json       written last: { repo, ref, commit, version, builtAt }
host/            socket-forge.jar and lib/, every jar it needs, Forge's included
res/             Forge's res folder, its cards packed into one zip
LICENSE          Socket Forge's licence (GPL-3.0-or-later)
FORGE-LICENSE    Forge's (GPL-3.0)
```

`engine.json`:

| Field | What it is |
| --- | --- |
| `server.version`, `server.protocol` | Socket Forge's version and protocol ([`protocol.md`](protocol.md)). |
| `forge` | The Forge it holds: `repository`, `ref`, `commit` and the `version` its modules were built as. |
| `java` | The oldest Java it runs on. |
| `classpath` | The class path, relative to the engine's folder, in this order: Socket Forge's jar carries Adventure's patched Forge classes, which must come before Forge's own. |
| `mainClass` | Socket Forge. |
| `adventureMainClass` | Adventure with Socket Forge inside it; absent when the engine has no Adventure. |
| `jvmArgs` | The flags Forge needs on Java 17 and newer: native access for LWJGL, and `java.base` opened to the XStream that reads and writes quests. |
| `res` | Forge's res folder, relative to the engine's folder. |

## Running one

```bash
cd <engine>
SOCKET_FORGE_FORGE_INSTALL="$PWD" PORT=7171 java <jvmArgs> -cp "host/socket-forge.jar:host/lib/*" socketforge.Main
```

On Windows the class path separator is `;`. `SOCKET_FORGE_FORGE_INSTALL` names the folder that holds
`res/`; Socket Forge uses it as it is. An app that adds cards or editions of its own makes its own
install folder (links to the engine's `res/`, with its own files added) and names that instead
([README](../README.md#forges-folders)). Adventure starts the same way with `adventureMainClass`, run
from the install folder, since Forge's launcher looks for `res/` in the working folder.
