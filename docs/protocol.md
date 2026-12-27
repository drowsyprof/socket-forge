# Protocol reference

<!-- Written by scripts/protocol.mjs from protocol/. Change the files there. -->

Protocol version 1. JSON over a WebSocket at `/ws`. → is a message to the server and ← one from it.

- [Common to every message](#common-to-every-message)
- [Connecting](#connecting)
- [The server](#the-server)
- [Lobbies](#lobbies)
- [Starting games](#starting-games)
- [Playing](#playing)
- [Decks](#decks)
- [Card images](#card-images)
- [Drafts and boosters](#drafts-and-boosters)
- [Tournaments](#tournaments)
- [Saved games](#saved-games)
- [Limited](#limited)
- [Puzzles](#puzzles)
- [Gauntlets](#gauntlets)
- [Quest](#quest)
- [Planar Conquest](#planar-conquest)
- [Adventure](#adventure)
- [Events](#events)
- [Extensions](#extensions)
- [Extension programs](#extension-programs)

## Common to every message

A message is one JSON object in one WebSocket text frame, with its name in `type`.

A request can carry a `ref`, and its answer repeats it. A request that has nothing to answer with gets `done`. Without a `ref`, a request that works may get no answer, and one that fails always gets an `error`.

### ref

Your own number or text for this request. Its answer has the same one.

Is text or number.

### ← done

A request worked, and there is nothing else to say. Sent only for a request with a `ref`.

```json
{ "type": "done", "ref": 4 }
```

### ← error

Something a client asked for didn't work.

| `code` | Meaning |
| --- | --- |
| `protocol` | The client speaks another version of the protocol. |
| `notAllowed` | This needs the admin or the lobby's leader, or a secret that is missing or wrong. |
| `tooManyTries` | Too many wrong passwords, codes or keys from this address. Wait. |
| `full` | The server has as many connections as it allows. |
| `kicked`, `banned` | The admin removed you. The connection closes. |
| `tooFast` | You sent far more messages than anyone playing does. The connection closes. |
| `unknownMessage` | There is no such message in this version. |
| `badMessage` | The message is wrong. `message` names the field. |
| `badSetting` | A setting can't have that value. |
| `noPlayer` | There is no such player. |
| `noGame` | No game or draft is running there, or there is no such table or saved game. |
| `noTournament` | There is no such saved tournament. |
| `inLobby`, `noLobby` | You are in a lobby already, or in none. Or there is no such lobby. |
| `tooManyLobbies`, `tooManyGames`, `tooManyAis` | The server has as many lobbies, games or Forge AI players as it allows. |
| `lobbyFull`, `lobbyPlaying`, `notWelcome` | You can't join the lobby, or not change it now: no seat is free, a game is on, or it keeps out Bots or LLMs. |
| `seatTaken` | Someone has that seat, or it isn't for players. |
| `notReady` | Something is missing before a game can start. |
| `chatTooFast` | You said too much in a short time. Your message wasn't sent. |
| `illegalDeck` | A deck breaks the mode's rules. |
| `setupFailed`, `setupCancelled` | A game or event couldn't start, or its setup was cancelled. |
| `deckFailed`, `deckExists` | A deck couldn't be read or saved, or there is one with that name already. |
| `busy` | A download of card pictures is running already. |
| `limitedFailed`, `gauntletFailed`, `conquestFailed` | Forge can't do that in the event, gauntlet or conquest. |
| `noQuest`, `questName`, `questNoDeck`, `questCredits`, `questNoMatch`, `questFailed` | Quest. |
| `latePick` | That draft pick is no longer yours to make. |
| `lateAnswer` | An extension's program answered a question that nobody waits on any more. |
| `noAdventure` | This server can't start Adventure, or doesn't run it. |
| `adventureOpen`, `adventureBusy`, `adventureUnreachable`, `saveChanged`, `notOwned` | An Adventure save's deck couldn't be changed: Adventure is running, is in a duel or doesn't answer, the save changed meanwhile, or the character doesn't own a card. |
| `failed` | Something else went wrong. The server's log has more. |

| Field | Is | |
| --- | --- | --- |
| `code` | text | What went wrong, to act on. New codes can be added, so treat one you don't know as a general failure. |
| `message` | text | The same for a person, in English. Don't match on it. |
| `protocol` | whole number | With the code `protocol`: the version this server speaks. *Optional.* |
| `wait` | whole number | With the code `tooManyTries`: how many seconds to wait. *Optional.* |

```json
{ "type": "error", "ref": 4, "code": "notAllowed", "message": "Only the admin can do that." }
```

## Connecting

A client opens a WebSocket at `/ws` and says `hello`. The server answers `welcome`, then `seated` with the seat the player has, and `lobby` or `lobbies`. Until the `hello`, any other message is refused, and a connection that says nothing for 15 seconds is closed.

**While Forge loads.** The server listens before Forge has loaded, which takes many seconds. A `welcome` from then has `loading`. The client can show whatever needs nothing from Forge. The server holds every other message, and every request for a picture, a track or a list, until Forge has loaded. It sends `forgeLoaded` then, and handles what it held in its order.

**Who may connect.** A server that only this computer can reach lets every connection in. One on a network lets in whoever gives its password, or a join code from its admin. With `access` set to `open` it lets everyone in. When a `hello` is refused the server says why in an `error` and closes the connection. After a wrong password, code or key the same address has to wait before the next try, longer each time: the error's `wait` says how many seconds.

**The admin.** Whoever gives the admin key is the server's admin. The server prints an address with the key in it when it starts, as `#admin=` and the key, and keeps the key in its data folder. A frontend reads it from the address, keeps it, and takes it out of the address. Nothing else makes a connection the admin's, not even coming from the same computer.

**Coming back.** `welcome` has a `playerKey`. A client that keeps it and sends it in its next `hello` is the same player, on the same seat, and gets the seat's state, prompt and open questions again. A player can have several connections at once, such as two browser tabs. Each sees the same and can act. Player keys last until the server stops.

The secrets go in messages, never in an address. The one exception is `filesToken`, made for that.

### player

A player, as others see them.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The player's id until the server stops. |
| `name` | text |  |
| `bot` | `true` | A program makes this player's decisions. Clients say so themselves. Left out for a person. *Optional.* |
| `llm` | `true` | That program uses generative AI. Always with `bot`. *Optional.* |
| `portrait` | whole number | Their picture, by its index in `welcome.portraits`. Left out without one. *Optional.* |

### playerName

A name of at most 40 characters.

Is text.

### aiProfiles

The ways Forge's AI can play, for a seat's `aiProfile`.

Is list of text.

### vanguards

Forge's Vanguard avatars.

Is list of object.

### portraits

Forge's pictures for players: 100 by 100 PNGs.

Is list of object.

### → hello

Answered with `welcome`.

The first message on every connection. A server with another version of the protocol answers with the error `protocol`, which has its own `protocol`. Other refusals are `notAllowed` (a secret is missing or wrong), `tooManyTries`, `banned` and `full`.

| Field | Is | |
| --- | --- | --- |
| `protocol` | whole number | The version of the protocol the client speaks. |
| `app` | object | The client, for the server's log. *Optional.* |
| `app.name` | text |  |
| `app.version` | text | *Optional.* |
| `name` | [playerName](#playername) | The player's name. Without one, a new player gets a name such as `Player 3`. *Optional.* |
| `bot` | true or false | True when a program makes the player's decisions. Say so: people want to know who they play. *Optional.* |
| `llm` | true or false | True when that program uses generative AI. It implies `bot`. *Optional.* |
| `portrait` | whole number or null | The player's picture, by its index in `welcome.portraits`. It shows in games where they have no commander. *Optional.* |
| `sideboard` | true or false | False when the client can't sideboard: Forge then doesn't ask it to between the games of a match. True unless given. *Optional.* |
| `supports` | list of text | Optional parts of the protocol the client can use. `events`: it hears of every game at every table (Events). Only the admin gets those. Anything the server doesn't know is ignored. *Optional.* |
| `adminKey` | text | The server's admin key. *Optional.* |
| `password` | text | The server's password. *Optional.* |
| `code` | text | A join code, instead of the password. Capitals, spaces and dashes don't matter. *Optional.* |
| `playerKey` | text | The `playerKey` of an earlier `welcome`, to be that player again. One the server doesn't know is ignored, and the player is new. *Optional.* |
| `extensionKey` | text | For an extension's program: the key the server started it with (Extension programs). *Optional.* |
| `extensionSeat` | object | With `extensionKey`: a connection that plays one seat of a game, which the program added. *Optional.* |
| `extensionSeat.game` | [game](#game) |  |
| `extensionSeat.seat` | whole number | The seat's number in the game. |

```json
{ "type": "hello", "protocol": 1, "app": { "name": "my-client", "version": "0.1.0" }, "name": "Ann", "password": "swordfish" }
```

```json
{ "type": "hello", "protocol": 1, "adminKey": "pXV0lqkz1T5s9b3v8uJrW2nYdQeA7cHgMf4RxKtLzP0", "supports": [ "events" ] }
```

### ← welcome

The connection is in. It says who the player is and what this server has.

| Field | Is | |
| --- | --- | --- |
| `protocol` | whole number | The version of the protocol the server speaks. |
| `forge` | text | The version of Forge it runs. |
| `loading` | `true` | Forge is still loading. `forgeLoaded` follows when it is done. Left out otherwise. *Optional.* |
| `player` | [player](#player) |  |
| `playerKey` | text | Proves that a later connection is this player's. Keep it, and show it to no one. |
| `admin` | true or false | Whether this is the server's admin. |
| `peer` | `true` | For the admin: peer to peer is on. Send `peer` to get the join code. *Optional.* |
| `canCreateLobbies` | true or false | Whether this player may create a lobby. |
| `filesToken` | text | On a server with a password: add it as `token` to the address of every picture, track or list fetched from the server, such as `/img?key=...&token=...`. Left out when none is needed. *Optional.* |
| `aiProfiles` | [aiProfiles](#aiprofiles) | Left out while Forge is still loading. *Optional.* |
| `vanguards` | [vanguards](#vanguards) | Left out while Forge is still loading. *Optional.* |
| `portraits` | [portraits](#portraits) | Left out while Forge is still loading, and when it has none. *Optional.* |
| `scenes` | object | Forge's backdrops and music, for a client to use as it likes. *Optional.* |
| `scenes.backdrops` | list of text | Each at `/backdrop?name=` and its name. *Optional.* |
| `scenes.music` | object of list of text | Tracks by playlist, each at `/music?name=` and its name. *Optional.* |
| `extension` | text | For an extension's program: the id of its extension. *Optional.* |
| `modes` | list of [addedMode](#addedmode) | The modes that this server's extensions add. Left out without any. *Optional.* |
| `banLists` | list of [banList](#banlist) | The ban lists that this server's extensions come with, for a mode's `banList` options. Left out without any. *Optional.* |
| `startsAdventure` | `true` | The admin can start Forge's Adventure from here (`startAdventure`). *Optional.* |
| `adventure` | `true` | This server runs inside Forge's Adventure and plays only its duels. *Optional.* |
| `adventureScreen` | `true` | It also streams Adventure's screen. *Optional.* |

```json
{ "type": "welcome", "protocol": 1, "forge": "2.0.17", "player": { "id": "p2", "name": "Ann" }, "playerKey": "bq1Zx0Yk7sT", "admin": false, "canCreateLobbies": true, "aiProfiles": [ "Default", "Cautious" ], "portraits": [ { "index": 0, "url": "/portrait?i=0" } ], "scenes": { "backdrops": [ "plains" ], "music": { "match": [ "match/match1" ] } } }
```

### ← forgeLoaded

Forge has loaded, for everyone whose `welcome` said `loading`. It has the fields that their `welcome` left out. What was asked meanwhile is answered now. Not sent when Forge had loaded before the connection.

| Field | Is | |
| --- | --- | --- |
| `aiProfiles` | [aiProfiles](#aiprofiles) | *Optional.* |
| `vanguards` | [vanguards](#vanguards) | *Optional.* |
| `portraits` | [portraits](#portraits) | *Optional.* |

```json
{ "type": "forgeLoaded", "aiProfiles": [ "Default", "Cautious" ], "portraits": [ { "index": 0, "url": "/portrait?i=0" } ] }
```

### ← seated

The seat the player has now: after `welcome`, and whenever they are moved, as when their lobby's game starts. What the seat shows, such as a running game's `state`, follows. Both fields are null for a player with no seat.

| Field | Is | |
| --- | --- | --- |
| `table` | whole number or null | The table's number. |
| `seat` | whole number or null | The seat, from 0 in the order of the game's seats. |

```json
{ "type": "seated", "table": 0, "seat": 1 }
```

### → setProfile

Answered with `done`.

Changes the player's name or labels. What is left out stays. A name changed during a game shows from the next one.

| Field | Is | |
| --- | --- | --- |
| `name` | [playerName](#playername) | *Optional.* |
| `bot` | true or false | As in `hello`. *Optional.* |
| `llm` | true or false | As in `hello`. *Optional.* |
| `portrait` | whole number or null | As in `hello`. Null for none. *Optional.* |
| `sideboard` | true or false | As in `hello`. *Optional.* |

```json
{ "type": "setProfile", "name": "Ann" }
```

## The server

What the admin does with the server and the people on it, and Forge's own settings.

The server's settings are kept in `config.json` in its data folder, and can be changed there or with `changeSettings`. When the admin has several connections, all of them hear a change.

### settings

The server's settings.

| Field | Is | |
| --- | --- | --- |
| `listen` | `"this-computer"`, `"network"` | Who can reach the server: programs on this computer only, or the network too. `network` needs `access`. *Optional.* |
| `port` | whole number | *Optional.* |
| `access` | `"password"`, `"open"`, `null` | What people on the network need to connect: the password, or nothing. Null while it isn't chosen. *Optional.* |
| `password` | text or null | The password. It is kept when `access` changes. *Optional.* |
| `frontend` | text or null | A folder of web files to serve at the server's address. *Optional.* |
| `origins` | list of text | Other websites whose pages may connect, such as `https://play.example.com`. Pages of this computer and of the server itself always may. *Optional.* |
| `shareSavedDecks` | true or false | Whether every player may see the decks saved on this computer. Otherwise they see Forge's precons. *Optional.* |
| `playersCanCreateLobbies` | true or false | Whether everyone may create a lobby, or only the admin. *Optional.* |
| `savedGames` | whole number | How many games to keep (Saved games). 0 saves none. *Optional.* |
| `limits` | object | What the server does at most at once. *Optional.* |
| `limits.connections` | whole number | Open connections, not counting the admin's. *Optional.* |
| `limits.lobbies` | whole number | Lobbies. *Optional.* |
| `limits.games` | whole number | Games that lobbies play. A tournament has one for each match of a round. The admin's own game doesn't count. *Optional.* |
| `limits.aiPlayers` | whole number | Forge AI players in those games. They take most of the computer's work. *Optional.* |

### rules

Forge's rules for a game.

| Field | Is | |
| --- | --- | --- |
| `mulligan` | `"London"`, `"Vancouver"`, `"Paris"`, `"Original"`, `"Houston"` | *Optional.* |
| `undo` | `"Free"`, `"Single step"`, `"Off"` | How much a person may undo. *Optional.* |
| `filteredHands` | true or false | Forge deals each player two opening hands and keeps the one whose number of lands is nearer the deck's average. *Optional.* |
| `aiSideboarding` | `"AI"`, `"Off"`, `"Human For AI"` | Between the games of a match, Forge's AI sideboards, keeps its deck, or has a person do it. *Optional.* |
| `aiCheats` | true or false | A Forge AI whose profile cheats may rig its shuffles. *Optional.* |
| `aiTimeout` | whole number | The most seconds Forge's AI takes over one decision. One of `ruleChoices.aiTimeout`. *Optional.* |

### → getSettings

Admin only. Answered with `settings`.

Asks for the server's settings.

```json
{ "type": "getSettings" }
```

### → changeSettings

Admin only. Answered with `settings`.

Changes some of the server's settings, and saves them. What is left out stays. When one is wrong none change, and the error is `badSetting`. `listen` and `port` count from the server's next start. The rest count at once.

| Field | Is | |
| --- | --- | --- |
| `settings` | [settings](#settings) |  |

```json
{ "type": "changeSettings", "settings": { "listen": "network", "access": "password", "password": "swordfish" } }
```

### ← settings

The server's settings. The admin's other connections get it too when they change.

| Field | Is | |
| --- | --- | --- |
| `settings` | [settings](#settings) |  |
| `needRestart` | list of text | The settings that were changed and count from the next start. |
| `folders` | object | Where things are on the server's computer. |
| `folders.data` | text | The server's own folder, with `config.json` and the admin key. |
| `folders.forge` | text | Forge's decks, saves and preferences. |
| `folders.forgeCache` | text | Forge's card pictures and other downloads. |

```json
{ "type": "settings", "settings": { "listen": "this-computer", "port": 7171, "access": null, "password": null, "frontend": null, "origins": [], "shareSavedDecks": false, "playersCanCreateLobbies": true, "savedGames": 100, "limits": { "connections": 50, "lobbies": 10, "games": 6, "aiPlayers": 12 } }, "needRestart": [], "folders": { "data": "/home/ann/.local/share/socket-forge", "forge": "/home/ann/.forge", "forgeCache": "/home/ann/.cache/forge" } }
```

### → getPlayers

Admin only. Answered with `players`.

Asks who is here.

```json
{ "type": "getPlayers" }
```

### ← players

Everyone who is connected, and everyone who is banned. The admin gets it whenever it changes, without asking.

| Field | Is | |
| --- | --- | --- |
| `players` | list of object | The players, in the order they first came. |
| `players[].id` | text |  |
| `players[].name` | text |  |
| `players[].bot` | `true` | *Optional.* |
| `players[].llm` | `true` | *Optional.* |
| `players[].portrait` | whole number | *Optional.* |
| `players[].here` | true or false | Whether they are connected now. |
| `players[].admin` | `true` | *Optional.* |
| `players[].banned` | `true` | *Optional.* |

```json
{ "type": "players", "players": [ { "id": "p1", "name": "Player 1", "here": true, "admin": true }, { "id": "p2", "name": "Ann", "here": true } ] }
```

### → kick

Admin only. Answered with `done`.

Removes a player: they lose their seat and leave their lobby, and their connections get the error `kicked` and close. They can connect again. The error is `noPlayer` for an id nobody has, and `notAllowed` for the admin's own.

| Field | Is | |
| --- | --- | --- |
| `player` | text | The player's id. |

```json
{ "type": "kick", "player": "p2" }
```

### → ban

Admin only. Answered with `done`.

Removes a player as `kick` does, with the error `banned`, and refuses their player key until the server stops. Someone who knows the password can still come back as a new player: to keep them out, change it, or replace the join code.

| Field | Is | |
| --- | --- | --- |
| `player` | text | The player's id. |

```json
{ "type": "ban", "player": "p2" }
```

### → peer

Admin only. Answered with `peer`.

Turns the join code on or off. The admin's client lets people in with it over a peer-to-peer connection, which it carries to the server: each guest is a connection of its own, whose `hello` has the `code`. The code works until it is turned off or replaced, or the server stops. Players who are already in stay when it changes.

| Field | Is | |
| --- | --- | --- |
| `on` | true or false | Whether there is a join code. |
| `newCode` | true or false | Replaces the code, if there is one. Otherwise it stays the same. *Optional.* |

```json
{ "type": "peer", "on": true }
```

### ← peer

Whether there is a join code, and what it is. The admin's other connections get it too when it changes.

| Field | Is | |
| --- | --- | --- |
| `on` | true or false | Whether there is a join code. |
| `code` | text | The code for people to type. It has no I, L, O or U. *Optional.* |

```json
{ "type": "peer", "on": true, "code": "K7QM-2XHD-9TRW-4BNC" }
```

### → forgePrefs

Admin only. Answered with `forgePrefs`.

Asks for Forge's settings that a client can offer. Forge keeps them in its own preferences file, which every Forge on the computer shares.

```json
{ "type": "forgePrefs" }
```

### → setForgePrefs

Admin only. Answered with `done`.

Changes some of Forge's settings and saves them. What is left out stays. Every connection of the admin's then gets `forgePrefs`. The rules count from the next game. A value Forge hasn't got gets `badMessage`.

| Field | Is | |
| --- | --- | --- |
| `rules` | [rules](#rules) | *Optional.* |
| `ante` | object | As in the answer. *Optional.* |
| `ante.on` | true or false | *Optional.* |
| `ante.matchRarity` | true or false | *Optional.* |
| `ante.basicLands` | true or false | *Optional.* |
| `art` | object | As in the answer. *Optional.* |
| `art.preferred` | text | *Optional.* |
| `art.smart` | true or false | *Optional.* |
| `imageLanguage` | text | One of the choices' codes. *Optional.* |
| `autoAiDecks` | true or false | As in the answer. *Optional.* |
| `recordReplays` | true or false | As in the answer. *Optional.* |

```json
{ "type": "setForgePrefs", "rules": { "undo": "Single step" }, "imageLanguage": "ja" }
```

### ← forgePrefs

Forge's settings.

| Field | Is | |
| --- | --- | --- |
| `rules` | [rules](#rules) | The rules of every game whose start gives none, and of Forge's own modes. |
| `ruleChoices` | object | What each rule can be. |
| `ruleChoices.mulligan` | list of text | *Optional.* |
| `ruleChoices.undo` | list of text | *Optional.* |
| `ruleChoices.aiSideboarding` | list of text | *Optional.* |
| `ruleChoices.aiTimeout` | list of whole number | *Optional.* |
| `ante` | object | Playing for ante, in Quest and Adventure. |
| `ante.on` | true or false | *Optional.* |
| `ante.matchRarity` | true or false | *Optional.* |
| `ante.basicLands` | true or false | *Optional.* |
| `art` | object | Which printing Forge takes for a card when none is named. |
| `art.preferred` | text | One of the `choices`' values. *Optional.* |
| `art.smart` | true or false | *Optional.* |
| `art.choices` | list of object | *Optional.* |
| `art.choices[].value` | text | *Optional.* |
| `art.choices[].label` | text | *Optional.* |
| `imageLanguage` | object | The language Forge downloads card pictures in, where there is a printing in it. |
| `imageLanguage.value` | text | *Optional.* |
| `imageLanguage.choices` | list of object | *Optional.* |
| `imageLanguage.choices[].code` | text | *Optional.* |
| `imageLanguage.choices[].name` | text | *Optional.* |
| `autoAiDecks` | true or false | A random deck for Forge's AI prefers decks the AI plays well. |
| `recordReplays` | true or false | Forge records each game with one human player as a replay for its own app. |

```json
{ "type": "forgePrefs", "rules": { "mulligan": "London", "undo": "Free", "filteredHands": false, "aiSideboarding": "AI", "aiCheats": false, "aiTimeout": 5 }, "ruleChoices": { "mulligan": [ "London", "Paris" ], "undo": [ "Free", "Single step", "Off" ], "aiSideboarding": [ "AI", "Off", "Human For AI" ], "aiTimeout": [ 5, 10 ] }, "ante": { "on": false, "matchRarity": false, "basicLands": false }, "art": { "preferred": "LATEST_ART_ALL_EDITIONS", "smart": false, "choices": [ { "value": "LATEST_ART_ALL_EDITIONS", "label": "Latest art, any set" } ] }, "imageLanguage": { "value": "en", "choices": [ { "code": "en", "name": "English" } ] }, "autoAiDecks": true, "recordReplays": true }
```

### → soundPrefs

Admin only. Answered with `done`.

Sets how loud Forge's own sounds and music are. Forge plays them only on Adventure's screen.

| Field | Is | |
| --- | --- | --- |
| `settings` | object | What is left out stays. |
| `settings.sound` | true or false | *Optional.* |
| `settings.volume` | number | *Optional.* |
| `settings.musicVolume` | number | *Optional.* |

```json
{ "type": "soundPrefs", "settings": { "sound": true, "volume": 0.5, "musicVolume": 0.3 } }
```

### → lobbyRules

Answered with `lobbyRules`.

Asks what a game's rules would be with these changes to Forge's settings, every rule given. A value Forge hasn't got gets `badMessage`.

| Field | Is | |
| --- | --- | --- |
| `rules` | [rules](#rules) | *Optional.* |

```json
{ "type": "lobbyRules", "rules": { "mulligan": "Paris" } }
```

### ← lobbyRules

A game's rules in full.

| Field | Is | |
| --- | --- | --- |
| `rules` | [rules](#rules) |  |

```json
{ "type": "lobbyRules", "rules": { "mulligan": "Paris", "undo": "Free", "filteredHands": false, "aiSideboarding": "AI", "aiCheats": false, "aiTimeout": 5 } }
```

## Lobbies

People play together in a lobby: a game, a booster draft (Drafts) or a tournament (Tournaments). Someone creates one and is its leader. Others join it, each sits down and chooses a deck, and the leader starts the game. When it is over the lobby is still there, with the same people and decks, for the next one.

1. A player without a lobby gets `lobbies`, the list of open ones, after `welcome` and whenever it changes.
2. `createLobby` or `joinLobby` is answered with `lobby`, which is the whole lobby. Everyone in it gets it again after each change.
3. Each player sends `chooseDeck`, then `ready`.
4. The leader sends `startGame`. Each player gets `seated` with their place in the game, and the game follows (Playing).
5. After the game the lobby is back in `setup`, or in `between` when a match goes on: then the leader sends `nextGame`.

A player is in one lobby at a time. `setup.kind` says what the leader's `startGame` starts. A match is one game, or several with the same seats and decks (`setup.games`). Seats, decks and the setup can only change while nothing is being played. Until then the error is `lobbyPlaying`.

**The leader** changes the lobby and its seats and starts and ends its games. When they leave, the player who has been there longest leads. The server's admin can do what a leader can in any lobby they are in, and can close any lobby.

**Seats** are numbered from 0. Each is for a player, for Forge's AI, or closed. A player without a seat stays in the lobby but doesn't play.

**Losing the connection.** A player who reconnects with their player key is still in their lobby, and gets `lobby`, its `chat` since they joined, and their game. They have two minutes to come back. During a game their seat is theirs until it ends, and the game waits when it needs them. The leader can wait, give the seat to Forge's AI, or remove them. When the leader is away for two minutes, someone who is here leads.

**Watching.** When every seat is Forge's AI's, the people in the lobby watch the game, and anyone can join to watch. There is no watching a game that people play.

A lobby that everyone has left closes, and so does one where nobody has been connected for half an hour of a game.

### lobbyId

The lobby's id.

Is text.

### lobbyName

The lobby's name.

Is text.

### allow

Who may join besides people. Both are true unless changed. It counts for players who join from then on.

| Field | Is | |
| --- | --- | --- |
| `bots` | true or false | Programs that play. False keeps out LLMs too. *Optional.* |
| `llms` | true or false | Programs that use generative AI. *Optional.* |

### lobbySetup

The game a lobby plays. What is left out stays as it is, and in a new lobby is what the text says.

| Field | Is | |
| --- | --- | --- |
| `kind` | `"game"`, `"draft"`, `"tournament"` | What `startGame` starts: a match for two to six players, a booster draft for two to eight (Drafts), or a tournament for three to sixteen (Tournaments). `game` unless given. *Optional.* |
| `draft` | [draftSetup](#draftsetup) | *Optional.* |
| `tournament` | [tournamentSetup](#tournamentsetup) | *Optional.* |
| `mode` | [mode](#mode) | What is played: one of Forge's modes, or one that an extension adds (`welcome.modes`). A new mode starts with its own options, and can change the seats. *Optional.* |
| `options` | object of whole number or true or false or text or object | For an extension's mode: what the leader chose of its `options`, by their ids. *Optional.* |
| `allowIllegal` | true or false | Play even with decks that break the mode's deck rules. False unless given. *Optional.* |
| `twoHeadedGiant` | true or false | Two-Headed Giant, for exactly four players: the first two against the last two. *Optional.* |
| `sharedTeamTurns` | true or false | When seats have a `team`: each team shares its life and turns. *Optional.* |
| `variants` | [variants](#variants) | *Optional.* |
| `archenemy` | whole number | For `archenemy`: the archenemy's seat in the lobby. 0 unless given. *Optional.* |
| `games` | [matchLength](#matchlength) | *Optional.* |
| `timers` | [timers](#timers) | *Optional.* |
| `sideboarding` | true or false | Whether players sideboard between the games of a match. True unless given. Forge asks only where its rules allow it, which Commander's don't. *Optional.* |
| `rules` | [rules](#rules) | The game's rules. In a new lobby they are as in Forge's settings. *Optional.* |

### lobbyPlayer

Someone in the lobby.

| Field | Is | |
| --- | --- | --- |
| `id` | text |  |
| `name` | text |  |
| `bot` | `true` | A program makes this player's decisions. *Optional.* |
| `llm` | `true` | That program uses generative AI. *Optional.* |
| `portrait` | whole number | *Optional.* |
| `here` | true or false | Whether they are connected now. |
| `ready` | true or false | Whether they are ready to start. |
| `deck` | [lobbyDeck](#lobbydeck) | Their deck. Left out until they choose one. *Optional.* |

### lobbyDeck

What everyone in a lobby sees of a deck. Its cards stay private.

| Field | Is | |
| --- | --- | --- |
| `name` | text |  |
| `colors` | text | Letters of `WUBRG`. Left out for a deck that is picked at random as the game starts. *Optional.* |
| `unchecked` | `true` | Whether the mode allows it isn't known, since the mode's extension didn't answer. *Optional.* |

### lobbySeat

One seat of a lobby.

| Field | Is | |
| --- | --- | --- |
| `seat` | whole number | Its number in the lobby, from 0. |
| `for` | `"player"`, `"ai"`, `"closed"` | Who it is for: a player, Forge's AI, or nobody. |
| `player` | text | The id of the player who has it. Left out while it is free. *Optional.* |
| `team` | whole number | Its team, when it has one. *Optional.* |
| `name` | text | For Forge's AI: the name it was given. *Optional.* |
| `aiProfile` | text | For Forge's AI: how it plays. *Optional.* |
| `deck` | [lobbyDeck](#lobbydeck) | For Forge's AI: its deck. A player's is with the player. *Optional.* |
| `gameSeat` | whole number | During a game: its number there, as in `seats` and `seated`. Closed seats have none. *Optional.* |
| `packs` | whole number | During a draft: how many packs are waiting here, with the one being picked from. *Optional.* |

### listedLobby

A lobby in the list.

| Field | Is | |
| --- | --- | --- |
| `id` | [lobbyId](#lobbyid) |  |
| `name` | text |  |
| `open` | true or false | Whether anyone may join. The list has only open lobbies, but the admin sees the others too. |
| `kind` | `"game"`, `"draft"`, `"tournament"` | What it plays next, or is playing. |
| `mode` | [mode](#mode) |  |
| `state` | [lobbyState](#lobbystate) |  |
| `leader` | text | The leader's name. |
| `players` | whole number | How many players are in it. |
| `seats` | whole number | How many seats it has, without the closed ones. |
| `free` | whole number | How many seats are free for a player. |
| `bots` | whole number | How many players are Bots, LLMs among them. |
| `llms` | whole number | How many players are LLMs. |
| `ais` | whole number | How many seats are Forge's AI's. |

### lobbyState

`setup` until a game starts, `playing` during one, and `between` when a match has another game to come, or a tournament another round. A draft is `playing` too.

Is `"setup"`, `"playing"`, `"between"`.

### → listLobbies

Answered with `lobbies`.

Asks for the list of lobbies. A player without a lobby gets it whenever it changes, without asking.

```json
{ "type": "listLobbies", "ref": 2 }
```

### ← lobbies

The lobbies to join.

| Field | Is | |
| --- | --- | --- |
| `lobbies` | list of [listedLobby](#listedlobby) | The lobbies, oldest first. |

```json
{ "type": "lobbies", "lobbies": [ { "id": "L1", "name": "Friday", "open": true, "kind": "game", "mode": "constructed", "state": "setup", "leader": "Ann", "players": 1, "seats": 2, "free": 1, "bots": 0, "llms": 0, "ais": 0 } ] }
```

### → createLobby

Answered with `lobby`.

Creates a lobby, with you in its first seat as its leader. The error is `inLobby` when you are in one already, `tooManyLobbies` when the server has as many as it allows, and `notAllowed` when only the admin may create them (`welcome.canCreateLobbies`).

| Field | Is | |
| --- | --- | --- |
| `name` | [lobbyName](#lobbyname) | Its name. `Ann's lobby` and so on unless given. *Optional.* |
| `open` | true or false | Whether everyone sees it and may join. Otherwise people need its invite code. True unless given. *Optional.* |
| `seats` | whole number | How many seats it has. 2 unless given. *Optional.* |
| `allow` | [allow](#allow) | *Optional.* |
| `setup` | [lobbySetup](#lobbysetup) | *Optional.* |

```json
{ "type": "createLobby", "ref": 3, "name": "Friday", "seats": 4, "setup": { "mode": "commander" } }
```

### → joinLobby

Answered with `lobby`.

Joins a lobby, by its id when it is open or by its invite code. You get its first free seat. While they play a match you get none, unless the leader gives you someone's (`changeSeat`). The error is `noLobby` when there is no such lobby, or it isn't open and you gave no code. It is `inLobby` when you are in one already, `lobbyFull` when no seat is free, `lobbyPlaying` while they draft or play a tournament in it, `notWelcome` when it keeps out Bots or LLMs and you are one, `notAllowed` when its leader removed you, and `cannotShow` when its mode needs something your client doesn't support (Extensions).

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) | *Optional.* |
| `code` | text | Its invite code, instead of `lobby`. Capitals, spaces and dashes don't matter. *Optional.* |

```json
{ "type": "joinLobby", "ref": 3, "lobby": "L1" }
```

```json
{ "type": "joinLobby", "code": "K7QM-2XHD" }
```

### ← lobby

Your lobby as it is now. It is sent when you join, after every change and when you reconnect.

| Field | Is | |
| --- | --- | --- |
| `id` | [lobbyId](#lobbyid) |  |
| `name` | text | Its name. |
| `open` | true or false | Whether everyone sees it and may join. |
| `code` | text | Its invite code, for people to type. |
| `leader` | text | The leader's id. |
| `state` | [lobbyState](#lobbystate) |  |
| `game` | [game](#game) | The id of its latest game. Left out before the first. *Optional.* |
| `drafted` | `true` | The players drafted here, and play with what they drafted until the mode changes (Drafts). *Optional.* |
| `tournament` | [tournament](#tournament) | *Optional.* |
| `resumes` | `true` | The lobby goes on with a saved tournament, which `tournament` shows as it was saved (Tournaments). Its setup and decks can't change until the tournament is over. *Optional.* |
| `status` | object | What an extension's mode says about how things stand. Left out when it says nothing. *Optional.* |
| `status.text` | text | A line for everyone. |
| `status.data` | [noteData](#notedata) | *Optional.* |
| `allow` | [allow](#allow) |  |
| `setup` | [lobbySetup](#lobbysetup) | The game it plays, with every rule given. |
| `players` | list of [lobbyPlayer](#lobbyplayer) | Everyone in it, the one who has been there longest first. |
| `seats` | list of [lobbySeat](#lobbyseat) | Its seats, in order. |

```json
{ "type": "lobby", "ref": 3, "id": "L1", "name": "Friday", "open": true, "code": "K7QM-2XHD", "leader": "p1", "state": "setup", "allow": { "bots": true, "llms": true }, "setup": { "kind": "game", "mode": "constructed", "games": 1, "rules": { "mulligan": "London", "undo": "Free" } }, "players": [ { "id": "p1", "name": "Ann", "here": true, "ready": false, "deck": { "name": "Elves", "colors": "G" } } ], "seats": [ { "seat": 0, "for": "player", "player": "p1" }, { "seat": 1, "for": "player" } ] }
```

### → leaveLobby

Answered with `done`.

Leaves your lobby. If you are in its game, you concede. A lobby that everyone has left closes. The error is `noLobby` when you are in none.

```json
{ "type": "leaveLobby", "ref": 9 }
```

### ← leftLobby

You are no longer in a lobby. `lobbies` follows.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `reason` | `"left"`, `"removed"`, `"closed"` | You left, its leader or the admin removed you, or it closed. |

```json
{ "type": "leftLobby", "lobby": "L1", "reason": "removed" }
```

### → takeSeat

Answered with `done`.

Moves you to another free seat, or away from your seat. You keep your deck. For a seat that isn't free the error is `seatTaken`.

| Field | Is | |
| --- | --- | --- |
| `seat` | whole number or null | The seat, or null to stand up. |

```json
{ "type": "takeSeat", "seat": 1 }
```

### → chooseDeck

Answered with `done`.

Chooses the deck you play. The others see its name and colors. When it breaks the mode's deck rules the error is `illegalDeck` with Forge's reason, and `deckFailed` for a deck there isn't or a card Forge doesn't have. You keep the deck for the lobby's later games. After a draft it is a deck from the cards you drafted (Drafts).

| Field | Is | |
| --- | --- | --- |
| `deck` | text or [decklist](#decklist) | A deck's id from `decks`, or `random` for one of Forge's precons, legal in the mode. Or the deck itself, by its cards: a printing Forge doesn't have becomes another of the same card. The admin can also give `random:generated`, `random:user` or `random:favorite` (Starting games). |
| `vanguard` | text or null | For the variant `vanguard`: your avatar, from `welcome.vanguards`. Without one, your deck's own or a random one. *Optional.* |

```json
{ "type": "chooseDeck", "ref": 5, "deck": { "name": "Elves", "sections": { "Main": [ { "name": "Llanowar Elves", "count": 4 }, { "name": "Forest", "count": 56 } ] } } }
```

```json
{ "type": "chooseDeck", "deck": "precon:Abzan Siege" }
```

### → ready

Answered with `done`.

Says whether you are ready to start. You need a seat, and a deck unless you are about to draft, or the error is `notReady`. Everyone is asked again after a game and when the leader changes what is played. With decks from a draft here, a change of what is played keeps it, so it can say that your deck is finished. In a tournament it says that you are ready for your next game.

| Field | Is | |
| --- | --- | --- |
| `ready` | true or false | Whether you are ready. |

```json
{ "type": "ready", "ref": 6, "ready": true }
```

### → changeLobby

For the lobby's leader. Answered with `done`.

Changes the lobby. What is left out stays. The name, `open`, `allow` and the leader can change during a match too. A setup Forge can't play gets `setupFailed`.

| Field | Is | |
| --- | --- | --- |
| `name` | [lobbyName](#lobbyname) | *Optional.* |
| `open` | true or false | Whether everyone sees it and may join. *Optional.* |
| `allow` | [allow](#allow) | *Optional.* |
| `leader` | text | The id of the player who leads from now on. *Optional.* |
| `seats` | whole number | How many seats it has. Players on seats that go stay, without a seat. *Optional.* |
| `setup` | [lobbySetup](#lobbysetup) | *Optional.* |

```json
{ "type": "changeLobby", "setup": { "mode": "modern", "games": 3 } }
```

### → changeSeat

For the lobby's leader. Answered with `done`.

Changes a seat. During a match a player's seat can change hands, and nothing else. `player` gives it to someone in the lobby who has no seat, and they play on from there under the seat's name. `for` as `ai` gives it to Forge's AI, which keeps it to the end of the game, and also of a draft. Whoever had the seat stays in the lobby. In a tournament none of this is possible.

| Field | Is | |
| --- | --- | --- |
| `seat` | whole number | The seat to change. |
| `for` | `"player"`, `"ai"`, `"closed"` | Who it is for. A player who has it stays in the lobby, without a seat. *Optional.* |
| `player` | text or null | Puts the player with this id on it. Whoever has it takes their seat instead. Null frees it. *Optional.* |
| `team` | whole number or null | Its team, or null for none. When any seat has a team, a seat without one is a team of its own. *Optional.* |
| `deck` | text or [decklist](#decklist) | For Forge's AI: its deck, as in `chooseDeck`. `random` unless given. *Optional.* |
| `name` | text or null | For Forge's AI: its name. Without one it is named after its commander, or `Forge`. *Optional.* |
| `aiProfile` | text or null | For Forge's AI: how it plays, from `welcome.aiProfiles`, or `random`. *Optional.* |

```json
{ "type": "changeSeat", "seat": 1, "for": "ai", "aiProfile": "Default", "deck": "random" }
```

### → removePlayer

For the lobby's leader. Answered with `done`.

Removes a player from the lobby. If they are in its game, they concede. They can't join this lobby again. The error is `noPlayer` for someone who isn't in it.

| Field | Is | |
| --- | --- | --- |
| `player` | text | The player's id. |

```json
{ "type": "removePlayer", "player": "p2" }
```

### → startGame

For the lobby's leader. Answered with `done`.

Starts the lobby's game, draft or tournament. Every player's seat needs a player who is ready, with a deck unless they are about to draft. Whoever sends this is ready by that. The error is `notReady` when something is missing, with what in its message. It is `tooManyGames` or `tooManyAis` when the server plays as many as it allows, `illegalDeck` when a deck breaks the mode's rules, and `setupFailed` when Forge can't start it.

```json
{ "type": "startGame", "ref": 6 }
```

### → nextGame

For the lobby's leader. Answered with `done`.

Starts the match's next game, when the lobby is `between` games. Forge first asks each player to sideboard, where the match allows it. A match goes on only while everyone who started it is still playing: after someone left or gave their seat to Forge's AI, the lobby goes back to `setup`. In a tournament it starts the next round, and the next games of matches, without waiting for everyone to be ready. Without a next game the error is `noGame`.

```json
{ "type": "nextGame" }
```

### → endGame

For the lobby's leader. Answered with `done`.

Ends the lobby's game for everyone, as a draw. `between` the games of a match it ends the match. It ends a whole draft or tournament. Without either the error is `noGame`.

```json
{ "type": "endGame" }
```

### → closeLobby

Admin only. Answered with `done`.

Closes a lobby, whoever leads it, and ends its game. The error is `noLobby` when there is no such lobby.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |

```json
{ "type": "closeLobby", "lobby": "L1" }
```

### → chat

Answered with `done`.

Says something to everyone in your lobby. Someone who says a lot in a short time gets the error `chatTooFast`.

| Field | Is | |
| --- | --- | --- |
| `text` | text | What to say, on one line. |

```json
{ "type": "chat", "ref": 4, "text": "One sec, picking a deck" }
```

### ← chat

Someone in your lobby said something, you included. Show it as plain text. After you reconnect you get the last 100 since you joined again, with the same `id`.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `id` | whole number | Its number in this lobby. Later ones are higher. |
| `from` | [player](#player) | Who said it, as they were then. |
| `text` | text | What they said. |
| `at` | whole number | When, in milliseconds since 1970. |

```json
{ "type": "chat", "lobby": "L1", "id": 1, "from": { "id": "p2", "name": "Ben" }, "text": "One sec, picking a deck", "at": 1798131600000 }
```

## Starting games

Every game is played at a table. Each lobby's match has a table of its own, so several can play at once (Lobbies). The main table, `0`, is the admin's, and the admin sits at its first seat after connecting. Forge's own modes play there, and so do games that `startSoloGame` starts.

When a game starts, everyone at the table gets `started` with the game's id, then `seats`. Every message about a game carries its id as `game`. A client drops messages about any other game than its table's latest.

Forge orders the players itself, people before its AI, and decides who goes first. A game waits for a person who isn't connected until they come back and answer.

**Watching.** The first seat may be Forge's AI. The people on it then watch the game from that seat, seeing what its player may see. When Forge's AI plays every seat, the game pauses between moves so it can be followed, and the prompt's buttons pause and resume it.

**Variants.** `variants` adds Forge's variants to a game:

| Code | |
| --- | --- |
| `archenemy` | The seat `archenemy` names plays a scheme deck and starts at 40 life, against everyone else as a team. |
| `rumble` | Archenemy Rumble: every seat plays a scheme deck and starts at 40 life. |
| `planechase` | Every seat plays a planar deck, and has the planar die in its command zone to click. |
| `vanguard` | Every seat plays a Vanguard avatar, which changes its life and hand size. |
| `momir` | Momir Basic: every seat gets 60 basic lands and Momir Vig's avatar, and `deck` is ignored. |
| `mojhosto` | As `momir`, with Jhoira's and Stonehewer Giant's avatars too. |

A seat's schemes, planes and avatar are its deck's own when it has them, and random otherwise. Variants that Forge doesn't combine get `setupFailed`.

### table

The table's number.

Is whole number.

### game

The game's id. Sorted as text, ids are in the order the games started.

Is text.

### mode

`constructed` (the default), `commander`, `draft`, `commanderDraft` or a format's code (Decks). It decides the starting life and the deck rules.

Is text.

### variants

Forge's variants to add (Starting games).

Is list of `"archenemy"`, `"rumble"`, `"planechase"`, `"vanguard"`, `"momir"`, `"mojhosto"`.

### matchLength

The match's length: the best of this many. 1 unless given.

Is `1`, `3`, `5`.

### seatData

Anything the client wants to keep with the seat, at most 4,096 characters as JSON. The server gives it back in `seats`.

Is object.

### startSeat

One seat of a game to start.

| Field | Is | |
| --- | --- | --- |
| `deck` | text or [decklist](#decklist) | A deck's id from `decks`. Or the deck itself, by its cards: a printing Forge doesn't have becomes another of the same card, and a card it doesn't have fails the start. Or `random`: one of Forge's precons, legal in the game's `mode`. Or a deck Forge makes or picks, where the mode has no deck rules: `random:generated`, `random:user` (one of the saved decks) or `random:favorite`. Or `none`. |
| `player` | `"human"`, `"ai"` | Who plays it: whoever sits there, or Forge's AI (the default). *Optional.* |
| `name` | text or null | The player's name in the game. Two seats can't have the same. Without one, a seat is named after its commander, or `nameDefault`, or `You`, `Player 2` and so on, and Forge's AI is `Forge`. *Optional.* |
| `nameDefault` | text or null | For a person: the name when there is no `name` and no commander. *Optional.* |
| `avatar` | text or null | For a person: the name of a card whose art is their picture when they have no commander. *Optional.* |
| `portrait` | whole number or null | For a person: their picture, by its index in `welcome.portraits`. *Optional.* |
| `aiProfile` | text or null | For Forge's AI: how it plays, from `welcome.aiProfiles`, or `random`. Without it, Forge's own setting. *Optional.* |
| `sideboarding` | true or false | Whether the person is asked to sideboard between the games of a match. True unless given. *Optional.* |
| `data` | [seatData](#seatdata) | *Optional.* |
| `startingHand` | whole number or null | The size of the opening hand, in place of the mode's. *Optional.* |
| `startingLife` | whole number or null | The starting life, in place of the mode's. *Optional.* |
| `commandCards` | list of text | Cards the seat starts with in its command zone, each `Name` or `Name\|SET`. *Optional.* |
| `battlefieldCards` | list of text | Cards it starts with on the battlefield, written the same way. *Optional.* |
| `checked` | true or false | False keeps the seat's deck out of the mode's deck check. *Optional.* |

### timers

How long people and bots may think. Forge's AI isn't limited. When someone's time is up, Socket Forge makes the smallest move for them and sends a `notice`: a question gets Forge's default answer, and a prompt its first button. Without a limit here there is none. An empty object takes the limits away.

| Field | Is | |
| --- | --- | --- |
| `decision` | whole number | Seconds for one decision. *Optional.* |
| `turn` | whole number | Seconds for all of a player's decisions in one turn, whoever's turn it is. *Optional.* |

### gameSetup

A game to start.

| Field | Is | |
| --- | --- | --- |
| `seats` | list of [startSeat](#startseat) |  |
| `mode` | [mode](#mode) | *Optional.* |
| `allowIllegal` | true or false | Start even when a deck breaks the mode's deck rules. *Optional.* |
| `twoHeadedGiant` | true or false | Two-Headed Giant, for exactly four seats: the first two against the last two. *Optional.* |
| `teams` | list of whole number | A team number for each seat, for teams whose players have their own life and turns. *Optional.* |
| `sharedTeamTurns` | true or false | With `teams`: each team shares its life and turns. *Optional.* |
| `variants` | [variants](#variants) | *Optional.* |
| `archenemy` | whole number | The archenemy's seat. The first unless given. *Optional.* |
| `avatars` | list of text or null | For `vanguard`: each seat's avatar, from `welcome.vanguards`. Null or empty for its deck's own, or a random one. *Optional.* |
| `games` | [matchLength](#matchlength) | *Optional.* |
| `timers` | [timers](#timers) | *Optional.* |
| `sideboarding` | true or false | Whether players sideboard between the games of a match. True unless given. Forge asks only where its rules allow it, which Commander's don't. *Optional.* |
| `rules` | [rules](#rules) | The game's rules. What is left out is as in Forge's settings. *Optional.* |

### seat

One seat of a game that is being played.

| Field | Is | |
| --- | --- | --- |
| `seat` | whole number |  |
| `name` | text | *Optional.* |
| `player` | `"human"`, `"ai"` |  |
| `deck` | text | The name of the deck. *Optional.* |
| `connected` | true or false | For a person's seat: whether someone is connected on it. *Optional.* |
| `aiProfile` | text | *Optional.* |
| `data` | [seatData](#seatdata) | *Optional.* |

### → startSoloGame

Admin only. Answered with `done`.

Starts a game at the main table, for the admin alone or with the players they put there with `sit`. For a game with others, a lobby is simpler. A game that is running there ends first. Everyone at the table gets `started` and `seats`. When a deck breaks the mode's rules the error is `illegalDeck`. Any other start that fails gets `setupFailed`. A game that Forge refuses only as it begins gets `setupFailed` after `started`.

| Field | Is | |
| --- | --- | --- |
| `setup` | [gameSetup](#gamesetup) |  |

```json
{ "type": "startSoloGame", "setup": { "mode": "commander", "games": 3, "seats": [ { "deck": "mine:commander/Atraxa", "player": "human", "name": "Ann" }, { "deck": "random", "player": "ai", "aiProfile": "Default" } ] } }
```

### → sit

Admin only. Answered with `done`.

Puts a player on a seat, with all their connections, and sends them `seated`. They leave the seat they had. The error is `noGame` for a table that isn't open.

| Field | Is | |
| --- | --- | --- |
| `player` | text | The player's id. The admin themself unless given. *Optional.* |
| `table` | [table](#table) |  |
| `seat` | whole number | The seat, from 0 in the order of the game's seats. |

```json
{ "type": "sit", "player": "p2", "table": 0, "seat": 1 }
```

### ← started

A game started at your table. Drop what you show of the last one.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |

```json
{ "type": "started", "game": "20261125-143012-0003" }
```

### ← seats

Who plays which seat of your table's game. Sent as a game starts, and whenever someone connects, leaves or changes seats.

| Field | Is | |
| --- | --- | --- |
| `seats` | list of [seat](#seat) | The game's seats, in order. |

```json
{ "type": "seats", "seats": [ { "seat": 0, "name": "Ann", "player": "human", "deck": "Elves", "connected": true }, { "seat": 1, "name": "Forge", "player": "ai", "deck": "Abzan Siege", "aiProfile": "Default" } ] }
```

### → nextSoloGame

Admin only. Answered with `done`.

Starts the next game of the main table's match, once a game of it is over and the match isn't. Forge first asks each person to sideboard, where the match allows it. Without a next game the error is `setupFailed`. Any other start ends the match.

```json
{ "type": "nextSoloGame" }
```

### → endSoloGame

Admin only. Answered with `done`.

Ends the main table's game for everyone still in it, as a draw. Open questions get Forge's own answers. When no game runs the error is `noGame`.

```json
{ "type": "endSoloGame" }
```

### → cancelSetup

Admin only. Answered with `done`.

Stops what Forge is setting up: the questions before a game or an event, and a draft in progress.

```json
{ "type": "cancelSetup" }
```

### zone

A place cards can be.

Is `"Library"`, `"Hand"`, `"Battlefield"`, `"Graveyard"`, `"Exile"`, `"Command"`.

## Playing

Forge runs the game and decides every rule. A client shows a seat what the server sends and sends back what the person does, as if they clicked in Forge itself.

- `state` is the whole board as the seat may see it, sent again after each change, at most every 60 ms.
- `prompt` is what Forge is asking the seat now: a message and two buttons. Most of the game goes through it. The person answers with a button, or by clicking what `selection` lists in the state.
- `ask` is a question with options of its own, answered with `answer`.
- `act` is a button or a click.

**Prompt first, then state.** A state's `promptSeq` is the `seq` of the newest prompt it was made after. A client that passes by itself waits for a state at least as new as the prompt, or it would decide by the last step's cards.

**Late presses.** `ok`, `cancel` and `passUntilEndOfTurn` name the `decision` they answer. One for an earlier decision is dropped, so a press that arrives late can't land on the next question.

**Your own checks.** Forge relies on its own dialogs for some rules. For an `assign` question the client has to check the split itself, as the question's `rules` say.

### card

A card in a game.

| Field | Is | |
| --- | --- | --- |
| `id` | whole number | The card's id in the game. It stays the same while the card is in public zones. |
| `hidden` | true or false | You may not see this card. It then has only where and whose it is. |
| `tapped` | true or false |  |
| `controller` | whole number | A player's id. *Optional.* |
| `owner` | whole number | A player's id. *Optional.* |
| `zone` | text | Where it is: `Battlefield`, `Hand` and so on. *Optional.* |
| `attachedTo` | whole number | The id of the card it is attached to. *Optional.* |
| `exiledFor` | text | Why an exiled card waits to come back or be played: `suspend`, `adventure`, `foretold`, `plotted`, `warp` or `playable`. A card exiled for good has none. *Optional.* |
| `piece` | text | In the command zone, what it is: `commander`, `plane`, `phenomenon`, `scheme`, `ongoingScheme`, `avatar`, `planarDie`, `dungeon`, `emblem`, `effect`, `rules` (a card with an extension's rules) or `card`. *Optional.* |
| `name` | text | The name Forge shows: a printing's flavor name, where it has one. *Optional.* |
| `oracleName` | text | The card's real name, when `name` is a flavor name. *Optional.* |
| `cost` | text | The mana cost, such as `{2}{G}`. Empty without one. *Optional.* |
| `text` | text | The rules text. *Optional.* |
| `set` | text | The printing's set code. *Optional.* |
| `rarity` | text | The printing's rarity: `Common`, `Uncommon`, `Rare`, `MythicRare`, `Special` or `BasicLand`. *Optional.* |
| `img` | text | The key of its picture, for `/img?key=`. Add `&crop=1` for the art alone. Forge's placeholders for face-down cards (`t:morph` and such) have no picture there. *Optional.* |
| `artOnly` | true or false | The card's only picture is its art, with `&crop=1`: show its name, type and text yourself. Left out when it isn't so. *Optional.* |
| `power` | whole number | For a creature. *Optional.* |
| `toughness` | whole number | For a creature. *Optional.* |
| `basePower` | whole number | The printed power. *Optional.* |
| `baseToughness` | whole number | The printed toughness. *Optional.* |
| `keywords` | list of object | The keywords it has now. *Optional.* |
| `keywords[].name` | text |  |
| `keywords[].reminder` | text | Forge's reminder text, when it has any. *Optional.* |
| `damage` | whole number | The damage on it. *Optional.* |
| `sick` | true or false | Summoning sick. *Optional.* |
| `counters` | object of whole number | Counters on it, by name. *Optional.* |
| `token` | `true` | *Optional.* |
| `faceDown` | `true` | It is face down, and its other fields are those of its face-down side. *Optional.* |
| `face` | object | For a face-down card you may look at: the side it hides. *Optional.* |
| `face.name` | text | The name Forge shows: a printing's flavor name, where it has one. *Optional.* |
| `face.oracleName` | text | The card's real name, when `name` is a flavor name. *Optional.* |
| `face.cost` | text | The mana cost, such as `{2}{G}`. Empty without one. *Optional.* |
| `face.type` | text | The type line. *Optional.* |
| `face.text` | text | The rules text. *Optional.* |
| `face.set` | text | The printing's set code. *Optional.* |
| `face.rarity` | text | The printing's rarity: `Common`, `Uncommon`, `Rare`, `MythicRare`, `Special` or `BasicLand`. *Optional.* |
| `face.img` | text | The key of its picture, for `/img?key=`. Add `&crop=1` for the art alone. Forge's placeholders for face-down cards (`t:morph` and such) have no picture there. *Optional.* |
| `face.artOnly` | true or false | The card's only picture is its art, with `&crop=1`: show its name, type and text yourself. Left out when it isn't so. *Optional.* |
| `face.power` | whole number | For a creature. *Optional.* |
| `face.toughness` | whole number | For a creature. *Optional.* |
| `face.basePower` | whole number | The printed power. *Optional.* |
| `face.baseToughness` | whole number | The printed toughness. *Optional.* |
| `face.keywords` | list of object | The keywords it has now. *Optional.* |
| `face.keywords[].name` | text |  |
| `face.keywords[].reminder` | text | Forge's reminder text, when it has any. *Optional.* |

### mana

An amount of each type of mana, by `W`, `U`, `B`, `R`, `G` and `C` for colorless. Types with none are left out.

Is object of whole number.

### boardPlayer

A player in a game.

| Field | Is | |
| --- | --- | --- |
| `id` | whole number | The player's id in the game. It isn't the id a `player` has on the server. |
| `name` | text |  |
| `ai` | true or false | Whether Forge's AI plays it. |
| `life` | whole number |  |
| `avatar` | text or null | The address of their picture. *Optional.* |
| `pixelArt` | `true` | The picture is pixel art: scale it without smoothing. *Optional.* |
| `maxHand` | whole number | The maximum hand size. Left out when there is none. *Optional.* |
| `priority` | true or false | Whether Forge waits on them to act or pass. |
| `lost` | true or false |  |
| `counters` | object of whole number | Counters on the player, such as `Poison`, by name. Left out without any. *Optional.* |
| `counts` | object of whole number | How many cards are in each zone: `Hand`, `Library`, `Battlefield`, `Graveyard`, `Exile`, `Command`, and `SchemeDeck` and `PlanarDeck` where they have one. |
| `zones` | object of list of [card](#card) | The cards in each zone. `Library` has its top card when you may see it, and is empty otherwise. |
| `mana` | [mana](#mana) |  |
| `opponents` | list of whole number | The ids of their opponents. Everyone else is a teammate. |
| `waiting` | object | What a person is deciding now. It never tells what they are choosing from. *Optional.* |
| `waiting.for` | text | The kind of decision: `priority`, `mulligan`, `pay`, `targets`, `attack`, `block`, `choose`, `confirm`, `order`, `assign`, `scry`, `surveil`, `look` or `decide`. |
| `waiting.ms` | whole number | How long it had taken when this was sent. |
| `waiting.left` | whole number | The milliseconds left when this was sent, in a game with `timers`. *Optional.* |
| `archenemy` | `true` | They are the archenemy. *Optional.* |
| `commanders` | list of whole number | The card ids of their commanders. *Optional.* |
| `commanderCasts` | object of whole number | How often each commander was cast, by card id. *Optional.* |
| `commanderDamage` | object of whole number | The commander damage they have taken, by the commander's card id. *Optional.* |

### stackItem

A spell or ability on the stack.

| Field | Is | |
| --- | --- | --- |
| `id` | whole number |  |
| `text` | text |  |
| `kind` | `"spell"`, `"activated"`, `"triggered"` |  |
| `controller` | whole number | A player's id. *Optional.* |
| `source` | [card](#card) | *Optional.* |
| `targets` | list of text | `card:41` or `player:2`. |
| `yieldKey` | text | For an ability: its key for `autoYield`. *Optional.* |
| `autoYield` | `true` | You always pass on this ability. *Optional.* |

### selection

What your current prompt takes.

| Field | Is | |
| --- | --- | --- |
| `targets` | list of text | Everything a click would choose: `card:57` or `player:2`. |
| `chosen` | list of text | What is chosen already. While blocking, the attacker that is being blocked. |
| `actionable` | list of whole number | The cards you can do something with now: spells to cast, lands to play, abilities to use. While paying, the cards that can pay. |
| `min` | whole number | *Optional.* |
| `max` | whole number | *Optional.* |
| `mana` | list of whole number | With priority: the cards you can tap for mana now, which `actionable` leaves out. *Optional.* |
| `undo` | `true` | With priority: Forge would undo your last action. *Optional.* |

### board

A game's board, as one seat may see it.

| Field | Is | |
| --- | --- | --- |
| `turn` | whole number |  |
| `phase` | `"UNTAP"`, `"UPKEEP"`, `"DRAW"`, `"MAIN1"`, `"COMBAT_BEGIN"`, `"COMBAT_DECLARE_ATTACKERS"`, `"COMBAT_DECLARE_BLOCKERS"`, `"COMBAT_FIRST_STRIKE_DAMAGE"`, `"COMBAT_DAMAGE"`, `"COMBAT_END"`, `"MAIN2"`, `"END_OF_TURN"`, `"CLEANUP"`, `null` | The step. Null before the first. |
| `activePlayer` | whole number or null | Whose turn it is. |
| `activeTeam` | list of whole number | Everyone whose turn it is: more than one when a team shares its turns. Count stops and your own turn by this. |
| `gameOver` | true or false |  |
| `mulligan` | true or false | Players are still deciding on their opening hands. |
| `background` | text | In Adventure: the address of the fight's backdrop. *Optional.* |
| `variants` | list of text | The game's variants. *Optional.* |
| `puzzle` | [puzzle](#puzzle) | *Optional.* |
| `players` | list of [boardPlayer](#boardplayer) | The players, in turn order. |
| `stack` | list of [stackItem](#stackitem) | What waits to resolve. The first is on top. |
| `combat` | object | The combat, while there is one. |
| `combat.attackers` | list of object |  |
| `combat.attackers[].card` | whole number |  |
| `combat.attackers[].defender` | text | What it attacks: `player:2` or `card:41`. *Optional.* |
| `combat.attackers[].blockers` | list of whole number | The cards that block it. While blockers are declared, those chosen so far. |
| `selection` | [selection](#selection) | *Optional.* |
| `log` | list of text | The newest 80 lines of Forge's game log, oldest first. *Optional.* |
| `logLength` | whole number | Only in `boards`: how many lines the whole log has by then. *Optional.* |

### option

A choice in a question.

| Field | Is | |
| --- | --- | --- |
| `i` | whole number | The option's index, which an answer names. |
| `label` | text or null | The option for a person. *Optional.* |
| `card` | [card](#card) or [cardInfo](#cardinfo) | The card it is. Draw it from here: a card from a library or a hidden hand is nowhere on the board. In a question before a game it is a card as Decks describes it. *Optional.* |
| `ability` | object | The ability it is, to draw as on the stack. *Optional.* |
| `ability.text` | text |  |
| `ability.spell` | true or false | Whether it is a spell's own ability. |
| `ability.source` | [card](#card) | *Optional.* |
| `lethal` | whole number | For combat damage: how much is lethal to it. *Optional.* |
| `max` | whole number | For an amount to divide: the most it can get. *Optional.* |

### ← state

The whole state of the seat's game.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `me` | whole number or null | The id of the seat's player in the game: for a watcher, the one they watch. Null without one. |
| `promptSeq` | whole number | The `seq` of the newest prompt this is as new as. |
| `paying` | [mana](#mana) | The mana put towards the cost being paid, which is spent only when the payment is done. |
| `board` | [board](#board) |  |
| `yield` | object or null | How the seat passes priority by itself, or null: until the end of the turn, until the stack is empty, or until a step of a player's turn. *Optional.* |
| `yield.until` | `"turn"`, `"stack"`, `"step"` |  |
| `yield.player` | whole number | For `step`: whose turn. *Optional.* |
| `yield.phase` | text | For `step`: the step. *Optional.* |
| `autoYields` | list of text | The `yieldKey`s of abilities the seat always passes on. *Optional.* |
| `manaLost` | `true` | Passing now would lose the mana in the pool. *Optional.* |

```json
{ "type": "state", "game": "20261125-143012-0003", "me": 1, "promptSeq": 41, "paying": {}, "yield": null, "autoYields": [], "board": { "turn": 9, "phase": "MAIN1", "activePlayer": 1, "activeTeam": [ 1 ], "gameOver": false, "mulligan": false, "players": [ { "id": 1, "name": "Ann", "ai": false, "life": 17, "maxHand": 7, "priority": true, "lost": false, "counts": { "Hand": 1, "Library": 40 }, "zones": { "Hand": [], "Battlefield": [ { "id": 41, "hidden": false, "tapped": false, "controller": 1, "owner": 1, "zone": "Battlefield", "name": "Tuskguard Captain", "cost": "{2}{G}", "type": "Creature - Human Warrior", "text": "", "set": "KTK", "rarity": "Uncommon", "img": "c:Tuskguard Captain|KTK|1", "power": 2, "toughness": 5, "basePower": 2, "baseToughness": 5, "damage": 0, "sick": false } ] }, "mana": { "G": 2 }, "opponents": [ 2 ] } ], "stack": [], "combat": { "attackers": [] }, "selection": { "targets": [], "chosen": [], "actionable": [ 41 ] }, "log": [ "Ann cast Tuskguard Captain." ] } }
```

### ← prompt

What Forge asks the seat now.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `input` | text or null | Which of Forge's inputs it is, to change the layout by. `InputPassPriority`: you have priority. `InputConfirmMulligan` and `InputLondonMulligan`: keep or mulligan, then choose cards for the bottom. `InputPayMana` and `InputPayManaOfCostPayment`: pay a cost. `InputSelectTargets`: choose targets. `InputAttack`: declare attackers. `InputBlock`: click an attacker, then what blocks it. `InputSelectCardsFromList` and `InputSelectEntitiesFromList`: choose on the board. `InputConfirm`: yes or no. Anything else, or null: wait. |
| `seq` | whole number | Goes up with every prompt. |
| `decision` | whole number | Goes up with every decision. Several prompts can be about one. |
| `message` | text or null | Forge's text. *Optional.* |
| `card` | [card](#card) | *Optional.* |
| `ok` | text or null | The first button's label. *Optional.* |
| `okEnabled` | true or false | Whether it can be pressed. *Optional.* |
| `cancel` | text or null | The second button's label. *Optional.* |
| `cancelEnabled` | true or false | Whether it can be pressed. *Optional.* |
| `cards` | list of [card](#card) | On a yes-or-no prompt: the cards it is about, where the text doesn't name them. *Optional.* |
| `mulligan` | object | On the keep-or-mulligan prompt: what keeping now gives. *Optional.* |
| `mulligan.keep` | whole number | How many cards you keep. |
| `mulligan.bottom` | whole number | How many of the hand then go to the bottom. |

```json
{ "type": "prompt", "game": "20261125-143012-0003", "input": "InputPayMana", "seq": 41, "decision": 17, "message": "Pay Mana Cost: {2}{G}", "ok": "Auto", "okEnabled": false, "cancel": "Cancel", "cancelEnabled": true }
```

### ← ask

A question. Forge waits until someone on the seat answers it. What the answer's `value` has to be depends on `kind`:

| `kind` | `value` |
| --- | --- |
| `choose` | The chosen options' indexes, from `min` to `max` of them. |
| `confirm` | A list with one index. 0 is yes. |
| `option` | A list with one index. |
| `order` | Every option's index in the new order, top first. |
| `assign` | An amount for each option, together `amount`. Or `"skip"`, with `maySkip`. |
| `input` | The text, one of the options' labels when there are options, or null to cancel. |
| `reveal` | An empty list, once the person has looked. |
| `sideboard` | For each of `cards`, how many go in the main deck. |

`"default"` answers any question as Forge would, for a client with a time limit. An answer of the wrong shape gets the question again with a new `id` and an `error`. After three, Forge's own answer is taken.

**Combat damage** (`assign`, with `rules.combat`). Unless `free`: with `ordered`, each option needs `lethal` before the next gets any. With `defender`, the last option is what is attacked, and gets damage only once every blocker has `lethal`.

| Field | Is | |
| --- | --- | --- |
| `game` | text | The game it is about. Left out for a question before a game. *Optional.* |
| `id` | whole number | The question's id, for the answer. Below 0 for a question before a game. |
| `kind` | `"choose"`, `"confirm"`, `"option"`, `"order"`, `"assign"`, `"input"`, `"reveal"`, `"sideboard"` | The kind of answer it takes. |
| `message` | text or null | The question, for a person. *Optional.* |
| `min` | whole number | The fewest options to choose. *Optional.* |
| `max` | whole number | The most options to choose. *Optional.* |
| `options` | list of [option](#option) | What to choose from. *Optional.* |
| `purpose` | text | What it is for, where a client may want to draw it differently: `surveil` (choose what goes to the graveyard), `scry` (what goes to the bottom), `libraryTop` (order what goes on top, the first on top) or `x` (a spell's X). *Optional.* |
| `card` | [card](#card) | The card it is about. *Optional.* |
| `source` | [card](#card) | The card that deals the damage or does the dividing. *Optional.* |
| `revealed` | list of [card](#card) | Cards shown along with it. *Optional.* |
| `amount` | whole number | For `assign`: how much to assign. *Optional.* |
| `maySkip` | `true` | For `assign`: `"skip"` comes back to it after the other attackers. *Optional.* |
| `rules` | object | For `assign`: the rules the client has to check. *Optional.* |
| `rules.combat` | `true` | *Optional.* |
| `rules.defender` | true or false | *Optional.* |
| `rules.ordered` | true or false | *Optional.* |
| `rules.free` | true or false | *Optional.* |
| `rules.atLeastOne` | true or false | Every option gets at least 1. *Optional.* |
| `initial` | text or null | For `input`: the text to start with. *Optional.* |
| `numeric` | true or false | For `input`: the text has to be a whole number. *Optional.* |
| `numbers` | object | For a choice of number: the answer can also be `{ "number": 12 }`, any whole number between these. *Optional.* |
| `numbers.min` | whole number |  |
| `numbers.max` | whole number |  |
| `affordable` | whole number | For a choice of mana to pay: the most the seat can pay now, as Forge's AI reckons it. *Optional.* |
| `useful` | whole number | Beside `affordable`: the most that would do anything. *Optional.* |
| `byPlayer` | `true` | For `x`: the person is casting the spell themself. An empty answer takes the cast back. *Optional.* |
| `cards` | list of [cardInfo](#cardinfo) | For `sideboard`: the main deck and sideboard together, with `count`, how many there are, and `main`, how many were in the main deck. *Optional.* |
| `mainSize` | whole number | For `sideboard`: the size the main deck had. *Optional.* |
| `setup` | `true` | It is asked before a game or event. *Optional.* |
| `error` | text | What was wrong with the last answer. *Optional.* |

```json
{ "type": "ask", "game": "20261125-143012-0003", "id": 12, "kind": "choose", "message": "Choose a target", "min": 1, "max": 1, "options": [ { "i": 0, "label": "Goblin Token", "ref": "card:57" } ] }
```

```json
{ "type": "ask", "game": "20261125-143012-0003", "id": 14, "kind": "assign", "message": "Assign 4 combat damage from Gnarlback Rhino", "amount": 4, "rules": { "combat": true, "defender": true, "ordered": false, "free": false }, "options": [ { "i": 0, "label": "Goblin Token", "ref": "card:114", "lethal": 1 }, { "i": 1, "label": "Forge", "ref": "player:2", "lethal": 8 } ] }
```

### ← answered

A question was answered, perhaps on another of the seat's connections. Take it away.

| Field | Is | |
| --- | --- | --- |
| `id` | whole number | The question's id. |

```json
{ "type": "answered", "id": 12 }
```

### ← notice

Something Forge tells the person.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `kind` | `"info"`, `"error"`, `"flash"` | `flash` means that the click wasn't allowed. |
| `title` | text or null | A heading. *Optional.* |
| `message` | text or null | The text. *Optional.* |

```json
{ "type": "notice", "game": "20261125-143012-0003", "kind": "info", "title": "Forge", "message": "Ann rolled a 4." }
```

### ← dice

Someone rolled dice. Forge says what came of it in a `notice`.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `player` | whole number | Who rolled. Left out when it isn't known. *Optional.* |
| `sides` | whole number | How many sides the dice have. |
| `results` | list of whole number | What was rolled, before anything changes it. *Optional.* |
| `planar` | `"planeswalk"`, `"chaos"`, `"blank"` | For the planar die: what it shows, instead of `results`. *Optional.* |

```json
{ "type": "dice", "game": "20261125-143012-0003", "player": 1, "sides": 20, "results": [ 17 ] }
```

### ← gameOver

The game ended.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `winner` | text or null | The winner's name. In a team game, one of the winners'. *Optional.* |
| `won` | true or false | Whether this seat won. *Optional.* |
| `draw` | true or false | Whether nobody won. *Optional.* |
| `winningTeam` | whole number | The number of the team that won. *Optional.* |
| `turn` | whole number | The turn it ended on. *Optional.* |
| `match` | object | For a match of several games: how it stands. *Optional.* |
| `match.games` | whole number | The match is the best of this many. |
| `match.played` | whole number | The games played, with this one. |
| `match.won` | whole number | The games this seat won. |
| `match.lost` | whole number |  |
| `match.draws` | whole number | Left out without any. *Optional.* |
| `match.over` | true or false | Whether the match is over. |

```json
{ "type": "gameOver", "game": "20261125-143012-0003", "winner": "Ann", "won": true, "draw": false, "turn": 9 }
```

### → act

Answered with `done`.

A button or a click in the seat's game. What isn't possible at the moment is ignored, as Forge ignores such a click, or gets a `notice`. The error is `noGame` when the seat has no running game.

| `action` | With | |
| --- | --- | --- |
| `ok`, `cancel` | `decision` | The prompt's first or second button. |
| `card` | `id` | Click a card: cast it, play it, use it, choose it, attack, block or pay with it. |
| `player` | `id` | Click a player. |
| `stack` | `id` | Click a spell or ability on the stack. |
| `mana` | `color` | Pay with one mana from the pool: `W`, `U`, `B`, `R`, `G` or `C`. |
| `alphaStrike` | | Attack with everything. |
| `undo` | | Undo the last action, where Forge can. |
| `passUntilEndOfTurn` | `decision` | Pass until the end of the turn. |
| `yield` | `until`, `decision` | Pass until the `stack` is empty, or until a `step`: `phase` of `player`'s turn. `none` stops. |
| `autoYield` | `key`, `on` | Always pass on the ability with this `yieldKey`, or stop with `on` false. |
| `concede` | | Concede the game. |

| Field | Is | |
| --- | --- | --- |
| `action` | `"ok"`, `"cancel"`, `"card"`, `"player"`, `"stack"`, `"mana"`, `"alphaStrike"`, `"undo"`, `"passUntilEndOfTurn"`, `"yield"`, `"autoYield"`, `"concede"` | What was done. |
| `id` | whole number | The card's, player's or stack item's id. *Optional.* |
| `color` | `"W"`, `"U"`, `"B"`, `"R"`, `"G"`, `"C"` | A type of mana. *Optional.* |
| `decision` | whole number or null | The prompt's `decision`. Without one, the press counts as current. *Optional.* |
| `until` | `"stack"`, `"step"`, `"none"` | For `yield`. *Optional.* |
| `player` | whole number | For `yield` until a step: whose turn. *Optional.* |
| `phase` | `"UPKEEP"`, `"DRAW"`, `"MAIN1"`, `"COMBAT_BEGIN"`, `"COMBAT_DECLARE_ATTACKERS"`, `"COMBAT_DECLARE_BLOCKERS"`, `"COMBAT_FIRST_STRIKE_DAMAGE"`, `"COMBAT_DAMAGE"`, `"COMBAT_END"`, `"MAIN2"`, `"END_OF_TURN"` | For `yield` until a step: which. *Optional.* |
| `key` | text | For `autoYield`. *Optional.* |
| `on` | true or false | For `autoYield`. True unless given. *Optional.* |

```json
{ "type": "act", "action": "ok", "decision": 17 }
```

```json
{ "type": "act", "action": "card", "id": 41 }
```

### → answer

Answered with `done`.

Answers a question. One that is answered already is ignored.

| Field | Is | |
| --- | --- | --- |
| `id` | whole number | The question's id. |
| `value` | any value | The answer, as `ask` says. |

```json
{ "type": "answer", "id": 12, "value": [ 0 ] }
```

### → personal

Answered with `done`.

How the player likes to play. It counts from now on, at every seat they take. What is left out is as Forge has it, not as it was before. Forge also stops for anything that needs a decision, such as blockers.

| Field | Is | |
| --- | --- | --- |
| `stops` | object | The steps where you get priority with an empty stack. Forge passes for you at the others. *Optional.* |
| `stops.mine` | list of `"UNTAP"`, `"UPKEEP"`, `"DRAW"`, `"MAIN1"`, `"COMBAT_BEGIN"`, `"COMBAT_DECLARE_ATTACKERS"`, `"COMBAT_DECLARE_BLOCKERS"`, `"COMBAT_FIRST_STRIKE_DAMAGE"`, `"COMBAT_DAMAGE"`, `"COMBAT_END"`, `"MAIN2"`, `"END_OF_TURN"`, `"CLEANUP"` | On your own turn. `MAIN1`, `COMBAT_DECLARE_ATTACKERS` and `MAIN2` unless given. *Optional.* |
| `stops.theirs` | list of `"UNTAP"`, `"UPKEEP"`, `"DRAW"`, `"MAIN1"`, `"COMBAT_BEGIN"`, `"COMBAT_DECLARE_ATTACKERS"`, `"COMBAT_DECLARE_BLOCKERS"`, `"COMBAT_FIRST_STRIKE_DAMAGE"`, `"COMBAT_DAMAGE"`, `"COMBAT_END"`, `"MAIN2"`, `"END_OF_TURN"`, `"CLEANUP"` | On everyone else's. `COMBAT_DECLARE_BLOCKERS` and `END_OF_TURN` unless given. *Optional.* |
| `interrupts` | object | What ends a yield (`act` with `yield`). *Optional.* |
| `interrupts.attackers` | true or false | You are attacked. True unless given. *Optional.* |
| `interrupts.opponentSpell` | true or false | An opponent casts a spell or uses an ability. True unless given. *Optional.* |
| `interrupts.targeting` | true or false | You or something of yours becomes a target. *Optional.* |
| `interrupts.triggers` | true or false | An ability triggers. *Optional.* |
| `interrupts.reveal` | true or false | Something is revealed. *Optional.* |
| `interrupts.massRemoval` | true or false | A spell would remove many permanents. *Optional.* |
| `graveyardOrder` | `"never"`, `"relevant"`, `"always"` | When you are asked the order of cards that go to your graveyard together. `relevant`, the default, is only while a card in play cares. *Optional.* |

```json
{ "type": "personal", "stops": { "mine": [ "MAIN1", "MAIN2" ], "theirs": [ "END_OF_TURN" ] }, "graveyardOrder": "never" }
```

## Decks

Choosing, making and editing decks. `listDecks` gives the deck list and `getDeck` one deck with its cards. An editor asks `checkDeck` as the deck changes, and `saveDeck` when it is done.

Decks are saved as Forge's own files, in Forge's own folders, so a deck made in Forge shows here and the other way round. There is a folder for each `kind`: `constructed`, `commander`, `brawl`, `oathbreaker` and `tinyleaders`. A saved deck's id is `mine:` and its path there, such as `mine:commander/Atraxa` or `mine:constructed/Old/Elves`. The ids of other decks can be opened and copied, but not saved over.

Requests about decks that fail get the error `deckFailed`, with a message for a person, unless the request says otherwise. A server that runs inside Forge's Adventure has no decks to edit, and answers them all so.

**Formats.** A format's code names it in `legal`, in `filter` and when starting a game. `brawl`, `oathbreaker`, `tinyleaders`, `duelcommander` and `predh` are for decks with a commander. `standard`, `pioneer`, `historic`, `modern`, `premodern`, `legacy`, `vintage` and `pauper` are for constructed decks. Forge decides what is legal in each.

**The card list.** A frontend searches for cards itself, in the list at `GET /cards.json`. It is large, so keep it: it is compressed with gzip and has an `ETag`, and a request with that in `If-None-Match` gets `304` while the list is the same. The first request can take a while. The list is one object:

| Field | |
| --- | --- |
| `editions` | Each of Forge's sets, as `[code, Scryfall's code]`. The second is empty when Forge has none. |
| `types` | Every word of the type lines, in alphabetical order, to suggest while someone types. |
| `cards` | Every card once, in its default printing, by name. Alchemy's rebalanced cards come last. |

Each of its cards has the fields of `cardInfo` that describe a card, and these:

| Field | |
| --- | --- |
| `q` | More to search by: the Oracle `text`, `power`, `toughness` and `loyalty` as numbers (`*` counts as 0, and they are left out for a card without them), `keywords` in small letters, and the `sets` and `rarities` of all its printings. |
| `legal` | Where Forge allows it: kinds of deck by code (also `adventure`), and formats by Forge's name, such as `Modern`. |
| `leads` | The kinds of deck it can be the commander of. |
| `f` | Its facts, as `cardFacts`. |
| `alchemy` | `true` for one of Alchemy's rebalanced cards, such as `A-Druid Class`. Leave these out of a search unless someone asks for them. Most have no picture. |

**Pictures.** The `img` of a card or a token is the key of its picture, which is at `GET /img?key=` with the key encoded for a URL. See [Card images](#card-images).

**Campaign decks.** The decks in this computer's Adventure saves are in the list too, with ids such as `campaign:Shandalar/1_save_slot/0`. They can be played like any other. To edit one, open it with `getDeck`, search in `campaignCards`, and save it with `saveCampaignDeck`.

### cardLine

One printing of a card in a deck that a client sends.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name as Forge has it. Not its flavor name. |
| `set` | text | Forge's code for the set of the printing. Left out, or a set Forge has no such card in: Forge's default printing. *Optional.* |
| `art` | whole number | Which of the set's pictures of the card, from 1. Left out or 0: Forge's default one. It needs `set`. *Optional.* |
| `count` | whole number | How many copies. |

```json
{ "name": "Llanowar Elves", "set": "M19", "art": 1, "count": 4 }
```

### sections

A deck's cards as a client sends them. Any section can be left out, and no other section is allowed. The same card in two printings is two entries. A printing Forge doesn't have becomes another of the same card. A card Forge doesn't have is an error.

| Field | Is | |
| --- | --- | --- |
| `Commander` | list of [cardLine](#cardline) | Its commanders. An Oathbreaker deck has both the oathbreaker and its signature spell here. *Optional.* |
| `Main` | list of [cardLine](#cardline) | The main deck, without the commanders. *Optional.* |
| `Sideboard` | list of [cardLine](#cardline) | The sideboard. *Optional.* |

```json
{ "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] }
```

### decklist

A whole deck that a client sends, instead of the id of a listed one.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. *Optional.* |
| `sections` | [sections](#sections) | Its cards. |
| `tags` | list of text | The deck's Forge tags, which replace the ones it has. A tag can't be blank or hold a comma or a line break. What tags mean is up to you, but for one kind: `token:<script>=<set>\|<number>` chooses the printing (`tokenPrintings`) that a game shows the deck's tokens of that kind in. Left out, a saved deck keeps its tags. *Optional.* |
| `comment` | text or null | The deck's Forge comment. `null` or empty clears it. Left out, a saved deck keeps its comment. *Optional.* |
| `keyCards` | list of text | Names of the cards that a deck list shows the deck by. The first one the deck plays is its `keyCard`. A name can't be blank or hold a `;`. An empty list clears them. Left out, a saved deck keeps its key cards. *Optional.* |

```json
{ "name": "Elves", "sections": { "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] } }
```

### cardInfo

A printing of a card with what a deck editor shows of it. The last five fields are there only where they say.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's real name, which is what decks use. |
| `set` | text | Forge's code for the printing's set. |
| `art` | whole number | Which of the set's pictures of this card it is, from 1. |
| `flavorName` | text | The name printed on it, for a printing with one, such as the Godzilla Series cards. Left out for others. *Optional.* |
| `number` | text | Its collector number. Left out when Forge has none. *Optional.* |
| `img` | text | The key of its picture, for `GET /img?key=`. Encode it for the URL. |
| `cost` | text | Its mana cost, such as `{2}{W}{U}`. Empty for a card with none. |
| `text` | text | Its Oracle text, with both halves of a split card. Left out for a card with none. Show it where there is no picture. *Optional.* |
| `pt` | text | A creature's power and toughness (`2/2`), or a planeswalker's starting loyalty (`4`). Left out for others. *Optional.* |
| `mv` | whole number | Its mana value. |
| `colors` | text | Its colors, as letters from `WUBRG`. Empty for a colorless card. |
| `identity` | text | Its color identity, as letters from `WUBRG`. |
| `group` | `"land"`, `"creature"`, `"planeswalker"`, `"battle"`, `"instant"`, `"sorcery"`, `"artifact"`, `"enchantment"`, `"other"` | Where a deck list puts it. A land that is also a creature is a `creature`. A card of several types is in the first that fits, in the order given here. |
| `rarity` | `"BasicLand"`, `"Common"`, `"Uncommon"`, `"Rare"`, `"MythicRare"`, `"Special"`, `"Token"`, `"Unknown"` | The printing's rarity. |
| `count` | whole number | How many copies. Only in a deck. *Optional.* |
| `main` | whole number | How many of the copies are in the main deck. Only in the question between a match's games. *Optional.* |
| `i` | whole number | Its place in the pack or pile, from 0. Only in a pack. *Optional.* |
| `setName` | text | The set's name. Only in `printings`. *Optional.* |
| `released` | text | The day the set came out, as `2022-06-10`. Only in `printings`, and only when Forge knows it. *Optional.* |

```json
{ "name": "Llanowar Elves", "set": "M19", "art": 1, "number": "314", "img": "c:Llanowar Elves|M19|1", "type": "Creature — Elf Druid", "cost": "{G}", "text": "{T}: Add {G}.", "pt": "1/1", "mv": 1, "colors": "G", "identity": "G", "group": "creature", "rarity": "Common" }
```

### deckCards

A deck's cards as Socket Forge sends them. Every section is there, empty or not. Each card has its `count`, and the same card in two printings is two entries. You can send it back as `sections`: fields of the cards that aren't needed are ignored.

| Field | Is | |
| --- | --- | --- |
| `Commander` | list of [cardInfo](#cardinfo) | Its commanders. |
| `Main` | list of [cardInfo](#cardinfo) | The main deck. |
| `Sideboard` | list of [cardInfo](#cardinfo) | The sideboard. |

### campaignInfo

The Adventure save and character that a campaign deck belongs to.

| Field | Is | |
| --- | --- | --- |
| `save` | text | The save: its world and its file without `.sav`. It is the `campaign` of `campaignCards`. |
| `index` | whole number | The deck's slot in the save, from 0. |
| `label` | text | The save for a person, such as `Slot 1 · Waste Map`. |
| `character` | text | The character's name. |
| `portrait` | text | The URL of the character's portrait, on this server. It is a PNG of 16 by 16 pixels, so scale it without smoothing. |
| `version` | whole number | Which version of the save this is. Send it back with `saveCampaignDeck`. Only in `deck` and `deckSaved`. *Optional.* |
| `adventureOpen` | true or false | Whether the Adventure that Socket Forge started is running. The save can't be changed until it is closed (`closeAdventure`). Only in `deck` and `deckSaved`. *Optional.* |
| `owned` | object of whole number | How many of each card the character owns, by name. Only in `deck` and `deckSaved`. *Optional.* |

### listedDeck

A deck in the deck list.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The deck's id, for `getDeck` and for starting a game with it. What it starts with says where the deck is from: `mine:` (saved on this computer), `campaign:` (an Adventure save), `precon:` and `commander:` (Forge's precons). |
| `name` | text | The deck's name. |
| `source` | text | Where the deck is from, as a heading to group the list by: `My decks`, `Campaign`, `Forge precons` or `Forge Commander precons`. |
| `format` | `"constructed"`, `"commander"` | `commander` for a deck with a commander or saved as a kind that has one, else `constructed`. |
| `editable` | true or false | `true` for a deck saved on this computer, which can be saved over and deleted. Left out for others. *Optional.* |
| `modified` | whole number | When its file was last written, in milliseconds since 1970. Only for a deck saved on this computer. *Optional.* |
| `campaign` | [campaignInfo](#campaigninfo) | The save and character it belongs to. Only for a campaign deck. *Optional.* |
| `legal` | list of text | Codes of the formats it is legal in by Forge's own checks. The first is the deck's own kind when it meets that kind's rules: `constructed` (at least 60 cards, at most four copies) or `commander` (100 cards, its colors and ban list). |
| `formats` | list of text | What the deck is for: the kind it is saved as, else its `format`. |
| `tags` | list of text | The deck's Forge tags, in alphabetical order. |
| `colors` | text | The colors of its commanders and main deck, as letters from `WUBRG` in that order. Empty for a colorless deck. |
| `cards` | whole number | How many cards its main deck and commanders have together. |
| `commanders` | list of text | Its commanders' names. Left out when it has none. *Optional.* |
| `keyCard` | object | The card to show for the deck: the first of its own key cards that it plays, else its commander, else its costliest creature. Left out when there is nothing to choose. *Optional.* |
| `keyCard.name` | text | The card's name. |
| `keyCard.set` | text | Forge's code for the set of the printing the deck plays. |

### deckToken

A token that a deck's cards make.

| Field | Is | |
| --- | --- | --- |
| `script` | text | Forge's name for the token, for `tokenPrintings`. |
| `name` | text | Its name for a person. |
| `img` | text | The key of its default picture, for `GET /img?key=`. Left out when there is none. *Optional.* |

### cardFacts

Facts about a card, for a frontend with deck rules of its own. A fact that is false is left out.

| Field | Is | |
| --- | --- | --- |
| `creatureTypes` | list of text | A creature card's printed creature types. Left out for a card that isn't a creature. *Optional.* |
| `creature` | true or false | A face of it can be a creature. *Optional.* |
| `land` | true or false | It is a land. *Optional.* |
| `legendary` | true or false | It is legendary. *Optional.* |
| `basic` | true or false | It is a basic land. *Optional.* |
| `equipment` | true or false | A face of it is an Equipment. *Optional.* |
| `reconfigure` | true or false | It has reconfigure. *Optional.* |
| `background` | true or false | It can be a Background commander. *Optional.* |
| `partner` | true or false | It has partner. *Optional.* |
| `partnerWith` | text | The card named by its "partner with". *Optional.* |
| `chooseBackground` | true or false | It has "Choose a Background". *Optional.* |
| `anyNumber` | true or false | A deck can have any number of it. *Optional.* |
| `conspiracy` | true or false | It is a conspiracy. *Optional.* |
| `ante` | true or false | Its text mentions ante. *Optional.* |
| `legalInCommander` | true or false | Forge allows it in Commander. *Optional.* |
| `printings` | list of list of text or whole number | Each set and rarity it was printed at, as `[set, rarity, online]`: Forge's set code, a rarity letter (`L` basic land, `C`, `U`, `R`, `M`, `S` special) and `1` for a set that is only online, else `0`. |
| `identity` | text | Its color identity, as letters from `WUBRG`. Left out in the card list, where the card itself has it. *Optional.* |

### deckFacts

What Forge knows of a deck, for a frontend with formats or deck rules of its own. Forge's checks here are only Forge's.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The listed deck's id. For a deck that isn't listed it is only a label. |
| `hash` | text | Changes whenever the deck's facts do. |
| `kind` | `"constructed"`, `"commander"` | `commander` for a deck with a commander or saved as a kind that has one. |
| `folder` | `"constructed"`, `"commander"`, `"brawl"`, `"oathbreaker"`, `"tinyleaders"` | The kind it is saved as. Only for a deck saved on this computer. *Optional.* |
| `tags` | list of text | Its Forge tags. |
| `checked` | list of text | Codes of what Forge checked it against: `constructed`, `commander` and every format code. |
| `forge` | object of text | What Forge found wrong, by code, as text for a person. A code in `checked` that isn't here passed. |
| `cards` | object | Its cards by name. |
| `cards.Commander` | list of object | Its commanders. |
| `cards.Commander[].name` | text | The card's name. |
| `cards.Commander[].count` | whole number | How many copies, in any printing. |
| `cards.Main` | list of object | The main deck. |
| `cards.Main[].name` | text | The card's name. |
| `cards.Main[].count` | whole number | How many copies, in any printing. |
| `facts` | object of [cardFacts](#cardfacts) | Facts about each of those cards, by name. |

### deckLook

What a deck list shows of a deck.

| Field | Is | |
| --- | --- | --- |
| `colors` | text | The colors of its commanders and main deck, as letters from `WUBRG` in that order. Empty for a colorless deck. |
| `cards` | whole number | How many cards its main deck and commanders have together. |
| `commanders` | list of text | Its commanders' names. Left out when it has none. *Optional.* |
| `keyCard` | object | The card to show for the deck: the first of its own key cards that it plays, else its commander, else its costliest creature. Left out when there is nothing to choose. *Optional.* |
| `keyCard.name` | text | The card's name. |
| `keyCard.set` | text | Forge's code for the set of the printing the deck plays. |

### → listDecks

Answered with `decks`.

Asks for the deck list. A player who isn't the admin gets only Forge's precons, unless the server's setting `shareSavedDecks` is on.

```json
{ "type": "listDecks", "ref": 1 }
```

### ← decks

The decks to choose from. Answers `listDecks`, and is sent again after a deck is saved or deleted, after Adventure is closed, and when the admin changes `shareSavedDecks`. Each connection gets the decks it may see. The decks saved on this computer come first, then campaign decks, then Forge's precons.

| Field | Is | |
| --- | --- | --- |
| `decks` | list of [listedDeck](#listeddeck) | The decks, in the order to show them. |

```json
{ "type": "decks", "ref": 1, "decks": [ { "id": "mine:constructed/Elves", "name": "Elves", "source": "My decks", "format": "constructed", "editable": true, "modified": 1795770123000, "legal": [ "constructed", "pauper" ], "formats": [ "constructed" ], "tags": [], "colors": "G", "cards": 60, "keyCard": { "name": "Llanowar Elves", "set": "M19" } }, { "id": "commander:Abzan Armor [TDC] [2025]", "name": "Abzan Armor [TDC] [2025]", "source": "Forge Commander precons", "format": "commander", "legal": [ "commander", "predh" ], "formats": [ "commander" ], "tags": [], "colors": "WBG", "cards": 100, "commanders": [ "Felothar the Steadfast" ], "keyCard": { "name": "Felothar the Steadfast", "set": "TDC" } } ] }
```

### → getDeck

Answered with `deck`.

Asks for a deck's cards: a listed deck by its `id`, or a deck of your own as `deck`, which is answered with everything Forge knows of its cards. Send one of the two. A player who isn't the admin can open only Forge's precons and decks sent as `deck`, unless the server's setting `shareSavedDecks` is on. Asking for another deck gets the error `notAllowed`. A deck that isn't there, or a card Forge doesn't have, gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The deck's id in `decks`. *Optional.* |
| `deck` | [decklist](#decklist) | A deck of your own, instead of `id`. *Optional.* |

```json
{ "type": "getDeck", "ref": 8, "id": "mine:constructed/Elves" }
```

```json
{ "type": "getDeck", "ref": 9, "deck": { "name": "Elves", "sections": { "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] }, "tags": [ "tribal" ] } }
```

### ← deck

A deck and its cards.

| Field | Is | |
| --- | --- | --- |
| `id` | text | Its id. Left out for a deck that was sent as `deck`. *Optional.* |
| `name` | text | Its name. |
| `source` | text | As in `decks`. Left out for a deck that was sent as `deck`. *Optional.* |
| `kind` | `"constructed"`, `"commander"`, `"brawl"`, `"oathbreaker"`, `"tinyleaders"`, `"draft"`, `"adventure"` | For a deck saved on this computer, the kind it is saved as. A campaign deck is `adventure`, or `commander` when it has a commander. Any other is `commander` or `constructed`. |
| `editable` | true or false | Whether `saveDeck` can save over it. Any other deck can be copied: save it with its id in `from`. A campaign deck is saved with `saveCampaignDeck`. |
| `formats` | list of text | What the deck is for, as in `decks`. Left out for a campaign deck. *Optional.* |
| `tags` | list of text | Its Forge tags. Left out for a campaign deck. *Optional.* |
| `comment` | text | Its Forge comment. Left out when it has none. *Optional.* |
| `keyCards` | list of text | Names of its key cards. Left out for a campaign deck. *Optional.* |
| `sections` | [deckCards](#deckcards) | Its cards. |
| `tokens` | list of [deckToken](#decktoken) | The tokens its cards make. Left out for a campaign deck. *Optional.* |
| `campaign` | [campaignInfo](#campaigninfo) | The save and character it belongs to. Only for a campaign deck. *Optional.* |

```json
{ "type": "deck", "ref": 8, "id": "mine:constructed/Elves", "name": "Elves", "source": "My decks", "kind": "constructed", "editable": true, "formats": [ "constructed" ], "tags": [], "keyCards": [ "Llanowar Elves" ], "sections": { "Commander": [], "Main": [ { "name": "Llanowar Elves", "set": "M19", "art": 1, "number": "314", "img": "c:Llanowar Elves|M19|1", "type": "Creature — Elf Druid", "cost": "{G}", "text": "{T}: Add {G}.", "pt": "1/1", "mv": 1, "colors": "G", "identity": "G", "group": "creature", "rarity": "Common", "count": 4 } ], "Sideboard": [] }, "tokens": [] }
```

```json
{ "type": "deck", "ref": 10, "id": "campaign:Shandalar/1_save_slot/0", "name": "Dwarf Gear", "source": "Campaign", "kind": "adventure", "editable": false, "sections": { "Commander": [], "Main": [ { "name": "Llanowar Elves", "set": "M19", "art": 1, "number": "314", "img": "c:Llanowar Elves|M19|1", "type": "Creature — Elf Druid", "cost": "{G}", "text": "{T}: Add {G}.", "pt": "1/1", "mv": 1, "colors": "G", "identity": "G", "group": "creature", "rarity": "Common", "count": 4 } ], "Sideboard": [] }, "campaign": { "save": "Shandalar/1_save_slot", "index": 0, "label": "Slot 1 · Waste Map", "character": "Thorgi", "portrait": "/campaign/portrait?save=Shandalar%2F1_save_slot&v=8-m-1", "version": 1795770123000, "adventureOpen": false, "owned": { "Llanowar Elves": 4 } } }
```

### → checkDeck

Answered with `deckCheck`.

Has Forge check a deck, for every kind and format at once. It doesn't need to be saved or complete. A card Forge doesn't have gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `sections` | [sections](#sections) | The deck's cards. |
| `lines` | true or false | Also answer with `lines`, the deck line by line as it would be saved with the `name`, `tags`, `comment` and `keyCards` given here. Those four are used only for that. *Optional.* |
| `name` | text | The deck's name, for `lines`. *Optional.* |
| `tags` | list of text | The deck's Forge tags, which replace the ones it has. A tag can't be blank or hold a comma or a line break. What tags mean is up to you, but for one kind: `token:<script>=<set>\|<number>` chooses the printing (`tokenPrintings`) that a game shows the deck's tokens of that kind in. Left out, a saved deck keeps its tags. *Optional.* |
| `comment` | text or null | The deck's Forge comment. `null` or empty clears it. Left out, a saved deck keeps its comment. *Optional.* |
| `keyCards` | list of text | Names of the cards that a deck list shows the deck by. The first one the deck plays is its `keyCard`. A name can't be blank or hold a `;`. An empty list clears them. Left out, a saved deck keeps its key cards. *Optional.* |

```json
{ "type": "checkDeck", "ref": 9, "sections": { "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] } }
```

### ← deckCheck

Forge's checks of a deck.

| Field | Is | |
| --- | --- | --- |
| `counts` | object | How many cards each section has. |
| `counts.Commander` | whole number | Commanders. |
| `counts.Main` | whole number | Cards in the main deck. |
| `counts.Sideboard` | whole number | Cards in the sideboard. |
| `identity` | text | The commanders' color identity together, as letters from `WUBRG`. Only when the deck has a commander. *Optional.* |
| `checks` | list of object | One entry for each kind of deck, then one for each of Forge's sanctioned formats. |
| `checks[].format` | text | What was checked. With `rules` `deck`, a kind of deck: `constructed`, `commander`, `brawl`, `oathbreaker`, `tinyleaders` or `adventure`. With `cards`, the name of one of Forge's formats, such as `Standard`. |
| `checks[].name` | text | Its name for a person. |
| `checks[].rules` | `"deck"`, `"cards"` | `deck`: the rules for that kind of deck (size, copies, commanders, color identity) and its banned cards. `cards`: a format's own list of legal, banned and restricted cards, and its smallest deck. |
| `checks[].legal` | true or false | Whether the deck passes. |
| `checks[].problem` | text | What is wrong, in Forge's words for a person. Left out when it passes. *Optional.* |
| `checks[].main` | object | How big the main deck must be, not counting commanders. Only with `rules` `deck`. *Optional.* |
| `checks[].main.min` | whole number | The fewest cards. |
| `checks[].main.max` | whole number | The most cards. Left out when there is no limit. *Optional.* |
| `tokens` | list of [deckToken](#decktoken) | The tokens the deck's cards make. |
| `rules` | [deckFacts](#deckfacts) | The deck's facts, for checks of your own. |
| `printings` | object of object | Each card's printing as Scryfall knows it, to look up prices. The key is the entry you sent, as `name\|set\|art`, with an empty set and art `0` when it had none. |
| `lines` | object | The deck as it would be saved. Only when asked for with `lines`. *Optional.* |
| `lines.name` | text | The deck's name. |
| `lines.comment` | text | Its comment. Left out when it has none. *Optional.* |
| `lines.keyCards` | list of text | Its key cards. |
| `lines.cards` | list of object | Its cards, one entry for each printing in a section. |
| `lines.cards[].name` | text | The card's name. |
| `lines.cards[].count` | whole number | How many copies. |
| `lines.cards[].section` | `"Commander"`, `"Main"`, `"Sideboard"` | Where it is. |
| `lines.cards[].set` | text | Forge's code for the printing's set. |
| `lines.cards[].scryfall` | object | The printing as Scryfall knows it. Left out when Forge doesn't have that. *Optional.* |
| `lines.cards[].scryfall.set` | text | Scryfall's set code. |
| `lines.cards[].scryfall.number` | text | The collector number. |
| `lines.cards[].basicLand` | true or false | Whether it is a basic land. |
| `lines.cards[].aiPlays` | true or false | `false` for a card that Forge marks as one its AI plays badly. |
| `lines.deck` | [deckFacts](#deckfacts) | The deck's facts, with the tags given. |

```json
{ "type": "deckCheck", "ref": 9, "counts": { "Commander": 0, "Main": 4, "Sideboard": 0 }, "tokens": [], "checks": [ { "format": "constructed", "name": "Constructed", "rules": "deck", "legal": false, "problem": "should have a minimum of 60 cards", "main": { "min": 60 } }, { "format": "Pauper", "name": "Pauper", "rules": "cards", "legal": true } ], "rules": { "kind": "constructed", "tags": [], "checked": [ "constructed", "pauper" ], "forge": { "constructed": "should have a minimum of 60 cards" }, "cards": { "Commander": [], "Main": [ { "name": "Llanowar Elves", "count": 4 } ] }, "facts": { "Llanowar Elves": { "creatureTypes": [ "Druid", "Elf" ], "creature": true, "legalInCommander": true, "printings": [ [ "M19", "C", 0 ] ], "identity": "G" } }, "hash": "5f1c2a0b", "id": "check" }, "printings": { "Llanowar Elves|M19|0": { "name": "Llanowar Elves", "set": "m19", "number": "314", "count": 4 } } }
```

### → saveDeck

Admin only. Answered with `deckSaved`.

Saves a deck on this computer, where Forge's own deck editor finds it too. An unfinished or illegal deck can be saved. Every connection gets `decks` afterwards. Without `replace`, a name that another deck of the same kind has gets the error `deckExists`. Anything else that is wrong gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. Its file is named after it, without the characters `\ / : * ? " < > \|`, so something must be left without them. |
| `kind` | `"constructed"`, `"commander"`, `"brawl"`, `"oathbreaker"`, `"tinyleaders"` | The kind of deck, which is the folder it is saved in. |
| `sections` | [sections](#sections) | Its cards. |
| `id` | text | The deck to save over, one with `editable`. A new `name` or `kind` renames or moves it, so its id changes. While its kind is the same it stays in its subfolder. *Optional.* |
| `from` | text | The id of the deck that this is a copy of. What that deck has besides its cards (tags, comment, key cards, hints for the AI, other sections such as planes) is copied too. Saving over `id` keeps those the same way. *Optional.* |
| `replace` | true or false | Save even over another deck with the same file name. *Optional.* |
| `tags` | list of text | The deck's Forge tags, which replace the ones it has. A tag can't be blank or hold a comma or a line break. What tags mean is up to you, but for one kind: `token:<script>=<set>\|<number>` chooses the printing (`tokenPrintings`) that a game shows the deck's tokens of that kind in. Left out, a saved deck keeps its tags. *Optional.* |
| `comment` | text or null | The deck's Forge comment. `null` or empty clears it. Left out, a saved deck keeps its comment. *Optional.* |
| `keyCards` | list of text | Names of the cards that a deck list shows the deck by. The first one the deck plays is its `keyCard`. A name can't be blank or hold a `;`. An empty list clears them. Left out, a saved deck keeps its key cards. *Optional.* |

```json
{ "type": "saveDeck", "ref": 10, "name": "Elves", "kind": "constructed", "sections": { "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] } }
```

```json
{ "type": "saveDeck", "ref": 11, "from": "precon:Air Forces", "name": "Air Forces (mine)", "kind": "constructed", "sections": { "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] }, "replace": true }
```

### ← deckSaved

The deck is saved. After `saveDeck` it has only the `id`. After `saveCampaignDeck` it has the whole deck again, as `deck` does.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The deck's id now. |
| `name` | text | Its name. Only for a campaign deck, like the rest. *Optional.* |
| `source` | text | `Campaign`. *Optional.* |
| `kind` | `"adventure"`, `"commander"` | `commander` when it has a commander. *Optional.* |
| `editable` | `false` | As in `deck`. *Optional.* |
| `sections` | [deckCards](#deckcards) | Its cards, in the printings that were saved. *Optional.* |
| `campaign` | [campaignInfo](#campaigninfo) | The save, with its new `version`. *Optional.* |

```json
{ "type": "deckSaved", "ref": 10, "id": "mine:constructed/Elves" }
```

### → deleteDeck

Admin only. Answered with `deckDeleted`.

Deletes a deck saved on this computer. Its file is gone from Forge too. Every connection gets `decks` afterwards. An id that can't be one of those decks gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The deck's id, starting with `mine:`. |

```json
{ "type": "deleteDeck", "ref": 13, "id": "mine:constructed/Elves" }
```

### ← deckDeleted

The deck is deleted. Also the answer when its file was already gone.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The id it had. |

```json
{ "type": "deckDeleted", "ref": 13, "id": "mine:constructed/Elves" }
```

### → cardPrintings

Answered with `printings`.

Asks for every printing of a card. To use one in a deck, send its `set` and `art` with the card. A card Forge doesn't have gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name. |

```json
{ "type": "cardPrintings", "ref": 14, "name": "Llanowar Elves" }
```

### ← printings

A card's printings.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name as Forge has it. |
| `cards` | list of [cardInfo](#cardinfo) | Its printings, newest set first, with `setName` and `released`. |

```json
{ "type": "printings", "ref": 14, "name": "Llanowar Elves", "cards": [ { "name": "Llanowar Elves", "set": "M19", "art": 1, "number": "314", "img": "c:Llanowar Elves|M19|1", "type": "Creature — Elf Druid", "cost": "{G}", "text": "{T}: Add {G}.", "pt": "1/1", "mv": 1, "colors": "G", "identity": "G", "group": "creature", "rarity": "Common", "setName": "Core Set 2019", "released": "2018-07-13" } ] }
```

### token

One of Forge's tokens.

| Field | Is | |
| --- | --- | --- |
| `script` | text | Forge's name for the token, for `tokenPrintings`, and for card scripts that make it. |
| `name` | text | Its name for a person. Many tokens can have the same. |
| `colors` | text | Its colors, as letters from `WUBRG`. Empty for a colorless token. |
| `pt` | text | A creature's power and toughness (`2/2`, or `*/*` where they depend on what makes it). Left out for others. *Optional.* |
| `text` | text | Its rules text. Left out for a token with none. *Optional.* |
| `img` | text | The key of its default picture, for `GET /img?key=`. |

### → listTokens

Answered with `tokens`.

Asks for every token Forge has. They are the same while the server runs.

```json
{ "type": "listTokens", "ref": 15 }
```

### ← tokens

Every token Forge has.

| Field | Is | |
| --- | --- | --- |
| `tokens` | list of [token](#token) | The tokens, in the order of their `script`. |

```json
{ "type": "tokens", "ref": 15, "tokens": [ { "script": "b_2_2_zombie", "name": "Zombie", "type": "Creature - Zombie", "colors": "B", "pt": "2/2", "img": "t:b_2_2_zombie|M11|5|1" } ] }
```

### → tokenPrintings

Answered with `tokenPrintings`.

Asks for every printing of a token. In a game, Forge gives every token of a kind the same printing, so a frontend that lets a deck choose another shows that choice itself. Something that can't be a token's `script` gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `script` | text | The token's `script` in a deck's `tokens`. Small letters, digits and `_`. |

```json
{ "type": "tokenPrintings", "ref": 16, "script": "b_2_2_zombie" }
```

### ← tokenPrintings

A token's printings.

| Field | Is | |
| --- | --- | --- |
| `script` | text | The token asked for. |
| `name` | text | Its name for a person. The `script` again when Forge has no such token. |
| `printings` | list of object | Its printings, newest set first. Empty when Forge has no such token. |
| `printings[].set` | text | Forge's code for the set. |
| `printings[].number` | text | The collector number, or `N.A.` when Forge has none. |
| `printings[].img` | text | The key of its picture, for `GET /img?key=`. |
| `printings[].setName` | text | The set's name. |
| `printings[].released` | text | The day the set came out, as `2011-09-30`. Left out when Forge doesn't know it. *Optional.* |

```json
{ "type": "tokenPrintings", "ref": 16, "script": "b_2_2_zombie", "name": "Zombie", "printings": [ { "set": "ISD", "number": "7", "img": "t:b_2_2_zombie|ISD|7|1", "setName": "Innistrad", "released": "2011-09-30" } ] }
```

### → importDeck

Answered with `deckImport`.

Reads a decklist that someone pasted, and saves nothing. Forge's importer reads plain lists (`4 Lightning Bolt`), lists with sets and collector numbers as MTG Arena, MTGO, MTGGoldfish and XMage write them, `Name|SET`, headings such as `Commander`, `Deck` and `Sideboard`, `SB:` lines, and a `Deck:` line with a name. A blank text gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `text` | text | The decklist. |
| `kind` | `"constructed"`, `"commander"`, `"brawl"`, `"oathbreaker"`, `"tinyleaders"` | The kind of deck it is for. A `constructed` deck takes a commander only when the text has a `Commander` heading. |

```json
{ "type": "importDeck", "ref": 15, "kind": "commander", "text": "Commander\n1 Atraxa, Praetors' Voice\nDeck\n4 Llanowar Elves (M19) 314\n1 Nonexistent Card" }
```

### ← deckImport

The decklist, read.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. Only when the text gives one. *Optional.* |
| `sections` | [deckCards](#deckcards) | The cards Forge found. |
| `problems` | list of object | The lines that didn't go into the deck as they were written. Empty when all did. |
| `problems[].code` | `"unknownCard"`, `"unsupportedCard"`, `"unsupportedSection"`, `"notAllowed"`, `"limited"`, `"warning"`, `"unknownText"` | `unknownCard`: there is no such card. `unsupportedCard`: Forge can't play it. `unsupportedSection`: this kind of deck has no such section. `notAllowed`: the printing was left out. `limited`: banned or restricted. `warning`: Forge moved a card, for example a commander out of the sideboard. `unknownText`: the line isn't a card. |
| `problems[].line` | text | The line, as Forge shows it. |
| `problems[].message` | text | What Forge says about it, for a person. Left out when it says nothing. *Optional.* |

```json
{ "type": "deckImport", "ref": 15, "sections": { "Commander": [], "Main": [ { "name": "Llanowar Elves", "set": "M19", "art": 1, "number": "314", "img": "c:Llanowar Elves|M19|1", "type": "Creature — Elf Druid", "cost": "{G}", "text": "{T}: Add {G}.", "pt": "1/1", "mv": 1, "colors": "G", "identity": "G", "group": "creature", "rarity": "Common", "count": 4 } ], "Sideboard": [] }, "problems": [ { "code": "unknownCard", "line": "1 x Nonexistent Card", "message": "Card not found" } ] }
```

### → exportDeck

Answered with `deckExport`.

Writes a deck as text to copy. A card Forge doesn't have gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name, for the text's first line. *Optional.* |
| `sections` | [sections](#sections) | Its cards. |
| `printings` | true or false | Give each card its set and collector number, as MTG Arena writes them: `4 Llanowar Elves (M19) 314`. `importDeck` reads those back to the same printings. Without it, the text has only names. *Optional.* |

```json
{ "type": "exportDeck", "ref": 16, "name": "Elves", "printings": true, "sections": { "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] } }
```

### ← deckExport

The deck as text.

| Field | Is | |
| --- | --- | --- |
| `text` | text | The text. Its lines can end with `\r\n`, as on the server's computer. |

```json
{ "type": "deckExport", "ref": 16, "text": "Deck: Elves\n\nMain:\n4 Llanowar Elves (M19) 314\n20 Forest (M19) 277\n" }
```

### → campaignCards

Admin only. Answered with `campaignCards`.

Asks for the cards an Adventure character owns, to search when editing one of its decks. A deck can also have any number of basic lands. A save that isn't there gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `campaign` | text | The save: a campaign deck's `campaign.save`. |

```json
{ "type": "campaignCards", "ref": 7, "campaign": "Shandalar/1_save_slot" }
```

### ← campaignCards

The cards an Adventure character owns.

| Field | Is | |
| --- | --- | --- |
| `campaign` | text | The save asked for. |
| `owned` | object of whole number | How many of each card it owns, by name. |
| `printings` | object of [cardInfo](#cardinfo) | A printing it owns of each card, by name. |

```json
{ "type": "campaignCards", "ref": 7, "campaign": "Shandalar/1_save_slot", "owned": { "Llanowar Elves": 3 }, "printings": { "Llanowar Elves": { "name": "Llanowar Elves", "set": "M19", "art": 1, "number": "314", "img": "c:Llanowar Elves|M19|1", "type": "Creature — Elf Druid", "cost": "{G}", "text": "{T}: Add {G}.", "pt": "1/1", "mv": 1, "colors": "G", "identity": "G", "group": "creature", "rarity": "Common" } } }
```

### → saveCampaignDeck

Admin only. Answered with `deckSaved`.

Saves a deck in its slot of an Adventure save, as Adventure's own deck editor would. Every connection gets `decks` afterwards. Socket Forge keeps a copy of the save beside it first, and the newest five of those.

The deck can have each card as many times as the character owns it, counted by name over all sections. Basic lands are free. A card goes in as the printing you send if the character owns it, else as another that it owns.

Errors: `adventureOpen` while Adventure runs, since its next save would undo the change (`closeAdventure` closes it). `saveChanged` when the save changed after you opened the deck, so open it again. `notOwned` with a message that names each card there are too many of. `deckFailed` for anything else.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The deck's id, starting with `campaign:`. |
| `name` | text | Its name. It can't be blank. |
| `version` | whole number | The `campaign.version` of the `deck` you opened. |
| `sections` | [sections](#sections) | Its cards. |

```json
{ "type": "saveCampaignDeck", "ref": 17, "id": "campaign:Shandalar/1_save_slot/0", "name": "Dwarf Gear", "version": 1795770123000, "sections": { "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] } }
```

### → unknownCards

Answered with `unknownCards`.

Asks which of these names Forge has no card for.

| Field | Is | |
| --- | --- | --- |
| `names` | list of text | Names of cards. |

```json
{ "type": "unknownCards", "ref": 20, "names": [ "Llanowar Elves", "Nonexistent Card" ] }
```

### ← unknownCards

The names Forge has no card for.

| Field | Is | |
| --- | --- | --- |
| `unknown` | list of text | Those of the names, as they were sent. Empty when Forge has them all. |

```json
{ "type": "unknownCards", "ref": 20, "unknown": [ "Nonexistent Card" ] }
```

### → broughtDeck

Answered with `broughtDeck`.

Has Forge check a deck that someone brings to a game. Socket Forge doesn't keep it: start the game with the deck itself. A deck that breaks the rules is still answered, with a `problem`. A card or format Forge doesn't have gets `deckFailed`.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. Longer than 100 characters, it is cut there. Left out, it gets one. *Optional.* |
| `sections` | [sections](#sections) | Its cards, at most 1000 in all. |
| `keyCards` | list of text | Names of the cards that a deck list shows the deck by. The first one the deck plays is its `keyCard`. A name can't be blank or hold a `;`. An empty list clears them. Left out, a saved deck keeps its key cards. *Optional.* |
| `filter` | `"brawl"`, `"oathbreaker"`, `"tinyleaders"`, `"duelcommander"`, `"predh"`, `"standard"`, `"pioneer"`, `"historic"`, `"modern"`, `"premodern"`, `"legacy"`, `"vintage"`, `"pauper"` | The code of a format the deck must be legal in. Left out, it must keep to the rules for its kind: Commander's for a deck with a commander, else those for any constructed deck. *Optional.* |
| `anyDeck` | true or false | Check no deck rules, only that there aren't too many cards. *Optional.* |

```json
{ "type": "broughtDeck", "ref": 21, "name": "Elves", "sections": { "Main": [ { "name": "Llanowar Elves", "set": "M19", "count": 4 }, { "name": "Forest", "count": 20 } ] }, "filter": "pauper" }
```

### ← broughtDeck

A deck someone brings, checked.

| Field | Is | |
| --- | --- | --- |
| `name` | text | Its name. |
| `kind` | `"constructed"`, `"commander"` | `commander` when it has a commander. |
| `problem` | text | What is wrong with it, for a person. Left out when the deck can be played. *Optional.* |
| `look` | [deckLook](#decklook) | What a deck list shows of it. |
| `deck` | [deckFacts](#deckfacts) | Its facts, for checks of your own. |

```json
{ "type": "broughtDeck", "ref": 21, "name": "Elves", "kind": "constructed", "problem": "should have a minimum of 60 cards", "look": { "colors": "G", "cards": 24, "keyCard": { "name": "Llanowar Elves", "set": "M19" } }, "deck": { "kind": "constructed", "tags": [], "checked": [ "constructed", "pauper" ], "forge": { "constructed": "should have a minimum of 60 cards" }, "cards": { "Commander": [], "Main": [ { "name": "Llanowar Elves", "count": 4 } ] }, "facts": { "Llanowar Elves": { "creatureTypes": [ "Druid", "Elf" ], "creature": true, "legalInCommander": true, "printings": [ [ "M19", "C", 0 ] ], "identity": "G" } }, "hash": "5f1c2a0b", "id": "brought" } }
```

## Card images

Pictures come over HTTP, from the same address as the WebSocket. The messages here are for downloading many card pictures ahead of time.

**`GET /img?key=`** is the picture of a card, a token or a booster pack. With `&crop=1` it is a card's art alone. The key is the `img` of a card or a token, encoded for a URL. For a card that you know only by name and set, make one: `c:Llanowar Elves|M19`. The other side of a two-sided card has the same key with `$alt` at the end. Fields that hold a pack's picture give the whole URL.

The answer is a JPEG or a PNG. Forge keeps pictures on this computer, and one that isn't there yet is downloaded before the answer, which can take seconds. When there is no picture the answer is `404`: show the card's text instead. That can be because nobody has one, because the download failed, or because downloading card images is turned off in Forge's settings. A picture never changes, so browsers can keep it.

**`GET /portrait?i=`** is one of Forge's player portraits by its number, a PNG of 100 by 100 pixels. `welcome` lists them.

**`GET /backdrop?name=`** is a picture to show behind a game, a JPEG. **`GET /music?name=`** is a piece of music, an MP3, with a name such as `match/match1`. `welcome` lists the names of both in `scenes`.

**Downloading.** `cardImages` says how many pictures are missing, and `downloadCardImages` fetches them. There is one download at a time for the whole server, and it goes on when the client that started it leaves. While it runs, the admin's connections get `cardImages` with its progress, at most about four times a second.

### imageScope

Which cards a count or a download is about.

| Field | Is | |
| --- | --- | --- |
| `kind` | `"all"`, `"format"`, `"sets"` | `all`: every printing Forge has. `format`: the printings of cards legal in one format. `sets`: every printing in some sets. `all` when left out. *Optional.* |
| `format` | text | With `format`: the format's name in `formats`. *Optional.* |
| `sets` | list of text | With `sets`: the sets' codes in `sets`. At least one. *Optional.* |

```json
{ "kind": "all" }
```

```json
{ "kind": "format", "format": "Modern" }
```

```json
{ "kind": "sets", "sets": [ "M11", "ZEN" ] }
```

### imageRun

A download of card images.

| Field | Is | |
| --- | --- | --- |
| `state` | `"preparing"`, `"downloading"`, `"done"`, `"cancelled"`, `"failed"` | `preparing`: finding out which pictures are missing. The first time, that can take minutes. `done`: it went through them all, though some may not exist. |
| `done` | whole number | How many pictures it has been through. |
| `total` | whole number | How many there are to fetch. 0 while `preparing`. |
| `status` | text | Forge's own line about the progress, or why it `failed`, for a person. It can be empty. |
| `scope` | [imageScope](#imagescope) | The cards it is about. |

### → cardImages

Admin only. Answered with `cardImages`.

Asks how many cards have a picture on this computer, and what can be downloaded. It looks for the file of every printing, so the answer can take a few seconds. A format or a set Forge doesn't have gets `badMessage`.

| Field | Is | |
| --- | --- | --- |
| `scope` | [imageScope](#imagescope) | The cards to count. Every card when left out. *Optional.* |

```json
{ "type": "cardImages", "ref": 1, "scope": { "kind": "format", "format": "Pauper" } }
```

### ← cardImages

The answer to `cardImages`, with every field but maybe `run`. While a download runs, the admin's connections also get it with only `scope` and `run`, as progress.

| Field | Is | |
| --- | --- | --- |
| `scope` | [imageScope](#imagescope) | The cards this is about. |
| `formats` | list of text | The names of the formats to choose from. *Optional.* |
| `sets` | list of object | The sets to choose from, newest first. Custom sets aren't among them. *Optional.* |
| `sets[].code` | text | Forge's code for the set. |
| `sets[].name` | text | Its name. |
| `sets[].kind` | text | What kind of set it is: `CORE`, `EXPANSION`, `STARTER`, `REPRINT`, `BOXED_SET`, `COLLECTOR_EDITION`, `DUEL_DECK`, `PROMO`, `ONLINE`, `DRAFT`, `COMMANDER`, `MULTIPLAYER`, `FUNNY`, `OTHER` or `UNKNOWN`. |
| `sets[].year` | whole number or null | The year it came out, or `null` when Forge doesn't know. |
| `counts` | object | How many pictures there are. *Optional.* |
| `counts.total` | whole number | The printings in the scope. |
| `counts.downloaded` | whole number | Those with a picture on this computer. |
| `counts.missing` | whole number | Those without, which a download would fetch. |
| `run` | [imageRun](#imagerun) | The download that is running, or the last one. Left out when there has been none since the server started. *Optional.* |

```json
{ "type": "cardImages", "ref": 1, "scope": { "kind": "format", "format": "Pauper" }, "formats": [ "Standard", "Pauper" ], "sets": [ { "code": "FDN", "name": "Foundations", "kind": "CORE", "year": 2024 } ], "counts": { "total": 31205, "downloaded": 2210, "missing": 28995 } }
```

```json
{ "type": "cardImages", "scope": { "kind": "format", "format": "Pauper" }, "run": { "state": "downloading", "done": 120, "total": 28995, "status": "120/28995 - 01:32:10 remaining.", "scope": { "kind": "format", "format": "Pauper" } } }
```

### → downloadCardImages

Admin only. Answered with `done`.

Starts downloading the pictures that are missing, one at a time. Its progress follows as `cardImages`, to each of the admin's connections. While another download runs it gets the error `busy`, and a format or a set Forge doesn't have gets `badMessage`.

| Field | Is | |
| --- | --- | --- |
| `scope` | [imageScope](#imagescope) | The cards to get pictures of. Every card when left out. *Optional.* |

```json
{ "type": "downloadCardImages", "ref": 2, "scope": { "kind": "sets", "sets": [ "FDN" ] } }
```

### → cancelCardImages

Admin only. Answered with `done`.

Stops the download after the picture it is on. The admin's connections get `cardImages` with the state `cancelled`, maybe twice. When nothing is downloading, nothing happens.

```json
{ "type": "cancelCardImages", "ref": 3 }
```

## Drafts and boosters

Opening boosters, and drafting together in a lobby. (Drafting alone against Forge's AI is a limited event.)

**A draft in a lobby.**

1. The leader sets `setup.kind` to `draft` and `setup.draft` to one of the `draftChoices`. A seat for Forge's AI drafts too. Nobody needs a deck. Everyone sends `ready`, and the leader sends `startGame`.
2. Each player gets `draftPack` with the pack in front of them, and answers with `pickCard`. It comes again when another pack arrives. Nobody waits for the whole table, so packs can queue up at a slow drafter: the lobby's seats say how many, as `packs`.
3. After the last pick Forge builds everyone a deck from what they picked, and each player gets `draftedDeck` with all their cards. The lobby is back in `setup`, with the mode `draft` or `commanderDraft`.
4. A player who wants another deck sends `chooseDeck` with one made of the cards they drafted and any number of basic lands. What they leave out becomes the sideboard.
5. The leader starts games as usual. A game has at most six players: close the other seats, or set `kind` to `tournament` so that everyone plays. Whoever is ready stays ready, so you can wait until everyone has a deck and then ask what to play.

What was drafted is there until the leader changes the mode or the lobby closes. It isn't saved among the limited events. Everyone can save their own deck from `draftedDeck`, and the leader those of Forge's AIs from `draftedDecks`.

**Time.** With two or more players each pick has a time limit (`pickSeconds`), and when it runs out the pack's first card is taken. A player who loses their connection has `graceSeconds` to come back. After that their first cards are taken until they do. When someone leaves the lobby, that goes on for the rest of the draft, and Forge's AI plays their deck. It also gets the seat and the deck of someone who leaves after the draft, before a game.

Sets with their own rules for drafting (Conspiracy) aren't offered, and cards that change how a draft works are taken out of every pack.

### draftBlock

A block or set that can be drafted.

| Field | Is | |
| --- | --- | --- |
| `name` | text | Its name, which is the `product` to start it with. |
| `packs` | whole number | How many packs each drafter opens. |
| `sets` | list of object | The sets a pack can be from, in Forge's order. |
| `sets[].code` | text | Its code, for `packs` in the setup. |
| `sets[].name` | text | Its name. A special booster of a block has its code here. |
| `sets[].icon` | text | Scryfall's code for the set, for its symbol. Left out for a special booster. *Optional.* |
| `sets[].pack` | text | The URL of a picture of its booster, on this server. Left out when Forge has none. *Optional.* |
| `combos` | list of text | When it has this, the packs must be one of these, such as `HOU/AKH/AKH`. Otherwise each pack can be any of `sets`. *Optional.* |
| `date` | text | The day its newest set came out, as `2017-07-14`. *Optional.* |
| `kind` | text | What kind of set the first one is, such as `CORE`, `EXPANSION`, `DRAFT`, `REPRINT` or `ONLINE`. *Optional.* |
| `icon` | text | Scryfall's code for its first set, for the symbol. *Optional.* |
| `pack` | text | The URL of a picture of its booster, on this server. Left out when Forge has none. *Optional.* |
| `setPicks` | `"NEVER"`, `"FIRST_PICK"`, `"WHEN_POD_SIZE_IS_4"`, `"ALWAYS"` | A single set's own rule for how many cards are picked from a pack, as `picks` in the setup. `WHEN_POD_SIZE_IS_4` is `ALWAYS` with four drafters and else `NEVER`. *Optional.* |

### → draftChoices

Answered with `draftChoices`.

Asks what can be drafted.

```json
{ "type": "draftChoices", "ref": 1 }
```

### ← draftChoices

What can be drafted, for each `pool` that has a choice.

| Field | Is | |
| --- | --- | --- |
| `blocks` | list of [draftBlock](#draftblock) | Blocks and sets, for the pool `Block`. |
| `fantasy` | list of [draftBlock](#draftblock) | Forge's fantasy blocks, for `FantasyBlock`. |
| `cubes` | list of object | Forge's cubes and custom drafts, for `Custom`, by name. |
| `cubes[].name` | text | Its name, which is the `product`. |
| `cubes[].packs` | whole number | How many packs each drafter opens. |
| `cubes[].players` | whole number | How many drafters it is for. Left out when it doesn't say. *Optional.* |
| `cubes[].singleton` | true or false | `true` when it has only one of each card. Left out otherwise. *Optional.* |
| `chaos` | list of object | Themes that mix sets, for `Chaos`. |
| `chaos[].name` | text | Its name, which is the `product`. |
| `chaos[].tag` | text | Forge's short name for it. |
| `lastCube` | text | The id of the last cube that Forge got from CubeCobra, to suggest for `Import`. It can be empty. |

```json
{ "type": "draftChoices", "ref": 1, "blocks": [ { "name": "Amonkhet", "packs": 3, "sets": [ { "code": "HOU", "name": "Hour of Devastation", "icon": "hou" }, { "code": "AKH", "name": "Amonkhet", "icon": "akh" } ], "combos": [ "HOU/AKH/AKH", "AKH/AKH/AKH" ], "date": "2017-07-14", "kind": "EXPANSION", "icon": "akh" } ], "fantasy": [], "cubes": [ { "name": "Vintage Cube", "packs": 3, "players": 8, "singleton": true } ], "chaos": [ { "name": "Ravnica", "tag": "RAV" } ], "lastCube": "thepaupercube" }
```

### → boosterSets

Answered with `boosterSets`.

Asks which sets have boosters to open.

```json
{ "type": "boosterSets", "ref": 2 }
```

### ← boosterSets

The sets that have boosters.

| Field | Is | |
| --- | --- | --- |
| `sets` | list of object | The sets, newest first. |
| `sets[].code` | text | Forge's code for the set. |
| `sets[].name` | text | Its name. |
| `sets[].date` | text | The day it came out, as `2019-07-12`. Left out when Forge doesn't know. *Optional.* |
| `sets[].type` | text | What kind of set it is, such as `CORE`, `EXPANSION`, `DRAFT`, `REPRINT` or `ONLINE`. |
| `sets[].icon` | text | Scryfall's code for the set, for its symbol. Left out when Forge has none. *Optional.* |
| `sets[].pack` | text | The URL of a picture of its booster, on this server. Left out when Forge has none. *Optional.* |

```json
{ "type": "boosterSets", "ref": 2, "sets": [ { "code": "M20", "name": "Core Set 2020", "date": "2019-07-12", "type": "CORE", "icon": "m20", "pack": "/img?key=b%3AM20_1.jpg" } ] }
```

### → openBoosters

Answered with `boosters`.

Opens boosters of a set, as Forge makes them for a draft. The cards are only told, and not kept anywhere. A set without boosters gets the error `setupFailed`.

| Field | Is | |
| --- | --- | --- |
| `set` | text | The set's `code` in `boosterSets`. |
| `count` | whole number | How many boosters. 1 when left out. *Optional.* |

```json
{ "type": "openBoosters", "ref": 3, "set": "M20", "count": 6 }
```

### ← boosters

What was in the boosters.

| Field | Is | |
| --- | --- | --- |
| `set` | text | The set's code. |
| `setName` | text | Its name. |
| `cards` | list of [cardInfo](#cardinfo) | The cards of all of them in one list, one booster after another. Each has `i`, its place in the list. |

```json
{ "type": "boosters", "ref": 3, "set": "M20", "setName": "Core Set 2020", "cards": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "i": 0 } ] }
```

### draftSetup

For the kind `draft`: what to draft and how. A change replaces all of it.

| Field | Is | |
| --- | --- | --- |
| `pool` | `"Full"`, `"Block"`, `"FantasyBlock"`, `"Custom"`, `"Chaos"`, `"Import"` | Where the cards come from. `Full`: every card. `Block`: a block or set. `FantasyBlock`: one of Forge's fantasy blocks. `Custom`: a cube or custom draft that Forge has. `Chaos`: a different set for each pack. `Import`: a cube from CubeCobra. |
| `product` | text | What to draft: the `name` in `draftChoices`, or a CubeCobra cube's id for `Import`. Needed for every pool but `Full`. *Optional.* |
| `packs` | list of text | For a block of several sets: the set of each pack, in the order they are opened, as many as its `packs`. Forge's first choice when left out. *Optional.* |
| `picks` | `"NEVER"`, `"FIRST_PICK"`, `"ALWAYS"`, `"SET"` | How many cards are picked from a pack. `NEVER`: one. `FIRST_PICK`: two from the first pack of each round. `ALWAYS`: two from every pack. `SET`: what the set says, which is also the default. *Optional.* |
| `pickSeconds` | whole number | How long someone has for a pick, 0 for no limit. 60 when left out. A player alone with Forge's AI has no limit. *Optional.* |
| `graceSeconds` | whole number | How long to wait for someone whose connection drops, 0 for not at all. 120 when left out. *Optional.* |

### ← draftPack

Your draft as it stands: the pack to pick from, and your picks. It is sent when your next pack is there, after each pick and when you reconnect.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `product` | text | What is being drafted, to show. *Optional.* |
| `round` | whole number | The round, from 1. |
| `rounds` | whole number | How many rounds there are. |
| `pick` | whole number | The pick you make now, counted from 1 in each round. |
| `pass` | `"left"`, `"right"` | Which way packs go in this round: `left` to the next seat, `right` to the one before. |
| `pack` | list of [cardInfo](#cardinfo) | The cards to pick from. Empty while you wait for a pack. |
| `seconds` | whole number | How many seconds you have left for this pick. Left out when there is no limit. *Optional.* |
| `picked` | [deckCards](#deckcards) | What you have picked, in `Sideboard`. |

```json
{ "type": "draftPack", "lobby": "L1", "product": "Core Set 2020 (M20)", "round": 1, "rounds": 3, "pick": 1, "pass": "left", "seconds": 60, "pack": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common" } ], "picked": { "Commander": [], "Main": [], "Sideboard": [] } }
```

### → pickCard

Answered with `done`.

Picks a card from the pack in `draftPack`. The error is `latePick` when that pick is no longer yours to make, because the time ran out or you made it already, and `noGame` when you aren't drafting.

| Field | Is | |
| --- | --- | --- |
| `round` | whole number | The `round` of the `draftPack` you answer. |
| `pick` | whole number | Its `pick`. |
| `index` | whole number | The card, by its place in `pack`, from 0. |

```json
{ "type": "pickCard", "ref": 8, "round": 1, "pick": 1, "index": 4 }
```

### → draftedDecks

For the lobby's leader. Answered with `draftedDecks`.

Asks for the decks that Forge's AIs drafted, to save them. The error is `lobbyPlaying` during a game.

```json
{ "type": "draftedDecks", "ref": 9 }
```

### ← draftedDecks

The decks that were drafted for the seats without a player. Without a draft there are none.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `decks` | list of object | One for each seat. |
| `decks[].seat` | whole number | The seat, from 0. |
| `decks[].name` | text | The deck's name. |
| `decks[].sections` | [deckCards](#deckcards) | The deck in `Main` (and `Commander`), and the rest of the picks in `Sideboard`. |

```json
{ "type": "draftedDecks", "ref": 9, "lobby": "L1", "decks": [ { "seat": 1, "name": "Forge's draft", "sections": { "Commander": [], "Main": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "count": 1 } ], "Sideboard": [] } } ] }
```

### ← draftedDeck

The cards you drafted and the deck you have from them. It is sent after the draft, when you change the deck with `chooseDeck` and when you reconnect.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `name` | text | The deck's name. |
| `sections` | [deckCards](#deckcards) | The deck in `Main` (and `Commander`), and the rest of your picks in `Sideboard`. |
| `mainMin` | whole number | The fewest cards the main deck can have: 40, or 59 in a Commander draft. |
| `commanders` | list of [cardInfo](#cardinfo) | Only in a Commander draft: the cards that can be the commander. One with `free` can be taken without drafting it, and one with `partners` can be paired with those. *Optional.* |
| `problem` | text | Why the deck can't be played yet, to show. *Optional.* |

```json
{ "type": "draftedDeck", "lobby": "L1", "name": "Ann's draft", "mainMin": 40, "problem": "too few cards", "sections": { "Commander": [], "Main": [], "Sideboard": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "count": 1 } ] } }
```

## Tournaments

A lobby of the kind `tournament` plays one with three to sixteen seats, in which players and Forge's AI mix. Everyone meets one opponent at a time, and all the matches of a round are played at once.

1. The leader sets `setup.kind` to `tournament`, `setup.tournament` to the system, and `setup.games` to the length of a match. Everyone chooses a deck, or has one from the lobby's draft, and sends `ready`. The leader sends `startGame`.
2. Everyone keeps the deck they started with. The server pairs the round and seats each player at their match (`seated`), and the games follow as in any lobby. Forge's AIs play each other out of sight.
3. When a match has another game to come, both players send `ready` for it.
4. When a round is over the lobby is `between`. The next round starts when every player still in it is `ready`, or when the leader sends `nextGame`, which also starts the games that wait for someone.
5. After the last round the lobby is back in `setup`. Its `tournament` stays until the leader starts something else or changes the kind.

**The systems.** In `elimination` the loser of a match is out, and the first round has byes when the players don't fill the bracket. In `swiss` everyone plays every round, against someone with about as many points and nobody twice. In `roundRobin` everyone meets everyone.

**Points.** A match won is 3 points and a drawn one is 1. A bye counts as a match won 2-0. Ties are broken as Magic's tournament rules do it: by the opponents' share of match points, then by the player's own share of game points, then by the opponents'. No share counts as less than 33%. A match goes on for up to two extra games when games are drawn, and is a draw after that. An elimination match goes on for up to four, and then goes to the player who was seeded higher.

**Leaving.** Someone who leaves the lobby, or is removed, loses the match they are in and is out of the tournament. Two-Headed Giant, teams, Archenemy and other setups for more than two players can't be used.

**An extension's mode** can be played in a tournament when it says so (`tournaments` in `welcome.modes`).

**Saved tournaments.** A tournament is saved after every game, until it has been played to the end. The admin can go on with it later, even after a restart: `resumeTournament` opens a lobby whose seats are the places in it, and `startGame` plays on. Whoever sits down in a place plays on from there with its deck, and a player whose name is the place's gets it as they join. The leader can give a place to Forge's AI. A game that wasn't over is played again. The server keeps twenty of them, and the ones saved longest ago go first.

### tournamentSetup

For the kind `tournament`: how it is played.

| Field | Is | |
| --- | --- | --- |
| `system` | `"elimination"`, `"swiss"`, `"roundRobin"` | `swiss` unless given. *Optional.* |
| `rounds` | whole number | For `swiss`: how many rounds, at most as many as a round robin has. Enough for one undefeated player, and at least three, unless given. *Optional.* |

### tournament

The lobby's tournament, while it is played and after it.

| Field | Is | |
| --- | --- | --- |
| `system` | `"elimination"`, `"swiss"`, `"roundRobin"` |  |
| `games` | [matchLength](#matchlength) |  |
| `round` | whole number | The round being played, from 1. |
| `rounds` | whole number | How many rounds there are. |
| `over` | true or false | Whether it has ended. |
| `champion` | whole number | The winner's place in `players`. Left out until there is one. *Optional.* |
| `players` | list of object | Everyone who started it. The rest of the tournament names them by their place here, from 0. |
| `players[].name` | text |  |
| `players[].seat` | whole number | Their seat in the lobby. |
| `players[].player` | text | The player's id. Left out for Forge's AI. *Optional.* |
| `players[].deck` | [lobbyDeck](#lobbydeck) |  |
| `players[].left` | `true` | They have left the tournament. *Optional.* |
| `matches` | list of list of object | The matches of each round so far. |
| `standings` | list of object | The players by their place, best first. |
| `standings[].player` | whole number | Their place in `players`. |
| `standings[].rank` | whole number | Their rank, from 1. Players who are level share one. |
| `standings[].points` | whole number |  |
| `standings[].wins` | whole number | Matches won, byes among them. |
| `standings[].losses` | whole number |  |
| `standings[].draws` | whole number |  |
| `standings[].byes` | whole number |  |
| `standings[].opponentMatchWins` | number | The first tiebreaker, in percent. The tiebreakers are left out until the player has a result. *Optional.* |
| `standings[].gameWins` | number | The second. *Optional.* |
| `standings[].opponentGameWins` | number | The third. *Optional.* |
| `standings[].out` | whole number | In `elimination`: the round they were knocked out in. *Optional.* |

### savedTournament

A tournament that wasn't played to the end.

| Field | Is | |
| --- | --- | --- |
| `id` | text | Its id, for `resumeTournament`. |
| `name` | text | The name of the lobby it was played in. |
| `saved` | whole number | When it was last saved, in milliseconds since 1970. |
| `mode` | [mode](#mode) |  |
| `tournament` | [tournament](#tournament) | How it stood. Its players have no ids, and `seat` is their seat in a lobby that goes on with it. |

### → listTournaments

Admin only. Answered with `savedTournaments`.

Asks for the tournaments that weren't played to the end.

```json
{ "type": "listTournaments", "ref": 5 }
```

### → resumeTournament

Admin only. Answered with `lobby`.

Opens a lobby that goes on with a saved tournament. You lead it, and it isn't open to everyone until you say so. The error is `noTournament` when there is no such tournament, and `inLobby` when you are in a lobby or it is open in one already.

| Field | Is | |
| --- | --- | --- |
| `tournament` | text | Its id. |

```json
{ "type": "resumeTournament", "ref": 6, "tournament": "1766480000000" }
```

### → deleteTournament

Admin only. Answered with `savedTournaments`.

Deletes a saved tournament.

| Field | Is | |
| --- | --- | --- |
| `tournament` | text | Its id. |

```json
{ "type": "deleteTournament", "ref": 7, "tournament": "1766480000000" }
```

### ← savedTournaments

The tournaments that weren't played to the end, the one saved last first.

| Field | Is | |
| --- | --- | --- |
| `tournaments` | list of [savedTournament](#savedtournament) | The saved tournaments. |

```json
{ "type": "savedTournaments", "ref": 5, "tournaments": [] }
```

## Saved games

The server saves every game it plays at a table, to step through later: its players and decks, every board with all cards shown, its result and Forge's game log. The setting `savedGames` says how many it keeps. The oldest go first, and with 0 it saves none. Games that Forge's AIs play each other out of sight aren't saved.

The admin sees every saved game. Another player sees the games they played or watched since the server last started, because the server doesn't know its players again after a restart. Nobody sees them while their own lobby is playing, as they show hands and decks: the error is `lobbyPlaying` until the match, draft or tournament is over.

### deckList

A deck's cards, by section: `Main`, `Sideboard`, `Commander` and Forge's others.

Is object of list of object.

### savedSeat

Someone who played a saved game.

| Field | Is | |
| --- | --- | --- |
| `seat` | whole number | Their seat in the game. |
| `name` | text | *Optional.* |
| `player` | `"human"`, `"ai"` | `ai` is Forge's AI. |
| `deck` | text | Their deck's name. *Optional.* |
| `aiProfile` | text | *Optional.* |
| `data` | [seatData](#seatdata) | *Optional.* |
| `team` | whole number | *Optional.* |
| `cards` | [deckList](#decklist) | Their deck as they played it. Only in `savedGame`. *Optional.* |

### gameResult

How a game ended.

| Field | Is | |
| --- | --- | --- |
| `winner` | text or null | The winner's name, or null. *Optional.* |
| `turn` | whole number | The turn it ended in. *Optional.* |
| `draw` | true or false | *Optional.* |
| `winningTeam` | whole number | *Optional.* |

### savedGameInfo

A saved game, without its boards.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `started` | whole number | When it started, in milliseconds since 1970. |
| `ended` | whole number | When it ended. |
| `mode` | text | `constructed`, or its kind of Commander. |
| `format` | text | The code of its format, when it has one (Decks). *Optional.* |
| `twoHeadedGiant` | `true` | *Optional.* |
| `variants` | list of text | Its variants (Starting games). *Optional.* |
| `puzzle` | object | The puzzle it was. *Optional.* |
| `puzzle.id` | text | *Optional.* |
| `puzzle.name` | text | *Optional.* |
| `seats` | list of [savedSeat](#savedseat) | Who played it. |
| `result` | [gameResult](#gameresult) |  |
| `boards` | whole number | How many boards were saved. |

### → listSavedGames

Answered with `savedGames`.

Asks for the saved games that you may see.

```json
{ "type": "listSavedGames", "ref": 2 }
```

### ← savedGames

The saved games, the newest first.

| Field | Is | |
| --- | --- | --- |
| `games` | list of [savedGameInfo](#savedgameinfo) | The games. |

```json
{ "type": "savedGames", "ref": 2, "games": [ { "game": "20261125-143012-0003", "started": 1798131600000, "ended": 1798132200000, "mode": "constructed", "seats": [ { "seat": 0, "name": "Ann", "player": "human", "deck": "Burn" } ], "result": { "winner": "Ann", "turn": 7, "draw": false }, "boards": 212 } ] }
```

### → getSavedGame

Answered with `savedGame`.

Asks for one saved game, with its decks and log. The error is `noGame` when there is none with this id, or not for you.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |

```json
{ "type": "getSavedGame", "ref": 3, "game": "20261125-143012-0003" }
```

### ← savedGame

One saved game. Ask for its boards with `getBoards`.

| Field | Is | |
| --- | --- | --- |
| `info` | [savedGameInfo](#savedgameinfo) | The game, with each seat's `cards`. |
| `log` | list of text | Forge's game log, oldest line first. A board's `logLength` says how much of it had happened. |

```json
{ "type": "savedGame", "ref": 3, "info": { "game": "20261125-143012-0003", "started": 1798131600000, "ended": 1798132200000, "mode": "constructed", "seats": [ { "seat": 0, "name": "Ann", "player": "human", "deck": "Burn" } ], "result": { "winner": "Ann", "turn": 7, "draw": false }, "boards": 212 }, "log": [ "Ann cast Lightning Bolt." ] }
```

### → getBoards

Answered with `boards`.

Asks for some of a saved game's boards. The answer has fewer than you asked for at the end of the game.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `from` | whole number | The first board to get, from 0. |
| `count` | whole number | How many. 20 unless given. *Optional.* |

```json
{ "type": "getBoards", "ref": 4, "game": "20261125-143012-0003", "from": 0 }
```

### ← boards

Boards of a saved game, one for each time something changed.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `from` | whole number | Which board the first one is. |
| `boards` | list of [board](#board) | The boards, with every card shown. A board's `log` has the newest six lines. |

```json
{ "type": "boards", "ref": 4, "game": "20261125-143012-0003", "from": 0, "boards": [ { "turn": 1, "phase": "MAIN1", "activePlayer": 1, "activeTeam": [ 1 ], "gameOver": false, "mulligan": false, "players": [], "stack": [], "combat": { "attackers": [] }, "log": [], "logLength": 0 } ] }
```

### → deleteSavedGame

Admin only. Answered with `done`.

Deletes a saved game for good. The error is `noGame` when there is none with this id.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |

```json
{ "type": "deleteSavedGame", "ref": 5, "game": "20261125-143012-0003" }
```

## Limited

Sealed pools, booster drafts and Winston drafts against Forge's AI, and Sealed games dealt as Jumpstart.

`startLimited` makes an event. Forge first asks what to open: the block, the packs, the cube. Those questions come as `ask` messages with `setup` true, answered with `answer`. A Sealed event is then ready at once. A draft sends a `draft` for each pick, answered with `draftPick`. The finished event comes as `limitedEvent` with `new` true. `cancelSetup` stops the setup or the draft, and nothing is kept of it.

An event holds the player's pool and the decks of the AI players. The player builds a deck from the pool with `saveLimited`, and plays against the AI decks with `playLimited`. Events are Forge's own files, so one made here shows in Forge and the other way round.

`startSealed` is separate: it deals each player a deck from a Jumpstart block and starts the game, and keeps no event.

### limitedKind

The kind of event: a Sealed pool, a booster draft or a Winston draft. `questDraft` is the deck of the open quest's tournament, which `limitedEvents` doesn't list.

Is `"sealed"`, `"draft"`, `"winston"`, `"questDraft"`.

### limitedCard

A card, as one printing.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name, which decks use. |
| `set` | text | Forge's code of the set this printing is from. |
| `art` | whole number | Which of the set's pictures of the card this is, from 1. |
| `flavorName` | text | The name printed on this printing, when it has one of its own (the Godzilla cards). *Optional.* |
| `number` | text | The collector number, when Forge has one. *Optional.* |
| `img` | text | The key of the picture, for `GET /img?key=`. |
| `cost` | text | The mana cost (`{2}{W}{U}`). Empty for a card with none. |
| `text` | text | The rules text, when the card has any. *Optional.* |
| `pt` | text | A creature's power and toughness (`2/2`) or a planeswalker's starting loyalty (`4`). *Optional.* |
| `mv` | whole number | The mana value. |
| `colors` | text | Its colors, letters of `WUBRG`. Empty for a colorless card. |
| `identity` | text | Its color identity, letters of `WUBRG`. |
| `group` | `"land"`, `"creature"`, `"planeswalker"`, `"battle"`, `"instant"`, `"sorcery"`, `"artifact"`, `"enchantment"`, `"other"` | The group a deck list shows it in. A land that is also a creature is a `creature`. |
| `rarity` | `"Common"`, `"Uncommon"`, `"Rare"`, `"MythicRare"`, `"Special"`, `"BasicLand"`, `"Token"`, `"Unknown"` | The printing's rarity. |
| `count` | whole number | How many of it, in a deck's sections. *Optional.* |
| `i` | whole number | Its place in the pack, from 0, in a draft's `pack`. `draftPick` takes it. *Optional.* |
| `free` | `true` | In `commanders`: it can be the commander without being in the pool. It can't go in the main deck. *Optional.* |
| `partner` | `true` | In `commanders`: it can have a second commander. *Optional.* |
| `partners` | list of text | In `commanders`: the names of the ones it can be paired with. *Optional.* |

### limitedSections

A deck's three sections, each always there, each card with its `count`.

| Field | Is | |
| --- | --- | --- |
| `Commander` | list of [limitedCard](#limitedcard) | The commander, or commanders. |
| `Main` | list of [limitedCard](#limitedcard) | The main deck. |
| `Sideboard` | list of [limitedCard](#limitedcard) | The sideboard. |

### limitedDeckLine

A card of a deck as you send it.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name. |
| `count` | whole number | How many. 1 when left out. *Optional.* |

### → limitedEvents

Admin only. Answered with `limitedEvents`.

Asks for the events there are.

```json
{ "type": "limitedEvents", "ref": 1 }
```

### → getLimited

Admin only. Answered with `limitedEvent`.

Asks for one event, to build its deck. Gets the error `limitedFailed` when there is none by that name.

| Field | Is | |
| --- | --- | --- |
| `kind` | [limitedKind](#limitedkind) | The event's `kind`. |
| `name` | text | The event's `name`. |

```json
{ "type": "getLimited", "ref": 2, "kind": "draft", "name": "Core Set 2020 (M20) 2026-11-26 21.21" }
```

### → saveLimited

Admin only. Answered with `limitedEvent`.

Saves the player's deck for an event. `limitedEvent` answers it, then `limitedEvents` follows.

The deck can hold each card as many times as the pool has it, and any number of Plains, Island, Swamp, Mountain, Forest and Wastes. The rest of the pool goes to the sideboard. Each card keeps its printing from the pool. A deck the pool can't make gets the error `limitedFailed`. The deck's size isn't checked until it is played, and `problem` says what is wrong with it.

When the event is from a draft at a table, everyone also gets `decks`.

| Field | Is | |
| --- | --- | --- |
| `kind` | [limitedKind](#limitedkind) | The event's `kind`. |
| `name` | text | The event's `name`. |
| `main` | list of [limitedDeckLine](#limiteddeckline) | The main deck. Empty when left out. *Optional.* |
| `commander` | list of [limitedDeckLine](#limiteddeckline) | The commander, or two that can be partners, for a Commander draft. *Optional.* |

```json
{ "type": "saveLimited", "ref": 3, "kind": "draft", "name": "Core Set 2020 (M20) 2026-11-26 21.21", "main": [ { "name": "Shock", "count": 2 }, { "name": "Mountain", "count": 8 } ] }
```

### → deleteLimited

Admin only. Answered with `limitedEvents`.

Deletes an event, from Forge as well. Gets the error `limitedFailed` when there is none by that name.

| Field | Is | |
| --- | --- | --- |
| `kind` | [limitedKind](#limitedkind) | The event's `kind`. |
| `name` | text | The event's `name`. |

```json
{ "type": "deleteLimited", "ref": 4, "kind": "draft", "name": "Core Set 2020 (M20) 2026-11-26 21.21" }
```

### → startLimited

Admin only. Answered with `draft`.

Makes an event. Any setup or draft that is still going stops.

Forge's questions come first, as `ask` messages. Then a `booster` or `winston` event sends its first `draft`, and `limitedEvent` and `limitedEvents` when it is done. A `sealed` event has no `draft`: it goes straight to `limitedEvent` and `limitedEvents`.

The error is `setupCancelled` when a question is answered with nothing, and `setupFailed` when Forge can't make the event. After `cancelSetup`, or when another request takes its place, no event comes and `done` answers it if nothing else has.

| Field | Is | |
| --- | --- | --- |
| `kind` | `"sealed"`, `"booster"`, `"winston"` | What to make: a Sealed pool, a booster draft or a Winston draft. The event of a `booster` has the kind `draft`. |
| `pool` | `"Full"`, `"Block"`, `"Prerelease"`, `"FantasyBlock"`, `"Custom"`, `"Chaos"`, `"Import"` | Where the cards come from. `Full`: every card. `Block`: a block or set, which is also where the Commander sets are, for a Commander draft. `Prerelease`: a prerelease, for `sealed` only. `FantasyBlock`: one of Forge's made-up blocks. `Custom`: Forge's cubes and custom drafts. `Chaos`: packs of many sets, for drafts only. `Import`: a cube from CubeCobra, whose id is asked for as text. |
| `block` | text | The name of the block, set or prerelease, so that isn't asked. Any other question still is. *Optional.* |

```json
{ "type": "startLimited", "ref": 5, "kind": "booster", "pool": "Block" }
```

```json
{ "type": "startLimited", "kind": "sealed", "pool": "Prerelease", "block": "Magic 2015 Prerelease" }
```

### → draftPick

Admin only. Answered with `done`.

Answers a `draft`. The next `draft` follows, or `limitedEvent` after the last pick. A pick that can't be used gets the same `draft` again, with `error`. Does nothing when no draft is going on.

| Field | Is | |
| --- | --- | --- |
| `i` | whole number | In a booster draft: the card to take, by its `i` in `pack`. *Optional.* |
| `take` | true or false | In a Winston draft: true takes the pile, false passes it. Passing the last pile takes the top card of the deck. *Optional.* |

```json
{ "type": "draftPick", "ref": 6, "i": 2 }
```

```json
{ "type": "draftPick", "take": true }
```

### → playLimited

Admin only. Answered with `done`.

Plays an event's deck against its AI decks: one game, or a run of several. `limitedRun` goes to everyone at the table, then `started` and the first game follow.

The error is `illegalDeck` when the deck breaks the event's rules (fewer than 40 cards), `limitedFailed` for an event or opponent that isn't there, and `setupFailed` when the game can't start.

| Field | Is | |
| --- | --- | --- |
| `kind` | [limitedKind](#limitedkind) | The event's `kind`. |
| `name` | text | The event's `name`. |
| `opponent` | whole number | Play one game against this AI deck: its place in the event's `opponents`, from 0. When left out, one is picked at random. *Optional.* |
| `rounds` | whole number | Play a run of this many games instead, against the AI decks in order, never one twice. At most as many as there are AI decks. Ignored with `opponent`. *Optional.* |
| `allowIllegal` | true or false | Play even if the deck breaks the rules. *Optional.* |

```json
{ "type": "playLimited", "ref": 7, "kind": "draft", "name": "Core Set 2020 (M20) 2026-11-26 21.21", "rounds": 3 }
```

### → limitedNext

Admin only. Answered with `done`.

Starts the next round of the run, once this one is over. `limitedRun` goes to everyone at the table, then `started` and the game follow. Gets the error `limitedFailed` when there is no next round.

```json
{ "type": "limitedNext", "ref": 8 }
```

### → limitedQuit

Admin only. Answered with `done`.

Ends the run. A game still being played goes on, and isn't counted. Starting any other game ends the run too.

```json
{ "type": "limitedQuit", "ref": 9 }
```

### → listBlocks

Admin only. Answered with `blocks`.

Asks for the Jumpstart blocks that `startSealed` can deal.

```json
{ "type": "listBlocks", "ref": 10 }
```

### → startSealed

Admin only. Answered with `done`.

Deals each player a deck from a Jumpstart block and starts a game, in place of the one being played. You are in seat 0, and Forge's AI has the other seats.

Each of your packets is asked for first, as an `ask` with `setup` true. The opponents' packets are chosen at random. Then `started` and the game follow. `cancelSetup`, or starting something else, stops it, and then no game follows. The error is `setupFailed` when a block can't be dealt.

| Field | Is | |
| --- | --- | --- |
| `block` | text | The block your packets come from: a `name` from `blocks`. |
| `opponents` | list of text | The block of each opponent. There is one opponent for each. |

```json
{ "type": "startSealed", "ref": 11, "block": "Jumpstart 2025", "opponents": [ "Jumpstart 2022" ] }
```

### ← limitedEvents

Every event, apart from a quest's tournament. Sent when asked for, and after a change.

| Field | Is | |
| --- | --- | --- |
| `events` | list of object | The events. |
| `events[].kind` | `"sealed"`, `"draft"`, `"winston"` | The kind of event. |
| `events[].name` | text | Names the event, with `kind`. |
| `events[].opponents` | whole number | How many AI decks it has. |
| `events[].deck` | whole number | How many cards are in the player's main deck. |
| `events[].pool` | whole number | How many cards the player has in all, with the basic lands added to the deck. |
| `events[].sets` | list of text | Forge's codes of the sets its cards are from, basic lands aside. |
| `events[].product` | text | What it was opened or drafted from. Left out when Forge's file doesn't say. *Optional.* |
| `events[].commander` | `true` | The deck has a commander. *Optional.* |
| `events[].problem` | text | Why the deck can't be played yet, to show. *Optional.* |

```json
{ "type": "limitedEvents", "ref": 1, "events": [ { "kind": "draft", "name": "Core Set 2020 (M20) 2026-11-26 21.21", "opponents": 7, "deck": 40, "pool": 62, "sets": [ "M20" ], "product": "Core Set 2020 (M20)" } ] }
```

### ← limitedEvent

One event, with what a deck builder needs. Sent when asked for, after the deck is saved, and when an event has just been made.

In a Commander draft the deck needs a commander, one of `commanders`.

| Field | Is | |
| --- | --- | --- |
| `kind` | [limitedKind](#limitedkind) | The kind of event. |
| `name` | text | Names the event, with `kind`. |
| `sections` | [limitedSections](#limitedsections) | The player's whole pool: the deck so far in `Main` (and `Commander`), and the rest in `Sideboard`. |
| `mainMin` | whole number | The fewest cards the main deck can have: 40, or 59 in a Commander draft. *Optional.* |
| `commanderDraft` | `true` | This is a Commander draft. *Optional.* |
| `commanders` | list of [limitedCard](#limitedcard) | In a Commander draft: the cards that can be the commander, those in the pool first, then those that are free to take. *Optional.* |
| `opponents` | list of object | The AI decks. `playLimited` takes a place in this list. |
| `opponents[].name` | text | The AI deck's name. |
| `opponents[].colors` | text | Its colors, letters of `WUBRG`. |
| `problem` | text | Why the deck can't be played yet, to show. *Optional.* |
| `new` | `true` | The event has just been made. *Optional.* |

```json
{ "type": "limitedEvent", "ref": 2, "kind": "draft", "name": "Core Set 2020 (M20) 2026-11-26 21.21", "sections": { "Commander": [], "Main": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "count": 2 } ], "Sideboard": [ { "name": "Pacifism", "set": "M20", "art": 1, "number": "32", "img": "c:Pacifism|M20|1", "type": "Enchantment - Aura", "cost": "{1}{W}", "text": "Enchant creature\nEnchanted creature can't attack or block.", "mv": 2, "colors": "W", "identity": "W", "group": "enchantment", "rarity": "Common", "count": 1 } ] }, "mainMin": 40, "opponents": [ { "name": "AI 1", "colors": "WG" } ], "problem": "should have at least 40 cards" }
```

### ← draft

A pick to make in a draft against Forge's AI. Answer it with `draftPick`. The AI players pick in between.

In a booster draft, `pack` is the pack to pick from. In a Winston draft, it is the pile to take or pass.

| Field | Is | |
| --- | --- | --- |
| `draft` | `"booster"`, `"winston"` | The kind of draft. |
| `product` | text | What is being drafted, to show. *Optional.* |
| `pack` | list of [limitedCard](#limitedcard) | The cards to choose from, or the pile. |
| `picked` | [limitedSections](#limitedsections) | What the player has so far, in `Sideboard`. |
| `round` | whole number | Booster draft: the round, from 1. *Optional.* |
| `rounds` | whole number | Booster draft: how many rounds there are. *Optional.* |
| `pick` | whole number | Booster draft: the pick in this round, from 1. *Optional.* |
| `pass` | `"left"`, `"right"` | Booster draft: the way this round's packs go around the table. *Optional.* |
| `players` | whole number | Booster draft: how many are drafting, the player included. *Optional.* |
| `log` | list of text | Booster draft: what cards that affect the draft (such as those of Conspiracy) have done so far, oldest first, in Forge's words. Left out while there is nothing. *Optional.* |
| `notes` | object of list of text | Booster draft: what the player has noted with such cards, by the card's name. The notes are kept with the deck, because some of those cards use them in games. *Optional.* |
| `pile` | whole number | Winston draft: which pile this is, from 1. *Optional.* |
| `piles` | whole number | Winston draft: how many piles there are. *Optional.* |
| `deckLeft` | whole number | Winston draft: how many cards are left in the deck. *Optional.* |
| `error` | text | Why the last `draftPick` couldn't be used, to show. *Optional.* |

```json
{ "type": "draft", "draft": "booster", "product": "Core Set 2020 (M20)", "round": 1, "rounds": 3, "pick": 2, "pass": "left", "players": 8, "pack": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "i": 0 } ], "picked": { "Commander": [], "Main": [], "Sideboard": [ { "name": "Pacifism", "set": "M20", "art": 1, "number": "32", "img": "c:Pacifism|M20|1", "type": "Enchantment - Aura", "cost": "{1}{W}", "text": "Enchant creature\nEnchanted creature can't attack or block.", "mv": 2, "colors": "W", "identity": "W", "group": "enchantment", "rarity": "Common", "count": 1 } ] } }
```

```json
{ "type": "draft", "draft": "winston", "product": "Winston", "pile": 1, "piles": 3, "deckLeft": 84, "pack": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "i": 0 } ], "picked": { "Commander": [], "Main": [], "Sideboard": [] } }
```

### ← limitedRun

Where a run of games with an event's deck stands. Everyone at the table gets it as each round starts, and again when its game ends.

| Field | Is | |
| --- | --- | --- |
| `kind` | [limitedKind](#limitedkind) | The event's kind. |
| `event` | text | The event's name. |
| `round` | whole number | The round, from 1. |
| `rounds` | whole number | How many rounds there are. |
| `wins` | whole number | Rounds won. |
| `losses` | whole number | Rounds lost. A draw counts as neither. |
| `opponent` | whole number | The AI deck this round is against: its place in the event's `opponents`, from 0. |
| `opponents` | list of whole number | The AI deck of every round, in order. |
| `played` | true or false | This round's game has ended. `limitedNext` starts the next round. |
| `over` | true or false | The last round has ended. |

```json
{ "type": "limitedRun", "ref": 7, "kind": "draft", "event": "Core Set 2020 (M20) 2026-11-26 21.21", "round": 1, "rounds": 3, "wins": 0, "losses": 1, "opponent": 0, "opponents": [ 0, 1, 2 ], "played": true, "over": false }
```

### ← blocks

The Jumpstart blocks that `startSealed` can deal.

| Field | Is | |
| --- | --- | --- |
| `forge` | list of object | The blocks, from the data Forge runs on. |
| `forge[].name` | text | The block's name, for `startSealed`. |
| `forge[].packs` | whole number | How many packets make a deck. |
| `forge[].packets` | whole number | How many different packets there are to choose from. |
| `forge[].missingPackets` | whole number | How many more packets the block names that Forge can't open. They aren't offered. *Optional.* |

```json
{ "type": "blocks", "ref": 10, "forge": [ { "name": "Jumpstart 2025", "packs": 2, "packets": 119, "missingPackets": 2 } ] }
```

## Puzzles

Forge comes with puzzles: a board that is already set up and a goal to reach, such as winning this turn, against Forge's AI. `listPuzzles` lists them and `startPuzzle` starts one.

A puzzle is a game like any other once it starts. You are in seat 0 and Forge's AI is in seat 1. There are no opening hands and no mulligans, and you take the first turn as the puzzle sets it. A `Puzzle Goal` effect in your command zone wins or loses the game when the goal is met or missed. The game's state has the puzzle's fields in `puzzle`, so you can show its goal.

A puzzle you win is saved as solved in Forge's own files, and the next `puzzles` has it as `completed`.

### puzzle

A puzzle.

| Field | Is | |
| --- | --- | --- |
| `id` | text | Names the puzzle, for `startPuzzle`. |
| `name` | text | Its name, to show. |
| `goal` | `"win"`, `"survive"`, `"destroy"`, `"play"`, `"control"`, `"winBeforeOpponentsTurn"` | What to do. `win`: win by the end of the turn limit. `survive`: still be in the game when the turn after the limit begins. `destroy`: get the named permanents off the battlefield. `play`: put the named permanent onto the battlefield. `control`: gain control of the named permanents. `winBeforeOpponentsTurn`: win before the opponent's next turn begins. |
| `goalText` | text | The goal in Forge's words, to show. |
| `turns` | whole number | The number of the turn the goal must be reached by. |
| `difficulty` | text | How hard it is, in Forge's words: `Common`, `Uncommon`, `Rare`, `Mythic` or `Special`. *Optional.* |
| `description` | text | What the puzzle says about itself, with line breaks. *Optional.* |
| `url` | text | Where the puzzle comes from. *Optional.* |
| `humanControl` | `true` | The player makes the opponent's decisions too, in place of Forge's AI. *Optional.* |
| `completed` | true or false | The player has solved it before. |
| `cards` | list of object | Up to six of its cards, to show as its picture: from your hand first, then your side of the board, then the opponent's. Tokens and basic lands are left out. *Optional.* |
| `cards[].name` | text | The card's name. |
| `cards[].set` | text | Forge's code of the set, when the puzzle asks for a printing. *Optional.* |

### → listPuzzles

Admin only. Answered with `puzzles`.

Asks for the puzzles. Gets the error `setupFailed` when Forge's puzzle files can't be read.

```json
{ "type": "listPuzzles", "ref": 1 }
```

### → startPuzzle

Admin only. Answered with `done`.

Starts a puzzle, in place of the game being played. `started` and the game follow. An unknown puzzle, or one Forge can't start, gets the error `setupFailed`.

| Field | Is | |
| --- | --- | --- |
| `puzzle` | text | The puzzle's `id`. |

```json
{ "type": "startPuzzle", "ref": 2, "puzzle": "PS_GRN3" }
```

### ← puzzles

The puzzles Forge has.

| Field | Is | |
| --- | --- | --- |
| `puzzles` | list of [puzzle](#puzzle) | Unsolved ones first, then by name. |

```json
{ "type": "puzzles", "ref": 1, "puzzles": [ { "id": "PS_GRN3", "name": "Possibility Storm - Guilds of Ravnica #03", "goal": "win", "goalText": "Win", "turns": 1, "difficulty": "Mythic", "description": "Win this turn.", "url": "https://www.possibilitystorm.com/", "completed": false, "cards": [ { "name": "Justice Strike" }, { "name": "Boros Guildgate", "set": "GRN" } ] } ] }
```

## Gauntlets

A gauntlet is the player's deck against a run of opponents played by Forge's AI, one round each, with a match in each round. Losing a round's match ends the gauntlet.

`listGauntlets` lists the player's saved gauntlets and Forge's own contests. `startGauntlet` makes a new one and starts its first round. After each game, `gauntlet` says in `outcome` what comes next: `playGauntlet` goes on, and `quitGauntlet` leaves.

The player is in seat 0 and the round's opponent in seat 1. Gauntlets are Forge's own files, so one started here shows in Forge and the other way round. Forge saves a gauntlet at the end of a round's match, not between its games. A game cut off by starting another isn't counted.

### gauntletDeckType

Where an opponent's deck comes from. `CUSTOM_DECK` and `COMMANDER_DECK` are the player's own decks, `PRECONSTRUCTED_DECK` and `PRECON_COMMANDER_DECK` Forge's precons, and `QUEST_OPPONENT_DECK` the decks of Quest's duels. Forge builds the others: `COLOR_DECK`, `STANDARD_COLOR_DECK`, `MODERN_COLOR_DECK` and `RANDOM_COMMANDER_DECK` at random, `THEME_DECK` around a theme, and the `CARDGEN` ones after the decks people play in that format.

Is `"CUSTOM_DECK"`, `"PRECONSTRUCTED_DECK"`, `"QUEST_OPPONENT_DECK"`, `"COLOR_DECK"`, `"STANDARD_COLOR_DECK"`, `"STANDARD_CARDGEN_DECK"`, `"MODERN_COLOR_DECK"`, `"PIONEER_CARDGEN_DECK"`, `"HISTORIC_CARDGEN_DECK"`, `"MODERN_CARDGEN_DECK"`, `"LEGACY_CARDGEN_DECK"`, `"VINTAGE_CARDGEN_DECK"`, `"PAUPER_CARDGEN_DECK"`, `"THEME_DECK"`, `"COMMANDER_DECK"`, `"PRECON_COMMANDER_DECK"`, `"RANDOM_COMMANDER_DECK"`.

### gauntletRound

One round of a gauntlet: an opponent.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The opponent, to show: the round's name, or its deck's where Forge left it blank. It can be empty. |
| `won` | whole number | How many games the player won, once the round has been played. *Optional.* |
| `lost` | whole number | How many games the player lost, once the round has been played. *Optional.* |

### savedGauntlet

A saved gauntlet, or one of Forge's contests.

| Field | Is | |
| --- | --- | --- |
| `name` | text | Names the gauntlet in requests. |
| `title` | text | The name to show: `name` without the `LOCKED_` that Forge puts before a contest's. |
| `kind` | `"gauntlet"`, `"commander"` | Whether it is played by Commander's rules. |
| `deck` | text | The name of the player's deck. A gauntlet can have none yet. *Optional.* |
| `completed` | whole number | How many rounds have been won. |
| `rounds` | whole number | How many rounds there are. |
| `timestamp` | text | When it was last played, as Forge writes it. For people to read. *Optional.* |
| `events` | list of [gauntletRound](#gauntletround) | The opponents, in the order they are played. |

### → listGauntlets

Admin only. Answered with `gauntlets`.

Asks for the saved gauntlets, Forge's contests and the choices for a new one. Gets the error `gauntletFailed` when Forge's files can't be read.

```json
{ "type": "listGauntlets", "ref": 1 }
```

### → startGauntlet

Admin only. Answered with `done`.

Makes a gauntlet, saves it, and starts its first round in place of the game being played. `started`, `seats`, `gauntlet` and the game follow.

The error is `illegalDeck` when a Commander gauntlet has a deck that breaks Commander's rules, and `setupFailed` for anything else.

| Field | Is | |
| --- | --- | --- |
| `kind` | `"quick"`, `"commander"`, `"custom"`, `"contest"` | `quick`: Forge picks the opponents. It is named `Quick_1`, `Quick_2` and so on, and its file is deleted when it ends. `commander`: the same by Commander's rules, named `Commander_1`. `custom`: you choose each opponent's deck, and it is named `Custom_1`. `contest`: a copy of one of Forge's contests, named after it (`DotP Preconstructed_1`). |
| `deck` | text | The id of the player's deck, from `decks`. |
| `opponents` | whole number | For `quick` and `commander`: how many opponents. 3 when left out. The gauntlet can have fewer, as Forge skips a kind of deck it finds none of. *Optional.* |
| `deckTypes` | list of [gauntletDeckType](#gauntletdecktype) | For `quick` and `commander`, which need it: the kinds of deck the opponents can have, from `deckTypes` in `gauntlets`. Forge picks one of them at random for each opponent. *Optional.* |
| `commander` | true or false | For `custom`: play it by Commander's rules. *Optional.* |
| `decks` | list of text | For `custom`, which needs it: the ids of the opponents' decks, from `decks`, in the order they are played. *Optional.* |
| `contest` | text | For `contest`, which needs it: the contest's `name` or `title`. *Optional.* |
| `gamesPerMatch` | `1`, `3`, `5` | Each round is the best of this many games. When left out, Forge's preference (`gamesPerMatch` in `gauntlets`). *Optional.* |

```json
{ "type": "startGauntlet", "ref": 2, "kind": "quick", "deck": "mine:constructed/Infect", "opponents": 3, "deckTypes": [ "PRECONSTRUCTED_DECK" ], "gamesPerMatch": 3 }
```

```json
{ "type": "startGauntlet", "kind": "custom", "deck": "mine:constructed/Swarm", "decks": [ "mine:constructed/Infect", "precon:Air Forces", "precon:Abzan Siege" ] }
```

```json
{ "type": "startGauntlet", "kind": "contest", "deck": "mine:constructed/Swarm", "contest": "LOCKED_DotP Preconstructed" }
```

### → playGauntlet

Admin only. Answered with `done`.

Goes on with a gauntlet. When a round's match isn't over, this starts its next game. Otherwise it starts the round after the last one won. `started`, `seats`, `gauntlet` and the game follow. Gets the error `setupFailed` when it can't start, which includes a deck that breaks Commander's rules.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The gauntlet's `name`. |
| `deck` | text | The id of the player's deck, for a gauntlet that has none. The gauntlet keeps it. Ignored when it has one. *Optional.* |
| `gamesPerMatch` | `1`, `3`, `5` | Each round from now on is the best of this many games. When left out, Forge's preference (`gamesPerMatch` in `gauntlets`). Ignored in the middle of a match. *Optional.* |

```json
{ "type": "playGauntlet", "ref": 3, "name": "Quick_1" }
```

### → quitGauntlet

Admin only. Answered with `done`.

Leaves the gauntlet being played, after one of its games. In the middle of a round's match (`outcome` was `nextGame`), the gauntlet goes back to its first round. Otherwise it stays as it was saved.

```json
{ "type": "quitGauntlet", "ref": 4 }
```

### → renameGauntlet

Admin only. Answered with `gauntlets`.

Renames a saved gauntlet, also while it is being played. A quick gauntlet with a new name is no longer deleted when it ends.

Gets the error `gauntletFailed` for a name that is empty, that starts with `LOCKED_`, or that a saved gauntlet already has. Upper and lower case count as the same, so a gauntlet's name can't be changed in case alone. Its own name, unchanged, is fine and does nothing.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The gauntlet's `name`. |
| `to` | text | The new name. Letters, digits, spaces, `-` and `_` are kept, and anything else is left out. |

```json
{ "type": "renameGauntlet", "ref": 5, "name": "Quick_1", "to": "Burn tour" }
```

### → deleteGauntlet

Admin only. Answered with `gauntlets`.

Deletes a saved gauntlet. Gets the error `gauntletFailed` when there is none with that name.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The gauntlet's `name`. |

```json
{ "type": "deleteGauntlet", "ref": 6, "name": "Quick_1" }
```

### ← gauntlets

The gauntlets there are, and what a new one can be.

| Field | Is | |
| --- | --- | --- |
| `saved` | list of [savedGauntlet](#savedgauntlet) | The player's gauntlets, by name. |
| `contests` | list of [savedGauntlet](#savedgauntlet) | Forge's contests, by name. `startGauntlet` plays a copy of one. |
| `deckTypes` | object | The kinds of deck the opponents of a new gauntlet can have. The `CARDGEN` ones are there only when Forge has loaded its data for them. |
| `deckTypes.gauntlet` | list of [gauntletDeckType](#gauntletdecktype) | For `quick`. |
| `deckTypes.commander` | list of [gauntletDeckType](#gauntletdecktype) | For `commander`. |
| `gamesPerMatch` | whole number | Forge's preference for the number of games in a round. |
| `minOpponents` | whole number | The fewest opponents a new gauntlet can have. |
| `maxOpponents` | whole number | The most opponents a new gauntlet can have. |

```json
{ "type": "gauntlets", "ref": 1, "saved": [ { "name": "Quick_1", "title": "Quick_1", "kind": "gauntlet", "deck": "Infect", "completed": 1, "rounds": 3, "timestamp": "11-26-26, 21:38", "events": [ { "name": "Abzan Siege", "won": 2, "lost": 1 }, { "name": "Spellweaver" }, { "name": "Air Forces" } ] } ], "contests": [ { "name": "LOCKED_DotP Preconstructed", "title": "DotP Preconstructed", "kind": "gauntlet", "completed": 0, "rounds": 2, "events": [ { "name": "Teeth of the Predator" }, { "name": "Hands of Flame" } ] } ], "deckTypes": { "gauntlet": [ "CUSTOM_DECK", "PRECONSTRUCTED_DECK" ], "commander": [ "COMMANDER_DECK", "PRECON_COMMANDER_DECK", "RANDOM_COMMANDER_DECK" ] }, "gamesPerMatch": 3, "minOpponents": 3, "maxOpponents": 50 }
```

### ← gauntlet

Where the gauntlet being played stands. Seat 0 gets it as each game starts, and again when the game ends, then with `outcome`.

At `complete` and `failed` the gauntlet is over. A quick gauntlet's file is deleted then, and any other goes back to its first round. This message shows it as it was before that.

| Field | Is | |
| --- | --- | --- |
| `game` | text | The game's id. |
| `name` | text | Names the gauntlet in requests. |
| `title` | text | The name to show: `name` without the `LOCKED_` that Forge puts before a contest's. |
| `kind` | `"gauntlet"`, `"commander"` | Whether it is played by Commander's rules. |
| `deck` | text | The name of the player's deck. A gauntlet can have none yet. *Optional.* |
| `completed` | whole number | How many rounds have been won. |
| `rounds` | whole number | How many rounds there are. |
| `timestamp` | text | When it was last played, as Forge writes it. For people to read. *Optional.* |
| `events` | list of [gauntletRound](#gauntletround) | The opponents, in the order they are played. |
| `round` | whole number | The round this game is in, from 0: its place in `events`. |
| `gamesPerMatch` | whole number | Each round is the best of this many games. |
| `games` | object | The player's games in this round so far. |
| `games.won` | whole number | Games won. |
| `games.lost` | whole number | Games lost. |
| `outcome` | `"nextGame"`, `"nextRound"`, `"complete"`, `"failed"` | What comes next, once the game is over. `nextGame`: the round's match isn't over, and `playGauntlet` starts its next game. `nextRound`: the round is won, and `playGauntlet` starts the next one. `complete`: the last round is won. `failed`: the round's match is lost. *Optional.* |

```json
{ "type": "gauntlet", "game": "20261125-143012-6", "name": "Quick_1", "title": "Quick_1", "kind": "gauntlet", "deck": "Infect", "completed": 1, "rounds": 3, "timestamp": "11-26-26, 21:38", "events": [ { "name": "Abzan Siege", "won": 2, "lost": 1 }, { "name": "Spellweaver" }, { "name": "Air Forces" } ], "round": 0, "gamesPerMatch": 3, "games": { "won": 2, "lost": 1 }, "outcome": "nextRound" }
```

## Quest

Forge's Quest mode: the player starts with a small collection, wins credits and cards from Forge's AI, and builds better decks from them.

`quests` lists the saved quests, and one of them is open. `questNew` and `questLoad` open one. When none is, Forge's last one is opened by itself. `quest` is the hub: the player's figures, decks, and the duels and challenges to play. The shop, the bazaar, the decks and the tournaments each have a message of their own, and a change to one sends `quest` again where the hub changes too. Quests are Forge's own files, so one started here shows in Forge and the other way round.

`questPlay` starts a match against Forge's AI. After each game, `questResult` says how it went and what was won. While the match isn't over, `questContinue` plays its next game and `questQuit` gives it up.

Forge asks some things itself: which set to unlock, which booster to open, whether to leave a tournament. Those come as `ask` messages with `setup` true, answered with `answer`, before the answer to your request. Cards won or bought outside a game are shown with `questCards`, which can also come before it.

A request that can't be done gets an error: `noQuest` (no quest is open), `questName` (a new quest's name is taken, or has nothing in it that can be used), `questNoDeck` (no deck is chosen), `questCredits` (not enough credits), `questNoMatch` (no match is left in the tournament), `illegalDeck` (the deck breaks the quest's rules) or `questFailed` (anything else). A server that runs inside Forge's Adventure answers every request here with `setupFailed`.

### questCard

A card, as one printing.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name, which decks use. |
| `set` | text | Forge's code of the set this printing is from. |
| `art` | whole number | Which of the set's pictures of the card this is, from 1. |
| `flavorName` | text | The name printed on this printing, when it has one of its own (the Godzilla cards). *Optional.* |
| `number` | text | The collector number, when Forge has one. *Optional.* |
| `img` | text | The key of the picture, for `GET /img?key=`. |
| `cost` | text | The mana cost (`{2}{W}{U}`). Empty for a card with none. |
| `text` | text | The rules text, when the card has any. *Optional.* |
| `pt` | text | A creature's power and toughness (`2/2`) or a planeswalker's starting loyalty (`4`). *Optional.* |
| `mv` | whole number | The mana value. |
| `colors` | text | Its colors, letters of `WUBRG`. Empty for a colorless card. |
| `identity` | text | Its color identity, letters of `WUBRG`. |
| `group` | `"land"`, `"creature"`, `"planeswalker"`, `"battle"`, `"instant"`, `"sorcery"`, `"artifact"`, `"enchantment"`, `"other"` | The group a deck list shows it in. A land that is also a creature is a `creature`. |
| `rarity` | `"Common"`, `"Uncommon"`, `"Rare"`, `"MythicRare"`, `"Special"`, `"BasicLand"`, `"Token"`, `"Unknown"` | The printing's rarity. |
| `count` | whole number | How many of it. |

### questSections

A deck's three sections, each always there, each card with its `count`.

| Field | Is | |
| --- | --- | --- |
| `Commander` | list of [questCard](#questcard) | The commander, or commanders. |
| `Main` | list of [questCard](#questcard) | The main deck. |
| `Sideboard` | list of [questCard](#questcard) | The sideboard. |

### questDeckLine

A card of a deck as you send it.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name. |
| `count` | whole number | How many. 1 when left out. *Optional.* |

### questPlaces

How many tournaments the player finished first, second, third and fourth, in that order.

Is list of whole number.

### questItem

Something in the shop, or a card the player owns. A card also has the fields every card has, from `art` to `rarity`.

| Field | Is | |
| --- | --- | --- |
| `key` | text | Names the item, for `questBuy` and `questSell`. |
| `kind` | `"card"`, `"booster"`, `"tournament"`, `"fatpack"`, `"box"`, `"precon"`, `"item"` | What it is: a card, a booster, a tournament pack, a fat pack, a box of boosters, or a deck. `item` is anything else. |
| `name` | text | Its name. |
| `set` | text | Forge's code of its set. A deck has none. *Optional.* |
| `art` | whole number | Which of the set's pictures of the card this is, from 1. *Optional.* |
| `flavorName` | text | The name printed on this printing, when it has one of its own (the Godzilla cards). *Optional.* |
| `number` | text | The collector number, when Forge has one. *Optional.* |
| `img` | text | The key of the picture, for `GET /img?key=`. *Optional.* |
| `cost` | text | The mana cost (`{2}{W}{U}`). Empty for a card with none. *Optional.* |
| `text` | text | The rules text, when the card has any. *Optional.* |
| `pt` | text | A creature's power and toughness (`2/2`) or a planeswalker's starting loyalty (`4`). *Optional.* |
| `mv` | whole number | The mana value. *Optional.* |
| `colors` | text | Its colors, letters of `WUBRG`. Empty for a colorless card. *Optional.* |
| `identity` | text | Its color identity, letters of `WUBRG`. *Optional.* |
| `group` | `"land"`, `"creature"`, `"planeswalker"`, `"battle"`, `"instant"`, `"sorcery"`, `"artifact"`, `"enchantment"`, `"other"` | The group a deck list shows it in. A land that is also a creature is a `creature`. *Optional.* |
| `rarity` | `"Common"`, `"Uncommon"`, `"Rare"`, `"MythicRare"`, `"Special"`, `"BasicLand"`, `"Token"`, `"Unknown"` | The printing's rarity. *Optional.* |
| `count` | whole number | How many the shop has, or the player owns. |
| `price` | whole number | What one costs in the shop, or what the shop pays for one the player owns, in credits. |
| `description` | text or null | What is in a sealed product, or what Forge says of a deck. Null for a deck Forge says nothing of. *Optional.* |
| `image` | text | A booster's picture: a path on this server. Left out when Forge has none. *Optional.* |
| `foil` | `true` | The card is a foil. *Optional.* |
| `decks` | whole number | An owned card: how many of the quest's decks use it. Left out when none does. *Optional.* |
| `new` | `true` | An owned card: the player got it since the last match began. *Optional.* |

### questItemCount

An item to buy or sell.

| Field | Is | |
| --- | --- | --- |
| `key` | text | The item's `key` in `questShop`. |
| `count` | whole number | How many. 1 when left out. *Optional.* |

### questDuel

A duel the quest offers.

| Field | Is | |
| --- | --- | --- |
| `i` | whole number | Its place in the list, for `questPlay`. |
| `title` | text | Its name, to show. |
| `opponent` | text | The opponent's name, when it isn't the title. *Optional.* |
| `difficulty` | `"easy"`, `"medium"`, `"hard"`, `"expert"`, `"wild"` | How hard the opponent is. *Optional.* |
| `description` | text | What Forge says about it. *Optional.* |
| `opponentDeck` | text | The name of the opponent's deck. *Optional.* |
| `rewards` | list of text | The names of the cards it gives. *Optional.* |
| `random` | `true` | The opponent is a surprise. *Optional.* |

### questChallenge

A challenge the quest offers.

| Field | Is | |
| --- | --- | --- |
| `id` | text | Names the challenge, for `questPlay`. |
| `title` | text | Its name, to show. |
| `opponent` | text | The opponent's name, when it isn't the title. *Optional.* |
| `difficulty` | `"easy"`, `"medium"`, `"hard"`, `"expert"`, `"wild"` | How hard the opponent is. *Optional.* |
| `description` | text | What Forge says about it. *Optional.* |
| `opponentDeck` | text | The name of the opponent's deck. *Optional.* |
| `rewards` | list of text | The names of the cards it gives. *Optional.* |
| `credits` | whole number | The credits it gives. |
| `aiLife` | whole number | The opponent's starting life. |
| `humanLife` | whole number | The player's starting life, when the challenge sets it. *Optional.* |
| `ownDeck` | text | The name of the deck the player has to use, when the challenge gives one. *Optional.* |
| `repeatable` | `true` | It can be won more than once. *Optional.* |
| `persistent` | `true` | It stays on offer after it is lost. *Optional.* |

### questDeckInfo

One of the quest's decks.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. |
| `cards` | whole number | How many cards are in the main deck. |
| `commander` | text | The name of its commander, when it has one. *Optional.* |
| `problem` | text | Why the deck can't be played, to show. *Optional.* |

### questStall

A stall in the bazaar.

| Field | Is | |
| --- | --- | --- |
| `name` | text | Names the stall, for `questBazaarBuy`. |
| `title` | text | Its name, to show. |
| `fluff` | text | What Forge says about it. |
| `items` | list of object | What it sells now. |
| `items[].i` | whole number | Its place in the stall, for `questBazaarBuy`. |
| `items[].name` | text | Its name. |
| `items[].description` | text | What it does. |
| `items[].price` | whole number | What it costs, in credits. |

### → quests

Admin only. Answered with `quests`.

Asks for the saved quests.

```json
{ "type": "quests", "ref": 1 }
```

### → questOptions

Admin only. Answered with `questOptions`.

Asks what a new quest can be made with.

```json
{ "type": "questOptions", "ref": 2 }
```

### → questNew

Admin only. Answered with `quest`.

Makes a new quest and opens it. `quest` answers it, then `quests` follows. Gets the error `questName` when the name is taken, and `questFailed` when a choice can't be used.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The quest's name. Letters, digits, spaces, `-` and `_` are kept, and anything else is left out. |
| `difficulty` | whole number | 0 easy (when left out), 1 medium, 2 hard, 3 expert. *Optional.* |
| `mode` | `"classic"`, `"fantasy"` | `fantasy` adds challenges, pets, the bazaar and a life total that grows. `classic` when left out. *Optional.* |
| `commander` | true or false | Play by Commander's rules. False when left out. *Optional.* |
| `world` | text | The world to start in: a `name` from `worlds` in `questOptions`. Its `defaultWorld` when left out. *Optional.* |
| `pool` | `"Complete"`, `"Sanctioned"`, `"Casual"`, `"Precon"`, `"DraftDeck"`, `"SealedDeck"`, `"Cube"` | Where the starting cards come from. `Complete` (when left out): every card. `Sanctioned`: a format, in `format`. `Casual`: sets, in `sets`. `Precon`: a starter deck, in `precon`. `DraftDeck`, `SealedDeck` and `Cube`: one of the player's events or one of Forge's cubes, in `deck`. Ignored in a world that has a format of its own. *Optional.* |
| `format` | text | For `Sanctioned`, which needs it: one of `formats` in `questOptions`. *Optional.* |
| `sets` | list of text | For `Casual`: Forge's set codes. Every set when left out or empty. *Optional.* |
| `precon` | text | For `Precon`, which needs it: one of `precons` in `questOptions`. *Optional.* |
| `deck` | text | For `DraftDeck`, `SealedDeck` and `Cube`, which need it: a name from `decks` in `questOptions`. *Optional.* |
| `distribution` | `"balanced"`, `"random"`, `"surprise"`, `"boosters"` | How the starting cards are dealt. `balanced` (when left out): evenly over `colors`. `random`: any colors. `surprise`: evenly over colors Forge picks. `boosters`: from boosters. *Optional.* |
| `colors` | list of `"W"`, `"U"`, `"B"`, `"R"`, `"G"`, `"C"` | For `balanced`: the colors to favor. `C` is colorless. *Optional.* |
| `boosters` | whole number | For `boosters`: how many. 10 when left out. *Optional.* |
| `artifacts` | true or false | Include artifacts. True when left out. *Optional.* |
| `completeSet` | true or false | Start with every card of the pool. False when left out. *Optional.* |
| `duplicates` | true or false | Allow more than one of a card. False when left out. *Optional.* |
| `prizes` | `"Complete"`, `"Sanctioned"`, `"Casual"` | Where the cards to win come from: every card, a format in `prizeFormat`, or sets in `prizeSets`. When left out, the same as the starting cards. *Optional.* |
| `prizeFormat` | text | For prizes that are `Sanctioned`, which need it: one of `formats` in `questOptions`. *Optional.* |
| `prizeSets` | list of text | For prizes that are `Casual`: Forge's set codes. Every set when left out or empty. *Optional.* |
| `unlocks` | true or false | Let the player unlock more sets. True when left out. *Optional.* |

```json
{ "type": "questNew", "ref": 3, "name": "My quest", "difficulty": 0, "mode": "fantasy", "pool": "Sanctioned", "format": "Modern", "distribution": "balanced", "colors": [ "R", "G" ], "prizes": "Casual", "prizeSets": [ "M20" ] }
```

### → questLoad

Admin only. Answered with `quest`.

Opens a quest. Forge opens it next time too.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The quest's name. |

```json
{ "type": "questLoad", "ref": 4, "name": "My quest" }
```

### → questDelete

Admin only. Answered with `quests`.

Deletes a quest and Forge's backup of it. `quests` answers it, then `quest` follows.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The quest's name. |

```json
{ "type": "questDelete", "ref": 5, "name": "My quest" }
```

### ← quests

The saved quests.

| Field | Is | |
| --- | --- | --- |
| `current` | text | The name of the open quest. *Optional.* |
| `quests` | list of object | The quests, by name. |
| `quests[].name` | text | The quest's name. |
| `quests[].mode` | `"classic"`, `"fantasy"` | The kind of quest. *Optional.* |
| `quests[].commander` | true or false | It is played by Commander's rules. *Optional.* |
| `quests[].difficulty` | whole number | 0 easy, 1 medium, 2 hard, 3 expert. *Optional.* |
| `quests[].wins` | whole number | Matches won. *Optional.* |
| `quests[].losses` | whole number | Matches lost. *Optional.* |
| `quests[].credits` | whole number | The player's credits. *Optional.* |
| `quests[].rank` | text | The player's rank, in Forge's words. *Optional.* |
| `quests[].problem` | text | Forge can't read this quest. The other fields can be missing then. *Optional.* |

```json
{ "type": "quests", "ref": 1, "current": "My quest", "quests": [ { "name": "My quest", "mode": "fantasy", "commander": false, "difficulty": 0, "wins": 3, "losses": 1, "credits": 410, "rank": "Level 1 - Mana Mage" } ] }
```

### ← questOptions

What a new quest can be made with. `questNew` takes the names.

| Field | Is | |
| --- | --- | --- |
| `worlds` | list of object | The worlds a quest can start in. |
| `worlds[].name` | text | The world's name. |
| `worlds[].format` | `true` | The world has a format of its own, which sets the starting cards. *Optional.* |
| `defaultWorld` | text | The world a quest starts in when none is named. |
| `formats` | list of text | The formats a `Sanctioned` pool can have. |
| `precons` | list of text | The starter decks a `Precon` pool can have. |
| `decks` | object | The decks a pool of each of these kinds can be taken from. |
| `decks.DraftDeck` | list of text | The player's booster drafts. |
| `decks.SealedDeck` | list of text | The player's Sealed pools. |
| `decks.Cube` | list of text | Forge's cubes. |

```json
{ "type": "questOptions", "ref": 2, "worlds": [ { "name": "Main world" }, { "name": "Random Standard", "format": true } ], "defaultWorld": "Main world", "formats": [ "Standard", "Modern" ], "precons": [ "Abzan Siege" ], "decks": { "DraftDeck": [ "Core Set 2020 (M20) 2026-11-26 21.21" ], "SealedDeck": [], "Cube": [ "Vintage Cube" ] } }
```

### → quest

Admin only. Answered with `quest`.

Asks for the open quest.

```json
{ "type": "quest", "ref": 6 }
```

### → questLoadout

Admin only. Answered with `quest`.

Changes what the player takes into each match, in a Fantasy quest. A field left out stays as it is. Gets the error `questFailed` for something the player doesn't own.

| Field | Is | |
| --- | --- | --- |
| `plant` | true or false | Start with the plant on the battlefield. *Optional.* |
| `pet` | text or null | The pet to start with, one of `pets` in the quest's `loadout`. Null for none. *Optional.* |
| `matchLength` | `1`, `3`, `5` | Play the best of this many games, one of `matchLengths` in the quest's `loadout`. *Optional.* |

```json
{ "type": "questLoadout", "ref": 7, "plant": true, "pet": "Wolf", "matchLength": 1 }
```

### → questZeppelin

Admin only. Answered with `quest`.

Flies the zeppelin, which brings new challenges. It can fly once between matches. Gets the error `questFailed` when it can't.

```json
{ "type": "questZeppelin", "ref": 8 }
```

### → questUnlock

Admin only. Answered with `quest`.

Unlocks a set for credits. Forge asks which one first.

```json
{ "type": "questUnlock", "ref": 9 }
```

### → questTravel

Admin only. Answered with `quest`.

Travels to another world. Forge asks which one first.

```json
{ "type": "questTravel", "ref": 10 }
```

### ← quest

The hub of the open quest. When none is open, only `active` is there, and it is false.

Forge offers new duels each time this is sent, so play one by its place in the last list you got.

| Field | Is | |
| --- | --- | --- |
| `active` | true or false | A quest is open. The other fields are there only then. |
| `name` | text | The quest's name. *Optional.* |
| `rank` | text | The player's rank, in Forge's words. *Optional.* |
| `level` | whole number | The player's level. *Optional.* |
| `mode` | `"classic"`, `"fantasy"` | The kind of quest. *Optional.* |
| `commander` | true or false | It is played by Commander's rules. *Optional.* |
| `difficulty` | whole number | 0 easy, 1 medium, 2 hard, 3 expert. *Optional.* |
| `credits` | whole number | The player's credits. *Optional.* |
| `life` | whole number | The life the player starts each match with. *Optional.* |
| `wins` | whole number | Matches won. *Optional.* |
| `losses` | whole number | Matches lost. *Optional.* |
| `streak` | whole number | Matches won in a row, now. *Optional.* |
| `bestStreak` | whole number | The most matches won in a row. *Optional.* |
| `world` | text | The world the player is in. *Optional.* |
| `format` | text | The format of the quest's cards, when it has one. *Optional.* |
| `challengeIn` | whole number | How many more wins bring the next challenge. 0 when one is ready. *Optional.* |
| `unlockTokens` | whole number | How many sets the player can unlock. *Optional.* |
| `canUnlock` | true or false | `questUnlock` can be used now. *Optional.* |
| `draftTokens` | whole number | How many draft tokens the player has, for `questSpendToken`. *Optional.* |
| `places` | [questPlaces](#questplaces) | How many tournaments the player finished first, second, third and fourth. *Optional.* |
| `deck` | text | The name of the deck the player plays with. Left out when none is chosen. *Optional.* |
| `decks` | list of [questDeckInfo](#questdeckinfo) | The quest's decks. *Optional.* |
| `matchLength` | whole number | Each match is the best of this many games. *Optional.* |
| `loadout` | object | A Fantasy quest's plant, pet, match length and zeppelin. `questLoadout` changes them. *Optional.* |
| `loadout.plantOwned` | true or false | The player has a plant. |
| `loadout.plant` | true or false | The plant starts each match on the battlefield. |
| `loadout.pets` | list of text | The pets the player has. |
| `loadout.pet` | text | The pet that starts each match on the battlefield. *Optional.* |
| `loadout.matchLengths` | list of whole number | The match lengths the player can choose. 1 and 5 need a charm from the bazaar. |
| `loadout.zeppelin` | whole number | 0: the player has no zeppelin. 1: it can fly. 2: it has flown, and can again after the next match. |
| `duels` | list of [questDuel](#questduel) | The duels on offer. *Optional.* |
| `challenges` | list of [questChallenge](#questchallenge) | The challenges on offer. Only a Fantasy quest has any. *Optional.* |

```json
{ "type": "quest", "ref": 6, "active": true, "name": "My quest", "rank": "Level 0 - Confused Wizard", "level": 0, "mode": "fantasy", "commander": false, "difficulty": 0, "credits": 235, "life": 15, "wins": 0, "losses": 1, "streak": 0, "bestStreak": 0, "world": "Main world", "challengeIn": 20, "unlockTokens": 0, "canUnlock": false, "draftTokens": 0, "places": [ 0, 0, 0, 0 ], "deck": "Blue", "decks": [ { "name": "Blue", "cards": 41 } ], "loadout": { "plantOwned": true, "plant": true, "pets": [ "Wolf" ], "pet": "Wolf", "matchLengths": [ 1, 3 ], "zeppelin": 1 }, "matchLength": 3, "duels": [ { "i": 0, "title": "Cow", "difficulty": "easy", "description": "Red and green creatures", "opponentDeck": "Cow 1" } ], "challenges": [ { "id": "8", "title": "A Wolf in Sheep's Clothing", "difficulty": "medium", "description": "The local sheep farm is under attack by a pack of wolves.", "opponentDeck": "quest8", "credits": 200, "aiLife": 25 } ] }
```

```json
{ "type": "quest", "active": false }
```

### → questDeck

Admin only. Answered with `questDeck`.

Asks for one of the quest's decks, with the player's cards to build it from.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. Leave it out for a new deck. *Optional.* |

```json
{ "type": "questDeck", "ref": 11, "name": "Blue" }
```

### → questSaveDeck

Admin only. Answered with `questDeck`.

Saves a deck, and makes it the one the player plays with. `questDeck` answers it, then `quest` follows.

A deck can hold each card as many times as the player owns it, over all its sections, and any number of Plains, Island, Swamp, Mountain, Forest and Wastes. Each card keeps a printing the player owns. Anything else gets the error `questFailed`. The quest's deck rules aren't checked here: `problem` says what is wrong.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. It can't have any of `\ / : * ? " < > \|`. A deck that already has it is replaced. |
| `oldName` | text | The name the deck had. When it isn't `name`, the deck is renamed. *Optional.* |
| `main` | list of [questDeckLine](#questdeckline) | The main deck. Empty when left out. *Optional.* |
| `sideboard` | list of [questDeckLine](#questdeckline) | The sideboard. *Optional.* |
| `commander` | list of [questDeckLine](#questdeckline) | The commander, or two that are partners. *Optional.* |

```json
{ "type": "questSaveDeck", "ref": 12, "name": "Blue", "oldName": "Blue", "main": [ { "name": "Shock", "count": 2 }, { "name": "Island", "count": 20 } ], "sideboard": [], "commander": [] }
```

### → questDeleteDeck

Admin only. Answered with `quest`.

Deletes one of the quest's decks. The cards stay in the collection.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. |

```json
{ "type": "questDeleteDeck", "ref": 13, "name": "Blue" }
```

### → questSelectDeck

Admin only. Answered with `quest`.

Chooses the deck that duels and challenges are played with.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. |

```json
{ "type": "questSelectDeck", "ref": 14, "name": "Blue" }
```

### ← questDeck

One of the quest's decks, or an empty one, and everything the player can put in it.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The deck's name. A new deck has none. *Optional.* |
| `sections` | [questSections](#questsections) | The deck's cards. |
| `problem` | text | Why the deck can't be played, to show. *Optional.* |
| `commander` | true or false | The quest is played by Commander's rules, so the deck needs a commander. |
| `pool` | list of [questCard](#questcard) | Every card the player owns, those in the deck included: an entry for each printing, with how many. |

```json
{ "type": "questDeck", "ref": 11, "name": "Blue", "sections": { "Commander": [], "Main": [ { "name": "Island", "set": "M20", "art": 1, "number": "265", "img": "c:Island|M20|1", "type": "Basic Land - Island", "cost": "", "text": "({T}: Add {U}.)", "mv": 0, "colors": "", "identity": "U", "group": "land", "rarity": "BasicLand", "count": 20 } ], "Sideboard": [] }, "problem": "should have at least 40 cards", "commander": false, "pool": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "count": 2 } ] }
```

### → questShop

Admin only. Answered with `questShop`.

Asks for the shop.

```json
{ "type": "questShop", "ref": 15 }
```

### → questBuy

Admin only. Answered with `questShop`.

Buys from the shop. `questShop` answers it, then `quest` follows. A sealed product is opened at once, and its cards come first, as `questCards`. A deck's cards join the collection and the deck joins the quest's decks.

Forge asks before it sells a deck with cards it doesn't show. Gets the error `questCredits` when the player can't pay, and `questFailed` when something isn't there any more. Nothing is bought then.

| Field | Is | |
| --- | --- | --- |
| `items` | list of [questItemCount](#questitemcount) | What to buy, from `shop`. |

```json
{ "type": "questBuy", "ref": 16, "items": [ { "key": "card|Shock|M20|1", "count": 1 } ] }
```

### → questSell

Admin only. Answered with `questShop`.

Sells cards to the shop. `questShop` answers it, then `quest` follows. Gets the error `questFailed` for more than the player owns.

| Field | Is | |
| --- | --- | --- |
| `items` | list of [questItemCount](#questitemcount) | What to sell, from `owned`. |

```json
{ "type": "questSell", "ref": 17, "items": [ { "key": "card|Island|M20|1", "count": 4 } ] }
```

### → questSellExtras

Admin only. Answered with `questShop`.

Sells every card beyond what a deck can use: more than four of most cards, or more than one in a Commander quest.

```json
{ "type": "questSellExtras", "ref": 18 }
```

### → questBazaar

Admin only. Answered with `questBazaar`.

Asks for the bazaar. Gets the error `questFailed` in a quest that isn't Fantasy, which has none.

```json
{ "type": "questBazaar", "ref": 19 }
```

### → questBazaarBuy

Admin only. Answered with `questBazaar`.

Buys from the bazaar. `questBazaar` answers it, then `quest` follows. Gets the error `questCredits` when the player can't pay.

| Field | Is | |
| --- | --- | --- |
| `stall` | text | The stall's `name`. |
| `i` | whole number | The item's `i`. |
| `name` | text | The item's `name`. With it, the purchase is refused when the stall has changed and something else is in that place. *Optional.* |

```json
{ "type": "questBazaarBuy", "ref": 20, "stall": "Nursery", "i": 0, "name": "Plant" }
```

### ← questShop

The shop: what it sells, and what it pays for the player's cards. The list to sell from is the player's whole collection.

| Field | Is | |
| --- | --- | --- |
| `credits` | whole number | The player's credits. |
| `sellPercent` | whole number | The share of a card's value the shop pays, in percent. |
| `sellLimit` | whole number | The most the shop pays for one card. 2147483647 when there is no limit. |
| `shop` | list of [questItem](#questitem) | What the shop sells. |
| `owned` | list of [questItem](#questitem) | The player's cards. |

```json
{ "type": "questShop", "ref": 15, "credits": 235, "sellPercent": 20, "sellLimit": 1000, "shop": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "key": "card|Shock|M20|1", "kind": "card", "count": 1, "price": 6 }, { "key": "booster|Core Set 2020 Booster Pack|M20", "kind": "booster", "name": "Core Set 2020 Booster Pack", "set": "M20", "description": "10 commons, 3 uncommons, 1 rare or mythic, 1 land", "count": 1, "price": 395 } ], "owned": [ { "name": "Island", "set": "M20", "art": 1, "number": "265", "img": "c:Island|M20|1", "type": "Basic Land - Island", "cost": "", "text": "({T}: Add {U}.)", "mv": 0, "colors": "", "identity": "U", "group": "land", "rarity": "BasicLand", "key": "card|Island|M20|1", "kind": "card", "count": 12, "price": 1, "decks": 1, "new": true } ] }
```

### ← questCards

Cards to show the player outside a game: what was in a booster they bought, or a tournament's prizes. Nothing has to be answered.

| Field | Is | |
| --- | --- | --- |
| `title` | text | A title, to show. *Optional.* |
| `message` | text | A sentence, to show. *Optional.* |
| `cards` | list of [questCard](#questcard) | The cards. |

```json
{ "type": "questCards", "title": "Core Set 2020 Booster Pack", "message": "You have found the following cards inside:", "cards": [ { "name": "Shock", "set": "M20", "art": 1, "number": "160", "img": "c:Shock|M20|1", "type": "Instant", "cost": "{R}", "text": "Shock deals 2 damage to any target.", "mv": 1, "colors": "R", "identity": "R", "group": "instant", "rarity": "Common", "count": 1 } ] }
```

### ← questBazaar

The bazaar of a Fantasy quest.

| Field | Is | |
| --- | --- | --- |
| `credits` | whole number | The player's credits. |
| `life` | whole number | The life the player starts each match with. |
| `stalls` | list of [questStall](#queststall) | The stalls. |

```json
{ "type": "questBazaar", "ref": 19, "credits": 235, "life": 15, "stalls": [ { "name": "Nursery", "title": "Force of Nature Nursery", "fluff": "Plants for every garden.", "items": [ { "i": 0, "name": "Plant", "description": "A wall that starts each match with you.", "price": 100 } ] } ] }
```

### → questPlay

Admin only. Answered with `done`.

Starts a duel or a challenge, in place of the game being played. `started` and the game follow, and `questResult` after each game.

The player is in seat 0 with the chosen deck, or the challenge's own, and Forge's AI is in seat 1. The quest sets the life totals, the cards that start on the battlefield, the length of the match and whether it is played for ante.

Gets the error `questNoDeck` when no deck is chosen, `illegalDeck` when it breaks the quest's rules, and `questFailed` when the match isn't on offer any more. The rules are only checked while Forge's preference to enforce deck legality is on.

| Field | Is | |
| --- | --- | --- |
| `kind` | `"duel"`, `"challenge"` | Which list it is from. |
| `i` | whole number | A duel, which needs it: its `i` in the last `quest`. *Optional.* |
| `title` | text | A duel's `title`. With it, the duel is refused when the list has changed and another is in that place. *Optional.* |
| `id` | text | A challenge, which needs it: its `id`. *Optional.* |
| `allowIllegal` | true or false | Play even if the deck breaks the rules. *Optional.* |

```json
{ "type": "questPlay", "ref": 21, "kind": "duel", "i": 0, "title": "Cow" }
```

```json
{ "type": "questPlay", "kind": "challenge", "id": "8" }
```

### → questContinue

Admin only. Answered with `done`.

Plays the next game of the match, after a `questResult` with `canContinue`. `started`, `seats` and the game follow. Gets the error `questFailed` when there is no next game.

```json
{ "type": "questContinue", "ref": 22 }
```

### → questQuit

Admin only. Answered with `quest`.

Gives up the match between two of its games, after a `questResult` with `canContinue`. It counts as lost, and in a tournament the opponent goes on. `quest` answers it, and `questDrafts` follows when the match was a tournament's. Gets the error `questFailed` when there is no match to give up.

```json
{ "type": "questQuit", "ref": 23 }
```

### ← questResult

How a game of a quest's match went, and what it gave. Everyone at the table gets it, after the game's `gameOver`. Forge can ask about a prize first.

Once the match is over its win or loss has been saved.

| Field | Is | |
| --- | --- | --- |
| `game` | text | The game's id. |
| `kind` | `"duel"`, `"challenge"`, `"draft"` | What the match is from. `draft` is a tournament. |
| `title` | text | The name of the duel, challenge or tournament. |
| `opponent` | text | The opponent's name. |
| `won` | true or false | The player won this game. |
| `matchOver` | true or false | The match is over. |
| `matchWon` | true or false | The player won the match. There once it is over. *Optional.* |
| `games` | whole number | How many of the match's games have been played. |
| `canContinue` | true or false | The match has another game. `questContinue` plays it, and `questQuit` gives the match up. |
| `credits` | whole number | The player's credits now. *Optional.* |
| `messages` | list of object | What Forge says about the result and the rewards, to show. A tournament's matches have none. *Optional.* |
| `messages[].title` | text | A title. *Optional.* |
| `messages[].text` | text | The text. |
| `cards` | list of object | The cards won, or lost as ante. A tournament's matches have none. *Optional.* |
| `cards[].title` | text | What the cards are. |
| `cards[].cards` | list of [questCard](#questcard) | The cards. |
| `draft` | `true` | The match is a tournament's. *Optional.* |
| `matchesLeft` | true or false | A tournament: the player has another match to play. *Optional.* |

```json
{ "type": "questResult", "game": "20261125-143012-4", "kind": "duel", "title": "Cow", "opponent": "Cow", "won": false, "matchOver": true, "matchWon": false, "games": 2, "canContinue": false, "credits": 114, "messages": [ { "title": "Gameplay Results", "text": "You lose! You have lost 15 credits." } ], "cards": [] }
```

```json
{ "type": "questResult", "game": "20261125-143012-7", "kind": "draft", "title": "Core Set 2020", "opponent": "Ann", "won": true, "matchOver": true, "matchWon": true, "games": 2, "canContinue": false, "credits": 1900, "draft": true, "matchesLeft": true }
```

### → questDrafts

Admin only. Answered with `questDrafts`.

Asks for the quest's tournaments. A tournament is a booster draft with seven AI players, then up to three rounds of matches against them.

```json
{ "type": "questDrafts", "ref": 24 }
```

### → questDraftJoin

Admin only. Answered with `draft`.

Pays for a tournament and drafts. Each pick comes as a `draft`, answered with `draftPick`. After the last one, `limitedEvent` with the kind `questDraft` and `new` true has the cards, and `questDrafts` follows. Build the deck with `saveLimited` and that kind, then send `questDraftStart`.

`cancelSetup` stops the draft and gives the credits back, and `questDrafts` follows. Any other draft that is going on stops. Gets the error `questCredits` when the player can't pay.

| Field | Is | |
| --- | --- | --- |
| `i` | whole number | The tournament's `i` in `events`. |

```json
{ "type": "questDraftJoin", "ref": 25, "i": 0 }
```

### → questDraftStart

Admin only. Answered with `questDrafts`.

Starts the tournament, once its deck is built. Gets the error `illegalDeck` when the deck breaks the rules of a limited deck, which is only checked while Forge's preference to enforce deck legality is on.

```json
{ "type": "questDraftStart", "ref": 26 }
```

### → questDraftNext

Admin only. Answered with `questDrafts`.

Starts the player's next match in the tournament, a best of three. Forge decides the matches between AI players that come before it. `questDrafts` answers it, then `started` and the game follow.

Gets the error `illegalDeck` when the deck breaks the rules and Forge's preference to enforce deck legality is on, and `questFailed` when the tournament hasn't started. When the player has no match left, the error `questNoMatch` follows `questDrafts`.

| Field | Is | |
| --- | --- | --- |
| `allowIllegal` | true or false | Play even if the deck breaks the rules. *Optional.* |

```json
{ "type": "questDraftNext", "ref": 27 }
```

### → questDraftLeave

Admin only. Answered with `questDrafts`.

Leaves the tournament, or takes its prizes once the player has no match left. Forge asks first when there is something to lose. Prize cards come as `questCards`. `questDrafts` answers it, then `quest` follows.

```json
{ "type": "questDraftLeave", "ref": 28 }
```

### → questSpendToken

Admin only. Answered with `questDrafts`.

Spends a draft token on a tournament of the player's choice. Forge asks which one first.

```json
{ "type": "questSpendToken", "ref": 29 }
```

### ← questDrafts

The quest's tournaments.

| Field | Is | |
| --- | --- | --- |
| `mode` | `"empty"`, `"select"`, `"prepare"`, `"active"` | `empty`: none is on offer. `select`: join one of `events`. `prepare`: the draft is done, so build the deck and start. `active`: the matches are being played. |
| `credits` | whole number | The player's credits. |
| `tokens` | whole number | How many draft tokens the player has. |
| `places` | [questPlaces](#questplaces) | How many tournaments the player finished first, second, third and fourth. |
| `events` | list of object | The tournaments on offer. |
| `events[].i` | whole number | Its place in the list, for `questDraftJoin`. |
| `events[].title` | text | Its name. |
| `events[].fee` | whole number | What it costs to join, in credits. |
| `events[].block` | text | The block or set it is drafted from. |
| `events[].age` | whole number | How many more wins it stays on offer for. |
| `events[].boosters` | text | The boosters each player opens, to show. |
| `events[].canAfford` | true or false | The player has the credits. |
| `current` | object | The tournament the player is in. There with the modes `prepare` and `active`. *Optional.* |
| `current.title` | text | Its name. |
| `current.started` | true or false | The matches have started. |
| `current.standings` | list of object | The bracket, always fifteen places: the eight players in the pairs of the first round (0 against 1, 2 against 3 and so on), then the four who won that round, the two who won the next, and the winner. |
| `current.standings[].who` | `"you"`, `"ai"`, `"undetermined"` | The player, an AI player, or no one yet. |
| `current.standings[].name` | text | The player's name. Left out while there is no one. *Optional.* |
| `current.matchesLeft` | true or false | The player has another match to play. There once it has started. *Optional.* |
| `current.nextRound` | whole number | The round of the next match, 1 to 3. Left out when all have been played. *Optional.* |
| `current.placement` | whole number | The player's place, 1 to 4. There once the player has no match left. *Optional.* |
| `current.deck` | whole number | How many cards are in the player's main deck. *Optional.* |
| `current.problem` | text | Why the deck can't be played, to show. *Optional.* |

```json
{ "type": "questDrafts", "ref": 24, "mode": "active", "credits": 1900, "tokens": 0, "places": [ 0, 0, 0, 0 ], "events": [ { "i": 0, "title": "Core Set 2020", "fee": 1777, "block": "Core Set 2020", "age": 15, "boosters": "Core Set 2020 | Core Set 2020 | Core Set 2020", "canAfford": true } ], "current": { "title": "Core Set 2020", "started": true, "standings": [ { "who": "you", "name": "Ann" }, { "who": "ai", "name": "Bea" }, { "who": "ai", "name": "Cal" }, { "who": "ai", "name": "Dov" }, { "who": "ai", "name": "Eve" }, { "who": "ai", "name": "Fay" }, { "who": "ai", "name": "Gus" }, { "who": "ai", "name": "Hal" }, { "who": "undetermined" }, { "who": "undetermined" }, { "who": "undetermined" }, { "who": "undetermined" }, { "who": "undetermined" }, { "who": "undetermined" }, { "who": "undetermined" } ], "matchesLeft": true, "nextRound": 1, "deck": 40 } }
```

## Planar Conquest

Forge's Planar Conquest: a planeswalker travels a plane's map and battles the event on each square. Winning gives cards, new commanders and the way to other planes.

`conquests` lists the saved conquests. `loadConquest` opens one, and when none is open, `conquest` opens the one played last. A new one is made in steps, each asking for the next step's choices: `conquestPlanes`, `conquestStartCommanders`, `conquestStartPlaneswalkers`, then `newConquest`. Conquests are Forge's own files, so one started here shows in Forge and the other way round.

`conquest` has the map and everything on it. `conquestMove` walks to a square and `conquestBattle` battles its event. After a game, `conquestResult` has the choices `conquestEnd` takes. When the battle ends, `conquestRewards` has what it gave, then `conquestResult` comes with only `done`, then the answer to your request.

A battle whose game is over also ends, as if with `quit`, when you send `conquest`, `loadConquest`, `newConquest`, `conquestMove`, `conquestBattle`, `conquestCommander`, `conquestPlaneswalker`, `conquestPlaneswalk`, `conquestPull`, `conquestExile` or `conquestRetrieve`. Its rewards then come before the answer.

Forge asks some things itself, such as the name of a new conquest and whether to exile cards. Those come as `ask` messages with `setup` true, answered with `answer`, before the answer to your request.

A request that can't be done gets the error `conquestFailed`, whose `message` says why. A server that runs inside Forge's Adventure answers every request here with `setupFailed`.

### conquestCard

A card, as one printing.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name, which decks use. |
| `set` | text | Forge's code of the set this printing is from. |
| `art` | whole number | Which of the set's pictures of the card this is, from 1. |
| `flavorName` | text | The name printed on this printing, when it has one of its own (the Godzilla cards). *Optional.* |
| `number` | text | The collector number, when Forge has one. *Optional.* |
| `img` | text | The key of the picture, for `GET /img?key=`. |
| `cost` | text | The mana cost (`{2}{W}{U}`). Empty for a card with none. |
| `text` | text | The rules text, when the card has any. *Optional.* |
| `pt` | text | A creature's power and toughness (`2/2`) or a planeswalker's starting loyalty (`4`). *Optional.* |
| `mv` | whole number | The mana value. |
| `colors` | text | Its colors, letters of `WUBRG`. Empty for a colorless card. |
| `identity` | text | Its color identity, letters of `WUBRG`. |
| `group` | `"land"`, `"creature"`, `"planeswalker"`, `"battle"`, `"instant"`, `"sorcery"`, `"artifact"`, `"enchantment"`, `"other"` | The group a deck list shows it in. A land that is also a creature is a `creature`. |
| `rarity` | `"Common"`, `"Uncommon"`, `"Rare"`, `"MythicRare"`, `"Special"`, `"BasicLand"`, `"Token"`, `"Unknown"` | The printing's rarity. |
| `count` | whole number | How many of it, in a deck's sections. *Optional.* |
| `selected` | `true` | In `planeswalkers`: this is the current one. *Optional.* |
| `shards` | whole number | In a booster won: the player already had the card, and got this many Aether shards for it instead. *Optional.* |

### conquestOwnedCard

A card in the collection, as one printing.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name, which decks use. |
| `set` | text | Forge's code of the set this printing is from. |
| `art` | whole number | Which of the set's pictures of the card this is, from 1. |
| `flavorName` | text | The name printed on this printing, when it has one of its own (the Godzilla cards). *Optional.* |
| `number` | text | The collector number, when Forge has one. *Optional.* |
| `img` | text | The key of the picture, for `GET /img?key=`. |
| `cost` | text | The mana cost (`{2}{W}{U}`). Empty for a card with none. |
| `retrieveCost` | whole number | For a card in exile: the shards that retrieving it costs. *Optional.* |
| `text` | text | The rules text, when the card has any. *Optional.* |
| `pt` | text | A creature's power and toughness (`2/2`) or a planeswalker's starting loyalty (`4`). *Optional.* |
| `mv` | whole number | The mana value. |
| `colors` | text | Its colors, letters of `WUBRG`. Empty for a colorless card. |
| `identity` | text | Its color identity, letters of `WUBRG`. |
| `group` | `"land"`, `"creature"`, `"planeswalker"`, `"battle"`, `"instant"`, `"sorcery"`, `"artifact"`, `"enchantment"`, `"other"` | The group a deck list shows it in. A land that is also a creature is a `creature`. |
| `rarity` | `"Common"`, `"Uncommon"`, `"Rare"`, `"MythicRare"`, `"Special"`, `"BasicLand"`, `"Token"`, `"Unknown"` | The printing's rarity. |
| `value` | whole number | The shards that exiling it gives. Left out for a card in exile. *Optional.* |
| `exiled` | `true` | It is in exile. *Optional.* |

### conquestSections

A deck's three sections, each always there, each card with its `count`.

| Field | Is | |
| --- | --- | --- |
| `Commander` | list of [conquestCard](#conquestcard) | The commander, or commanders. |
| `Main` | list of [conquestCard](#conquestcard) | The main deck. |
| `Sideboard` | list of [conquestCard](#conquestcard) | The sideboard. |

### conquestDeckLine

A card of a deck as you send it.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name. |
| `count` | whole number | How many. 1 when left out. *Optional.* |

### conquestSquare

A square on the map.

| Field | Is | |
| --- | --- | --- |
| `region` | whole number | The region, from 0. |
| `row` | whole number | The row in the region, from 0. |
| `col` | whole number | The column, from 0. |

### conquestCardChoice

A card in the collection. Without `set` and `art`, the first printing with that name.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The card's name. |
| `set` | text | Forge's code of the printing's set. *Optional.* |
| `art` | whole number | The printing's `art`. *Optional.* |

### conquestFilters

Which of the Aether's cards to look among.

| Field | Is | |
| --- | --- | --- |
| `colors` | text | Letters of `WUBRG`: cards whose color identity is within them. Empty for colorless cards. The selected commander's color identity when left out. *Optional.* |
| `rarity` | `"COMMON"`, `"UNCOMMON"`, `"RARE"`, `"MYTHIC"` | The rarity to pull. A pull has a chance of a higher one. `COMMON` when left out. *Optional.* |
| `cmc` | `"CMC_LOW"`, `"CMC_LOW_MID"`, `"CMC_MID_HIGH"`, `"CMC_HIGH"` | The mana value: `CMC_LOW` 0 to 3, `CMC_LOW_MID` (when left out) 2 to 5, `CMC_MID_HIGH` 4 to 7, `CMC_HIGH` 6 or more. *Optional.* |

### conquestRewardStep

One thing a battle gave. Which fields it has goes by its `kind`.

| Field | Is | |
| --- | --- | --- |
| `kind` | `"badge"`, `"commander"`, `"wheel"`, `"booster"`, `"shards"`, `"emblems"`, `"allPlanes"`, `"chaos"` | `badge`: the event was conquered for the first time. `commander`: the whole region is conquered, which gives one of its commanders. `wheel`: the Chaos Wheel was spun, and what it gives follows. `booster`: a booster. `shards`: Aether shards. `emblems`: planeswalk emblems from the wheel. `allPlanes`: the wheel stopped at Planeswalk, but every plane is unlocked, so a chaos battle comes instead. `chaos`: a chaos battle waits, to start with `conquestBattle`. |
| `tier` | whole number | `badge`: the tier that was conquered, from 0. *Optional.* |
| `emblems` | whole number | `badge`: how many planeswalk emblems it gave. *Optional.* |
| `region` | text | `commander`: the region's name. *Optional.* |
| `card` | [conquestCard](#conquestcard) | `commander`: the commander. *Optional.* |
| `shards` | whole number | `commander`: the player already had the commander, and got this many Aether shards instead. *Optional.* |
| `outcome` | `"booster"`, `"double_booster"`, `"shards"`, `"double_shards"`, `"planeswalk"`, `"chaos"` | `wheel`: where it stopped. *Optional.* |
| `rotation` | number | `wheel`: the angle it stopped at, in degrees, 0 to -360. *Optional.* |
| `n` | whole number | `booster`: which one this is, from 1. *Optional.* |
| `of` | whole number | `booster`: how many there are. *Optional.* |
| `cards` | list of [conquestCard](#conquestcard) | `booster`: its cards. One the player already had has the `shards` given for it. *Optional.* |
| `amount` | whole number | `shards` and `emblems`: how many. *Optional.* |
| `duplicates` | `true` | `shards`: they are for the cards in the boosters before this that the player already had. *Optional.* |

### → conquests

Admin only. Answered with `conquests`.

Asks for the saved conquests.

```json
{ "type": "conquests", "ref": 1 }
```

### → loadConquest

Admin only. Answered with `conquest`.

Opens a saved conquest. Forge opens it next time too.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The conquest's name. |

```json
{ "type": "loadConquest", "ref": 2, "name": "Test Conquest 2" }
```

### → deleteConquest

Admin only. Answered with `conquests`.

Deletes a saved conquest. The open one can't be deleted during a battle.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The conquest's name. |

```json
{ "type": "deleteConquest", "ref": 3, "name": "Test Conquest 2" }
```

### ← conquests

The saved conquests.

| Field | Is | |
| --- | --- | --- |
| `conquests` | list of object | The conquests, by name. |
| `conquests[].name` | text | The conquest's name. |
| `conquests[].progress` | text | The share of every plane's events that is conquered, such as `12%`. |
| `conquests[].cards` | whole number | How many cards are unlocked. |
| `conquests[].shards` | whole number | How many Aether shards the player has. |
| `conquests[].plane` | text | The plane the player is on, to show. This, `commander` and `planeswalker` can be missing when Forge can't read all of the save. *Optional.* |
| `conquests[].commander` | [conquestCard](#conquestcard) or null | The selected commander. Null when Forge doesn't have the card any more. *Optional.* |
| `conquests[].planeswalker` | [conquestCard](#conquestcard) or null | The current planeswalker. Null when Forge doesn't have the card any more. *Optional.* |
| `conquests[].current` | `true` | The one that was played last. *Optional.* |

```json
{ "type": "conquests", "ref": 1, "conquests": [ { "name": "Test Conquest 2", "progress": "0%", "cards": 41, "shards": 3175, "plane": "Innistrad", "commander": { "name": "Olivia Voldaren", "set": "ISD", "art": 1, "number": "215", "img": "c:Olivia Voldaren|ISD|1", "type": "Legendary Creature - Vampire", "cost": "{2}{B}{R}", "text": "Flying\n{1}{R}: Olivia Voldaren deals 1 damage to another target creature. That creature becomes a Vampire in addition to its other types. Put a +1/+1 counter on Olivia Voldaren.\n{3}{B}{B}: Gain control of target Vampire for as long as you control Olivia Voldaren.", "pt": "3/3", "mv": 4, "colors": "BR", "identity": "BR", "group": "creature", "rarity": "MythicRare" }, "planeswalker": { "name": "Sorin, Lord of Innistrad", "set": "DKA", "art": 1, "number": "142", "img": "c:Sorin, Lord of Innistrad|DKA|1", "type": "Legendary Planeswalker - Sorin", "cost": "{2}{W}{B}", "text": "+1: Create a 1/1 black Vampire creature token with lifelink.", "pt": "3", "mv": 4, "colors": "WB", "identity": "WB", "group": "planeswalker", "rarity": "MythicRare" }, "current": true } ] }
```

### → conquestPlanes

Admin only. Answered with `conquestPlanes`.

Asks for the planes: where a new conquest can start, or where to planeswalk.

```json
{ "type": "conquestPlanes", "ref": 4 }
```

### → conquestStartCommanders

Admin only. Answered with `conquestStartCommanders`.

Asks for the commanders a new conquest on a plane can start with.

| Field | Is | |
| --- | --- | --- |
| `plane` | text | The plane's `name`. |

```json
{ "type": "conquestStartCommanders", "ref": 5, "plane": "Innistrad" }
```

### → conquestStartPlaneswalkers

Admin only. Answered with `conquestStartPlaneswalkers`.

Asks for the planeswalkers a new conquest can start with, which goes by its commander's color identity.

| Field | Is | |
| --- | --- | --- |
| `plane` | text | The plane's `name`. |
| `commander` | text | The commander's name. |
| `set` | text | The code of the commander's set. When left out, the first with that name. *Optional.* |

```json
{ "type": "conquestStartPlaneswalkers", "ref": 6, "plane": "Innistrad", "commander": "Olivia Voldaren", "set": "ISD" }
```

### → newConquest

Admin only. Answered with `conquest`.

Makes a conquest and opens it. Forge asks for its name first, as an `ask` with the kind `input`. Then it builds the commander's deck from the plane's cards, and unlocks them. `conquest` comes with `new` true.

Gets the error `setupCancelled` when no name is given, and `conquestFailed` when the name is taken.

| Field | Is | |
| --- | --- | --- |
| `plane` | text | The plane's `name`. |
| `commander` | text | The commander's name, from `conquestStartCommanders`. |
| `commanderSet` | text | The code of the commander's set. When left out, the first with that name. *Optional.* |
| `planeswalker` | text | The planeswalker's name, from `conquestStartPlaneswalkers`. |
| `planeswalkerSet` | text | The code of the planeswalker's set. When left out, the first with that name. *Optional.* |

```json
{ "type": "newConquest", "ref": 7, "plane": "Innistrad", "commander": "Olivia Voldaren", "commanderSet": "ISD", "planeswalker": "Sorin, Lord of Innistrad", "planeswalkerSet": "DKA" }
```

### ← conquestPlanes

The planes a planeswalker can reach. A secret plane is there for a while after the event that opens it is won.

| Field | Is | |
| --- | --- | --- |
| `planes` | list of object | The planes. |
| `planes[].name` | text | Names the plane in requests. |
| `planes[].label` | text | Its name, to show. |
| `planes[].description` | text | What Forge says about it. It can be empty. |
| `planes[].art` | list of [conquestCard](#conquestcard) | Up to six cards to show as its picture. |
| `planes[].unlocked` | true or false | The player can go there. There only when a conquest is open. *Optional.* |
| `planes[].current` | `true` | The player is there. *Optional.* |
| `emblems` | whole number | How many planeswalk emblems the player has. There only when a conquest is open. *Optional.* |
| `unlockCost` | whole number | How many emblems the next plane costs to unlock. There only when a conquest is open. *Optional.* |

```json
{ "type": "conquestPlanes", "ref": 4, "planes": [ { "name": "Innistrad", "label": "Innistrad", "description": "A plane of gothic horror.", "art": [ { "name": "Olivia Voldaren", "set": "ISD", "art": 1, "number": "215", "img": "c:Olivia Voldaren|ISD|1", "type": "Legendary Creature - Vampire", "cost": "{2}{B}{R}", "text": "Flying\n{1}{R}: Olivia Voldaren deals 1 damage to another target creature. That creature becomes a Vampire in addition to its other types. Put a +1/+1 counter on Olivia Voldaren.\n{3}{B}{B}: Gain control of target Vampire for as long as you control Olivia Voldaren.", "pt": "3/3", "mv": 4, "colors": "BR", "identity": "BR", "group": "creature", "rarity": "MythicRare" } ], "unlocked": true, "current": true } ], "emblems": 1, "unlockCost": 5 }
```

### ← conquestStartCommanders

The commanders a new conquest can start with.

| Field | Is | |
| --- | --- | --- |
| `plane` | text | The plane's name. |
| `cards` | list of [conquestCard](#conquestcard) | The commanders. |

```json
{ "type": "conquestStartCommanders", "ref": 5, "plane": "Innistrad", "cards": [ { "name": "Olivia Voldaren", "set": "ISD", "art": 1, "number": "215", "img": "c:Olivia Voldaren|ISD|1", "type": "Legendary Creature - Vampire", "cost": "{2}{B}{R}", "text": "Flying\n{1}{R}: Olivia Voldaren deals 1 damage to another target creature. That creature becomes a Vampire in addition to its other types. Put a +1/+1 counter on Olivia Voldaren.\n{3}{B}{B}: Gain control of target Vampire for as long as you control Olivia Voldaren.", "pt": "3/3", "mv": 4, "colors": "BR", "identity": "BR", "group": "creature", "rarity": "MythicRare" } ] }
```

### ← conquestStartPlaneswalkers

The planeswalkers a new conquest can start with.

| Field | Is | |
| --- | --- | --- |
| `commander` | text | The commander's name. |
| `cards` | list of [conquestCard](#conquestcard) | The planeswalkers, by name. |

```json
{ "type": "conquestStartPlaneswalkers", "ref": 6, "commander": "Olivia Voldaren", "cards": [ { "name": "Sorin, Lord of Innistrad", "set": "DKA", "art": 1, "number": "142", "img": "c:Sorin, Lord of Innistrad|DKA|1", "type": "Legendary Planeswalker - Sorin", "cost": "{2}{W}{B}", "text": "+1: Create a 1/1 black Vampire creature token with lifelink.", "pt": "3", "mv": 4, "colors": "WB", "identity": "WB", "group": "planeswalker", "rarity": "MythicRare" } ] }
```

### → conquest

Admin only. Answered with `conquest`.

Asks for the open conquest. The one played last is opened when none is.

```json
{ "type": "conquest", "ref": 8 }
```

### → conquestMove

Admin only. Answered with `conquest`.

Walks to a square, along squares that are conquered. `conquest` comes with the `path`. Leaving a square whose event opened a secret plane closes that plane again. Gets the error `conquestFailed` for a square that is out of reach, or during a battle.

| Field | Is | |
| --- | --- | --- |
| `region` | whole number | The square's region, from 0. |
| `row` | whole number | Its row, from 0. |
| `col` | whole number | Its column, from 0. |

```json
{ "type": "conquestMove", "ref": 9, "region": 0, "row": 1, "col": 0 }
```

### → conquestPlaneswalk

Admin only. Answered with `conquest`.

Goes to a plane that is unlocked, to the square the player last stood on there. A plane that isn't is unlocked instead, for `unlockCost` emblems, without going there. `conquest` answers it, then `conquestPlanes` follows. Gets the error `conquestFailed` without enough emblems, or during a battle.

| Field | Is | |
| --- | --- | --- |
| `plane` | text | The plane's `name`. |

```json
{ "type": "conquestPlaneswalk", "ref": 10, "plane": "Zendikar" }
```

### → conquestStats

Admin only. Answered with `conquestStats`.

Asks for the conquest's statistics.

```json
{ "type": "conquestStats", "ref": 11 }
```

### ← conquestStats

The conquest's statistics, as lines of text to show.

| Field | Is | |
| --- | --- | --- |
| `plane` | list of text | For the plane the player is on. |
| `all` | list of text | For every plane. |

```json
{ "type": "conquestStats", "ref": 11, "plane": [ "Aether Shards: 3175", "Planeswalk Emblems: 1" ], "all": [ "Aether Shards: 3175", "Planeswalk Emblems: 1" ] }
```

### ← conquest

The open conquest: the player, the map of the plane they are on, their commanders and planeswalkers. Sent when asked for, and after anything that changes it. When there is no conquest, only `none` is there.

The map is a stack of regions, the first at the bottom, each with the same number of rows and columns.

| Field | Is | |
| --- | --- | --- |
| `none` | `true` | There is no conquest to open. *Optional.* |
| `name` | text | The conquest's name. *Optional.* |
| `shards` | whole number | How many Aether shards the player has. *Optional.* |
| `emblems` | whole number | How many planeswalk emblems the player has. *Optional.* |
| `progress` | text | The share of every plane's events that is conquered, such as `12%`. *Optional.* |
| `planeswalker` | [conquestCard](#conquestcard) or null | The current planeswalker. Null when Forge doesn't have the card any more. *Optional.* |
| `plane` | object | The plane the player is on. *Optional.* |
| `plane.name` | text | The plane's name, for requests. |
| `plane.label` | text | Its name, to show. |
| `plane.rows` | whole number | How many rows each region has. |
| `plane.cols` | whole number | How many columns there are. |
| `plane.regions` | list of object | The regions, from the bottom of the map up. |
| `plane.regions[].name` | text | The region's name. |
| `plane.regions[].colors` | text | Its colors, letters of `WUBRG`. |
| `plane.regions[].art` | [conquestCard](#conquestcard) | A card to show as its picture. *Optional.* |
| `location` | [conquestSquare](#conquestsquare) | Where the planeswalker stands. *Optional.* |
| `events` | list of object | The event on every square. *Optional.* |
| `events[].region` | whole number | The square's region, from 0. |
| `events[].row` | whole number | Its row, from 0. |
| `events[].col` | whole number | Its column, from 0. |
| `events[].name` | text | The event's name. |
| `events[].description` | text | What Forge says about it. *Optional.* |
| `events[].opponent` | text | The opponent's name. |
| `events[].variants` | list of text | The variants the battle is played with: `commander`, `planechase`, `vanguard` or `planeswalker`. |
| `events[].avatar` | [conquestCard](#conquestcard) | The card that is the opponent's picture. *Optional.* |
| `events[].status` | `"conquered"`, `"open"`, `"fog"` | `conquered`: the player has won here. `open`: the player can go there, as it is next to a conquered square or is the plane's first. `fog`: out of reach. |
| `events[].tier` | whole number | The highest tier conquered: 0 common, 1 uncommon, 2 rare, 3 mythic. -1 for none. |
| `events[].wins` | whole number | Battles won here. |
| `events[].losses` | whole number | Battles lost here. |
| `commanders` | list of object | The player's commanders. *Optional.* |
| `commanders[].card` | [conquestCard](#conquestcard) | The commander. |
| `commanders[].origin` | text | The plane and region it comes from, to show. It can be empty. |
| `commanders[].wins` | whole number | Battles won. |
| `commanders[].losses` | whole number | Battles lost. |
| `commanders[].deck` | whole number | How many cards are in its deck, besides the commander. |
| `commanders[].problem` | text | Why its deck can't be played, to show. *Optional.* |
| `commanders[].selected` | `true` | The one that battles. *Optional.* |
| `planeswalkers` | list of [conquestCard](#conquestcard) | The planeswalkers the player has, without those in exile. *Optional.* |
| `chaos` | object | Chaos battles, which the Chaos Wheel brings. *Optional.* |
| `chaos.wins` | whole number | Chaos battles won. |
| `chaos.losses` | whole number | Chaos battles lost. |
| `chaos.pending` | true or false | A chaos battle waits. `conquestBattle` with `chaos` starts it. |
| `battle` | object | The battle that hasn't been ended yet. *Optional.* |
| `battle.event` | text | The event's name. |
| `battle.opponent` | text | The opponent's name. |
| `battle.chaos` | true or false | It is a chaos battle. |
| `battle.over` | true or false | Its game has ended, and it waits for `conquestEnd`. When false, the game is being played. |
| `stats` | list of text | The plane's statistics, as lines of text to show. *Optional.* |
| `new` | `true` | The conquest has just been made. *Optional.* |
| `path` | list of [conquestSquare](#conquestsquare) | After `conquestMove`: the squares walked, the last one where the planeswalker is now. Empty when it was already there. *Optional.* |

```json
{ "type": "conquest", "ref": 9, "name": "Test Conquest 2", "shards": 3175, "emblems": 1, "progress": "0%", "planeswalker": { "name": "Sorin, Lord of Innistrad", "set": "DKA", "art": 1, "number": "142", "img": "c:Sorin, Lord of Innistrad|DKA|1", "type": "Legendary Planeswalker - Sorin", "cost": "{2}{W}{B}", "text": "+1: Create a 1/1 black Vampire creature token with lifelink.", "pt": "3", "mv": 4, "colors": "WB", "identity": "WB", "group": "planeswalker", "rarity": "MythicRare" }, "plane": { "name": "Innistrad", "label": "Innistrad", "rows": 3, "cols": 3, "regions": [ { "name": "Kessig", "colors": "RG" } ] }, "location": { "region": 0, "row": 1, "col": 0 }, "events": [ { "region": 0, "row": 0, "col": 0, "name": "Human Might", "opponent": "Backwoods Survivalists", "variants": [], "status": "conquered", "tier": 0, "wins": 1, "losses": 5 } ], "commanders": [ { "card": { "name": "Olivia Voldaren", "set": "ISD", "art": 1, "number": "215", "img": "c:Olivia Voldaren|ISD|1", "type": "Legendary Creature - Vampire", "cost": "{2}{B}{R}", "text": "Flying\n{1}{R}: Olivia Voldaren deals 1 damage to another target creature. That creature becomes a Vampire in addition to its other types. Put a +1/+1 counter on Olivia Voldaren.\n{3}{B}{B}: Gain control of target Vampire for as long as you control Olivia Voldaren.", "pt": "3/3", "mv": 4, "colors": "BR", "identity": "BR", "group": "creature", "rarity": "MythicRare" }, "origin": "Innistrad - Stensia", "wins": 1, "losses": 5, "deck": 40, "selected": true } ], "planeswalkers": [ { "name": "Sorin, Lord of Innistrad", "set": "DKA", "art": 1, "number": "142", "img": "c:Sorin, Lord of Innistrad|DKA|1", "type": "Legendary Planeswalker - Sorin", "cost": "{2}{W}{B}", "text": "+1: Create a 1/1 black Vampire creature token with lifelink.", "pt": "3", "mv": 4, "colors": "WB", "identity": "WB", "group": "planeswalker", "rarity": "MythicRare", "selected": true } ], "chaos": { "wins": 0, "losses": 0, "pending": false }, "stats": [ "Aether Shards: 3175" ], "path": [ { "region": 0, "row": 1, "col": 0 } ] }
```

```json
{ "type": "conquest", "none": true }
```

### → conquestBattle

Admin only. Answered with `done`.

Battles the event where the planeswalker stands, or the chaos battle that waits, in place of the game being played. `started`, `seats` and the game follow, then `conquestResult`. The player is in seat 0 with the selected commander's deck, and Forge's AI is in seat 1. An event is one game, and a chaos battle the best of three.

Gets the error `conquestFailed` when the commander's deck breaks the rules, or while another battle is being played. When the game can't start, the error is `setupFailed` and `conquest` follows it.

| Field | Is | |
| --- | --- | --- |
| `chaos` | true or false | Start the chaos battle that waits. *Optional.* |

```json
{ "type": "conquestBattle", "ref": 12 }
```

```json
{ "type": "conquestBattle", "chaos": true }
```

### → conquestEnd

Admin only. Answered with `conquestRewards`.

Chooses what comes after a battle's game, from the `actions` of `conquestResult`.

`quit` ends the battle: `conquestRewards`, `conquestResult` with `done`, then `conquest`. `retry` ends it in the same way and starts it again, so `started` and the game come in place of `conquest`. `continue` plays the next game of a chaos battle, and only `started` and the game follow. When no battle waits for this, only `conquest` comes.

Gets the error `conquestFailed` for an action that isn't on offer.

| Field | Is | |
| --- | --- | --- |
| `action` | `"continue"`, `"retry"`, `"quit"` | `quit` when left out. *Optional.* |

```json
{ "type": "conquestEnd", "ref": 13, "action": "quit" }
```

### ← conquestResult

A battle's game is over, and `conquestEnd` has to say what comes next. The win or loss has been saved. `conquest` follows.

When the battle has been ended, this comes again with only `done`, so the choices can be taken away.

| Field | Is | |
| --- | --- | --- |
| `won` | true or false | The player won: the battle when it is over, or else this game. *Optional.* |
| `matchOver` | true or false | The battle is over. False between the games of a chaos battle. *Optional.* |
| `chaos` | true or false | It is a chaos battle. *Optional.* |
| `event` | text | The event's name. *Optional.* |
| `actions` | list of object | What `conquestEnd` can choose. `continue`: play a chaos battle's next game. `retry`: battle a lost event again. `quit`: go back to the map, always there. Quitting a chaos battle before it is over loses it. *Optional.* |
| `actions[].code` | `"continue"`, `"retry"`, `"quit"` | The action. |
| `actions[].label` | text | Forge's words for the button. |
| `done` | `true` | The battle has been ended. No other field is there. *Optional.* |

```json
{ "type": "conquestResult", "won": true, "matchOver": true, "chaos": false, "event": "Human Might", "actions": [ { "code": "quit", "label": "Great" } ] }
```

```json
{ "type": "conquestResult", "done": true }
```

### ← conquestRewards

What a battle gave, once it is ended. The player has it all already: show the steps one after another.

The first win of an event gives its badge, a commander when that completes the region, and a spin of the Chaos Wheel. Another win gives only the spin. A chaos battle won gives three boosters.

| Field | Is | |
| --- | --- | --- |
| `event` | text | The event's name. |
| `steps` | list of [conquestRewardStep](#conquestrewardstep) | What it gave, in order. Empty after a loss. |

```json
{ "type": "conquestRewards", "ref": 13, "event": "Human Might", "steps": [ { "kind": "badge", "tier": 0, "emblems": 1 }, { "kind": "wheel", "outcome": "booster", "rotation": -309.1 }, { "kind": "booster", "n": 1, "of": 1, "cards": [ { "name": "Riot Devils", "set": "ISD", "art": 1, "number": "156", "img": "c:Riot Devils|ISD|1", "type": "Creature - Devil", "cost": "{2}{R}", "pt": "2/3", "mv": 3, "colors": "R", "identity": "R", "group": "creature", "rarity": "Common", "shards": 100 } ] }, { "kind": "shards", "amount": 100, "duplicates": true } ] }
```

### → conquestCommander

Admin only. Answered with `conquest`.

Chooses the commander to battle with. Gets the error `conquestFailed` when its deck breaks the rules, or during a battle.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The commander's name. |
| `set` | text | The code of its set. When left out, the first with that name. *Optional.* |

```json
{ "type": "conquestCommander", "ref": 14, "name": "Olivia Voldaren", "set": "ISD" }
```

### → conquestPlaneswalker

Admin only. Answered with `conquest`.

Chooses the planeswalker, from `planeswalkers`.

| Field | Is | |
| --- | --- | --- |
| `name` | text | The planeswalker's name. |
| `set` | text | The code of its set. When left out, the first with that name. *Optional.* |

```json
{ "type": "conquestPlaneswalker", "ref": 15, "name": "Sorin, Lord of Innistrad", "set": "DKA" }
```

### → conquestDeck

Admin only. Answered with `conquestDeck`.

Asks for a commander's deck.

| Field | Is | |
| --- | --- | --- |
| `commander` | text | The commander's name. |
| `set` | text | The code of its set. When left out, the first with that name. *Optional.* |

```json
{ "type": "conquestDeck", "ref": 16, "commander": "Olivia Voldaren", "set": "ISD" }
```

### → saveConquestDeck

Admin only. Answered with `conquestDeck`.

Saves a commander's deck. `conquestDeck` answers it, then `conquest` follows.

A deck can hold each card as many times as the player has unlocked it, counting each printing once, and any number of Plains, Island, Swamp, Mountain, Forest and Wastes. Anything else gets the error `conquestFailed`, and so does saving during a battle, or before a battle whose game is over is ended. The deck's rules aren't checked here: `problem` says what is wrong.

| Field | Is | |
| --- | --- | --- |
| `commander` | text | The commander's name. The deck keeps it. |
| `set` | text | The code of its set. When left out, the first with that name. *Optional.* |
| `main` | list of [conquestDeckLine](#conquestdeckline) | The deck, without the commander. |

```json
{ "type": "saveConquestDeck", "ref": 17, "commander": "Olivia Voldaren", "set": "ISD", "main": [ { "name": "Riot Devils", "count": 1 }, { "name": "Mountain", "count": 9 } ] }
```

### ← conquestDeck

A commander's deck, and the cards that can go in it. A deck needs 40 cards besides the commander, with no more than one of each but basic lands.

| Field | Is | |
| --- | --- | --- |
| `kind` | `"conquest"` | The kind of deck, for a deck editor that edits other kinds too. |
| `name` | text | The deck's name, which is the commander's. |
| `commander` | [conquestCard](#conquestcard) | The commander. |
| `sections` | [conquestSections](#conquestsections) | The deck in `Commander` and `Main`. `Sideboard` has the unlocked cards that aren't in it, without those in exile. |
| `problem` | text | Why the deck can't be played, to show. *Optional.* |

```json
{ "type": "conquestDeck", "ref": 16, "kind": "conquest", "name": "Olivia Voldaren", "commander": { "name": "Olivia Voldaren", "set": "ISD", "art": 1, "number": "215", "img": "c:Olivia Voldaren|ISD|1", "type": "Legendary Creature - Vampire", "cost": "{2}{B}{R}", "text": "Flying\n{1}{R}: Olivia Voldaren deals 1 damage to another target creature. That creature becomes a Vampire in addition to its other types. Put a +1/+1 counter on Olivia Voldaren.\n{3}{B}{B}: Gain control of target Vampire for as long as you control Olivia Voldaren.", "pt": "3/3", "mv": 4, "colors": "BR", "identity": "BR", "group": "creature", "rarity": "MythicRare" }, "sections": { "Commander": [ { "name": "Olivia Voldaren", "set": "ISD", "art": 1, "number": "215", "img": "c:Olivia Voldaren|ISD|1", "type": "Legendary Creature - Vampire", "cost": "{2}{B}{R}", "text": "Flying\n{1}{R}: Olivia Voldaren deals 1 damage to another target creature. That creature becomes a Vampire in addition to its other types. Put a +1/+1 counter on Olivia Voldaren.\n{3}{B}{B}: Gain control of target Vampire for as long as you control Olivia Voldaren.", "pt": "3/3", "mv": 4, "colors": "BR", "identity": "BR", "group": "creature", "rarity": "MythicRare", "count": 1 } ], "Main": [ { "name": "Riot Devils", "set": "ISD", "art": 1, "number": "156", "img": "c:Riot Devils|ISD|1", "type": "Creature - Devil", "cost": "{2}{R}", "pt": "2/3", "mv": 3, "colors": "R", "identity": "R", "group": "creature", "rarity": "Common", "count": 1 } ], "Sideboard": [] }, "problem": "should have at least 40 cards" }
```

### → conquestAether

Admin only. Answered with `conquestAether`.

Looks into the Aether: the cards of the plane that aren't unlocked yet, without basic lands.

| Field | Is | |
| --- | --- | --- |
| `filters` | [conquestFilters](#conquestfilters) | Which cards to look among. *Optional.* |

```json
{ "type": "conquestAether", "ref": 18, "filters": { "colors": "BR", "type": "CREATURE", "rarity": "COMMON", "cmc": "CMC_LOW_MID" } }
```

### → conquestPull

Admin only. Answered with `conquestAether`.

Pulls a card from the Aether, for the shards in `cost`. `conquestAether` comes with the card in `pulled`, then `conquest` follows.

The card is of the chosen rarity or, with some luck, a higher one. Gets the error `conquestFailed` when no card of the chosen rarity fits, or without enough shards.

| Field | Is | |
| --- | --- | --- |
| `filters` | [conquestFilters](#conquestfilters) | Which cards to pull from. *Optional.* |

```json
{ "type": "conquestPull", "ref": 19, "filters": { "colors": "BR", "type": "CREATURE", "rarity": "COMMON", "cmc": "CMC_LOW_MID" } }
```

### ← conquestAether

What the Aether has for some filters.

| Field | Is | |
| --- | --- | --- |
| `filters` | object | The filters that were used, with those you left out filled in. |
| `filters.colors` | text | Letters of `WUBRG`. |
| `filters.type` | `"CREATURE"`, `"NONCREATURE_PERMANENT"`, `"INSTANT_SORCERY"` | The kind of card. |
| `filters.rarity` | `"COMMON"`, `"UNCOMMON"`, `"RARE"`, `"MYTHIC"` | The rarity. |
| `filters.cmc` | `"CMC_LOW"`, `"CMC_LOW_MID"`, `"CMC_MID_HIGH"`, `"CMC_HIGH"` | The mana value. |
| `options` | object | What each filter can be. `colors` takes any letters of `WUBRG`. |
| `options.type` | list of object | The kinds of card. |
| `options.type[].code` | text | The value for the filter. |
| `options.type[].label` | text | Forge's words for it, to show. |
| `options.rarity` | list of object | The rarities. Each label has the chances of a pull. |
| `options.rarity[].code` | text | The value for the filter. |
| `options.rarity[].label` | text | Forge's words for it, to show. |
| `options.cmc` | list of object | The mana values. |
| `options.cmc[].code` | text | The value for the filter. |
| `options.cmc[].label` | text | Forge's words for it, to show. |
| `cost` | whole number | The shards a pull costs. 0 when no card fits. |
| `strict` | whole number | How many cards fit and have the chosen rarity. |
| `filtered` | whole number | How many cards fit, of that rarity or higher. |
| `pool` | whole number | How many cards the Aether has in all. |
| `shards` | whole number | How many Aether shards the player has. |
| `pulled` | [conquestCard](#conquestcard) | After `conquestPull`: the card. *Optional.* |
| `spent` | whole number | After `conquestPull`: the shards it cost. *Optional.* |

```json
{ "type": "conquestAether", "ref": 19, "filters": { "colors": "BR", "type": "CREATURE", "rarity": "COMMON", "cmc": "CMC_LOW_MID" }, "options": { "type": [ { "code": "CREATURE", "label": "Creature" } ], "rarity": [ { "code": "MYTHIC", "label": "Mythic Rare (100%)" } ], "cmc": [ { "code": "CMC_LOW_MID", "label": "Mana Value 2-5" } ] }, "cost": 200, "strict": 81, "filtered": 202, "pool": 1376, "shards": 3100, "pulled": { "name": "Riot Devils", "set": "ISD", "art": 1, "number": "156", "img": "c:Riot Devils|ISD|1", "type": "Creature - Devil", "cost": "{2}{R}", "pt": "2/3", "mv": 3, "colors": "R", "identity": "R", "group": "creature", "rarity": "Common" }, "spent": 200 }
```

### → conquestCollection

Admin only. Answered with `conquestCollection`.

Asks for the unlocked cards.

```json
{ "type": "conquestCollection", "ref": 20 }
```

### → conquestExile

Admin only. Answered with `conquestCollection`.

Exiles cards for shards. Exiled cards can't be used until they are retrieved. Forge asks to confirm first. `conquestCollection` answers it, then `conquest` follows, also when the player says no. Forge doesn't exile the current planeswalker, a commander with a deck, or a card in a commander's deck: it says so in an `ask`, and nothing changes. Gets the error `conquestFailed` for a card that isn't unlocked or is already in exile, or during a battle.

| Field | Is | |
| --- | --- | --- |
| `cards` | list of [conquestCardChoice](#conquestcardchoice) | The cards to exile. |

```json
{ "type": "conquestExile", "ref": 21, "cards": [ { "name": "Riot Devils", "set": "ISD", "art": 1 } ] }
```

### → conquestRetrieve

Admin only. Answered with `conquestCollection`.

Takes cards back from exile, for shards. Forge asks to confirm first, or says in an `ask` that there aren't enough shards. `conquestCollection` answers it, then `conquest` follows, also when the player says no. Gets the error `conquestFailed` for a card that isn't in exile, or during a battle.

| Field | Is | |
| --- | --- | --- |
| `cards` | list of [conquestCardChoice](#conquestcardchoice) | The cards to retrieve. |

```json
{ "type": "conquestRetrieve", "ref": 22, "cards": [ { "name": "Riot Devils", "set": "ISD", "art": 1 } ] }
```

### ← conquestCollection

The unlocked cards, those in exile included.

| Field | Is | |
| --- | --- | --- |
| `cards` | list of [conquestOwnedCard](#conquestownedcard) | The cards, by name. |
| `shards` | whole number | How many Aether shards the player has. |
| `info` | text | What exiling gives and retrieving costs, in a sentence to show. |

```json
{ "type": "conquestCollection", "ref": 20, "cards": [ { "name": "Olivia Voldaren", "set": "ISD", "art": 1, "number": "215", "img": "c:Olivia Voldaren|ISD|1", "type": "Legendary Creature - Vampire", "cost": "{2}{B}{R}", "text": "Flying\n{1}{R}: Olivia Voldaren deals 1 damage to another target creature. That creature becomes a Vampire in addition to its other types. Put a +1/+1 counter on Olivia Voldaren.\n{3}{B}{B}: Gain control of target Vampire for as long as you control Olivia Voldaren.", "pt": "3/3", "mv": 4, "colors": "BR", "identity": "BR", "group": "creature", "rarity": "MythicRare", "value": 1875 }, { "name": "Riot Devils", "set": "ISD", "art": 1, "number": "156", "img": "c:Riot Devils|ISD|1", "type": "Creature - Devil", "cost": "{2}{R}", "retrieveCost": 150, "pt": "2/3", "mv": 3, "colors": "R", "identity": "R", "group": "creature", "rarity": "Common", "exiled": true } ], "shards": 3175, "info": "Exile unneeded cards at 75% value.\nRetrieve exiled cards for 150% value." }
```

## Adventure

Adventure is Forge's role-playing mode: a map to walk, with duels on the way. It runs in a program of its own, with a Socket Forge of its own inside, on another port of the same computer. A frontend shows that program's screen, sends it the mouse and the keys, and plays the duels itself.

**Starting it.** Send `startAdventure` to a server whose `welcome` has `startsAdventure`, and wait for `adventure` with the state `ready`. Then connect to the `port` it gives, as to any Socket Forge. Its `welcome` has `host` `adventure`, and `adventureScreen` when it streams its screen. It stops when the server that started it does.

That second server plays only Adventure's duels. Its deck list is empty, and starting any other game there gets the error `setupFailed`. While it is still loading, `welcome` leaves out what it can't know yet, and there are no card pictures.

**The screen.** `GET /adventure/screen` on Adventure's server is its window as a video that an `img` element can show (MJPEG, `multipart/x-mixed-replace`), at up to 30 frames a second and at most 1600 pixels wide. Close it when it isn't visible: nothing is drawn while nobody watches. What a person does with the mouse and the keyboard goes back as `adventureInput`.

**Duels.** When a duel begins, Adventure's server sends `started` and then the game, as for any other game. After it, the player goes back to the map by themselves. In a match of several games, send `nextGame` when the player is ready for the next.

A duel has the pictures that Adventure would show: the `background` of its state and each player's `avatar` are URLs at `GET /adventure/art`. The background is a JPEG or a PNG. The avatars are small PNGs, so scale them without smoothing. Each URL is for one duel only, so browsers can keep the picture, and when the next duel starts the old ones may be gone (`404`).

**Saves.** The decks in Adventure's saves can be played and edited outside it: see campaign decks under [Decks](#decks). To change one, close Adventure first with `closeAdventure`.

### → startAdventure

Admin only. Answered with `adventure`.

Starts Adventure, or finds the one that is already running. The first start can take minutes. A server that can't start Adventure answers with the error `noAdventure`.

```json
{ "type": "startAdventure", "ref": 1 }
```

### ← adventure

How far starting Adventure is. The answer to `startAdventure` is `starting`, or `ready` at once when it was running already, or `failed`. After `starting` comes `ready` or `failed`.

| Field | Is | |
| --- | --- | --- |
| `state` | `"starting"`, `"ready"`, `"failed"` | `starting`: it isn't listening yet. `ready`: connect to it on `port`. `failed`: it didn't start, or stopped, or wasn't ready after 15 minutes. |
| `port` | whole number | The port Adventure's server is on, on the same computer. |
| `message` | text | With `failed`: why, for a person. *Optional.* |

```json
{ "type": "adventure", "ref": 1, "state": "starting", "port": 7272 }
```

```json
{ "type": "adventure", "state": "ready", "port": 7272 }
```

### → closeAdventure

Admin only. Answered with `adventureClosed`.

Has the Adventure that is running save its game and quit, so that its decks can be changed. Send it to the server that started Adventure. The answer comes once Adventure is gone, which can take a while, or at once when none was running. Every connection then gets `decks`, and `getDeck` has a campaign deck's new `version`.

Errors: `adventureBusy` during a duel, when Adventure can't save. `adventureUnreachable` when it doesn't answer, so the player has to close it. `failed` when it couldn't save. `adventureOpen` when it saved but is still closing, so try again in a moment.

```json
{ "type": "closeAdventure", "ref": 18 }
```

### ← adventureClosed

Adventure has saved and quit, or wasn't running.

```json
{ "type": "adventureClosed", "ref": 18 }
```

### → adventureInput

Admin only. Answered with `done`.

Something the player did on Adventure's screen. Send it to Adventure's own server, when its `welcome` has `adventureScreen`. The fields are those of a browser's events, and which ones count depends on `kind`. It doesn't need a `ref`, and what it does shows on the screen.

| Field | Is | |
| --- | --- | --- |
| `kind` | `"move"`, `"down"`, `"up"`, `"wheel"`, `"key"`, `"text"`, `"focus"` | `move`: the pointer moved. `down` and `up`: a mouse button. `wheel`: the mouse wheel. `key`: a key. `text`: text that was typed, for text fields. Send it besides the `key`. `focus`: your window got or lost the focus. Without it, Adventure is silent and ignores game controllers. |
| `x` | number | With `move`, `down`, `up` and `wheel`: where the pointer is across the picture, from 0 at the left to 1 at the right. A value outside counts as the edge. *Optional.* |
| `y` | number | The same down the picture, from 0 at the top to 1 at the bottom. *Optional.* |
| `button` | whole number | With `down` and `up`: `MouseEvent.button`. 0 is left, 1 middle, 2 right, 3 back and 4 forward. 0 when left out. *Optional.* |
| `dx` | number | With `wheel`: `WheelEvent.deltaX` in pixels. *Optional.* |
| `dy` | number | With `wheel`: `WheelEvent.deltaY` in pixels. A notch of the wheel is 100. *Optional.* |
| `code` | text | With `key`: `KeyboardEvent.code`, such as `KeyW`. One that Adventure has no use for is ignored. *Optional.* |
| `action` | `"down"`, `"up"`, `"repeat"` | With `key`: what the key did. `down` when left out. *Optional.* |
| `text` | text | With `text`: what was typed. Control characters are left out. *Optional.* |
| `focused` | true or false | With `focus`: whether your window has the focus now. *Optional.* |
| `mods` | object | With `down`, `up` and `key`: which of these keys are held. One left out isn't. *Optional.* |
| `mods.shift` | true or false | Shift. *Optional.* |
| `mods.ctrl` | true or false | Ctrl. *Optional.* |
| `mods.alt` | true or false | Alt. *Optional.* |
| `mods.meta` | true or false | The Windows or Command key. *Optional.* |

```json
{ "type": "adventureInput", "kind": "key", "code": "KeyW", "action": "down", "mods": { "shift": false, "ctrl": false, "alt": false, "meta": false } }
```

```json
{ "type": "adventureInput", "kind": "down", "x": 0.42, "y": 0.61, "button": 0 }
```

## Events

What happens at every table, for a client of the admin's that watches over the server. A connection gets these when its `hello` has `events` in `supports`.

### ← deckFacts

Facts about the decks in the deck list, for a client with deck rules of its own. After `hello` it has every deck, which can take some seconds. Later ones have the decks that are new or changed.

| Field | Is | |
| --- | --- | --- |
| `decks` | list of [deckFacts](#deckfacts) | The decks' facts. |

```json
{ "type": "deckFacts", "decks": [ { "id": "Elves", "hash": "Elves", "kind": "constructed", "tags": [], "checked": [], "forge": {}, "cards": { "Commander": [], "Main": [] }, "facts": {} } ] }
```

### ← gameStarted

A game starts at a table.

| Field | Is | |
| --- | --- | --- |
| `table` | [table](#table) |  |
| `seats` | list of [seat](#seat) | The game's seats, in order. |

```json
{ "type": "gameStarted", "table": 3, "seats": [ { "seat": 0, "name": "You", "player": "human", "deck": "Elves", "connected": false } ] }
```

### ← tableSeats

A table's seats changed: what its own people get as `seats`.

| Field | Is | |
| --- | --- | --- |
| `table` | [table](#table) |  |
| `seats` | list of [seat](#seat) | The seats, in order. |

```json
{ "type": "tableSeats", "table": 0, "seats": [ { "seat": 0, "name": "Ann", "player": "human", "deck": "Elves", "connected": true } ] }
```

## Extensions

An extension adds cards, decks or modes to a server. It is a folder in the server's `extensions` folder, with an `extension.json` that says what it has. `docs/extensions.md` explains how to make one.

This part is for every client: what a manifest has, and what an extension's mode shows its players besides the game. A client says in `hello.supports` which of these it can show: `notes`, `questions` and `status`. A mode that needs one refuses players whose client can't.

### extensionId

An id: lowercase letters, digits and dashes, starting with a letter.

Is text.

### modeOption

Something the leader chooses about the mode.

| Field | Is | |
| --- | --- | --- |
| `id` | [extensionId](#extensionid) |  |
| `label` | text | What to call it. |
| `kind` | `"number"`, `"yesNo"`, `"choice"`, `"deck"`, `"text"`, `"set"`, `"banList"` | What it takes: a whole number, true or false, one of `choices`, a deck (its id, or its cards), text of at most 10,000 characters, such as a list of cards, a set with boosters by its `code` in `boosterSets`, or one of `welcome.banLists` by its id, where empty text means none. A deck with a card on that list is refused, unless the lobby has `allowIllegal`. |
| `min` | whole number | For `number`: the least. *Optional.* |
| `max` | whole number | For `number`: the most. *Optional.* |
| `choices` | list of object | For `choice`: what there is to choose from. *Optional.* |
| `choices[].id` | text | The value. |
| `choices[].label` | text | What to call it. |
| `default` | whole number or true or false or text | Its value until the leader changes it. |
| `group` | text | A heading to show it under, with the others of the same group. Left out for one that is shown with no heading. *Optional.* |
| `when` | object of whole number or true or false or text | Shown only while other options have these values, by their id. It counts all the same. *Optional.* |

### modeSeat

One seat of a mode whose seats are fixed.

| Field | Is | |
| --- | --- | --- |
| `for` | `"player"`, `"any"` | Who may have it: `player` for a player only, `any` for Forge's AI too. |
| `name` | text | What the seat is called in the game. The player's own name unless given. *Optional.* |
| `deck` | `"none"` | The seat plays without a deck. Otherwise whoever has it chooses one. *Optional.* |
| `startingHand` | whole number | Cards in the opening hand. *Optional.* |
| `startingLife` | whole number | Starting life. *Optional.* |
| `battlefieldCards` | list of text | Cards it starts with on the battlefield: a name, or `Name\|SET`. *Optional.* |
| `commandCards` | list of text | Cards it starts with in the command zone. *Optional.* |

### extensionMode

A mode an extension adds.

| Field | Is | |
| --- | --- | --- |
| `id` | [extensionId](#extensionid) | The mode's id, for a lobby's `setup.mode`. No other mode may have it. |
| `name` | text | What to call it. |
| `description` | text | What it is, in a sentence or two. *Optional.* |
| `base` | `"constructed"`, `"commander"` | The mode of Forge's it is played as: its deck rules and starting life. Needed unless the mode is `like` another. *Optional.* |
| `seats` | list of [modeSeat](#modeseat) | The seats, when they are fixed. The lobby then has exactly these. *Optional.* |
| `players` | object | How many seats it can have, when they aren't fixed. 2 to 6 unless given. A mode whose program adds a seat of its own can be for 1. *Optional.* |
| `players.min` | whole number |  |
| `players.max` | whole number |  |
| `forgeAi` | true or false | Whether Forge's AI may have a seat. True unless given. *Optional.* |
| `playersNeed` | list of `"notes"`, `"questions"`, `"status"` | What a player's client must be able to show, by its `hello.supports`. *Optional.* |
| `options` | list of [modeOption](#modeoption) | What the leader can choose. *Optional.* |
| `oneGame` | true or false | Whether it is always a single game, so there is no best of three. *Optional.* |
| `dealsDecks` | true or false | Whether the program gives everyone their deck, so nobody chooses one. *Optional.* |
| `ownDeckRules` | true or false | Whether the program checks decks by itself, so Forge's deck rules for `base` aren't used. *Optional.* |
| `tournaments` | true or false | Whether a tournament can be played with it. Two players meet in each match, with the decks they chose, so it can't have `seats`, `dealsDecks` or `playersNeed`. The program's `uses` can only be `setOptions`, `checkDeck` and `prepareGame`, and it can't add seats. *Optional.* |
| `like` | [extensionId](#extensionid) | The id of a mode above this one in the manifest. This one has all its fields, except those it gives itself. *Optional.* |

### banList

A ban list that an extension comes with.

| Field | Is | |
| --- | --- | --- |
| `id` | text | What a `banList` option takes: the extension's id, a colon and the list's name. |
| `name` | text | Its name. |
| `from` | text | The id of the extension it is from. |
| `cards` | list of text | The cards it bans. |

### addedMode

A mode of an extension's, as a client sees it.

| Field | Is | |
| --- | --- | --- |
| `id` | [extensionId](#extensionid) | The mode's id, for a lobby's `setup.mode`. No other mode may have it. |
| `name` | text | What to call it. |
| `description` | text | What it is, in a sentence or two. *Optional.* |
| `base` | `"constructed"`, `"commander"` | The mode of Forge's it is played as: its deck rules and starting life. |
| `seats` | list of [modeSeat](#modeseat) | The seats, when they are fixed. The lobby then has exactly these. *Optional.* |
| `players` | object | How many seats it can have, when they aren't fixed. 2 to 6 unless given. A mode whose program adds a seat of its own can be for 1. *Optional.* |
| `players.min` | whole number |  |
| `players.max` | whole number |  |
| `forgeAi` | true or false | Whether Forge's AI may have a seat. True unless given. *Optional.* |
| `playersNeed` | list of `"notes"`, `"questions"`, `"status"` | What a player's client must be able to show, by its `hello.supports`. *Optional.* |
| `options` | list of [modeOption](#modeoption) | What the leader can choose. *Optional.* |
| `oneGame` | true or false | Whether it is always a single game, so there is no best of three. *Optional.* |
| `from` | text | The id of the extension it is from. |
| `tournaments` | true or false | Whether a tournament can be played with it. *Optional.* |
| `dealsDecks` | true or false | Whether the program gives everyone their deck, so nobody chooses one. *Optional.* |
| `ownDeckRules` | true or false | Whether the program checks decks by itself, so Forge's deck rules for `base` aren't used. *Optional.* |

### extensionManifest

An extension's `extension.json`.

| Field | Is | |
| --- | --- | --- |
| `id` | [extensionId](#extensionid) |  |
| `name` | text | What to call it. |
| `version` | text | The extension's own version. |
| `protocol` | whole number | The version of the protocol it is written for. |
| `content` | object | Folders in the extension's folder with what it adds to Forge. *Optional.* |
| `content.cards` | text | Card scripts, as Forge's `cardsfolder` has them. *Optional.* |
| `content.editions` | text | Sets, as Forge's `editions` folder has them. A card needs a set to be played. *Optional.* |
| `content.images` | text | Card pictures: `<name>.fullborder.jpg` and `<name>.artcrop.jpg`. A card can have a real card's art instead, without a file: `SVar:ArtOf:` in its script. *Optional.* |
| `content.decks` | text | Decks, as Forge's `.dck` files. *Optional.* |
| `content.rulesSets` | list of text | The codes of its sets whose cards aren't for decks, such as rules cards. The card list leaves them out, and in a command zone they have the `piece` `rules`. *Optional.* |
| `content.banLists` | text | Ban lists: text files named after their list, with a card on each line. Lines that start with `#` are left out. Every mode with an option of the kind `banList` can use them, whichever extension it is from. *Optional.* |
| `run` | list of text | The program to start, and its arguments. It runs in the extension's folder. *Optional.* |
| `uses` | list of text | What the program does, from the server's abilities. *Optional.* |
| `modes` | list of [extensionMode](#extensionmode) | The modes it adds. *Optional.* |

### noteData

Anything more, for a client made for this mode. What it means is the extension's. At most 20,000 characters as JSON.

Is object.

### modeNote

Something a mode tells a player.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The note's id. |
| `title` | text | Its title. |
| `text` | text | What it says. *Optional.* |
| `data` | [noteData](#notedata) | *Optional.* |

### modeChoice

One thing to choose.

| Field | Is | |
| --- | --- | --- |
| `id` | text | What to answer with. |
| `label` | text | What to call it. |

### modeQuestion

Something a mode asks a player.

| Field | Is | |
| --- | --- | --- |
| `id` | text | The question's id. |
| `title` | text | What it asks. |
| `text` | text | More about it. *Optional.* |
| `choices` | list of [modeChoice](#modechoice) | What there is to choose. |
| `min` | whole number | The fewest choices to make. |
| `max` | whole number | The most. |
| `data` | [noteData](#notedata) | *Optional.* |

### ← modeNotes

What your lobby's mode shows you now, besides the game: its notes and its open questions to you. Each one replaces the last, so show just these. It is sent whenever they change and when you reconnect. The notes stay after a game until the next one starts.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `notes` | list of [modeNote](#modenote) | The notes, in order. |
| `questions` | list of [modeQuestion](#modequestion) | The questions, the oldest first. |

```json
{ "type": "modeNotes", "lobby": "L1", "notes": [ { "id": "team", "title": "You are on the blue team", "text": "Nobody else knows." } ], "questions": [ { "id": "first", "title": "Which hand do you keep?", "choices": [ { "id": "a", "label": "The left one" }, { "id": "b", "label": "The right one" } ], "min": 1, "max": 1 } ] }
```

### → answerMode

Answered with `done`.

Answers a question of your lobby's mode. The error is `badMessage` for a question that isn't open, or an answer it doesn't allow.

| Field | Is | |
| --- | --- | --- |
| `question` | text | The question's id. |
| `choices` | list of text | The ids of the choices, in the order you made them. |

```json
{ "type": "answerMode", "question": "first", "choices": [ "a" ] }
```

### extensionState

An extension of this server.

| Field | Is | |
| --- | --- | --- |
| `id` | [extensionId](#extensionid) |  |
| `name` | text | Its name. |
| `version` | text | Its version. |
| `modes` | list of text | The names of the modes it adds. |
| `program` | `"none"`, `"starting"`, `"running"`, `"stopped"` | What its program does. `none` when it has no program. |
| `problem` | text | Why its program is stopped. *Optional.* |

### → listExtensions

Admin only. Answered with `extensions`.

Asks for the server's extensions.

```json
{ "type": "listExtensions" }
```

### ← extensions

The server's extensions. The admin also gets it whenever one of their programs starts or stops.

| Field | Is | |
| --- | --- | --- |
| `extensions` | list of [extensionState](#extensionstate) | The extensions, by name. |

```json
{ "type": "extensions", "extensions": [ { "id": "three-coins", "name": "Three Coins", "version": "1.0.0", "modes": [ "Three Coins" ], "program": "running" } ] }
```

### → restartExtension

Admin only. Answered with `done`.

Stops an extension's program, if it runs, and starts it again. Its games wait for it. The error is `badMessage` for an extension without one.

| Field | Is | |
| --- | --- | --- |
| `extension` | [extensionId](#extensionid) |  |

```json
{ "type": "restartExtension", "extension": "three-coins" }
```

## Extension programs

An extension's program connects like any client, with the key the server gave it in `hello.extensionKey`. It then runs its own modes' games, and no others. The server asks it things as a game goes: each `ask` has a number, and the program sends the matching `answer` back with it. When the program stops, the server starts it again, repeats the questions it hasn't answered, and sends `modeGame` for each game being played.

What a program may do is in its manifest's `uses`, and each message here says which it needs. Without it the error is `notAllowed`.

Its manifest and what players see of a mode are under Extensions.

### gameSeat

One seat of a game of a mode.

| Field | Is | |
| --- | --- | --- |
| `seat` | whole number | The seat, from 0 in the order of the game's seats. |
| `lobbySeat` | whole number | Its seat in the lobby. Left out for a seat the program added. *Optional.* |
| `name` | text | Its name in the game. |
| `player` | text | The player's id. Left out for a seat of Forge's AI or of the program. *Optional.* |
| `playedBy` | `"player"`, `"ai"`, `"program"` | Who plays it. |

### seatChange

How a seat starts the game. What is left out stays as it is.

| Field | Is | |
| --- | --- | --- |
| `seat` | whole number | The seat, from 0 in the order of the game's seats. |
| `deck` | text or [decklist](#decklist) | Its deck: a deck's id, its cards, `random`, or `none`. *Optional.* |
| `checked` | true or false | False when the deck isn't held to the mode's deck rules. *Optional.* |
| `team` | whole number | Its team. A seat without one is a team of its own. *Optional.* |
| `startingHand` | whole number | Cards in the opening hand. *Optional.* |
| `startingLife` | whole number | Starting life. *Optional.* |
| `battlefieldCards` | list of text | Cards it starts with on the battlefield: a name, or `Name\|SET`. *Optional.* |
| `commandCards` | list of text | Cards it starts with in the command zone. *Optional.* |

### addedSeat

A seat the program adds to a game, after the others.

| Field | Is | |
| --- | --- | --- |
| `name` | text | Its name. |
| `playedBy` | `"ai"`, `"program"` | Who plays it: Forge's AI, or the program, with a connection of its own for the seat (`hello.extensionSeat`). |
| `deck` | text or [decklist](#decklist) | Its deck: a deck's id, its cards, `random`, or `none`. |
| `checked` | true or false | False when the deck isn't held to the mode's deck rules. *Optional.* |
| `team` | whole number | Its team. A seat without one is a team of its own. *Optional.* |
| `startingHand` | whole number | Cards in the opening hand. *Optional.* |
| `startingLife` | whole number | Starting life. *Optional.* |
| `battlefieldCards` | list of text | Cards it starts with on the battlefield: a name, or `Name\|SET`. *Optional.* |
| `commandCards` | list of text | Cards it starts with in the command zone. *Optional.* |

### ← askOptions

Sets the options of a lobby that is getting ready. For `setOptions`. It comes when a leader chooses your mode, and whenever they change an option or the number of seats. Answer with `answerOptions` within ten seconds, or the options stay as they are. The lobby can't start its game until then.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `lobby` | [lobbyId](#lobbyid) |  |
| `mode` | text | The mode's id. |
| `options` | object | The options as they are now, by their ids. A `deck` option is as the leader chose it: an id or cards. |
| `seats` | whole number | How many play in a game: the seats that aren't closed, or two in a tournament. |
| `data` | object | What your last answer about this lobby gave as `data`. Left out before the first, and after the lobby has played another mode. *Optional.* |

```json
{ "type": "askOptions", "ask": 4, "lobby": "L1", "mode": "three-coins", "options": { "coins": 3 }, "seats": 2 }
```

### → answerOptions

For extension programs. Answered with `done`.

The options to change. What they are changed to isn't asked about again. An answer with an option or a value that the mode doesn't have changes nothing.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `options` | object of whole number or true or false or text or object | The new values, by their ids. The options left out stay as they are. *Optional.* |
| `data` | object | Something to get back with the next question about this lobby, such as what the options were changed from. At most 20,000 characters as JSON. *Optional.* |

```json
{ "type": "answerOptions", "ask": 4, "options": { "coins": 2 } }
```

### ← askDeck

Someone chose this deck for a mode of yours. For `checkDeck`. Answer with `answerDeck` within ten seconds, or the deck counts as not checked.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `mode` | text | The mode's id. |
| `options` | object | The leader's choices, by the options' ids. A `deck` option has the deck's cards, whatever the leader chose it by. Cards that Forge doesn't have are in it too, by their names, for `registerCard`. |
| `deck` | [decklist](#decklist) |  |

```json
{ "type": "askDeck", "ask": 1, "mode": "three-coins", "options": { "coins": 3 }, "deck": { "name": "Elves", "sections": { "Main": [ { "name": "Forest", "count": 60 } ] } } }
```

### → answerDeck

For extension programs. Answered with `done`.

Whether the mode allows the deck.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `ok` | true or false | Whether it does. |
| `message` | text | Why not, for the players to read. *Optional.* |

```json
{ "type": "answerDeck", "ask": 1, "ok": false, "message": "A deck here has no more than 40 cards." }
```

### ← askLobby

A leader wants to start this game. For `checkLobby`. Answer with `answerLobby`.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `lobby` | [lobbyId](#lobbyid) |  |
| `mode` | text | The mode's id. |
| `options` | object | The leader's choices, by the options' ids. A `deck` option has the deck's cards, whatever the leader chose it by. Cards that Forge doesn't have are in it too, by their names, for `registerCard`. |
| `number` | whole number | Which game of the lobby's series it is, from 1. |
| `data` | object | What the program last kept with `keepData`. Left out without any. *Optional.* |
| `seats` | list of [gameSeat](#gameseat) | The game's seats. |

```json
{ "type": "askLobby", "ask": 2, "lobby": "L1", "mode": "three-coins", "options": { "coins": 3 }, "number": 1, "seats": [ { "seat": 0, "lobbySeat": 0, "name": "Ann", "player": "p1", "playedBy": "player" }, { "seat": 1, "lobbySeat": 1, "name": "Forge", "playedBy": "ai" } ] }
```

### → answerLobby

For extension programs. Answered with `done`.

Whether the game can start.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `ok` | true or false | Whether it can. |
| `message` | text | Why not, for the players to read. *Optional.* |

```json
{ "type": "answerLobby", "ask": 2, "ok": true }
```

### ← askPrepare

A game is about to start. For `prepareGame`. Answer with `answerPrepare`, which says how each seat starts. In a tournament each match is asked about when it starts, and several can be open at once. It can take as long as you have a question open to a player, and otherwise thirty seconds.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `lobby` | [lobbyId](#lobbyid) |  |
| `mode` | text | The mode's id. |
| `options` | object | The leader's choices, by the options' ids. A `deck` option has the deck's cards, whatever the leader chose it by. Cards that Forge doesn't have are in it too, by their names, for `registerCard`. |
| `number` | whole number | Which game of the lobby's series, or of the tournament's match, it is, from 1. |
| `match` | whole number | In a tournament: which of its matches this is, from 1. Left out otherwise. *Optional.* |
| `data` | object | What the program last kept with `keepData`. Left out without any. *Optional.* |
| `seats` | list of [gameSeat](#gameseat) | The game's seats. |
| `decks` | list of text or [decklist](#decklist) | Each seat's deck, as its player chose it. |

```json
{ "type": "askPrepare", "ask": 3, "lobby": "L1", "mode": "three-coins", "options": { "coins": 3 }, "number": 1, "seats": [ { "seat": 0, "lobbySeat": 0, "name": "Ann", "player": "p1", "playedBy": "player" }, { "seat": 1, "lobbySeat": 1, "name": "Forge", "playedBy": "ai" } ], "decks": [ "precon:Elves", "random" ] }
```

### → answerPrepare

For extension programs. Answered with `done`.

How the game starts, or why it can't: with `message` it doesn't. The error is `setupFailed` when Forge can't play it so.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `message` | text | Why not, for the players to read. *Optional.* |
| `seats` | list of [seatChange](#seatchange) | What changes about the seats. *Optional.* |
| `addedSeats` | list of [addedSeat](#addedseat) | More seats. *Optional.* |
| `sharedTeamTurns` | true or false | Whether each team shares its life and turns. *Optional.* |

```json
{ "type": "answerPrepare", "ask": 3, "seats": [ { "seat": 0, "startingLife": 30 } ], "addedSeats": [ { "name": "The House", "playedBy": "program", "deck": "random" } ] }
```

### → registerCard

For extension programs. Answered with `done`.

Makes a card for the game that `askPrepare` asks about. For `prepareGame`. Send it before `answerPrepare`: the decks, `commandCards` and `battlefieldCards` in that answer can then have the card, by its name.

The card is only in that game. It isn't in the card list, other games don't have it, and the next game of the mode needs it registered again. Registering a name again replaces the card. A game can have up to 1,000.

The error is `badMessage` when Forge can't read the script or has a card with that name already, and `lateAnswer` when no game is being prepared under that number.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The number of the `askPrepare`. |
| `script` | text | The card, in [Forge's card script language](https://github.com/Card-Forge/forge/wiki/Card-scripting-API). It needs a `Name` and `Types`. |
| `img` | text | The key of the picture to show it with, such as another card's `img` or a token's. Without it, the card has the picture with its name in the extension's `images` folder, if there is one. *Optional.* |

```json
{ "type": "registerCard", "ref": 9, "ask": 3, "script": "Name:Walking Dead\nManaCost:no cost\nColors:black\nTypes:Creature Zombie\nPT:2/2\nOracle:", "img": "t:b_2_2_zombie|M11|5|1" }
```

### ← askFirstTurn

A game's hands are kept and its first turn is about to begin. For `beforeFirstTurn`. The game waits for `answerFirstTurn`, so this is the time to change it.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `lobby` | [lobbyId](#lobbyid) |  |
| `game` | [game](#game) |  |

```json
{ "type": "askFirstTurn", "ask": 4, "lobby": "L1", "game": "20261125-143012-0003" }
```

### → answerFirstTurn

For extension programs. Answered with `done`.

The first turn can begin.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |

```json
{ "type": "answerFirstTurn", "ask": 4 }
```

### ← askGameOver

A game is over. For `series`. Answer with `answerGameOver`, which says whether another follows.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `lobby` | [lobbyId](#lobbyid) |  |
| `game` | [game](#game) |  |
| `winners` | list of whole number | The seats that won. Empty for a draw. |

```json
{ "type": "askGameOver", "ask": 5, "lobby": "L1", "game": "20261125-143012-0003", "winners": [ 0 ] }
```

### → answerGameOver

For extension programs. Answered with `done`.

Whether the series goes on. The lobby's leader then starts its next game, and `askPrepare` comes again.

| Field | Is | |
| --- | --- | --- |
| `ask` | whole number | The question's number, to answer with. |
| `goesOn` | true or false | Whether it does. |

```json
{ "type": "answerGameOver", "ask": 5, "goesOn": true }
```

### ← modeGame

A game of a mode of yours is being played. You get it as the game starts, and again for each one when you connect, as after a crash. It comes again when a seat changes hands, with the new player's id in `seats`. They have the notes of the one before.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `mode` | text | The mode's id. |
| `options` | object | The leader's choices, by the options' ids. A `deck` option has the deck's cards, whatever the leader chose it by. Cards that Forge doesn't have are in it too, by their names, for `registerCard`. |
| `number` | whole number | Which game of the lobby's series it is, from 1. |
| `data` | object | What the program last kept with `keepData`. Left out without any. *Optional.* |
| `game` | [game](#game) |  |
| `seats` | list of [gameSeat](#gameseat) | Its seats, with the ones you added. |

```json
{ "type": "modeGame", "lobby": "L1", "mode": "three-coins", "options": { "coins": 3 }, "number": 1, "game": "20261125-143012-0003", "seats": [ { "seat": 0, "lobbySeat": 0, "name": "Ann", "player": "p1", "playedBy": "player" }, { "seat": 1, "name": "The House", "playedBy": "program" } ] }
```

### ← watchedGame

A game as it is now, with every card shown. For `watchGame`. It comes after each change, and last when the game is over.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `game` | [game](#game) |  |
| `players` | list of whole number | Each seat's player id on the board, by seat. |
| `board` | [board](#board) |  |

```json
{ "type": "watchedGame", "lobby": "L1", "game": "20261125-143012-0003", "players": [ 0, 1 ], "board": { "turn": 9, "phase": "MAIN1", "activePlayer": 1, "activeTeam": [ 1 ], "gameOver": false, "mulligan": false, "players": [ { "id": 1, "name": "Ann", "ai": false, "life": 17, "maxHand": 7, "priority": true, "lost": false, "counts": { "Hand": 1, "Library": 40 }, "zones": { "Hand": [], "Battlefield": [ { "id": 41, "hidden": false, "tapped": false, "controller": 1, "owner": 1, "zone": "Battlefield", "name": "Tuskguard Captain", "cost": "{2}{G}", "type": "Creature - Human Warrior", "text": "", "set": "KTK", "rarity": "Uncommon", "img": "c:Tuskguard Captain|KTK|1", "power": 2, "toughness": 5, "basePower": 2, "baseToughness": 5, "damage": 0, "sick": false } ] }, "mana": { "G": 2 }, "opponents": [ 2 ] } ], "stack": [], "combat": { "attackers": [] }, "selection": { "targets": [], "chosen": [], "actionable": [ 41 ] }, "log": [ "Ann cast Tuskguard Captain." ] } }
```

### ← modeEnded

A lobby has stopped playing your mode: its games are over, or it closed. You can forget it.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |

```json
{ "type": "modeEnded", "lobby": "L1" }
```

### ← modeAnswer

A player answered a question of yours, or left the lobby without answering. For `questions`.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `question` | text | The question's id. |
| `player` | text | The player's id. |
| `choices` | list of text or null | The ids they chose, or null when they left. |

```json
{ "type": "modeAnswer", "lobby": "L1", "question": "first", "player": "p1", "choices": [ "a" ] }
```

### → sendNote

For extension programs. Answered with `done`.

Shows players a note, or changes one with the same id. For `notes`. Players keep it until the lobby's next game starts. With no title it is taken away.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `to` | list of text | The ids of the players it is for. Everyone in the lobby unless given. *Optional.* |
| `id` | text | The note's id. |
| `title` | text | Its title. *Optional.* |
| `text` | text | What it says. *Optional.* |
| `data` | [noteData](#notedata) | *Optional.* |

```json
{ "type": "sendNote", "lobby": "L1", "to": [ "p1" ], "id": "team", "title": "You are on the blue team", "text": "Nobody else knows." }
```

### → askPlayer

For extension programs. Answered with `done`.

Asks a player to choose. For `questions`. `modeAnswer` has the answer. A question with the same id is replaced.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `to` | text | The player's id. |
| `id` | text | The question's id. |
| `title` | text | What it asks. |
| `text` | text | More about it. *Optional.* |
| `choices` | list of [modeChoice](#modechoice) | What there is to choose. |
| `min` | whole number | The fewest choices to make. 1 unless given. *Optional.* |
| `max` | whole number | The most. 1 unless given. *Optional.* |
| `data` | [noteData](#notedata) | *Optional.* |

```json
{ "type": "askPlayer", "lobby": "L1", "to": "p1", "id": "first", "title": "Which hand do you keep?", "choices": [ { "id": "a", "label": "The left one" }, { "id": "b", "label": "The right one" } ] }
```

### → setStatus

For extension programs. Answered with `done`.

Sets the line about the mode that everyone in the lobby sees (`lobby.status`), or takes it away with no text. For `status`.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `text` | text or null | The line. |
| `data` | [noteData](#notedata) | *Optional.* |

```json
{ "type": "setStatus", "lobby": "L1", "text": "Ann leads, one game to none." }
```

### → sayInLobby

For extension programs. Answered with `done`.

Says something in a lobby's chat, under a name of the mode's. For `chat`.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `name` | text | Who says it. |
| `text` | text | What to say. |

```json
{ "type": "sayInLobby", "lobby": "L1", "name": "The House", "text": "Heads!" }
```

### → keepData

For extension programs. Answered with `done`.

Has the server keep something about a lobby, so that the program still has it after a crash. It comes back in `askLobby`, `askPrepare` and `modeGame`. For `keepData`. At most 200,000 characters as JSON.

| Field | Is | |
| --- | --- | --- |
| `lobby` | [lobbyId](#lobbyid) |  |
| `data` | object | What to keep, in place of what was kept before. |

```json
{ "type": "keepData", "lobby": "L1", "data": { "wins": [ 1, 0 ] } }
```

### → endModeGame

For extension programs. Answered with `done`.

Ends a game, with the seats that win it. For `endGame`. Without any it is a draw.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `winners` | list of whole number | The seats that win. |
| `reason` | text | What Forge's log says they won by. |

```json
{ "type": "endModeGame", "game": "20261125-143012-0003", "winners": [ 0 ], "reason": "Three heads in a row" }
```

### → zoneCards

For extension programs. Answered with `zoneCards`.

Asks for the cards in a seat's zone, every face shown, in Forge's order: a library's top card first. For `changeGame`. The error is `noGame` when no game of yours has the id.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `seat` | whole number | The seat, from 0 in the order of the game's seats. |
| `zone` | [zone](#zone) |  |

```json
{ "type": "zoneCards", "game": "20261125-143012-0003", "seat": 1, "zone": "Library" }
```

### ← zoneCards

The cards in a seat's zone.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `seat` | whole number | The seat, from 0 in the order of the game's seats. |
| `zone` | [zone](#zone) |  |
| `cards` | list of [card](#card) | The cards, in order. |

```json
{ "type": "zoneCards", "game": "20261125-143012-0003", "seat": 1, "zone": "Library", "cards": [ { "id": 12, "hidden": false, "tapped": false, "name": "Forest" } ] }
```

### → setSVar

For extension programs. Answered with `done`.

Gives a card a script variable, which a card script can test for. With it, your own cards can tell cards apart by something Forge's scripts can't see. For `changeGame`.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `card` | whole number | The card's id in the game. |
| `svar` | text | The variable's name: a letter, then letters and digits. |
| `value` | text or null | Its value. `True` unless given. *Optional.* |

```json
{ "type": "setSVar", "game": "20261125-143012-0003", "card": 12, "svar": "IsRare" }
```

### → moveCard

For extension programs. Answered with `done`.

Moves a card to its owner's zone, to the top of a library. For `changeGame`.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `card` | whole number | The card's id in the game. |
| `zone` | [zone](#zone) |  |

```json
{ "type": "moveCard", "game": "20261125-143012-0003", "card": 12, "zone": "Hand" }
```

### → setHandSize

For extension programs. Answered with `done`.

Changes a seat's hand size. For `changeGame`.

| Field | Is | |
| --- | --- | --- |
| `game` | [game](#game) |  |
| `seat` | whole number | The seat, from 0 in the order of the game's seats. |
| `max` | whole number or null | Their maximum hand size now. *Optional.* |
| `starting` | whole number or null | What the maximum goes back to when an effect on it ends. *Optional.* |

```json
{ "type": "setHandSize", "game": "20261125-143012-0003", "seat": 1, "max": 5, "starting": 5 }
```
