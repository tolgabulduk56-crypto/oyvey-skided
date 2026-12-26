# Protocols

## Chess server

One JSON object per WebSocket text frame. The field `t` holds the message name; the other fields are those of the records in
`core/protocol/ClientMessage.java` and `core/protocol/ServerMessage.java`, where every message is described.

- Protocol version: 1. Clients send at most 8 KiB per frame, servers at most 512 KiB.
- A client may send 40 messages at once and 12 per second on average. Unknown or malformed messages end the connection.

### Login

1. Client: `Hello {protocol, mod, name, guest}`.
2. Guests are done: `Welcome` with the name `~name`. Guests play friendly games only.
3. Everybody else gets `Challenge {serverId}` with a random value.
4. The client calculates `SHA-1("ultimate-chess-login|" + host + "|" + serverId)`, where *host* is the name of the chess server
   it is connected to, and registers this value with Mojang's session service, exactly as if joining a Minecraft server.
5. Client: `Authenticate`. The server asks Mojang whether this account registered the value it calculated from its own `Host`
   header, and answers with `Welcome` or a fatal `Problem`.

The access token never leaves the client's connection to Mojang. The value depends on the host name, so a dishonest chess
server cannot use the proof to join a Minecraft server or to log in at another chess server.

### Games

`Seek` or `Invite`/`AnswerInvite` lead to `Game`, the complete state. Then follow `Move` (client) and `Moved` (server, to
everybody who watches), until `Ended`. Moves carry the half-move number, so a repeated message does no harm. The server is
the only authority: it checks legality and turn, keeps the clocks and decides results. After a lost connection a player has
60 seconds to come back and receives `Game` again.

### World rooms

`JoinRoom` takes a SHA-256 hash of the world's (already hashed) seed and dimension. The server answers with the boards of
that room and reports changes. Owners send `PutBoard`, `RemoveBoard` and `ShowDemo` (a game against the computer or a replay,
only to look at). Everybody may `Sit`; when both seated players send the same time control in `Ready`, a friendly game starts.

## Direct Link

For two players of one Minecraft server without a chess server. Messages are normal private messages (`/msg`): readable text
and the data in braces, for example

    [UChess] Chess? 5+0, you play White. Needs the Ultimate Chess mod. {k3f9 invite Bob 300+0 w}
    [UChess] 2. Nf3 {k3f9 2 g1f3 5912}

The first four characters identify the game. A move holds half-move number, UCI move and remaining clock time in tenths of a
second. The mod hides these messages from the chat.

- Nothing is sent before the player starts or accepts a game, and never faster than one message per 1.3 seconds, so spam filters
  of Minecraft servers are not triggered.
- The own copy of each message that the Minecraft server shows works as a receipt. Without it the message is repeated up to
  three times. After a gap one side sends `sync`, and the other one repeats the last move.
- Both clients check legality. Each side is responsible for its own clock; the other side claims a loss on time only after
  twelve seconds of grace. There is no referee, so these games are always friendly.
