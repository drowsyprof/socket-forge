# How tables work

Socket Forge can play several Forge games at once, each at its own table.

- **Table 0 is the main table.** The admin's own games (`startSoloGame`), and Forge's own modes (Quest, Planar Conquest, gauntlets, puzzles, limited events, Adventure's duels), play there, so only one of those runs at a time.
- **A lobby's match gets a new table.** It stays open after the match, so that everyone can look at the final board, until the lobby starts something else or closes. A new one each time means that nobody ever sees the last match's state on a seat that was someone else's.
- **Each match of a tournament with a player in it has a table**, until the next round starts.
- **A tournament's matches between two of Forge's AIs** have none. They are played out of sight, one after another (`AiMatches`).

`Table` holds everything that belongs to one game: each seat's `WebGuiGame` and `Session`, the seat plan, the Forge match, deck names and art. Every game has an id of its own (`GameId`), made from when the server started and a count, so ids sort in the order the games started.

## Connections and seats

A player is on one seat of one table at a time, or on none. All their connections are there with them. `Tables` keeps this: each seat is a `Session`, which holds its connections, and `Player.at` is the player's seat. A player without a seat has a `Session` of their own (`Player.home`), so there is always one to answer through. The admin takes the main table's first seat on arriving.

When a match's table closes, its players go back to the main table's seats they came from. They hear `seated` whenever their seat changes.

## Rules that Forge keeps once for all games

Forge reads the mulligan rule, filtered opening hands, undo and how its AI sideboards from its preferences, which are one set for the whole program. `SharedRules` sets them for each game right before Forge reads them, so that two lobbies can play by different ones. Undo is set for the game's own thread only. Games with different rules deal their opening hands one after the other, which takes a fraction of a second. Its comment says when that is.

## Threads

- Netty's threads read messages. They shouldn't wait on Forge.
- All tables share one Forge UI thread (`HeadlessGui`), as Forge's own client has one. Work there has to be short.
- Games are started on two threads: one for lobbies, and one for the admin's own games. Forge asks the admin questions while it sets one of those up, and a lobby shouldn't have to wait for the answers.
- The lobbies' timer calls `Lobbies.tick` every second. That is where a draft's time runs out.
- Saved games are written and read on a thread of their own, so that no game waits for the disk.
- Each game runs on a thread of its own, where Forge's AI also thinks. When Forge asks a player something, that game's thread waits for the answer.

`ActionThread` says which thread each action runs on.
