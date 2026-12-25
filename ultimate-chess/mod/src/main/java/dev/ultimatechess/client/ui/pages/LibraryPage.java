package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.Dialog;
import dev.ultimatechess.client.ui.GameList;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameLibrary;
import dev.ultimatechess.core.library.GameRecord;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

/** All stored games with search, filters, PGN import and export. */
public final class LibraryPage extends Page {
    private final GameList list = new GameList();
    private final TextField search = new TextField(60);
    private GameFilter.Outcome outcome = GameFilter.Outcome.ANY;
    private RatingCategory category;
    private GameRecord.Source source;
    private GameRecord selected;
    private ChessGame game;

    @Override
    public void opened() {
        list.refresh();
        if (selected != null) {
            select(Chess.library().get(selected.id()));
        }
    }

    private void select(GameRecord r) {
        selected = r;
        game = r == null ? null : r.toGame();
    }

    @Override
    public void render(Ui ui, Rect area) {
        Canvas c = ui.c;
        ui.title(area, "Game Library", Chess.library().size() == 1 ? "One game is stored on this computer." : Chess.library().size() + " games are stored on this computer.");
        Rect tools = new Rect(area.right() - 300, area.y(), 300, 36);
        if (ui.button(tools.column(0, 2, 10), "Import PGN", "download", Ui.Kind.PRIMARY)) {
            ui.open(new ImportDialog());
        }
        List<GameRecord> games = list.games(new GameFilter(search.text(), outcome, category, source));
        if (ui.button(tools.column(1, 2, 10), "Export", "upload", Ui.Kind.NORMAL, !games.isEmpty())) {
            export(games);
        }
        Rect filters = area.below(66).top(34);
        ui.textField(search, filters.left(230), "Player, opening or ECO code", "search");
        GameFilter.Outcome[] outcomes = GameFilter.Outcome.values();
        String[] names = new String[outcomes.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = i == 0 ? "All" : outcomes[i].label();
        }
        outcome = outcomes[ui.segmented(new Rect(filters.x() + 242, filters.y(), 270, 34), outcome.ordinal(), names)];
        List<String> categories = new ArrayList<>(List.of("Any time control"));
        for (RatingCategory k : RatingCategory.values()) {
            categories.add(k.label());
        }
        ui.dropdown(new Rect(filters.x() + 524, filters.y(), 160, 34), categories, category == null ? 0 : category.ordinal() + 1, i -> category = i == 0 ? null : RatingCategory.values()[i - 1]);
        List<String> sources = new ArrayList<>(List.of("Any source"));
        for (GameRecord.Source s : GameRecord.Source.values()) {
            sources.add(s.label());
        }
        ui.dropdown(new Rect(filters.x() + 696, filters.y(), 150, 34), sources, source == null ? 0 : source.ordinal() + 1, i -> source = i == 0 ? null : GameRecord.Source.values()[i - 1]);
        c.label(games.size() + " shown", filters.x() + 858, filters.y(), filters.w() - 858, 34, TextStyle.SMALL, Theme.FAINT, Align.RIGHT);

        Rect body = area.below(114);
        if (games.isEmpty()) {
            boolean none = Chess.library().size() == 0;
            ui.empty(body, "library", none ? "Your library is empty" : "No game matches", none ? "Finished games are stored automatically. You can also import PGN files, for example from Chess.com or Lichess." : "Try another search or fewer filters.");
            return;
        }
        float detail = selected == null ? 0 : 250;
        GameRecord clicked = list.render(ui, body.before(detail == 0 ? 0 : detail + 14), games);
        if (clicked != null) {
            if (selected != null && selected.id().equals(clicked.id())) {
                Navigation.review(clicked.id());
                return;
            }
            select(clicked);
        }
        if (selected != null) {
            detail(ui, body.right(detail));
        }
    }

    private void detail(Ui ui, Rect r) {
        Canvas c = ui.c;
        ui.panel(r);
        Rect in = r.inset(14);
        if (ui.iconButton(new Rect(r.right() - 32, r.y() + 6, 26, 26), "x", null)) {
            selected = null;
            return;
        }
        c.label(GameList.date(selected.time()), in.x(), in.y() - 4, in.w() - 24, 20, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        BoardView.thumbnail(ui, in.below(22).top(in.w()), game.position(), selected.playerSide() == Position.BLACK, game.lastMove());
        float y = 22 + in.w() + 8;
        c.label(selected.white(), in.x(), in.y() + y, in.w(), 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        c.label(selected.black(), in.x(), in.y() + y + 20, in.w(), 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        c.label(selected.result().pgn(), in.x(), in.y() + y, in.w(), 40, TextStyle.HEADING, Theme.ACCENT, Align.RIGHT);
        c.paragraph(game.outcomeText() + "\n" + (selected.opening().isEmpty() ? "" : selected.eco() + " " + selected.opening()), in.x(), in.y() + y + 46, in.w(), TextStyle.SMALL, Theme.MUTED);
        Rect b = in.bottom(116);
        if (ui.button(b.top(34), "Open in Game Review", "scan-search", Ui.Kind.PRIMARY)) {
            Navigation.review(selected.id());
            return;
        }
        Rect row = b.below(41).top(34);
        if (ui.button(row.column(0, 2, 8), "Copy PGN", "copy", Ui.Kind.NORMAL)) {
            Minecraft.getInstance().keyboardHandler.setClipboard(selected.toPgn());
            Toasts.show("copy", "Copied", "The game is on your clipboard as PGN.", Theme.ACCENT);
        }
        if (ui.button(row.column(1, 2, 8), "Copy FEN", "copy", Ui.Kind.NORMAL)) {
            Minecraft.getInstance().keyboardHandler.setClipboard(game.position().toFen());
            Toasts.show("copy", "Copied", "The final position is on your clipboard as FEN.", Theme.ACCENT);
        }
        if (ui.button(b.below(82).top(34), "Delete", "trash-2", Ui.Kind.GHOST)) {
            GameRecord g = selected;
            ui.open(Dialog.confirm("Delete this game?", g.white() + " – " + g.black() + " and its analysis will be removed from this computer.", "Delete", () -> {
                try {
                    Chess.reviews().cancel(g.id());
                    Chess.library().delete(g.id());
                } catch (IOException e) {
                    Toasts.show("triangle-alert", "Not deleted", String.valueOf(e.getMessage()), Theme.RED);
                }
                select(null);
            }));
        }
    }

    private static void export(List<GameRecord> games) {
        Path dir = Chess.directory().resolve("export");
        Path file = dir.resolve("games-" + DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss").format(LocalDateTime.now()) + ".pgn");
        try {
            Files.createDirectories(dir);
            Files.writeString(file, GameLibrary.exportPgn(games));
            Toasts.show("upload", games.size() == 1 ? "One game exported" : games.size() + " games exported", file.getFileName().toString(), Theme.ACCENT);
            Util.getPlatform().openPath(dir);
        } catch (IOException e) {
            Chess.LOG.error("Export failed", e);
            Toasts.show("triangle-alert", "Export failed", String.valueOf(e.getMessage()), Theme.RED);
        }
    }

    /** Imports PGN text and tells the player what happened. */
    public static List<GameRecord> importText(String text, String player) {
        try {
            GameLibrary.ImportResult r = Chess.library().importPgn(text, GameRecord.Source.IMPORT, player);
            String extra = (r.duplicates() > 0 ? r.duplicates() + " already stored. " : "") + (r.errors().isEmpty() ? "" : r.errors().size() + " could not be read: " + r.errors().get(0));
            boolean ok = !r.added().isEmpty() || r.duplicates() > 0;
            Toasts.show(ok ? "download" : "triangle-alert", ok ? (r.added().size() == 1 ? "One game imported" : r.added().size() + " games imported") : "No game found",
                    extra.isBlank() ? ok ? "Open them in Game Review to analyse them." : "The text does not contain a PGN game." : extra, ok ? Theme.ACCENT : Theme.RED);
            return r.added();
        } catch (IOException e) {
            Chess.LOG.error("Import failed", e);
            Toasts.show("triangle-alert", "Import failed", String.valueOf(e.getMessage()), Theme.RED);
            return List.of();
        }
    }

    /** Files dropped onto the window. */
    public static void importFiles(List<Path> files) {
        StringBuilder all = new StringBuilder();
        for (Path f : files) {
            try {
                if (f.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".pgn") && Files.size(f) < 64_000_000) {
                    all.append(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).append("\n\n");
                }
            } catch (IOException e) {
                Chess.LOG.error("Cannot read {}", f, e);
            }
        }
        if (!all.isEmpty()) {
            importText(all.toString(), importName());
        }
    }

    private static String importName() {
        return Chess.settings().importName.isBlank() ? Chess.playerName() : Chess.settings().importName;
    }

    private static final class ImportDialog extends Dialog {
        private final TextField text = new TextField(4_000_000, true);
        private final TextField name = new TextField(40);

        ImportDialog() {
            super("Import games", 620, 430);
            name.set(importName());
        }

        @Override
        protected void content(Ui ui, Rect r) {
            Canvas c = ui.c;
            c.label("Paste one or more games in PGN format, or drop .pgn files onto the window.", r.x(), r.y() - 6, r.w(), 20, TextStyle.BODY, Theme.MUTED, Align.LEFT);
            ui.textField(text, r.below(22).top(r.h() - 22 - 112), "[Event \"…\"]  1. e4 e5 2. Nf3 …", null);
            Rect row = r.bottom(100).top(34);
            c.label("Your name in these games", row.x(), row.y(), 180, 34, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
            ui.textField(name, row.after(184), "Used to find out which side you played", "user");
            Rect b = r.bottom(38);
            if (ui.button(b.column(0, 3, 10), "Import", "download", Ui.Kind.PRIMARY, !text.text().isBlank())) {
                finish(ui, text.text());
            }
            if (ui.button(b.column(1, 3, 10), "From clipboard", "clipboard-paste", Ui.Kind.NORMAL)) {
                finish(ui, Minecraft.getInstance().keyboardHandler.getClipboard());
            }
            if (ui.button(b.column(2, 3, 10), "Cancel", null, Ui.Kind.NORMAL)) {
                ui.close(this);
            }
        }

        private void finish(Ui ui, String pgn) {
            Chess.settings().importName = name.text().trim();
            Chess.saveSettings();
            ui.close(this);
            List<GameRecord> added = importText(pgn, name.text().trim());
            if (added.size() == 1) {
                Navigation.review(added.get(0).id());
            }
        }
    }
}
