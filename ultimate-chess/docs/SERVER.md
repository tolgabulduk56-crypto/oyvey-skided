# Running a chess server

Playing with people elsewhere needs a server that both sides can reach. This project does not operate a public one. There are
three ways to get one:

| Way | For | Effort |
|---|---|---|
| *Online Multiplayer → Host your own server* in the game | You and some friends, as long as your game is open | One click; for players outside your network a port forwarding (TCP 27960) |
| Standalone JAR | Always online, on any computer with Java 21 | One command |
| Docker | Always online, on a rented server | Two commands |

Players enter the address under *Settings → Online → Chess server* or use `/chess connect <address>`.

## Standalone

    ./gradlew :server:serverJar
    java -jar server/build/libs/ultimate-chess-server-1.0.0.jar

## Docker

    ./gradlew :server:serverJar
    docker build -t ultimate-chess-server server
    docker run -d --name chess -p 27960:27960 -v chess-data:/data ultimate-chess-server

## Settings

All settings are environment variables. There are no passwords or keys to configure.

| Variable | Default | Meaning |
|---|---|---|
| `UCM_NAME` | `Ultimate Chess` | Name shown to the players |
| `UCM_HOST`, `UCM_PORT` | `0.0.0.0`, `27960` | Address and port to listen on |
| `UCM_DATA` | `server-data` | Folder for players, ratings and games |
| `UCM_REQUIRE_ACCOUNTS` | `false` | `true` turns guests away |
| `UCM_PUBLIC_HOST` | empty | Host name of the server, for example `chess.example.com`. Other names are refused. Recommended for public servers |
| `UCM_TRUST_PROXY` | `false` | Take the players' addresses from `X-Forwarded-For`. Must be `true` behind a reverse proxy and `false` without one |
| `UCM_MAX_CONNECTIONS` | `2000` | Connections in total |
| `UCM_MAX_PER_ADDRESS` | `8` | Connections per address |
| `UCM_HEALTH_PORT` | `0` (off) | Port of the status page `http://…/health` |

The server needs outgoing HTTPS to `sessionserver.mojang.com` to verify accounts. Without it only guests can play.

## Encryption

Use TLS on the internet. The server itself speaks plain WebSocket, so put a reverse proxy in front of it. The proxy must keep
the `Host` header, because the login depends on it.

Caddy (gets the certificate by itself):

    chess.example.com {
        reverse_proxy 127.0.0.1:27960
    }

nginx:

    location / {
        proxy_pass http://127.0.0.1:27960;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $remote_addr;
        proxy_read_timeout 120s;
    }

Start the server with `UCM_HOST=127.0.0.1 UCM_TRUST_PROXY=true UCM_PUBLIC_HOST=chess.example.com`. Players then only type
`chess.example.com`. The mod uses `wss://` for names without a port, and `ws://` for local addresses and `host:port`. It shows
a warning while a connection is not encrypted.

## Ratings and fair play

- Glicko-2 with start rating 1200, deviation 350, volatility 0.06 and tau 0.5. Every ranked game is a rating period of its own.
  The deviation grows again while somebody does not play. Bullet, Blitz, Rapid and Classical are separate.
- The category follows from *base time + 40 × increment*: below 3 minutes Bullet, below 10 Blitz, below 30 Rapid, otherwise
  Classical.
- A rating is marked as provisional until its deviation is 110 or less. The leaderboard lists reliable ratings with at least
  five ranked games.
- Matchmaking accepts a rating difference of 40 plus the deviation, and 15 points more for every second of waiting (900 at most).
- **Ranked games only come from matchmaking** or from the rematch of such a game. Invitations, boards in the world and games of
  guests are always friendly, and friendly games never reach the rating code.
- Against manipulation: verified accounts, no ranked games between two players of the same address, at most three ranked games
  per pair and day, a break of 15 minutes for players who abort three ranked games, or resign them within the first ten half-moves, within six hours, and all moves and clocks are checked by the
  server.
- Engine assistance from other programs cannot be ruled out. The mod switches its own engine off during online games.

## Data

`UCM_DATA` contains the players with their ratings and all finished games as JSON. Addresses are only kept in memory, as a hash
with a random salt, to recognise several players of one household. Back up the folder to keep the ratings.
