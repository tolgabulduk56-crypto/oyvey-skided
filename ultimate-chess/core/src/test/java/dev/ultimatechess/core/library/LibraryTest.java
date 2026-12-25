package dev.ultimatechess.core.library;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.analysis.GameAnalyzer;
import dev.ultimatechess.core.analysis.GameReport;
import dev.ultimatechess.core.analysis.MoveClass;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Pgn;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.coach.CoachAdvisor;
import dev.ultimatechess.core.coach.CoachLevel;
import dev.ultimatechess.core.coach.CoachProfile;
import dev.ultimatechess.core.coach.Weakness;
import dev.ultimatechess.core.engine.JavaEngine;
import dev.ultimatechess.core.util.Json;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LibraryTest {
    @TempDir
    Path dir;

    private static GameRecord record(String pgn, String white, String black, int side, long time) {
        ChessGame g = Pgn.parse(pgn).game();
        return GameRecord.of(g, GameRecord.Source.AI, white, black, 1200, 1600, side, TimeControl.of(5, 3), time);
    }

    @Test
    void savesSearchesAndSurvivesDamage() throws Exception {
        GameLibrary lib = new GameLibrary(dir);
        GameRecord mate = record("1. f3 e5 2. g4 Qh4# 0-1", "Steve", "Tal AI", Position.WHITE, 1000);
        GameRecord win = record("1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7# 1-0", "Steve", "Karpov AI", Position.WHITE, 2000);
        lib.save(mate);
        lib.save(win);
        lib.save(win.withRatingDiff(8));
        Files.writeString(dir.resolve("games.jsonl"), "{\"game\":{\"id\":\"cut", StandardOpenOption.APPEND);

        GameLibrary again = new GameLibrary(dir);
        assertEquals(2, again.size());
        assertEquals(8, again.get(win.id()).ratingDiff());
        assertEquals(List.of(win.id()), again.find(new GameFilter("", GameFilter.Outcome.WIN, null, null)).stream().map(GameRecord::id).toList());
        assertEquals(1, again.find(new GameFilter("tal", GameFilter.Outcome.ANY, RatingCategory.BLITZ, null)).size());
        assertEquals(0, again.find(new GameFilter("tal", GameFilter.Outcome.ANY, RatingCategory.RAPID, null)).size());
        assertEquals(win.id(), again.find(GameFilter.ALL).get(0).id());
        assertEquals("by checkmate", again.get(mate.id()).toGame().reason().text());
        again.delete(mate.id());
        assertNull(new GameLibrary(dir).get(mate.id()));
    }

    @Test
    void pgnRoundTripAndDuplicates() throws Exception {
        GameLibrary lib = new GameLibrary(dir);
        String pgn = """
                [Event "Test"]
                [Date "2024.05.06"]
                [White "Alice"]
                [Black "Bob"]
                [WhiteElo "1500"]
                [Result "0-1"]
                [TimeControl "600+5"]

                1. e4 {[%clk 0:09:58]} c5 {[%clk 0:09:55.5]} 2. Nf3 d6 0-1

                [Event "Broken"]
                [Result "1-0"]

                1. e4 e5 2. Ke3 1-0
                """;
        GameLibrary.ImportResult r = lib.importPgn(pgn, GameRecord.Source.IMPORT, "bob");
        assertEquals(1, r.added().size());
        assertEquals(1, r.errors().size());
        GameRecord g = r.added().get(0);
        assertEquals(Position.BLACK, g.playerSide());
        assertEquals(1, g.outcome());
        assertEquals(RatingCategory.RAPID, g.category());
        assertEquals(1, lib.importPgn(pgn, GameRecord.Source.IMPORT, "bob").duplicates());
        String out = GameLibrary.exportPgn(lib.find(GameFilter.ALL));
        Pgn.Parsed back = Pgn.parse(out);
        assertEquals("Alice", back.tag("White"));
        assertEquals(4, back.game().size());
        assertEquals(598_000, back.game().plies().get(0).clockMillis());
        assertTrue(out.contains("[TimeControl \"600+5\"]"));
    }

    @Test
    void coachLearnsFromReviewedGames() throws Exception {
        GameLibrary lib = new GameLibrary(dir);
        GameRecord rec = record("1. e4 e5 2. Qh5 Nc6 3. Qg4 d5 4. Qg3 Nf6 5. d3 Bd6 6. Bh6 gxh6 7. f4 exf4 8. Qf3 0-1", "Steve", "Tal AI", Position.WHITE, 5000);
        lib.save(rec);
        ChessGame game = rec.toGame();
        GameReport report = GameAnalyzer.analyze(game, new JavaEngine(), GameAnalyzer.Quality.FAST, null, null);
        lib.saveReport(rec.id(), report);
        GameReport loaded = lib.loadReport(rec.id());
        assertNotNull(loaded);
        assertEquals(report.moves().size(), loaded.moves().size());
        assertEquals(report.moves().get(10).type(), loaded.moves().get(10).type());
        assertEquals(report.white().count(MoveClass.BLUNDER), loaded.white().count(MoveClass.BLUNDER));
        assertTrue(lib.get(rec.id()).accuracy()[0] > 0);

        CoachProfile profile = new CoachProfile();
        var exercises = profile.learn(rec, game, loaded, CoachLevel.BEGINNER);
        assertFalse(exercises.isEmpty());
        CoachProfile stored = Json.GSON.fromJson(Json.GSON.toJson(profile), CoachProfile.class);
        assertEquals(1, stored.games().size());
        List<CoachAdvisor.Advice> advice = CoachAdvisor.advice(stored);
        assertTrue(advice.stream().anyMatch(a -> a.weakness() == Weakness.HANGING_PIECES || a.weakness() == Weakness.EARLY_QUEEN), advice.toString());
        assertTrue(CoachAdvisor.summary(stored).contains("%"));
        assertFalse(CoachAdvisor.trainingThemes(stored).isEmpty());
        assertEquals("Tal AI", CoachAdvisor.opponents(stored).get(0).name());
        assertEquals("1600-1799", CoachAdvisor.ratingBands(stored).get(0).name());
        profile.learn(rec, game, loaded, CoachLevel.BEGINNER);
        assertEquals(1, profile.games().size());
    }
}
