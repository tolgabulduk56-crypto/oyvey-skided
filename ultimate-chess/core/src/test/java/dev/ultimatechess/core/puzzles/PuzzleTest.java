package dev.ultimatechess.core.puzzles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.coach.Exercise;
import dev.ultimatechess.core.coach.Weakness;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.util.Json;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PuzzleTest {
    /** Every bundled puzzle can be replayed with its solution (parsing checks legality). */
    @Test
    void wholeCollectionIsSolvable() {
        PuzzleCollection c = PuzzleCollection.get();
        assertTrue(c.size() > 13_000);
        for (int i = 0; i < c.size(); i++) {
            Puzzle p = c.at(i);
            PuzzleAttempt a = new PuzzleAttempt(p);
            while (!a.isSolved()) {
                assertNotEquals(PuzzleAttempt.Step.WRONG, a.play(a.expected()), p.id());
                a.reply();
            }
            assertTrue(a.isClean());
            if (p.themes().contains("mateIn1") || p.themes().contains("mateIn2")) {
                assertTrue(a.position().isCheckmate(), p.id());
            }
        }
    }

    @Test
    void picksByRatingThemeAndHistory() {
        PuzzleCollection c = PuzzleCollection.get();
        Random random = new Random(5);
        for (int target : new int[]{500, 1200, 2000, 2700}) {
            Puzzle p = c.pick(target, Set.of(), id -> false, random);
            assertTrue(Math.abs(p.rating() - target) <= 120, target + " " + p.rating());
        }
        Puzzle fork = c.pick(1400, Set.of("fork"), id -> false, random);
        assertTrue(fork.themes().contains("fork"));
        assertEquals(null, c.pick(1400, Set.of("fork"), id -> true, random));
        assertEquals(c.daily(LocalDate.of(2026, 3, 1)).id(), c.daily(LocalDate.of(2026, 3, 1)).id());
        assertNotEquals(c.daily(LocalDate.of(2026, 3, 1)).id(), c.daily(LocalDate.of(2026, 3, 2)).id());
        for (List<String> group : PuzzleThemes.GROUPS.values()) {
            for (String theme : group) {
                assertTrue(c.count(theme) > 0, theme);
                assertNotEquals(theme, PuzzleThemes.name(theme));
            }
        }
        for (Weakness w : Weakness.values()) {
            assertTrue(w.puzzleThemes().stream().mapToInt(c::count).sum() > 50, w.name());
        }
    }

    @Test
    void ratingStreakAndSpacedRepetition() {
        PuzzleProfile p = new PuzzleProfile();
        Puzzle puzzle = PuzzleCollection.get().at(0);
        assertTrue(p.record(puzzle, true, 1) >= 0);
        assertEquals(1, p.streak());
        assertTrue(p.record(PuzzleCollection.get().at(5), false, 2) < 0);
        assertEquals(0, p.streak());
        assertTrue(p.hasSeen(puzzle.id()));

        LocalDate day = LocalDate.of(2026, 5, 1);
        String fen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1";
        Exercise e = new Exercise(fen, "White to move", List.of(Move.of(3, 59)), List.of(Move.of(3, 59)), Weakness.MISSED_MATE);
        p.addOwn("g1", "Bob", e, day);
        p.addOwn("g2", "Bob", e, day);
        assertEquals(1, p.own().size());
        PuzzleProfile loaded = Json.GSON.fromJson(Json.GSON.toJson(p), PuzzleProfile.class);
        assertEquals(1, loaded.due(day).size());
        String id = loaded.own().get(0).id;
        PuzzleAttempt a = new PuzzleAttempt(loaded.own().get(0).toPuzzle());
        assertEquals(PuzzleAttempt.Step.SOLVED, a.play(Move.of(3, 59)));
        loaded.recordOwn(id, true, day);
        assertTrue(loaded.due(day).isEmpty());
        assertFalse(loaded.due(day.plusDays(1)).isEmpty());
        loaded.markDailySolved(day);
        loaded.markDailySolved(day.plusDays(1));
        assertEquals(2, loaded.dailyStreak(day.plusDays(2)));
        assertEquals(0, loaded.dailyStreak(day.plusDays(3)));
    }

    @Test
    void generatorCreatesUniqueSolutions(@TempDir Path dir) throws Exception {
        Puzzle p;
        try (EngineService s = new EngineService("generator test", () -> new EngineService.Settings(null, dir, true, 2, 32))) {
            p = s.submit(e -> PuzzleGenerator.generate(e, new Random(11), 40, () -> false)).future().get(60, TimeUnit.SECONDS);
        }
        assertNotNull(p, "forty games between weak bots always contain a tactic");
        System.out.println(p);
        PuzzleAttempt a = new PuzzleAttempt(p);
        while (!a.isSolved()) {
            assertNotEquals(PuzzleAttempt.Step.WRONG, a.play(a.expected()));
            a.reply();
        }
        assertTrue(p.solution().size() % 2 == 1);
    }
}
