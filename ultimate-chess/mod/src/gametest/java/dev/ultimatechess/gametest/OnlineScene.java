package dev.ultimatechess.gametest;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.online.Invitation;
import dev.ultimatechess.client.online.OnlineSession;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.server.AccountVerifier;
import dev.ultimatechess.server.ChessServer;
import dev.ultimatechess.server.FileStorage;
import dev.ultimatechess.server.ServerConfig;
import dev.ultimatechess.server.Storage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;

/** The client against a real chess server, with other players scripted by the test. */
@SuppressWarnings("UnstableApiUsage")
final class OnlineScene {
    private static final String[] NAMES = {"QueenSac", "Rook_Lifter", "EndgameElla", "PinnedPawn", "CastleEarly", "ForkMaster", "Zwischenzug", "Passed_Pawn", "Fianchetto", "BlitzBarn", "TempoTom", "GambitGwen"};

    private final ClientGameTestContext context;
    private final Consumer<String> shot;

    OnlineScene(ClientGameTestContext context, Consumer<String> shot) {
        this.context = context;
        this.shot = shot;
    }

    static ChessServer start(Path data, String me) {
        try {
            Files.createDirectories(data);
            seed(data, me);
            ServerConfig config = new ServerConfig("Test server", "127.0.0.1", 0, data, false, true, 50, 50, 0, "");
            ChessServer server = new ChessServer(config, new FileStorage(data), (name, id) -> CompletableFuture.completedFuture(new AccountVerifier.Account("id-" + name.toLowerCase(Locale.ROOT), name)));
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Players with some history, as they would exist after a few weeks. */
    private static void seed(Path data, String me) throws IOException {
        Random random = new Random(5);
        long now = System.currentTimeMillis();
        StringBuilder players = new StringBuilder();
        for (int i = 0; i <= NAMES.length; i++) {
            String name = i == NAMES.length ? me : NAMES[i];
            double rating = i == NAMES.length ? 1240 : 1950 - i * 70 + random.nextInt(40);
            StringBuilder ladders = new StringBuilder();
            for (String c : new String[]{"BLITZ", "RAPID"}) {
                StringBuilder history = new StringBuilder();
                double r = rating - 220;
                for (int k = 0; k < 30; k++) {
                    r += (rating - r) / (30 - k) + random.nextInt(41) - 20;
                    history.append(k == 0 ? "" : ",").append(Math.round(k == 29 ? rating : r));
                }
                ladders.append(ladders.isEmpty() ? "" : ",").append(String.format(Locale.ROOT, "\"%s\":{\"rating\":%.1f,\"deviation\":62.0,\"volatility\":0.06,\"highest\":%d,\"wins\":%d,\"losses\":%d,\"draws\":%d,\"lastGame\":%d,\"history\":[%s]}",
                        c, rating, Math.round(rating) + 35, 14 + i, 11, 4, now - 3_600_000L, history));
            }
            players.append(String.format(Locale.ROOT, "{\"id\":\"id-%s\",\"name\":\"%s\",\"since\":%d,\"ladders\":{%s}}%n", name.toLowerCase(Locale.ROOT), name, now - 40L * 86_400_000, ladders));
        }
        Files.writeString(data.resolve("players.jsonl"), players);
        try (FileStorage storage = new FileStorage(data)) {
            String[] games = {"e2e4 e7e5 d1h5 b8c6 f1c4 g8f6 h5f7", "f2f3 e7e5 g2g4 d8h4", "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6"};
            for (int i = 0; i < 9; i++) {
                String rival = NAMES[(i * 5) % NAMES.length];
                boolean white = i % 2 == 0;
                GameResult result = i % 3 == 0 ? GameResult.WHITE_WINS : i % 3 == 1 ? GameResult.BLACK_WINS : GameResult.DRAW;
                storage.saveGame(new Storage.StoredGame(new ServerMessage.GameInfo("seed" + i, white ? me : rival, white ? rival : me, 1230 + i, 1251 + i, 300, 0, i % 4 != 3, games[i % 3], new long[]{100_000, 90_000}, -1,
                        result, i % 3 == 2 ? EndReason.AGREEMENT : EndReason.CHECKMATE, null, 0), now - (9 - i) * 7_000_000L, white ? "id-" + me.toLowerCase(Locale.ROOT) : "id-" + rival.toLowerCase(Locale.ROOT),
                        white ? "id-" + rival.toLowerCase(Locale.ROOT) : "id-" + me.toLowerCase(Locale.ROOT)));
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private void receivesMove(Rival r, int ply) {
        receives(r, ServerMessage.Moved.class, m -> m.ply() == ply);
    }

    private <T extends ServerMessage> T receives(Rival r, Class<T> type, Predicate<T> filter) {
        for (int i = 0; i < 200; i++) {
            T m = r.poll(type, filter);
            if (m != null) {
                return m;
            }
            context.waitTick();
        }
        throw new AssertionError(r.name + " did not receive " + type.getSimpleName());
    }

    private void play(OnlineSession s, String uci) {
        context.runOnClient(mc -> check(s.play(s.position().parseUci(uci)), "Move rejected: " + uci));
    }

    void run() {
        String me = context.computeOnClient(mc -> Chess.playerName());
        Path data = Path.of("chess-server-test-" + System.nanoTime());
        ChessServer server = start(data, me);
        context.setScreen(TitleScreen::new);
        try (server; Rival gwen = new Rival(server.port(), "GambitGwen", false); Rival tom = new Rival(server.port(), "TempoTom", false); Rival guest = new Rival(server.port(), "Visitor", true)) {
            context.runOnClient(mc -> {
                Chess.settings().server = "";
                ChessScreen.open(Section.ONLINE);
            });
            shot.accept("online-offline");
            context.runOnClient(mc -> {
                Chess.settings().server = "localhost:" + server.port();
                Chess.online().connect();
            });
            context.waitFor(mc -> Chess.online().isOnline(), 200);
            context.runOnClient(mc -> check(!Chess.online().isGuest() && Chess.online().name().equals(me), "Signed in as " + Chess.online().name()));
            context.waitTicks(110);
            shot.accept("online-connected");
            context.runOnClient(mc -> ChessScreen.show(Section.LEADERBOARDS));
            context.waitFor(mc -> Chess.online().leaderboard(RatingCategory.BLITZ) != null && Chess.online().profile() != null, 200);
            shot.accept("leaderboards");
            context.runOnClient(mc -> ChessScreen.show(Section.STATISTICS));
            shot.accept("statistics");
            ranked(gwen);
            invitations(tom, guest);
            spectate(gwen, tom);
            context.runOnClient(mc -> {
                Chess.online().disconnect();
                check(!Chess.online().isOnline(), "Still online");
                ChessScreen.show(Section.PLAY);
            });
        }
    }

    /** Matchmaking, a ranked game with rating change, and a rematch. */
    private void ranked(Rival gwen) {
        context.runOnClient(mc -> {
            ChessScreen.show(Section.ONLINE);
            Chess.online().seek(TimeControl.of(5, 0), true);
        });
        context.waitFor(mc -> Chess.online().seeking() != null, 100);
        shot.accept("online-searching");
        gwen.send(new ClientMessage.Seek(300, 0, true));
        context.waitFor(mc -> Chess.online().running() != null, 20 * 90);
        ServerMessage.Game g = gwen.await(ServerMessage.Game.class, m -> true);
        OnlineSession s = context.computeOnClient(mc -> Chess.online().running());
        context.runOnClient(mc -> check(Chess.online().seeking() == null, "The search has ended"));
        context.runOnClient(mc -> check(s.isRanked() && ChessScreen.isShowing(Section.PLAY) && !s.allowsHelp(), "Ranked game without help on the play page"));
        String[] moves = {"e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5a4", "g8f6", "e1g1", "f8e7", "f1e1", "b7b5"};
        for (int i = 0; i < moves.length; i++) {
            int ply = i;
            if (i % 2 == s.playerSide()) {
                context.waitFor(mc -> s.game().size() == ply && s.controls(ply % 2), 100);
                play(s, moves[i]);
                receivesMove(gwen, i + 1);
            } else {
                gwen.send(new ClientMessage.Move(g.game().id(), i, moves[i]));
                gwen.await(ServerMessage.Moved.class, m -> true);
            }
        }
        context.waitFor(mc -> s.game().size() == moves.length, 100);
        gwen.send(new ClientMessage.React(g.game().id(), 2));
        context.waitTicks(20);
        shot.accept("online-ranked");
        gwen.send(new ClientMessage.Resign(g.game().id()));
        context.waitFor(mc -> s.isOver() && s.recordId() != null, 100);
        context.runOnClient(mc -> {
            check(s.ratingChange(s.playerSide()) > 0, "The winner gains rating");
            GameRecord r = Chess.library().get(s.recordId());
            check(r.source() == GameRecord.Source.ONLINE_RANKED && r.ratingDiff() > 0 && r.clocks() != null, "Stored with rating change: " + r);
        });
        context.waitTicks(20);
        shot.accept("online-result");
        gwen.send(new ClientMessage.Rematch(g.game().id()));
        context.waitFor(mc -> s.hasRematchOffer(), 100);
        context.runOnClient(mc -> s.rematch());
        context.waitFor(mc -> Chess.online().running() != null, 100);
        OnlineSession again = context.computeOnClient(mc -> Chess.online().running());
        context.runOnClient(mc -> {
            check(again.playerSide() == (s.playerSide() ^ 1) && Chess.sessions().current() == again, "Colors change and the new game is shown");
            again.resign();
        });
        context.waitFor(mc -> again.isOver() && again.recordId() != null, 100);
        context.runOnClient(mc -> check(again.game().result() == GameResult.ABORTED && "".equals(again.recordId()), "Nothing is stored for a cancelled game"));
    }

    /** Invitations in both directions; friendly games change no rating. */
    private void invitations(Rival tom, Rival guest) {
        context.runOnClient(mc -> {
            Chess.sessions().remove(Chess.sessions().current());
            ChessScreen.show(Section.ONLINE);
            Chess.online().invite("TempoTom", TimeControl.of(10, 0), 0);
        });
        ServerMessage.Invited in = receives(tom, ServerMessage.Invited.class, m -> true);
        check(in.color() == 1, "Tom gets the other color");
        guest.send(new ClientMessage.Invite(context.computeOnClient(mc -> Chess.playerName()), 180, 2, 1));
        context.waitFor(mc -> Invitation.all().size() == 2, 100);
        shot.accept("online-invitations");
        int before = context.computeOnClient(mc -> Chess.online().ratings().get(RatingCategory.BLITZ).rating());
        context.runOnClient(mc -> Invitation.all().stream().filter(Invitation::incoming).findFirst().orElseThrow().answer(true));
        context.waitFor(mc -> Chess.online().running() != null, 100);
        OnlineSession s = context.computeOnClient(mc -> Chess.online().running());
        ServerMessage.Game g = guest.await(ServerMessage.Game.class, m -> true);
        context.runOnClient(mc -> check(s.playerSide() == 0 && !s.isRanked(), "White in a friendly game"));
        play(s, "f2f3");
        receivesMove(guest, 1);
        guest.send(new ClientMessage.Move(g.game().id(), 1, "e7e5"));
        context.waitFor(mc -> s.game().size() == 2, 100);
        play(s, "g2g4");
        receivesMove(guest, 3);
        guest.send(new ClientMessage.Move(g.game().id(), 3, "d8h4"));
        context.waitFor(mc -> s.isOver() && s.recordId() != null, 100);
        context.runOnClient(mc -> {
            check(s.game().reason() == EndReason.CHECKMATE && s.ratingChange(0) == null, "Mate without rating change");
            check(Chess.online().ratings().get(RatingCategory.BLITZ).rating() == before, "Friendly games never change a rating");
        });
        shot.accept("online-friendly-lost");
    }

    /** Two rivals play while the client watches. */
    private void spectate(Rival gwen, Rival tom) {
        gwen.send(new ClientMessage.Invite("TempoTom", 180, 0, 0));
        ServerMessage.Invited in = tom.await(ServerMessage.Invited.class, m -> m.from().equals("GambitGwen"));
        tom.send(new ClientMessage.AnswerInvite(in.id(), true));
        String id = tom.await(ServerMessage.Game.class, m -> m.game().white().equals("GambitGwen")).game().id();
        String[] moves = {"d2d4", "d7d5", "c2c4", "e7e6", "b1c3", "g8f6"};
        for (int i = 0; i < moves.length; i++) {
            (i % 2 == 0 ? gwen : tom).send(new ClientMessage.Move(id, i, moves[i]));
            int ply = i + 1;
            gwen.await(ServerMessage.Moved.class, m -> m.game().equals(id) && m.ply() == ply);
        }
        context.runOnClient(mc -> {
            ChessScreen.show(Section.ONLINE);
            Chess.online().refreshLiveGames();
        });
        context.waitFor(mc -> Chess.online().liveGames().size() == 1, 100);
        context.runOnClient(mc -> Chess.online().watch(id));
        context.waitFor(mc -> Chess.sessions().current() instanceof OnlineSession o && o.isSpectator(), 100);
        gwen.send(new ClientMessage.Move(id, 6, "c1g5"));
        context.waitFor(mc -> Chess.sessions().current().game().size() == 7, 100);
        shot.accept("online-spectator");
        int stored = context.computeOnClient(mc -> Chess.library().size());
        tom.send(new ClientMessage.Resign(id));
        context.waitFor(mc -> Chess.sessions().current().isOver(), 100);
        context.runOnClient(mc -> {
            check(Chess.library().size() == stored, "Watched games are not stored");
            Chess.sessions().remove(Chess.sessions().current());
            Chess.online().openGame("seed0");
        });
        context.waitFor(mc -> Chess.library().size() == stored + 1 && ChessScreen.isShowing(Section.REVIEW), 100);
        List<GameRecord> all = context.computeOnClient(mc -> Chess.library().find(GameFilter.ALL));
        check(all.stream().anyMatch(r -> r.reason() == EndReason.CHECKMATE && r.plies() == 7), "The downloaded game is in the library");
    }
}
