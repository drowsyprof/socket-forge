# Settings

## `config.json`

Socket Forge makes this file at its first start, in its data folder:

| System | Folder |
| --- | --- |
| Windows | `%APPDATA%\Socket Forge` |
| macOS | `~/Library/Application Support/Socket Forge` |
| Linux | `~/.local/share/socket-forge` |

Edit it while the server is stopped, or change the settings from a frontend as the admin (`changeSettings` in the [protocol](protocol.md)). The server doesn't start with a wrong or misspelled setting, and says which one it is.

| Setting | At first | |
| --- | --- | --- |
| `listen` | `"this-computer"` | Who can reach the server. `"network"` lets other computers, and needs `access`. |
| `port` | `7171` | |
| `access` | `null` | What people on the network need to connect: `"password"`, or nothing with `"open"`. |
| `password` | `null` | The password, for `access` `"password"`. |
| `frontend` | `null` | A folder of web files to serve at the server's address. |
| `origins` | `[]` | Other websites whose pages may connect, such as `"https://play.example.com"`. Pages of this computer and the server's own always may. |
| `shareSavedDecks` | `false` | Whether every player may see and use the decks saved on this computer. |
| `playersCanCreateLobbies` | `true` | Whether players can make lobbies. The admin always can. |
| `savedGames` | `100` | How many finished games to keep, in the `games` folder beside `config.json`. The oldest are deleted as new ones are saved. `0` saves none. |
| `limits.connections` | `50` | How many connections may be open at once, not counting the admin's. |
| `limits.lobbies` | `10` | How many lobbies there may be. |
| `limits.games` | `6` | How many games they may play at once. Each match of a tournament counts, so a tournament of eight counts as four. |
| `limits.aiPlayers` | `12` | How many of Forge's AI players their games may have together. |

`listen` and `port` count from the next start. The rest count at once when changed over the protocol.

## Playing over a network

At first only this computer can reach the server. To let others in, set these in `config.json` and start it again:

```json
{
  "listen": "network",
  "access": "password",
  "password": "choose one"
}
```

The others open `http://`, this computer's name or address on the network, and the port: `http://192.168.1.20:7171`. `ipconfig` on Windows, or `ip addr` and `ifconfig` elsewhere, shows the address. The page they get is the one in the `frontend` folder, and it asks for the password. The admin key stays with you.

If the others can't open it, the firewall is the likely reason. Windows asks at the first start whether Java may use the network: allow it for private networks.

The server uses plain HTTP, so anyone on the same network could read what it sends, the password among it. For players elsewhere, use a VPN or put a web server with HTTPS in front of it, not an open port on your router.

## The admin key

`admin.key`, in the same folder, holds the key that makes a connection the admin's. The server makes it at its first start and prints an address with it each time. Whoever has it runs the server. Delete the file to get a new key at the next start.

## Environment variables

For programs that start Socket Forge, and for development. All are optional.

| Variable | |
| --- | --- |
| `PORT` | The port, in place of the setting's: for running a second server. |
| `SOCKET_FORGE_DATA` | Another data folder. |
| `SOCKET_FORGE_FRONTEND` | The folder of web files to serve, in place of the setting's: for an app that comes with its frontend. |
| `SOCKET_FORGE_EXTENSIONS` | More folders with [extensions](extensions.md), besides the data folder's `extensions`. Each holds a folder for every extension. Separate them as in `PATH`. |
| `SOCKET_FORGE_NODE` | The program to run for an extension whose `run` starts with `node`. An app that comes with its own Node sets it. |
| `SOCKET_FORGE_CHECK` | Set to anything: the log says when the server sends a message that isn't as `protocol/` describes it. |
| `FORGE_RES` | Where Forge's `res/` is. |
| `SOCKET_FORGE_FORGE_INSTALL` | A folder with a `res/` to use as it is. A program that adds cards, editions or block data to Forge's makes one (links to Forge's files, with its own added) and names it here. |
| `SOCKET_FORGE_ASSETS_DIR` | Where the server builds what Forge sees as its install folder: a `res/` of links to Forge's. Usually a folder for each process, under the server's cache folder. |
| `FORGE_JAVA_HOME` | The JDK for the scripts to use, when it isn't the one they find. |
| `SOCKET_FORGE_FORGE_FORKS` | Where builds of other forks go ([Forge forks](forge-forks.md)). Usually `vendor/forge-forks/`. |
| `SOCKET_FORGE_ADVENTURE_COMMAND`, `SOCKET_FORGE_ADVENTURE_PORT` | The command that starts Forge's Adventure, as a JSON array, and the port it uses. The command runs in an install folder made for it, so name its files with full paths. Without a command the server can't start Adventure. |
| `SOCKET_FORGE_ADVENTURE_SCREEN` | `client`: Adventure's window stays hidden and its screen is streamed. |
| `SOCKET_FORGE_ADVENTURE_SAVES` | Another folder for Adventure's saves (a copy of `adventure/`), to test without touching the real ones. |
