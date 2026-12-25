package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

/** Editable text. One instance belongs to one input box; {@link Ui#textField} shows it. */
public final class TextField {
    private String text = "";
    private int cursor;
    private int anchor;
    private float offset;
    private final int maxLength;
    private final boolean multiline;
    private boolean submitted;

    public TextField(int maxLength) {
        this(maxLength, false);
    }

    public TextField(int maxLength, boolean multiline) {
        this.maxLength = maxLength;
        this.multiline = multiline;
    }

    public String text() {
        return text;
    }

    public void set(String s) {
        text = s.length() > maxLength ? s.substring(0, maxLength) : s;
        cursor = anchor = text.length();
        offset = 0;
    }

    /** Whether Enter was pressed since the last call. */
    public boolean submitted() {
        boolean s = submitted;
        submitted = false;
        return s;
    }

    private void replaceSelection(String s) {
        StringBuilder clean = new StringBuilder();
        s.codePoints().forEach(c -> {
            if (multiline && (c == '\n' || c == '\t') || c >= 32 && c != 127) {
                clean.appendCodePoint(c);
            }
        });
        int from = Math.min(cursor, anchor);
        int to = Math.max(cursor, anchor);
        int room = maxLength - (text.length() - (to - from));
        String in = clean.length() > room ? clean.substring(0, Math.max(0, room)) : clean.toString();
        text = text.substring(0, from) + in + text.substring(to);
        cursor = anchor = from + in.length();
    }

    void type(String s) {
        replaceSelection(s);
    }

    /** @return true when the key was used */
    boolean key(KeyEvent e) {
        boolean shift = e.hasShiftDown();
        boolean word = e.hasControlDownWithQuirk();
        if (e.isSelectAll()) {
            anchor = 0;
            cursor = text.length();
        } else if (e.isCopy() || e.isCut()) {
            String selected = text.substring(Math.min(cursor, anchor), Math.max(cursor, anchor));
            if (!selected.isEmpty()) {
                Minecraft.getInstance().keyboardHandler.setClipboard(selected);
                if (e.isCut()) {
                    replaceSelection("");
                }
            }
        } else if (e.isPaste()) {
            replaceSelection(Minecraft.getInstance().keyboardHandler.getClipboard().replace("\r", ""));
        } else {
            switch (e.key()) {
                case GLFW.GLFW_KEY_BACKSPACE, GLFW.GLFW_KEY_DELETE -> {
                    if (cursor == anchor) {
                        cursor = move(e.key() == GLFW.GLFW_KEY_BACKSPACE ? -1 : 1, word);
                    }
                    replaceSelection("");
                }
                case GLFW.GLFW_KEY_LEFT -> to(move(-1, word), shift);
                case GLFW.GLFW_KEY_RIGHT -> to(move(1, word), shift);
                case GLFW.GLFW_KEY_HOME -> to(0, shift);
                case GLFW.GLFW_KEY_END -> to(text.length(), shift);
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    if (multiline) {
                        replaceSelection("\n");
                    } else {
                        submitted = true;
                    }
                }
                default -> {
                    return false;
                }
            }
        }
        return true;
    }

    private void to(int position, boolean select) {
        cursor = position;
        if (!select) {
            anchor = cursor;
        }
    }

    private int move(int dir, boolean word) {
        int c = cursor;
        do {
            c += dir;
        } while (word && c > 0 && c < text.length() && Character.isLetterOrDigit(text.charAt(dir < 0 ? c - 1 : c)));
        return Math.max(0, Math.min(text.length(), c));
    }

    void render(Ui ui, Rect r, String placeholder, boolean focused, TextStyle style) {
        Canvas c = ui.c;
        c.pushClip(r.x(), r.y(), r.w(), r.h());
        if (multiline) {
            renderLines(ui, r, placeholder, focused, style);
        } else {
            float at = c.width(text.substring(0, cursor), style);
            offset = Math.max(0, Math.max(at - r.w() + 2, Math.min(offset, at)));
            float x = r.x() - offset;
            if (focused && cursor != anchor) {
                float a = c.width(text.substring(0, Math.min(cursor, anchor)), style);
                float b = c.width(text.substring(0, Math.max(cursor, anchor)), style);
                c.rect(x + a, r.cy() - style.size() * 0.75f, b - a, style.size() * 1.5f, 0x805B9BD5);
            }
            c.textCentered(text.isEmpty() ? placeholder : text, x, r.cy(), style, text.isEmpty() ? Theme.FAINT : Theme.TEXT);
            if (focused && ui.time() % 1 < 0.55) {
                c.rect(x + at, r.cy() - style.size() * 0.65f, 1.2f, style.size() * 1.3f, Theme.TEXT);
            }
            if (ui.pressedIn(r)) {
                int best = 0;
                for (int i = 1; i <= text.length(); i++) {
                    if (Math.abs(x + c.width(text.substring(0, i), style) - ui.mx()) < Math.abs(x + c.width(text.substring(0, best), style) - ui.mx())) {
                        best = i;
                    }
                }
                cursor = anchor = best;
            }
        }
        c.popClip();
    }

    private void renderLines(Ui ui, Rect r, String placeholder, boolean focused, TextStyle style) {
        Canvas c = ui.c;
        if (text.isEmpty()) {
            c.paragraph(placeholder, r.x(), r.y(), r.w(), style, Theme.FAINT);
            return;
        }
        float total = c.paragraphHeight(text, style, r.w());
        // The end of the text is what matters after pasting or typing.
        float y = r.y() - Math.max(0, total - r.h());
        if (focused && cursor != anchor) {
            c.rect(r.x(), r.y(), r.w(), r.h(), 0x305B9BD5);
        }
        c.paragraph(text, r.x(), y, r.w(), style, Theme.TEXT);
    }
}
