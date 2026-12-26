# Architecture

This document answers the seven questions of the planning phase and explains where to find things in the code.

## 1. The environment

- Minecraft 1.21.11 with Fabric, Java 21, Mojang mappings through Fabric Loom (`net.fabricmc.fabric-loom-remap`).
- The mod is client-only (`"environment": "client"`). Nothing is registered in Minecraft's registries: no block, item,
  entity or packet type. So it works on every server, including vanilla ones, and nobody needs anything on the server.
- Rendering in 1.21.11 has two steps: state is extracted first and drawn later. The mod follows this. Boards collect their
  state in `WorldRenderEvents.END_EXTRACTION` and submit geometry in `BEFORE_ENTITIES`, always with Minecraft's own render
  types and pipelines. No vanilla rendering code is replaced.

## 2. Dependencies

| Library | Where | Why |
|---|---|---|
| Fabric Loader 0.18.4+, Fabric API | mod | Events, key bindings, client commands |
| Stockfish 11 | mod, separate process | Engine; licensing in `THIRD_PARTY.md` |
| Java-WebSocket 1.6.0 | server, nested in the mod JAR | WebSocket server, also for hosting from inside the game |
| Gson | core, server | Protocol and saved files; part of Minecraft |
| JUnit, Fabric client gametest API | tests | Unit tests and tests inside a real client |

The interface does not use a UI library. `client/gfx` draws text (Inter, rendered from the font file), vector icons,
rounded shapes, shadows and charts in one batch; `client/ui` adds buttons, lists, fields and pages on top.

## 3. Modules

```
core/     Pure Java, no Minecraft. Usable and tested on its own.
  chess/      Rules (bitboards), SAN, PGN, FEN, clocks, time controls
  engine/     UCI process, bundled Stockfish, built-in Java engine, job queue
  analysis/   Game review: classification, accuracy, performance   -> ANALYSIS.md
  coach/      Weaknesses, explanations in words, exercises, advice -> AI.md
  bots/       The ten champions, difficulty levels, repertoires    -> AI.md
  opening/ puzzles/ training/ library/   Explorer, puzzles, drills, saved games
  rating/     Glicko-2
  chesscom/   Client for Chess.com's Published Data API
  protocol/   Messages between mod and chess server                -> PROTOCOL.md
  direct/     Messages of Direct Link                              -> PROTOCOL.md
server/   The chess server: login, matchmaking, live games, ratings, world rooms, storage -> SERVER.md
mod/      The Fabric mod
  client/game/     Running games as the interface sees them (local, AI, online, replay)
  client/online/   Connection to a chess server, Direct Link, hosting from inside the game
  client/world/    Boards in the world: models, rendering, picking, seats, panels
  client/ui/       Toolkit and the twelve pages of the menu
  client/gfx/      Canvas, fonts, vector art, batching
engines/  Source code of the bundled Stockfish
tools/    Scripts that generated the data, textures and sounds
```

Every game, wherever it comes from, is a `BoardSource`. A board in the world and the board on the screen show such a source,
so an AI game, an online game, a replay or a Chess.com game all look and behave the same in both places.

## 4. Technical limits and what was done instead

| Limit | Solution |
|---|---|
| A client-side mod cannot add blocks to a server's world. | Boards are objects of the mod at a place in the world. They are saved per world and can be shared with other mod users. Players without the mod do not see them. |
| Minecraft clients cannot talk to each other. | A small chess server passes messages on (`SERVER.md`). Without one, *Direct Link* plays over private messages (`/msg`) on the same Minecraft server. |
| A client cannot make its player sit on a server. | Sitting moves only the camera. Mod users see each other sitting; the server and other players see a player standing at the board. |
| Chess.com does not offer running live games or making moves in its public API. | Finished games appear as soon as Chess.com publishes them; running Daily games are followed move by move. |
| Real champions cannot be reproduced. | Style profiles choose between moves of similar strength, on top of the openings these players really used. |

## 5. Multiplayer

- **Chess server** (worldwide): a WebSocket server in this repository. It checks every move, keeps the clocks, pairs players,
  calculates ratings and stores results. It can run standalone, in Docker, or inside the game (*Online Multiplayer → Host
  your own server*). There is no public server that belongs to this project, so somebody has to run one.
- **World rooms**: players who are connected to the same chess server *and* stand in the same Minecraft world see each
  other's boards. The chess server only gets a hash of world seed and dimension, not the address of the Minecraft server.
- **Direct Link**: friendly games between two players of one Minecraft server without any other infrastructure. Every move
  is a readable private message such as `[UChess] 2. Nf3 {k3f9 2 g1f3 5912}`. Both clients check the moves.
- **Ranked** games are only created by matchmaking (or as the rematch of such a game) and need a Minecraft account that was
  verified with Mojang.
  **Friendly** games (invitations, boards in the world, Direct Link, guests) never touch a rating.

## 6. Stockfish

The JAR contains executables for Windows, Linux and macOS (x64 and arm64). The right one is copied to
`.minecraft/ultimatechess/engine` and started when it is needed. It runs with normal user rights as an own process, answers
on standard input and output, and is stopped after 90 seconds without work. Two independent instances exist at most: one for
playing and hints, one for reviews. If a program cannot be started, a smaller engine written in Java takes over. Another UCI
engine, for example a current Stockfish with NNUE, can be set in *Settings → Engine and coach*.

During online games engine, hints and coach are switched off.

## 7. Chess.com

Only the [Published Data API](https://support.chess.com/en/articles/9650547-what-is-the-pubapi-and-how-do-i-use-it) is used.
It needs no login, so the mod never asks for a password. Requests are sent one after the other with a descriptive User-Agent,
unchanged data is answered from the cache (ETag, Last-Modified), a 429 answer leads to a pause, and answers younger than a
minute are reused. News are only checked while the Chess.com page or a Chess.com board is being looked at, at most every two
minutes. Running games are not analysed, because that would be cheating.

## Saved data

Everything is in `.minecraft/ultimatechess`:

| Name | Content |
|---|---|
| `settings.json`, `boards.json` | Settings, boards placed in worlds |
| `coach.json`, `puzzles.json` | What the coach remembers, puzzle rating, exercises from your own mistakes |
| `games/games.jsonl`, `games/reviews/` | All games (one JSON object per line) and their reviews |
| `export/` | PGN files you exported |
| `engine/` | The unpacked Stockfish executable |
| `hosted-server/` | Data of a chess server hosted from inside the game |

JSON files are written to a temporary name first and then moved, and a damaged file is kept as `*.broken` instead of being
lost. The mod contains no keys, passwords or tokens.

## Threads

Chess logic of the interface runs on Minecraft's client thread. Engine jobs, Chess.com requests and network messages have
their own daemon threads and hand results over with `Minecraft.execute`. No thread is busy while no chess is being played.
