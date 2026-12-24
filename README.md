# Socket Forge

A server that runs [Forge](https://github.com/Card-Forge/forge), the open-source Magic: The Gathering rules engine, without Forge's own windows. Programs connect to it over a WebSocket to start games and play them, against each other or Forge's AI. They draw their own screens.

It is unofficial and isn't part of Forge. It is licensed GPL-3.0-or-later, because it links Forge, which is GPL.

## Is this what you need?

- **To play Forge in a browser,** use Forge Web, which is part of [Forge](https://github.com/Card-Forge/forge).
- **To build your own Forge frontend, bot or tool,** use this. Its protocol is documented and versioned for other programs. Forge Web's messages are internal to its own page and can change with any Forge commit.

## How a program uses it

1. Start the server (below). It listens on this computer only, on port 7171, until you change that.
2. Connect a WebSocket to `ws://localhost:7171/ws` and send `hello`. You are a player now. With the server's admin key you are also its admin, who changes settings and can play Forge's own modes.
3. Make a lobby (`createLobby`) or join one (`joinLobby`), choose a deck, and say when you are ready. Its leader starts the game (`startGame`). A seat can be for another player or for Forge's AI.
4. For the seat you are on, the server sends the game's `state`, the current `prompt` (pass priority, declare attackers...) and each question Forge asks (`ask`: choose targets, order triggers...). Send back what the player does (`act`) and answers (`answer`).

From JavaScript or TypeScript, [the client library](https://github.com/drowsyprof/socket-forge.js) does the connecting and has types for every message.

Every message is in the [protocol reference](docs/protocol.md). It is made from the JSON Schema files in [`protocol/`](protocol/README.md), which the server checks messages against.

Besides single games, it offers Forge's own modes: Quest, Planar Conquest, gauntlets, puzzles, Sealed and booster drafts, and Adventure.

## Running it

You need a Java 17 or newer JDK, Maven, Git and Node 22.12 or newer. On macOS: `brew install openjdk@17 maven`.

```bash
npm start
```

The first run downloads and builds Forge, which takes about a minute and a half. Then it starts the server and prints an address that opens it as its admin. It refuses to start if the port is taken. [Settings](docs/settings.md) lists what you can change, and how to [let others on your network in](docs/settings.md#playing-over-a-network).

To have something to look at, serve the [example frontend](https://github.com/drowsyprof/socket-forge.js/tree/main/examples/frontend), a small web page that people can play whole games with.

```bash
npm test
```

Runs the tests of the scripts and the Java unit tests. The Java tests compile against Forge, so Forge must be built first; `npm start` does that, and so does `npm run build-forge`.

A program that starts Socket Forge itself imports `scripts/launch.mjs`, which checks the tools, builds Forge if needed and gives the command to run.

## What is in this folder

| Path | What it is |
| --- | --- |
| [`src/`](src/README.md) | The Java code and its tests. |
| [`scripts/`](scripts/README.md) | Node scripts that build Forge and start Socket Forge. |
| [`protocol/`](protocol/README.md) | Every message, as JSON Schema. |
| [`docs/`](docs/README.md) | The protocol reference, the settings, and notes on a few larger features. |
| `forge-version.json` | The Forge commit Socket Forge is built against. `pom.xml` names the same version. |
| `pom.xml` | The Maven build. |
| `vendor/` | Not in git. Forge's source and builds, made by the scripts. |
| `target/` | Not in git. Maven's output. |

## Which Forge it uses

`forge-version.json` pins one Forge commit. `scripts/build-forge.mjs` checks that commit out into `vendor/forge/` and installs Forge's modules into the local Maven repository (`~/.m2`). To move to another commit, change `forge-version.json` and `forge.version` in `pom.xml` together, then run `npm run build-forge`.

The pin can point at Forge's own repository or at a fork. Use a fork only when Socket Forge needs an engine change Forge hasn't taken yet, and go back to Forge's repository once it has.

Socket Forge can also run on a build of another fork, built with `scripts/build-fork.mjs`. See [`docs/forge-forks.md`](docs/forge-forks.md).

Where Socket Forge reads one of Forge's private fields, or depends on how a Forge class behaves inside, the class comment says so and names the Forge version. Check those when moving the pin.

## Engines

An app that ships Socket Forge, or lets its players choose a Forge, builds an engine: Socket Forge compiled against one Forge, with every jar it needs and Forge's `res/`, in one folder that a Java runtime runs with nothing else installed. `npm run build-engine -- --repo <owner/name> --ref <branch, tag or commit>` builds one from any public fork on GitHub, downloading it without git; Maven and a JDK do the rest. See [`docs/engines.md`](docs/engines.md).

## Forge's folders

Socket Forge uses Forge's own data and cache folders, the same ones a Forge install on the computer uses (`~/Library/Application Support/Forge` and `~/Library/Caches/Forge` on macOS). Preferences, decks, quest and Adventure saves, custom cards and downloaded card images are shared with any Forge install. Don't play the same Adventure save in two programs at once.

Forge reads its game files (cards, editions, block data) from its `res/` folder. Socket Forge gives Forge a copy of `res/` made of links to Forge's files, built per process under its cache folder (`~/Library/Caches/Socket Forge/` on macOS, `%LOCALAPPDATA%\Socket Forge\Cache` on Windows, `~/.cache/socket-forge` on Linux). An app that adds its own cards, editions or block data builds its own `res/` (links to Forge's files, with its own added) and sets `SOCKET_FORGE_FORGE_INSTALL`; Socket Forge uses that folder as it is. See [Settings](docs/settings.md).

Forge's `res/` is about 470 MB, most of it Adventure's worlds, the card scripts and translations. An app that ships Socket Forge ships all of it.

## Card images

`/img` serves pictures from Forge's image cache. A picture that isn't there yet is downloaded by Forge's own image fetcher, from Scryfall, following Forge's preferences. On its first start Socket Forge downloads Scryfall's card index once (about 75 MB), as Forge offers on its first run, so pictures come from Scryfall's image server instead of its rate-limited API.

## Adventure

Forge's Adventure mode needs a window and OpenGL, so it runs in a process of its own: `npm run adventure`, on port 7181. That process holds Forge's Adventure app and a second Socket Forge. When a fight starts, the duel goes to the connected app as a normal game; when it ends, the result goes back to Adventure. With `SOCKET_FORGE_ADVENTURE_SCREEN=client`, Adventure's window stays hidden and its screen is streamed to the app, which sends back mouse and keyboard input.

`scripts/adventure.mjs` builds this from Forge's source and patches two of Forge's classes (`DuelScene` and `GameLauncher`) with exact text replacements. If Forge changes those lines, the script stops and names them.

## Tools

These run from this folder with Maven, after Forge is built:

| Command | What it does |
| --- | --- |
| `mvn -q exec:java` | Plays one game between two of Forge's AIs and prints the result. |
| `mvn -q exec:java -Dexec.mainClass=socketforge.tools.FindCard -Dexec.args="'Card Name'"` | Says whether Forge knows each card. Arguments ending in `.dck` are read as deck files. |
| `mvn -q exec:java -Dexec.mainClass=socketforge.tools.OpenBoosters -Dexec.args="[--block text] [booster name]..."` | Opens the named special boosters and prints their cards; `--block` lists the blocks whose name contains the text. |

## Security

- **Everyone who connects is a player.** They can join and make lobbies, chat and play. A player sees only what their seat may see, and can't touch the server's settings, saves or saved decks.
- **The admin** is whoever has the admin key. The server prints it when it starts. Don't share that address.
- **At first the server is for this computer only.** To let your network in, set `listen` to `network` and choose a password, or `open` for no password at all ([Settings](docs/settings.md)).
- **Websites can't use it** unless you list them in `origins`.
- **Traffic isn't encrypted.** On a network you don't trust, or to reach it over the internet, put it behind something that adds HTTPS.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Most of this code was written by LLMs under a human engineer's direction: [how LLMs are used](https://github.com/drowsyprof/socket-forge.game-night/blob/main/LLM-DISCLOSURE.md).
