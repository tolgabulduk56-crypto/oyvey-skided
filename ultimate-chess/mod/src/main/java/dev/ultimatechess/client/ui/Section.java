package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.ui.pages.ChampionsPage;
import dev.ultimatechess.client.ui.pages.ChessComPage;
import dev.ultimatechess.client.ui.pages.CoachPage;
import dev.ultimatechess.client.ui.pages.ExplorerPage;
import dev.ultimatechess.client.ui.pages.LeaderboardPage;
import dev.ultimatechess.client.ui.pages.LibraryPage;
import dev.ultimatechess.client.ui.pages.OnlinePage;
import dev.ultimatechess.client.ui.pages.PlayPage;
import dev.ultimatechess.client.ui.pages.PuzzlePage;
import dev.ultimatechess.client.ui.pages.ReviewPage;
import dev.ultimatechess.client.ui.pages.SettingsPage;
import dev.ultimatechess.client.ui.pages.StatisticsPage;
import java.util.function.Supplier;

/** Entries of the sidebar. */
public enum Section {
    PLAY("Play Chess", "swords", PlayPage::new),
    ONLINE("Online Multiplayer", "globe", OnlinePage::new),
    CHAMPIONS("Champions", "crown", ChampionsPage::new),
    REVIEW("Game Review", "scan-search", ReviewPage::new),
    COACH("Chess Coach", "graduation-cap", CoachPage::new),
    PUZZLES("Puzzle Training", "puzzle", PuzzlePage::new),
    EXPLORER("Opening Explorer", "book-open", ExplorerPage::new),
    LIBRARY("Game Library", "library", LibraryPage::new),
    LEADERBOARDS("Leaderboards", "trophy", LeaderboardPage::new),
    STATISTICS("Statistics", "chart-column", StatisticsPage::new),
    CHESS_COM("Chess.com", "monitor-play", ChessComPage::new),
    SETTINGS("Settings", "settings", SettingsPage::new);

    public final String title;
    public final String icon;
    private final Supplier<Page> factory;
    private Page page;

    Section(String title, String icon, Supplier<Page> factory) {
        this.title = title;
        this.icon = icon;
        this.factory = factory;
    }

    public Page page() {
        if (page == null) {
            page = factory.get();
        }
        return page;
    }
}
