# scripts

Node scripts that build Forge and start Socket Forge. Run them from Socket Forge's folder, or through `npm start`, `npm run adventure` and `npm run build-forge`.

| File | What it does |
| --- | --- |
| `start.mjs` | Starts Socket Forge on its own (`npm start`): checks the tools, builds Forge if it isn't built, and runs Socket Forge. `--build <id>` runs it on a fork's build. |
| `launch.mjs` | What `start.mjs` is made of, for an app that starts Socket Forge itself: `checkTools` (Java, Maven, Node), `ensureForge` (build Forge if needed), `serverCommand` (the command and environment that run it), `freePort` and `listening`. Apps use this and `commands.mjs`, so treat a change to what they export as a change to Socket Forge's interface. |
| `build-forge.mjs` | Checks out the Forge commit in `../forge-version.json` into `vendor/forge/` and installs Forge's modules into `~/.m2`. `--skip-fetch` rebuilds without fetching; `--adventure` installs only the libGDX modules that Adventure mode needs. |
| `adventure.mjs` | Runs Forge's Adventure mode with a Socket Forge in the same process (`npm run adventure`). Copies Forge's `DuelScene` and `GameLauncher` from `vendor/forge`, applies the exact replacements in `PATCHES` and `LAUNCHER_PATCHES`, and builds them with the Maven `adventure` profile. |
| `forks.mjs` | Builds of other Forge forks: where they are kept (`vendor/forge-forks/`), and the version and folder each build uses. See [`../docs/forge-forks.md`](../docs/forge-forks.md). |
| `build-fork.mjs` | Downloads one fork of Forge at a branch, tag or commit and builds it into `vendor/forge-forks/`. |
| `build-engine.mjs` | Builds an engine: Socket Forge compiled against one Forge, with every jar and Forge's `res/`, in a folder an app runs with a Java runtime of its own (`../docs/engines.md`). From a GitHub fork's branch, tag or commit (downloaded, no git needed), or from a Forge checkout already installed. |
| `commands.mjs` | Runs `npm` and `mvn` the same way on Windows, where they are `.cmd` files, and stops a process with its children. |
| `*.test.mjs` | Tests for the files above. `npm run scripts-test` runs them. |
