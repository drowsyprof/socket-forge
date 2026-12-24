# Extensions

An extension adds modes to Socket Forge: new cards, new ways to set a game up, and rules that a program keeps. Forge still decides how Magic is played.

There are two kinds, and one extension can be both:

- **Files only.** Cards, sets, decks, pictures, and modes that say how a game starts. No code.
- **With a program.** It checks decks, sets games up, watches them, asks players things and plays seats. It can be written in any language that speaks WebSocket. [socket-forge.js](https://github.com/drowsyprof/socket-forge.js) has a helper for JavaScript.

## Installing one

Put its folder in `extensions/` in the [data folder](settings.md#configjson) and start the server again. To remove it, delete the folder.

> **An extension's program runs on your computer with everything you may do yourself.** Socket Forge doesn't lock it in. Install only extensions whose authors you trust, as you would any other program.

The server doesn't start with an extension that is wrong, such as one with a card that Forge has already. It says which file and why.

## Writing one

A folder with an `extension.json`:

```json
{
  "id": "giants",
  "name": "Giants",
  "version": "1.0.0",
  "protocol": 1,
  "content": { "cards": "cards", "editions": "sets", "images": "images" },
  "modes": [
    {
      "id": "giant",
      "name": "One Against the Giant",
      "description": "One player with 60 life against everyone else.",
      "base": "constructed",
      "oneGame": true,
      "seats": [
        { "for": "player", "startingLife": 60, "commandCards": ["Giant's Rules"] },
        { "for": "any" },
        { "for": "any" }
      ]
    }
  ]
}
```

[`extensionManifest`](protocol.md) in the protocol has every field. The manifest is checked when the server starts, and a misspelled field is an error.

| Folder | What is in it |
| --- | --- |
| `cards` | Card scripts, in [Forge's language](https://github.com/Card-Forge/forge/wiki/Card-scripting-API). A card can't have the name of one of Forge's or of another extension's. |
| `editions` | Sets that print those cards. A card without a set can't be played. |
| `images` | `<name>.fullborder.jpg` and `<name>.artcrop.jpg`, without the characters that file names can't have. Only for pictures that you made: a real card's art needs no file (below). |
| `decks` | Decks in Forge's `.dck` format, for the deck list. |
| `banLists` | Ban lists: `<name>.txt`, with a card on each line. Lines that start with `#` are left out. |

A card can be shown with a real card's art. Name that card in the script, with a set code to choose the printing:

```
SVar:ArtOf:Hamletback Goliath|LRW
```

Forge then downloads the art when it is first needed, as it does for its own cards, and your extension has no pictures in it. In a game the card has `artOnly`, so the frontend draws its name, type and text around the art.

`rulesSets` names the sets whose cards aren't for decks. A rule that Forge lacks is often best as a card of such a set, in a player's command zone: Forge then keeps the rule itself, and the players can read it.

### A mode's options

The lobby's leader sets a mode's `options` before the game, and the program gets them. An option has an `id`, a `label` and a `kind`: `number`, `yesNo`, `choice`, `text`, `deck`, `set` (one that has booster packs) or `banList`. Give each a `default`.

```json
{ "id": "life", "label": "The giant's life", "kind": "number", "min": 1, "max": 999, "default": 60, "group": "Your own rules", "when": { "rules": "own" } }
```

`group` is a heading to show options under. `when` hides one until others have the values it names.

An option of the kind `banList` has the leader choose from the ban lists of every extension, or none. The server refuses decks with a card on the list. So anyone can add a list to a mode they didn't write, with an extension that has nothing else:

```json
{ "id": "our-bans", "name": "Our ban lists", "version": "1.0.0", "protocol": 1, "content": { "banLists": "lists" } }
```

A program can also set the options itself while the lobby gets ready, with `setOptions`: say, more life when there are more seats, or everything that a choice of ruleset brings with it. The leader can still change them after that.

### Tournaments

A mode with `"tournaments": true` can be played in a tournament too. The leader chooses it as they would for a game, and in every match two players meet. Its program checks the decks and gets each match ready. It can't do more there, since many matches are played at once: its `uses` can only be `setOptions`, `checkDeck` and `prepareGame`.

### Modes that are nearly the same

`"like": "giant"` gives a mode everything that an earlier mode of the extension has, and it says only what differs:

```json
{ "id": "giant-commander", "name": "One Against the Giant, with Commander decks", "like": "giant", "base": "commander" }
```

## Programs

`run` is the command that starts the program, in the extension's folder, and `uses` lists what it does:

```json
{ "run": ["node", "main.mjs"], "uses": ["prepareGame", "status"] }
```

| In `uses` | What the program does |
| --- | --- |
| `setOptions` | Sets the mode's options when the leader changes one, or the number of seats. |
| `checkDeck` | Says whether a mode allows a deck. |
| `checkLobby` | Says whether a game can start, before anything is prepared. |
| `prepareGame` | Changes how a game starts: teams, life, decks, cards in the command zone, seats that nobody sits on. |
| `beforeFirstTurn` | Does something after the mulligans. The game waits for it. |
| `watchGame` | Gets the game each time it changes, with every card shown. |
| `changeGame` | Moves cards, gives them script variables and changes hand sizes. |
| `endGame` | Ends a game and says who won. |
| `playSeat` | Plays a seat that it added. |
| `series` | Decides whether another game follows. |
| `notes`, `questions`, `status`, `chat` | Tells players things, asks them, sets the line that the whole lobby sees, and speaks in the chat. |
| `keepData` | Has the server keep something for the length of the mode, in case the program crashes. |

The server starts the program after itself, with `SOCKET_FORGE_URL` and `SOCKET_FORGE_EXTENSION_KEY` in its environment. The program connects there and says `hello` with that key. From then on the server asks it things with the `ask...` messages, and it answers with the same `ask` number. The [protocol](protocol.md) has them all, under Programs.

### Cards made for a game

A program with `prepareGame` can make cards while it gets a game ready, instead of having them in its `cards` folder. `registerCard` takes a card's script, and the game's decks can then have that card. Use it for cards that depend on the game's options or decks, or where the folder would need thousands of them. Such a card is only in that game: the deck editor doesn't know it, and Forge's card list stays as it is. `listTokens` has all of Forge's tokens, to make cards of.

### What to know when writing one


- **It serves every lobby at once.** Each message names its lobby or game, so keep what you know by lobby.
- **Answer within 30 seconds**, or the game doesn't start. Time in which a player answers a question of yours doesn't count.
- **It can be stopped at any time.** When it ends, the server starts it again, and gives up after five times in two minutes. After connecting again it gets the games being played and the questions still open.
- **What it prints goes to the server's log**, with the extension's id in front.
- **It can ask what any player can**, such as `openBoosters` for packs to play with.
- **It sees everything.** `watchedGame` shows every hand and library, so be careful what you tell players.

While you work on the program, `restartExtension` starts it again without the server; the example frontend has a button for it. New cards in the `cards` folder and changes to `extension.json` need the server started again.

## When to write one

Use a frontend for how things look, and an extension for what a game is. If a rule needs Forge to do something that no card or ability above can, open an issue: abilities are added as extensions need them.
