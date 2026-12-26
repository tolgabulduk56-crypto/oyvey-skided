# Ultimate Chess

A complete chess world inside Minecraft 1.21.11 (Fabric): physical 3D boards, ten AI champions, free game review, a coach that
explains mistakes in words, puzzles, ranked online play and Chess.com replays. **Client-side only**: nothing has to be installed
on a Minecraft server.

![Playing at a wooden board](docs/images/wooden.jpg)

| | |
|---|---|
| ![Electric board](docs/images/electric.jpg) | ![Game Review](docs/images/review.jpg) |
| ![Chess Coach](docs/images/coach.jpg) | ![Champions](docs/images/champions.jpg) |

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) 0.18.4 or newer for Minecraft 1.21.11.
2. Put these two files into `.minecraft/mods`:
   - [Fabric API](https://modrinth.com/mod/fabric-api) for 1.21.11 (built with 0.141.3)
   - `ultimate-chess-mc1.21.11-1.0.0.jar`
3. Start the game and press **K**. All keys can be changed under *Options → Controls → Key Binds → Ultimate Chess*.

Stockfish is included for Windows, Linux and macOS. Nothing else has to be downloaded.

## First steps

| I want to … | How |
|---|---|
| put a board into the world | *Play Chess → Place*, or `/chess place wood`, `electric` or `chesscom` with an optional size from 1 to 8. Scroll turns it, sprint + scroll resizes it, right click places it |
| play at a board | Look at it: a panel with buttons appears. *Sit*, then click a piece and a square |
| play against a champion | *Champions*, or *AI champion* on a board |
| play against somebody on the same Minecraft server | *Invite a player* on a board, or `/chess invite <player> [minutes] [increment]`. Works without any other server through private messages |
| play against people worldwide | Enter a chess server under *Settings → Online*, then *Online Multiplayer*. See [docs/SERVER.md](docs/SERVER.md) |
| see my Chess.com games | *Chess.com*, then type your user name. No password |
| understand a game | Every finished game is analysed. Open *Game Review* |

Commands: `/chess`, `/chess open <page>`, `place`, `invite`, `accept`, `decline`, `connect [address]`, `disconnect`.

## Implemented features

**Boards**
- Wooden board: eight woods and stones, three piece styles (Staunton, Modern, Blocky) and free colors, sizes from 1 to 8 blocks,
  stools, captured pieces beside the board
- Electric board: glowing squares, floating pieces, light effects, free glow color
- Chess.com board: green tournament look, shows your games from Chess.com
- Move by pointing and clicking, seated or standing; last move, legal moves, check and turn are shown on the board; animated
  moves and captures; name and clock panels; readable from far away with simpler models and large diagrams, plus an *enhanced
  visibility* mode
- All rules: castling, en passant, promotion, check, checkmate, stalemate, repetition, 50 moves, insufficient material

**Playing**
- Ten champions with own style, repertoire, profile and six levels (simulated 800 to 2800) – [how they work](docs/AI.md)
- Two players at one computer, two players of one Minecraft server (Direct Link), or online
- Bullet 1+0 2+1, Blitz 3+0 3+2 5+0 5+3, Rapid 10+0 10+5 15+10, Classical 30+0, custom times and no clock

**Online** (with a chess server)
- Matchmaking, ranked and friendly games, invitations, rematches, spectating, game history, profiles
- Glicko-2 ratings for Bullet, Blitz, Rapid and Classical with history graph, highest rating and leaderboards
- Shared boards: other mod users in the same world see your boards, sit down opposite you or watch
- Friendly games never change a rating; the type is shown before every game

**Learning**
- Free, unlimited Game Review: ten move classes, accuracy, average centipawn loss, phases, performance rating, evaluation graph,
  best lines and alternatives – [how it works](docs/ANALYSIS.md)
- Coach with four levels: what, why, better move, how to recognise it, exercise; dashboard with recurring weaknesses and progress
- 13,152 puzzles with rating, themes and a daily puzzle; exercises from your own mistakes, repeated until they stick
- Training for checkmates, endgames and openings against the engine
- Opening Explorer with 3,865 named lines, master statistics and your own results
- Game Library: every game is saved; search, filters, replay, PGN import (also by dropping a file) and export

**Chess.com** (official public API)
- Ratings and statistics, finished games with replay and review, running Daily games move by move

## What needs infrastructure

| Feature | Needs |
|---|---|
| Matchmaking, ranked games, leaderboards, shared boards, spectating other players | A chess server that both players can reach: the one in `server/`, hosted from inside the game, as JAR or with Docker. **This project does not operate a public server** |
| Ranked games | Additionally Mojang's session service, to verify the Minecraft account |
| Chess.com page and board | Chess.com's public API |
| Direct Link | Only a Minecraft server that allows `/msg` |
| Everything else | Nothing. It works offline |

## Known limits

- Boards are objects of the mod, not blocks. Players without the mod do not see them.
- **Running live games of Chess.com cannot be shown**, and moves cannot be sent to Chess.com, because its public API offers
  neither. Finished games appear when Chess.com publishes them.
- The strength of the champions is simulated and approximate, above all at Master and Legend.
- Stockfish 11 is used because it is small and needs no network file. A newer engine can be set in the settings.
- The engine was run on Linux only during development. The Windows and macOS builds come from the same source, but have not been
  started on real machines yet. If one does not start, the built-in Java engine takes over, and *Settings → Engine and coach →
  Test the engine* shows which one is used.
- Not tested together with Sodium or Iris. The mod only uses Fabric's rendering events and Minecraft's own render types.

## Build

Requires Java 21.

    ./gradlew build                     # everything, with unit tests
    ./gradlew :mod:remapJar             # mod/build/libs/ultimate-chess-mc1.21.11-1.0.0.jar
    ./gradlew :server:serverJar         # server/build/libs/ultimate-chess-server-1.0.0.jar

Tests in a real client (they need a display; on a server use `xvfb-run`):

    UCHESS_SCENES=play,table ./gradlew :mod:runClientGameTest          # development client
    UCHESS_SCENES=multiplayer ./gradlew :mod:runProductionClientTest   # the finished JAR

Scenes: `play`, `pages`, `settings`, `online`, `chesscom`, `table`, `boards`, `multiplayer`. Run them one at a time with
`runProductionClientTest`.

## Documentation

- [Architecture](docs/ARCHITECTURE.md): modules, technical limits, how multiplayer, Stockfish and Chess.com are connected
- [Game analysis](docs/ANALYSIS.md) · [AI opponents and coach](docs/AI.md) · [Protocols](docs/PROTOCOL.md) ·
  [Running a chess server](docs/SERVER.md)

## License

MIT, see `LICENSE`. Stockfish and other parts have their own licenses, see [THIRD_PARTY.md](THIRD_PARTY.md).
