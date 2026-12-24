# Running Socket Forge on a fork of Forge

Socket Forge runs on the pinned release of Forge (`forge-version.json`). It can also run on a build of any GitHub fork of Forge, at a branch, tag or commit: to play a fork's engine change, such as an open pull request, before Forge takes it in. To ship a change with Socket Forge, pin it to the fork instead (`forge-version.json` and `pom.xml`).

It needs git, Maven 3.9 or newer and a Java 17 (or newer) JDK.

```bash
node scripts/build-fork.mjs --repo Card-Forge/forge --ref master
node scripts/start.mjs --build Card-Forge__forge__3325dfa1c3b8
```

An app's own launcher does the same with `launch.mjs`: `serverCommand({ port, build })` gives the command that starts Socket Forge on a build, `FORKS_DIR` is where builds go, and `BUILD_FORK` is the build script. Forge runs in Socket Forge's own process, so moving to another build means stopping Socket Forge and starting it again on that build.

## How it works

- **Building.** `scripts/build-fork.mjs` finds the commit (`git ls-remote` for a branch or tag), fetches it shallow and sparse (the four modules Socket Forge uses), and installs those modules with Maven. Then it compiles Socket Forge against them. It prints `@@ {json}` lines for each step (`{ step, steps, label }`, then `{ done, id }` or `{ error }`), for an app that shows a progress bar. It takes a few minutes and about a gigabyte per build. Most of that is Forge's card scripts and `res/`. A commit already built finishes at once.
- **Kept apart.** Each build is one commit of one fork, in `vendor/forge-forks/<owner>__<name>__<commit12>/` (`SOCKET_FORGE_FORGE_FORKS` to move it). It holds the checkout (`forge/`), its own Maven repository (`m2/`), and Socket Forge compiled against it (`host/`). `vendor/forge` and `~/.m2` are never written. The build's Maven repository is chained in front of `~/.m2`, which Maven 3.9's `maven.repo.local.tail` reads but never writes, so Forge's dependencies aren't downloaded again. Forge's modules are installed under a version of their own (`2.0.17-<commit12>`): the build writes it into the checkout's poms in place of `${revision}`, or in place of a release tag's written-out version. That matters for a second reason: Forge's main branch installs poms with `${revision}` unresolved, which a project depending on them can't read. `build.json` is written last. A folder without it is an unfinished build, which the next attempt reuses.
- **Starting.** `serverCommand` runs Socket Forge on the build with `-Dforge.version`, `-Dserver.build.dir` (a `pom.xml` property, default `target/`) and the build's Maven repository, with `FORGE_RES` pointing at the build's `res/`. It takes as long as any start, with no rebuild. A build id that isn't a finished build starts the pinned release.

The scripts' shared code is `scripts/forks.mjs`.

## What a fork needs

The host is written against the pinned Forge: it implements Forge's GUI interfaces and calls Forge's classes directly. A fork's build is only usable when the host compiles against it. The build's last step checks this and fails with the compiler's errors when it doesn't.

- A fork near the pinned commit works. The pin follows Forge's main branch (`forge-version.json`), so forks based on a recent main branch, such as pull requests to Forge, build.
- A fork much older or newer than the pin may not. When Forge changes what the host uses, move the pin to a commit near the fork's base (`forge-version.json` and `pom.xml`) and port the host to it. Forks of that base then build. Building against two Forge versions at once would mean reflection shims for every change in Forge's API, which doesn't scale.

## The Forge Socket Forge is pinned to

`forge-version.json` names the commit. It is Forge's own master branch of 2026-12-16 with one open pull request merged in, [Implements the Augment Mechanic](https://github.com/Card-Forge/forge/pull/12299) by Rensen3, and it is kept in [drowsyprof/forge](https://github.com/drowsyprof/forge) so that the commit stays available. Socket Forge carries no changes of its own to Forge. Once Forge merges that pull request, the pin can point at Forge itself.

To move the pin:

1. Set `repository`, `branch`, `commit`, `date` and `version` in `forge-version.json`, and `forge.version` in `pom.xml`.
2. Run `npm run build-forge`, then `npm test`.
3. Fix what no longer compiles. Search the class comments for "Depends on Forge" and check each: those use Forge's private parts, which can change without a compiler error.
4. Play a game, and Adventure too if its patches changed.
