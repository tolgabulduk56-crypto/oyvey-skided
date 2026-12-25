package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.ui.pages.ChampionsPage;
import dev.ultimatechess.client.ui.pages.CoachPage;
import dev.ultimatechess.client.ui.pages.ExplorerPage;
import dev.ultimatechess.client.ui.pages.OnlinePage;
import dev.ultimatechess.client.ui.pages.PuzzlePage;
import dev.ultimatechess.client.ui.pages.ReviewPage;
import dev.ultimatechess.client.ui.pages.SettingsPage;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.opening.OpeningBook;
import java.util.Set;

/** Links between pages. */
public final class Navigation {
    private Navigation() {
    }

    public static void review(String recordId) {
        ((ReviewPage) Section.REVIEW.page()).open(recordId);
        ChessScreen.open(Section.REVIEW);
    }

    /** Opens a game after a number of half moves. */
    public static void review(String recordId, int ply) {
        ((ReviewPage) Section.REVIEW.page()).open(recordId, ply);
        ChessScreen.open(Section.REVIEW);
    }

    public static void champions() {
        champions(null);
    }

    /** Chooses an opponent for a game that starts from a position; null for the normal start. */
    public static void champions(String fen) {
        ((ChampionsPage) Section.CHAMPIONS.page()).from(fen);
        ChessScreen.open(Section.CHAMPIONS);
    }

    /** Lets the coach explain a position. */
    public static void ask(String fen) {
        ((CoachPage) Section.COACH.page()).ask(fen);
        ChessScreen.open(Section.COACH);
    }

    public static void explore(ChessGame game) {
        ((ExplorerPage) Section.EXPLORER.page()).show(game);
        ChessScreen.open(Section.EXPLORER);
    }

    /** @param tab one of the constants of {@link PuzzlePage} */
    public static void puzzles(int tab) {
        ((PuzzlePage) Section.PUZZLES.page()).show(tab);
        ChessScreen.open(Section.PUZZLES);
    }

    public static void train(Set<String> themes, String name) {
        ((PuzzlePage) Section.PUZZLES.page()).train(themes, name);
        ChessScreen.open(Section.PUZZLES);
    }

    public static void train(OpeningBook.Opening opening, int side) {
        ((PuzzlePage) Section.PUZZLES.page()).train(opening, side);
        ChessScreen.open(Section.PUZZLES);
    }

    /** @param tab one of the constants of {@link SettingsPage} */
    public static void settings(int tab) {
        ((SettingsPage) Section.SETTINGS.page()).show(tab);
        ChessScreen.open(Section.SETTINGS);
    }

    /** Opens the form for an invitation to a friendly game. */
    public static void invite() {
        ((OnlinePage) Section.ONLINE.page()).invite();
        ChessScreen.open(Section.ONLINE);
    }
}
