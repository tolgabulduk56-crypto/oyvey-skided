package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.opening.OpeningBook;
import java.util.Set;

/** Puzzles, exercises from own games, endgames and opening lines. */
public final class PuzzlePage extends Page {
    public static final int PUZZLES = 0;
    public static final int DAILY = 1;
    public static final int MISTAKES = 2;
    public static final int DRILLS = 3;
    public static final int OPENINGS = 4;

    private final PuzzleView rated = new PuzzleView(PuzzleView.Mode.RATED);
    private final PuzzleView daily = new PuzzleView(PuzzleView.Mode.DAILY);
    private final PuzzleView own = new PuzzleView(PuzzleView.Mode.OWN);
    private final DrillView drills = new DrillView();
    private final OpeningView openings = new OpeningView();
    private int tab;

    public void show(int which) {
        tab = which;
        opened();
    }

    /** Starts puzzles about certain motifs. */
    public void train(Set<String> themes, String name) {
        tab = PUZZLES;
        rated.train(themes, name);
    }

    public void train(OpeningBook.Opening o, int side) {
        tab = OPENINGS;
        openings.train(o, side);
    }

    @Override
    public void opened() {
        daily.opened();
        own.opened();
    }

    @Override
    public void render(Ui ui, Rect area) {
        int now = ui.tabs(area.top(30), tab, "Puzzles", "Daily puzzle", "My mistakes", "Checkmates & endgames", "Openings");
        if (now != tab) {
            show(now);
        }
        Rect body = area.below(44);
        switch (tab) {
            case PUZZLES -> rated.render(ui, body);
            case DAILY -> daily.render(ui, body);
            case MISTAKES -> own.render(ui, body);
            case DRILLS -> drills.render(ui, body);
            default -> openings.render(ui, body);
        }
    }
}
