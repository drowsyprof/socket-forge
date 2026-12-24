# src

Socket Forge's Java code. Each folder in `main/java/socketforge/` is one part of it; a new message, mode or feature goes in the folder of the part it belongs to.

| Folder | What is in it |
| --- | --- |
| [`config/`](#config) | The server's settings and secrets. |
| [`net/`](#net) | HTTP and WebSockets. |
| [`protocol/`](#protocol) | Messages in, who may send them, and which part each goes to. |
| [`players/`](#players) | Who may connect, who is connected, and what the admin does with them. |
| [`lobby/`](#lobby) | Lobbies: people, seats, decks, chat, and starting their games. |
| [`extensions/`](#extensions) | What extensions add, and their programs. |
| [`game/`](#game) | Tables, and running the matches played at them. |
| [`play/`](#play) | One seat's game: what it is shown, what it is asked and what it does. |
| [`decks/`](#decks) | Deck lists, editing and checking. |
| [`drafts/`](#drafts) | Drafting with other people, and opening boosters. |
| [`records/`](#records) | What a game leaves behind. |
| [`media/`](#media) | Card pictures, portraits, backdrops and music. |
| [`settings/`](#settings) | Forge's preferences. |
| [`solo/`](#solo) | Games the admin plays alone. Each of Forge's modes has a folder. |
| [`solo/quest/`](#soloquest) | Forge's Quest mode. |
| [`solo/conquest/`](#soloconquest) | Forge's Planar Conquest. |
| [`solo/gauntlet/`](#sologauntlet) | Forge's gauntlets. |
| [`solo/puzzle/`](#solopuzzle) | Forge's puzzles. |
| [`solo/limited/`](#sololimited) | Forge's limited events, played alone against its AI. |
| [`adventure/`](#adventure) | Forge's Adventure mode. The classes in `src/adventure/java` run inside Adventure's own process and are built only by `scripts/adventure.mjs`. |
| [`adventure/saves/`](#adventuresaves) | Adventure's save files, read without its classes or libGDX. Only the player's data is decoded; the rest is written back unchanged. |
| [`adventure/screen/`](#adventurescreen) | Streaming Adventure's screen to the app and taking its input. |
| [`forge/`](#forge) | Starting Forge without its windows, and standing in for them. |
| [`sims/`](#sims) | Forge's AI against itself, off-screen. |
| [`tools/`](#tools) | Small command-line tools. |

`main/java/forge/gui/download/` holds one class in Forge's own package, to call a Forge method that is package-private. `test/java/socketforge/` has the unit tests, in the same folders as what they test. They need no running Forge.

Classes that depend on Forge's private fields or on how a Forge class works inside say so in their class comment, with the Forge version they were written against.

## How a game is played

1. `HttpServer` (`net/`) takes a connection's messages and hands them to `Messages` (`protocol/`).
2. `Messages` checks each one against `protocol/` and its sender's role, and gives it to the part that registered for its name. `startGame` is `Lobbies`' (`lobby/`), which checks that the lobby can start and opens a `Table`. `ForgeLobbyGames` and `GameStart` (`game/`) read the seats (`SeatPlan`), find their decks (`SeatDecks`) and how the match is set up (`MatchSetup`), and ask `Games` to start it.
3. Each seat the app plays gets a `WebGuiGame` (`play/`), which is Forge's interface for one player's screen. Forge calls it to show the game and to ask questions.
4. `WebGuiGame` turns the game into JSON for that seat (`ViewJson`, which leaves out what the seat may not see), sends the prompt and questions, and waits for the answer. `Answers` checks an answer's shape before Forge gets it.
5. The app's actions (pass, play a card, attack) go through `PlayerActions` (`play/`) to Forge's input for that seat.

## Adding a message

1. Describe it in [`protocol/`](../protocol/README.md), with the role that may send it and what answers it. Then run `npm run protocol`.
2. Find the part it belongs to, and handle it in that part's `register` method: `messages.on("name", Role.PLAYER, r -> ...)`. By then its fields are there and of the right type.
3. Answer with `r.reply(...)` to the connection that asked, or `r.send(...)` to everyone on its seat. `r.error(...)` says what went wrong. A handler that sends nothing is answered with `done`. Slow work goes on another thread with `r.onOwnThread(...)`.

`ProtocolTest` fails when a described message has no handler.

## socketforge

Where it starts.

| File | What it does |
| --- | --- |
| `Main` | Starts Forge, makes every part and connects them. It holds no rules, games or messages. |
| `Host` | What `Main` offers the modes and features, so they don't reach into it. |

## config

The server's settings and secrets.

| File | What it does |
| --- | --- |
| `Config` | The settings, always ones the server can run with. |
| `Settings` | Reads, changes and saves them in `config.json`. |
| `AdminKey` | The key that makes a connection the admin's. |
| `Secrets` | Makes keys and join codes, and compares them. |
| `DataFolder` | Where all this is kept. |

## net

HTTP and WebSockets.

| File | What it does |
| --- | --- |
| `HttpServer` | The HTTP and WebSocket server (Netty): `/ws`, the routes other parts add, and the frontend. |
| `AllowedRequests` | Refuses requests from other websites. |
| `FilesToken` | The token that pictures and lists need on a server with a password. |
| `Frontend` | Serves the web files of the `frontend` setting. |

## protocol

Messages in, who may send them, and which part each goes to.

| File | What it does |
| --- | --- |
| `Messages` | Takes each message to the part that registered for it, once it has checked it. Holds the protocol version. |
| `Schema` | Reads `protocol/` and checks messages against it. |
| `Role` | Who may send a message. |
| `Request` | A message being handled, and the way to answer it. |
| `Hello` | A connection's `hello`: checks its version, lets it in, welcomes it. |
| `ServerInfo` | What the welcome says of the server and its Forge. |
| `Json` | Reads and makes the JSON of messages. |
| `WhileLoading` | Leaves out parts of a message that need Forge's data before Forge has loaded it. |

## players

Who may connect, who is connected, and what the admin does with them.

| File | What it does |
| --- | --- |
| `Door` | Decides who may connect, and who is the admin. |
| `Players`, `Player` | Everyone who has connected, by their player key. |
| `Connection` | One open connection. |
| `Pace` | How fast a connection may send. |
| `AdminMessages` | Settings, kicking, banning, the join code, and giving seats. |
| `Wire` | Writes a message to a connection. |
| `Session` | The connections on one seat. Every one gets the seat's messages and any of them can act. |

## lobby

Lobbies: people, seats, decks, chat, and starting their games.

| File | What it does |
| --- | --- |
| `Lobbies` | Every rule about lobbies: who may do what, and when. Knows no Forge, so its tests need none. |
| `Activity` | What a lobby does once it has started. The kinds are below. |
| `MatchActivity` | A match that everyone plays. |
| `DraftActivity` | A draft, which leaves the lobby with the decks. |
| `TournamentActivity` | A tournament: the matches of each round, and when the next one starts. |
| `ModeActivity` | The games of a mode whose extension has a program: what it is asked, and when. |
| `LobbyModes` | What an extension's mode asks of a lobby: its seats, its options and its decks. |
| `ModeNotes` | What the program tells each player and asks them. |
| `LobbyPrograms` | The messages that extensions' programs send. |
| `Lobby` | One lobby: its people, seats and setup, and how it looks to clients. |
| `LobbyMessages` | The messages. |
| `LobbyGames` | What lobbies need of the games they start. |
| `ForgeLobbyGames` | That, with Forge. |
| `LobbyProblem` | Why something can't be done, with the error's code. |

## extensions

What extensions add, and their programs. `docs/extensions.md` is about writing one.

| File | What it does |
| --- | --- |
| `Extensions` | The installed extensions and their modes, read once at the start. |
| `Manifest` | An `extension.json`, checked. |
| `ExtensionMode`, `ModeOption` | A mode, and what its leader chooses about it. |
| `ExtensionContent` | Puts cards and sets beside Forge's, and finds pictures. |
| `AddedCard` | A card that a program made for one game. |
| `RulesSets` | The sets whose cards aren't for decks. |
| `Programs` | What the programs are asked and told, and their keys. |
| `ProgramProcess` | One running program: starting it, and starting it again. |
| `BadExtension` | Why the server doesn't start with an extension. |

## game

Tables, and running the matches played at them.

| File | What it does |
| --- | --- |
| `Table` | One game and its seats. Socket Forge can run several at once (see `docs/multi-table.md`). |
| `Tables` | Every table, and which seat of which table each connection is on. |
| `GameStart` | A setup from a message, made into decks and rules, and then a game. |
| `Games` | Starts games, goes on to a match's next one, and ends them. |
| `MatchRun` | A match of several games: the decks and setup its next game uses again. |
| `MatchSetup` | How a match is set up: variants, teams, rules, portraits. Builds each seat's player as Forge's lobby does. |
| `MatchTuning` | Starting life, cards and ante that one of Forge's modes sets for its matches. |
| `MatchScore` | The running score of a match of several games. |
| `LobbyMatch` | Best-of-1, 3 or 5, and sideboarding between games. |
| `SeatPlan` | Reads a setup's seats: deck, human or AI, name, time limits, team options. |
| `SeatLooks` | The name and picture each seat plays under. |
| `SeatDecks` | The deck each seat plays: from the catalog, from a list, or a random one. |
| `AddedCards` | The cards that an extension's program made for one game, as Forge's cards. |
| `SeatStart`, `SeatStarts` | Per-seat starting setup (hand size, life, cards in play or in the command zone) and applying it to Forge's player. |
| `Variants` | Forge's variants (Archenemy, Planechase, Vanguard, Momir) and which can be combined. |
| `GameRulesChoice` | Rules Forge keeps as preferences (mulligan rule, undo, AI cheating) for one game. |
| `SharedRules` | Lets games at the same time have different rules that Forge keeps once for all games. |
| `OneAtATime` | A value the whole program shares, for one game at a time. |
| `DeckLegality` | Turns Forge's "enforce deck legality" preference off for a match that allows illegal decks. |
| `AiProfiles` | Forge's AI profiles. |
| `PuzzleStart` | A puzzle to play. |
| `SetupFailure` | Tells every seat when a game fails as Forge starts it. |
| `WatchedMatch` | An AI-only match one connection watches. |
| `GameTools` | An extension's tools on a running game (look in a zone, move a card). |
| `GameHooks` | What a table tells an extension's mode: the first turn, and each change of the board. |
| `MatchArt` | The pictures and music the game state carries. |

## play

One seat's game: what it is shown, what it is asked and what it does.

| File | What it does |
| --- | --- |
| `WebGuiGame` | Forge's interface for one player's screen. Sends state, prompts and questions, and waits for answers. |
| `ViewJson` | Turns Forge's view of the game into JSON for one seat, hiding what that seat may not see. |
| `Waiting` | What a seat is doing, as the other players may see it (choosing blockers, paying a cost...). |
| `Answers` | Checks an answer's shape (indexes, counts, numbers in range) and gives Forge's default answer for a seat out of time. |
| `ActionThread` | Which thread runs an app's action, so a question doesn't block Forge's UI loop in Adventure. |
| `PlayerActions` | `act` and `answer`: each action is a click in Forge's own client. |
| `Personal` | How a person likes to play: their stops and prompts. |
| `DecisionEnded` | Tells a seat its decision is over when Forge doesn't. |
| `DiceRolls` | Who rolled which dice. |
| `ExileStatus` | Why an exiled card is waiting to be played or to come back. |
| `LibraryTop` | The top card of a library, when the seat may see it. |
| `ManaToPay` | The most mana a seat can pay right now for the number Forge asks for. |
| `Mulligans` | What keeping the hand leaves the player with, under each mulligan rule. |
| `SeatPrompts` | Each seat's own prompt settings (what ends a yield, when to order cards going to the graveyard). |
| `SeatYieldPrefs` | Forge yield settings fixed for every seat, so Forge doesn't pass on its own. |
| `Yields` | The `yield` action: pass until end of turn, until the stack is empty, or until a step. |

## decks

Deck lists, editing and checking.

| File | What it does |
| --- | --- |
| `DeckCatalog` | The deck list: Forge's preconstructed decks, the player's decks, campaign decks. Picks random decks. |
| `DeckEditing` | The deck editor's messages: card search, opening, checking, saving and deleting decks. |
| `DeckFacts` | A deck's facts for an app's own rules: kind, tags, Forge's checks and its cards. |
| `DeckFiles` | Where the player's decks live in Forge's decks folder, and their ids. |
| `DeckFormats` | Forge's formats a deck can be checked against, and the game type each plays as. |
| `DeckLines` | Command-line tool: every deck in a folder, line by line, as JSON. |
| `DeckMessages` | The deck list and the deck editor's messages. |
| `DeckSections` | Checks the shape of a deck's sections as the app sends them. |
| `DeckText` | Decklists as text, through Forge's own importer and export. |
| `CardFacts` | A card's facts in Forge's terms: types, keywords, legality, printings. |
| `CardQuery` | What the card list (`/cards.json`) says of each card. |
| `KeyCardChoice` | Which card stands for a deck in a gallery. |
| `LimitedPool` | What a limited deck may hold: its pool and any number of basic lands. |
| `IllegalDeck` | Thrown when a deck isn't legal for the format. |

## drafts

Drafting with other people, and opening boosters.

| File | What it does |
| --- | --- |
| `DraftTable` | The people at a draft: whose pick it is, time limits, and what happens when someone is away. Knows no Forge. |
| `Draft`, `DraftedDeck` | What a lobby needs of a draft, and of the decks that come out of it. |
| `ForgeDraft` | Both, with Forge. |
| `ForgePod` | The packs, on Forge's `BoosterDraft`. |
| `DraftChoices` | What can be drafted. |
| `DraftPass` | Which way packs go. |
| `DraftPlan` | A draft's setup, and the answers it gives to Forge's questions. |
| `Boosters` | Opening boosters as Forge's draft opens them. |

## tournaments

| File | What it does |
| --- | --- |
| `TournamentPlan` | Pairings, results and standings. Knows neither Forge nor lobbies. |

## records

Saved games.

| File | What it does |
| --- | --- |
| `GameId` | A game's id. |
| `GameRecorder` | Takes from Forge what is saved of a game: seats, decks, boards, result and log. |
| `SavedGames` | Keeps it in files, on a thread of its own. |
| `SavedGameMessages` | The messages, and who may see which game. |

## media

Card pictures, portraits, backdrops and music.

| File | What it does |
| --- | --- |
| `CardImages` | Serves `/img` from Forge's image cache and has Forge's fetcher download what is missing. |
| `ImageDownloads`, `ImageScope` | Forge's "Download card images", run for the app. |
| `PackImages` | Booster pack pictures from Forge's list. |
| `TokenImages` | Token printings and pictures, and the printing a deck chose for each token. |
| `ForgeImageFiles` | Where Forge's download saves a picture, and which URLs it tries. |
| `Portraits` | Forge's player avatars, cut from its skin's sprite sheet. |
| `MediaRoutes` | The addresses pictures and music are at. |
| `Backdrop`, `Music` | Adventure's backdrops and music tracks, served for an app's own use. |

## settings

Forge's preferences.

| File | What it does |
| --- | --- |
| `ForgeSettings` | Forge's preferences as Socket Forge offers and changes them. |
| `HostOptions` | Forge preferences the app's options screen sets (ante, card art, image language). |
| `PerThreadMap` | Preferences that a game's thread can have its own values of (undo). |
| `HostPrefs` | Forge preference changes kept in memory only, never written to Forge's file. |

## solo

Games the admin plays alone.

| File | What it does |
| --- | --- |
| `SoloGames` | A game against Forge's AI at the main table, outside its modes. |

## solo/quest

Forge's Quest mode.

| File | What it does |
| --- | --- |
| `Quest` | Quest mode on Forge's own quest saves: what every screen shows and changes. |
| `QuestBracket` | A Quest Draft tournament's bracket. |
| `QuestMatch` | A quest match being played. |
| `QuestOptions` | A new quest's options. |
| `QuestRunner` | Its messages, and playing its matches. |

## solo/conquest

Forge's Planar Conquest.

| File | What it does |
| --- | --- |
| `Conquest` | Planar Conquest on Forge's own saves. |
| `ConquestRules` | The parts of Conquest that Forge leaves to its own screens. No Forge objects. |
| `ConquestRunner` | Its messages, and playing its battles. |

## solo/gauntlet

Forge's gauntlets.

| File | What it does |
| --- | --- |
| `GauntletProgress` | What happens to a gauntlet after each game. No Forge objects. |
| `GauntletRunner` | Starting, playing and recording them. |
| `Gauntlets` | Forge's gauntlets on disk. |

## solo/puzzle

Forge's puzzles.

| File | What it does |
| --- | --- |
| `PuzzleFiles` | The puzzles in Forge's puzzle folder. |
| `PuzzleRunner` | Starting one. |

## solo/limited

Forge's limited events, played alone against its AI.

| File | What it does |
| --- | --- |
| `Limited` | Forge's Sealed, booster draft and Winston draft events, kept as Forge keeps them. |
| `LimitedRun` | A run of games against an event's AI decks. |
| `LimitedRunner` | Making an event and playing its rounds. |
| `SealedRunner` | Sealed and Jumpstart games dealt by Forge's Sealed generator. |

## adventure

Forge's Adventure mode. The classes in `src/adventure/java` run inside Adventure's own process and are built only by `scripts/adventure.mjs`.

| File | What it does |
| --- | --- |
| `AdventureDuels` | Adventure's duels, when Adventure runs this process. |
| `AdventureLauncher` | Starts Adventure in its own process when the app asks. |
| `DuelPictureUrls` | URLs for an Adventure duel's pictures. |
| `AdventureMain` | Starts Forge's Adventure app with a Socket Forge in the same process. |
| `DuelArt` | The duel's backdrop and portraits, served at `/adventure/art`. |
| `DuelBridge` | Hands a duel's human seat to the app; called from the patched `DuelScene`. |
| `SaveAndQuit` | Saves the open game and quits, when the main server asks. |
| `ScreenStream` | Hides Adventure's window and streams its screen at `/adventure/screen`. |

## adventure/saves

Adventure's save files, read without its classes or libGDX. Only the player's data is decoded; the rest is written back unchanged.

| File | What it does |
| --- | --- |
| `Campaign` | The decks in the player's Adventure saves, read and written outside Adventure. |
| `AdventureOpen` | Whether Socket Forge's Adventure is running, so a save isn't written under it. |
| `AdventureSaveFile` | Reads and writes one save file. |
| `AvatarAtlas` | Adventure's portrait sheet. |
| `Ownership` | Whether a deck uses only cards the character owns. |
| `SaveStreams`, `SaveData`, `SaveHeader` | Stand-ins for Forge's serialized classes. |

## adventure/screen

Streaming Adventure's screen to the app and taking its input.

| File | What it does |
| --- | --- |
| `Frames` | Encodes frames as an MJPEG stream. |
| `IdlePacing` | When the stream lets Forge stop drawing. |
| `ScreenInput` | Turns the app's mouse and key events into the window events libGDX expects. |

## forge

Starting Forge without its windows, and standing in for them.

| File | What it does |
| --- | --- |
| `AppDirs` | Builds the copy of Forge's `res/` folder that Forge reads, made of links, or takes an app's own (`SOCKET_FORGE_FORGE_INSTALL`). |
| `ForgeRuntime` | Starts Forge once per process, with no windows. |
| `HeadlessGui` | Forge's platform interface with no windows or sound. Runs one thread in place of Swing's, as Forge's input code expects. |
| `UiThread` | Runs work on Forge's UI thread. |
| `SetupAsker` | Sends the questions Forge asks while setting up a mode (pick a block, a packet) to the app. |
| `Stubs` | Do-nothing stand-ins for Forge screen interfaces that Forge's mode code expects. |

## sims

Forge's AI against itself, off-screen.

| File | What it does |
| --- | --- |
| `AiMatches` | AI-only matches and single games played off-screen, as Forge's match simulator plays them. |
| `AiSims` | Command-line tool: Forge's AI plays every pair of decks many times, and writes each game as JSON lines. |
| `SimPlan` | An `AiSims` run's options and games. |
| `AiPlayFailures` | The cards Forge's AI chose to play and couldn't pay for. |

## tools

Small command-line tools.

| File | What it does |
| --- | --- |
| `FindCard` | Says whether Forge knows each named card. |
| `OpenBoosters` | Opens the named special boosters and prints them. |
| `SmokeTest` | Plays one game between two Forge AIs (`mvn -q exec:java`). |
