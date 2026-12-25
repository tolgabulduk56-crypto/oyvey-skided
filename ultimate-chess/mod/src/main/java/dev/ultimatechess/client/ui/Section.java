package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.ui.pages.ChampionsPage;
import dev.ultimatechess.client.ui.pages.PlayPage;
import java.util.function.Supplier;

/** Entries of the sidebar. */
public enum Section {
    PLAY("Play Chess", "swords", PlayPage::new),
    CHAMPIONS("Champions", "crown", ChampionsPage::new);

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
