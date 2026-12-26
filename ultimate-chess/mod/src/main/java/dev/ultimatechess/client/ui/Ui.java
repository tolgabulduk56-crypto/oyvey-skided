package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.sound.Sounds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Immediate mode toolkit: pages call these methods every frame, which draw a control and report
 * whether it was used. The same class drives the full screen interface and panels in the world.
 */
public final class Ui {
    public enum Kind {
        PRIMARY, NORMAL, GHOST, DANGER
    }

    /** Something drawn above the page that takes all input, like a menu or a dialog. */
    public interface Overlay {
        void render(Ui ui);

        /** Clicked next to it or Escape pressed. */
        default boolean closesOutside() {
            return true;
        }

        Rect area(Ui ui);

        default boolean dims() {
            return false;
        }
    }

    /** Position and momentum of a scrollable area. */
    public static final class Scroll {
        public float offset;
        private float shown;
        private float max;
        private boolean dragging;

        public void toEnd() {
            offset = Float.MAX_VALUE;
        }

        /** Scrolls just far enough to make the given range visible. */
        public void reveal(float top, float bottom, float view) {
            offset = Math.max(bottom - view, Math.min(offset, top));
        }
    }

    private static final class Anim {
        float value;
        int frame;
    }

    /** Either a key or typed text. */
    private record Input(KeyEvent key, String text) {
    }

    public final Canvas c = new Canvas();
    private final Map<Object, Anim> animations = new HashMap<>();
    private final List<Overlay> overlays = new ArrayList<>();
    /** Keys and typed text in the order they came in: a slow frame can receive several at once. */
    private final List<Input> inputs = new ArrayList<>();
    private final List<float[]> hitClips = new ArrayList<>();
    private float width;
    private float height;
    private float mouseX;
    private float mouseY;
    private float shiftX;
    private float shiftY;
    private boolean down;
    private boolean pressed;
    private boolean released;
    private boolean rightDown;
    private boolean rightPressed;
    private boolean rightReleased;
    private float scroll;
    private boolean nextPressed;
    private boolean nextReleased;
    private boolean nextRightPressed;
    private boolean nextRightReleased;
    private float nextScroll;
    private Object active;
    private Object focus;
    private boolean focusSeen;
    private int layer;
    private int inputLayer;
    private int frame;
    private double time;
    private float delta;
    private long lastNanos;
    private String tooltip;
    private Object tooltipId;
    private double tooltipSince;
    private boolean hand;
    private boolean silent;

    // --------------------------------------------------------------- frame

    /** Input events; they take effect in the next frame. */
    public void mouse(float x, float y) {
        mouseX = x;
        mouseY = y;
    }

    public void button(boolean right, boolean isDown) {
        if (right) {
            rightDown = isDown;
            nextRightPressed |= isDown;
            nextRightReleased |= !isDown;
        } else {
            down = isDown;
            nextPressed |= isDown;
            nextReleased |= !isDown;
        }
    }

    public void wheel(float amount) {
        nextScroll += amount;
    }

    public void key(KeyEvent e) {
        inputs.add(new Input(e, null));
    }

    public void type(String s) {
        inputs.add(new Input(null, s));
    }

    private boolean takeKey(int key) {
        return inputs.removeIf(i -> i.key != null && i.key.key() == key);
    }

    /** Panels in the world stay quiet, the board itself makes the sounds there. */
    public void setSilent(boolean s) {
        silent = s;
    }

    public void begin(float widthPixels, float heightPixels, float scale) {
        long now = System.nanoTime();
        delta = lastNanos == 0 ? 0 : Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        time += delta;
        frame++;
        width = widthPixels / scale;
        height = heightPixels / scale;
        c.begin(scale, widthPixels, heightPixels);
        pressed = nextPressed;
        released = nextReleased;
        rightPressed = nextRightPressed;
        rightReleased = nextRightReleased;
        scroll = nextScroll;
        nextPressed = nextReleased = nextRightPressed = nextRightReleased = false;
        nextScroll = 0;
        shiftX = shiftY = 0;
        layer = 0;
        inputLayer = overlays.size();
        hitClips.clear();
        tooltip = null;
        hand = false;
        focusSeen = false;
        if (pressed) {
            active = null;
        }
        if (escapePressed(inputLayer > 0)) {
            overlays.remove(overlays.size() - 1);
        }
    }

    private boolean escapePressed(boolean consume) {
        return consume && overlays.get(overlays.size() - 1).closesOutside() && takeKey(GLFW.GLFW_KEY_ESCAPE);
    }

    /** Draws overlays and the tooltip and forgets the events of this frame. */
    public void end() {
        List<Overlay> now = List.copyOf(overlays);
        for (int i = 0; i < now.size(); i++) {
            layer = i + 1;
            Overlay o = now.get(i);
            Rect r = o.area(this);
            boolean top = layer == inputLayer;
            if (o.dims()) {
                c.rect(0, 0, width, height, Colors.alpha(0xFF000000, 0.6f * animate(o, true, 12)));
            }
            if (top && (pressed || rightPressed) && o.closesOutside() && !r.contains(mouseX, mouseY)) {
                overlays.remove(o);
                pressed = rightPressed = false;
                continue;
            }
            o.render(this);
        }
        if (tooltip != null && tooltipId != null && time - tooltipSince > 0.45) {
            drawTooltip();
        } else if (tooltip == null) {
            tooltipId = null;
        }
        if (!focusSeen) {
            focus = null;
        }
        if (released) {
            active = null;
        }
        inputs.clear();
        if (frame % 256 == 0) {
            animations.values().removeIf(a -> frame - a.frame > 200);
        }
    }

    private void drawTooltip() {
        TextStyle st = TextStyle.SMALL;
        float w = Math.min(280, c.width(tooltip, st) + 0.5f);
        float h = c.paragraphHeight(tooltip, st, w);
        float x = Math.max(6, Math.min(width - w - 22, mouseX + 12));
        float y = mouseY + 20 + h + 12 > height ? mouseY - h - 20 : mouseY + 20;
        c.shadow(x, y + 2, w + 16, h + 10, 6, 8, 0x90000000);
        c.round(x, y, w + 16, h + 10, 6, 0xFF383E4B);
        c.paragraph(tooltip, x + 8, y + 5, w, st, Theme.TEXT);
    }

    public float width() {
        return width;
    }

    public float height() {
        return height;
    }

    public double time() {
        return time;
    }

    public float delta() {
        return delta;
    }

    public boolean wantsHand() {
        return hand;
    }

    public void open(Overlay o) {
        overlays.add(o);
    }

    public void close(Overlay o) {
        overlays.remove(o);
    }

    public boolean hasOverlay() {
        return !overlays.isEmpty();
    }

    public void closeOverlays() {
        overlays.clear();
    }

    // --------------------------------------------------------------- input

    public boolean enabled() {
        return layer == inputLayer;
    }

    public float mx() {
        return mouseX - shiftX;
    }

    public float my() {
        return mouseY - shiftY;
    }

    public boolean hover(Rect r) {
        return enabled() && r.contains(mx(), my()) && insideClips();
    }

    private boolean insideClips() {
        for (float[] h : hitClips) {
            if (mouseX < h[0] || mouseY < h[1] || mouseX >= h[2] || mouseY >= h[3]) {
                return false;
            }
        }
        return true;
    }

    public boolean pressedIn(Rect r) {
        return pressed && hover(r);
    }

    public boolean rightPressedIn(Rect r) {
        return rightPressed && hover(r);
    }

    public boolean isDown() {
        return down && enabled();
    }

    public boolean released() {
        return released && enabled();
    }

    public boolean rightReleased() {
        return rightReleased && enabled();
    }

    public boolean rightDown() {
        return rightDown;
    }

    public float scrollIn(Rect r) {
        if (scroll != 0 && hover(r)) {
            float s = scroll;
            scroll = 0;
            return s;
        }
        return 0;
    }

    /** Whether a key was pressed and no text box wants it. */
    public boolean keyPressed(int key) {
        return enabled() && focus == null && takeKey(key);
    }

    /** Marks an area as clickable; true when a click on it was completed. */
    public boolean click(Object id, Rect r) {
        boolean h = hover(r);
        if (h) {
            hand = true;
            if (pressed) {
                active = id;
            }
        }
        if (released && enabled() && id.equals(active)) {
            active = null;
            if (h) {
                if (!silent) {
                    Sounds.click();
                }
                return true;
            }
        }
        return false;
    }

    public boolean isActive(Object id) {
        return id.equals(active) && enabled();
    }

    /** Smoothly follows a state; 0 is off and 1 is on. */
    public float animate(Object id, boolean on, float speed) {
        return follow(id, on ? 1 : 0, speed, on && !(id instanceof Overlay) ? 1 : 0);
    }

    /** Smoothly follows a value. A new animation starts at the given value. */
    public float follow(Object id, float target, float speed, float initial) {
        Anim a = animations.get(id);
        if (a == null) {
            a = new Anim();
            a.value = initial;
            animations.put(id, a);
        }
        if (a.frame != frame) {
            a.value += (target - a.value) * (1 - (float) Math.exp(-speed * delta));
            if (Math.abs(target - a.value) < 0.001f * Math.max(1, Math.abs(target))) {
                a.value = target;
            }
        }
        a.frame = frame;
        return a.value;
    }

    private record Id(String label, int x, int y, int layer) {
    }

    private Object id(String label, Rect r) {
        return new Id(label, Math.round(r.x()), Math.round(r.y()), layer);
    }

    /** Shows a text at the pointer without the usual delay, for values of a graph. */
    public void readout(String text) {
        tooltip = text;
        tooltipId = "readout";
        tooltipSince = -1;
    }

    public void tooltip(Rect r, String text) {
        if (text != null && hover(r)) {
            Object id = id(text, r);
            if (!id.equals(tooltipId)) {
                tooltipId = id;
                tooltipSince = time;
            }
            tooltip = text;
        }
    }

    // ------------------------------------------------------------ controls

    public boolean button(Rect r, String text, String icon, Kind kind) {
        return button(r, text, icon, kind, true);
    }

    public boolean button(Rect r, String text, String icon, Kind kind, boolean usable) {
        Object id = id(text + icon, r);
        float hot = animate(id, usable && hover(r), 18);
        boolean held = isActive(id) && hover(r);
        int fill = switch (kind) {
            case PRIMARY -> Colors.mix(Theme.ACCENT, Theme.ACCENT_HOVER, hot);
            case NORMAL -> Colors.mix(Theme.RAISED, Theme.HOVER, hot);
            case GHOST -> Colors.alpha(Theme.HOVER, 0.85f * hot);
            case DANGER -> Colors.mix(0xFF4A2A2C, 0xFF643336, hot);
        };
        int color = switch (kind) {
            case PRIMARY -> Theme.ON_ACCENT;
            case NORMAL -> Theme.TEXT;
            case GHOST -> Colors.mix(Theme.MUTED, Theme.TEXT, hot);
            case DANGER -> 0xFFF3A5A1;
        };
        float a = c.alpha();
        c.alpha(usable ? a : a * 0.42f);
        if (kind == Kind.PRIMARY) {
            c.round(r.x(), r.y() + 1.5f, r.w(), r.h(), 7, 0x50000000);
        }
        c.round(r.x(), r.y() + (held ? 1 : 0), r.w(), r.h(), 7, fill);
        TextStyle st = r.h() < 27 ? TextStyle.SMALL_STRONG : TextStyle.STRONG;
        float is = icon == null ? 0 : st.size() + 3;
        float room = r.w() - 14 - (icon == null ? 0 : is + 6);
        String shown = text.isEmpty() ? "" : c.ellipsize(text, st, room);
        float tw = shown.isEmpty() ? 0 : c.width(shown, st);
        float total = tw + is + (icon != null && !shown.isEmpty() ? 6 : 0);
        float x = r.cx() - total / 2;
        float y = r.cy() + (held ? 1 : 0);
        if (icon != null) {
            c.icon(icon, x + is / 2, y, is, color);
            x += is + 6;
        }
        c.textCentered(shown, x, y, st, color);
        c.alpha(a);
        return usable && click(id, r);
    }

    public boolean iconButton(Rect r, String icon, String tip) {
        return iconButton(r, icon, tip, false, true);
    }

    public boolean iconButton(Rect r, String icon, String tip, boolean selected, boolean usable) {
        Object id = id(icon + tip, r);
        float hot = animate(id, usable && hover(r), 18);
        c.round(r.x(), r.y(), r.w(), r.h(), 7, selected ? Colors.alpha(Theme.ACCENT, 0.18f + 0.1f * hot) : Colors.alpha(Theme.HOVER, 0.9f * hot));
        c.icon(icon, r.cx(), r.cy(), Math.min(r.w(), r.h()) * 0.56f, !usable ? Colors.alpha(Theme.FAINT, 0.5f) : selected ? Theme.ACCENT : Colors.mix(Theme.MUTED, Theme.TEXT, hot));
        tooltip(r, tip);
        return usable && click(id, r);
    }

    /** Clickable card background; returns true when clicked. */
    public boolean card(Rect r, boolean selected, Object key) {
        float hot = animate(key, hover(r), 16);
        c.round(r.x(), r.y(), r.w(), r.h(), 10, Colors.mix(Theme.SURFACE, Theme.RAISED, hot));
        c.border(r.x(), r.y(), r.w(), r.h(), 10, 1, selected ? Theme.ACCENT : Colors.mix(Theme.BORDER, Theme.HOVER, hot));
        return click(key, r);
    }

    public void panel(Rect r) {
        c.round(r.x(), r.y(), r.w(), r.h(), 10, Theme.SURFACE);
        c.border(r.x(), r.y(), r.w(), r.h(), 10, 1, Theme.BORDER);
    }

    /** Switch with a label on the left; returns the new state. */
    public boolean toggle(Rect r, String label, boolean on) {
        Object id = id(label, r);
        float t = animate(id, on, 16);
        c.label(label, r.x(), r.y(), r.w() - 46, r.h(), TextStyle.BODY, hover(r) ? Theme.TEXT : Colors.mix(Theme.MUTED, Theme.TEXT, 0.6f), Align.LEFT);
        float x = r.right() - 36;
        float y = r.cy() - 10;
        c.round(x, y, 36, 20, 10, Colors.mix(0xFF3A404D, Theme.ACCENT, t));
        c.circle(x + 10 + 16 * t, y + 10, 7.5f, Colors.mix(0xFFC9CEDA, 0xFFFFFFFF, t));
        return click(id, r) != on;
    }

    /** Horizontal slider; returns the new value. */
    public float slider(Rect r, Object key, float value, float min, float max, float step) {
        boolean h = hover(r);
        if (h) {
            hand = true;
        }
        if (h && pressed) {
            active = key;
        }
        if (isActive(key) && (down || pressed)) {
            float t = Math.max(0, Math.min(1, (mx() - r.x() - 7) / (r.w() - 14)));
            value = min + t * (max - min);
            value = Math.max(min, Math.min(max, Math.round(value / step) * step));
        }
        float t = (value - min) / (max - min);
        float x = r.x() + 7 + t * (r.w() - 14);
        c.round(r.x(), r.cy() - 2, r.w(), 4, 2, 0xFF3A404D);
        c.round(r.x(), r.cy() - 2, x - r.x(), 4, 2, Theme.ACCENT);
        c.circle(x, r.cy(), 7 + animate(key, h || isActive(key), 16) * 1.5f, 0xFFF6F2EA);
        return value;
    }

    /** Row of exclusive choices; returns the selected index. */
    public int segmented(Rect r, int selected, String... options) {
        c.round(r.x(), r.y(), r.w(), r.h(), 8, 0xFF16181E);
        float w = (r.w() - 6) / options.length;
        Object id = id(options[0] + options.length, r);
        if (selected >= 0) {
            float at = follow(id, selected, 20, selected);
            c.round(r.x() + 3 + at * w, r.y() + 3, w, r.h() - 6, 6, Theme.HOVER);
        }
        for (int i = 0; i < options.length; i++) {
            Rect o = new Rect(r.x() + 3 + i * w, r.y() + 3, w, r.h() - 6);
            c.label(options[i], o.x() + 4, o.y(), o.w() - 8, o.h(), r.h() < 30 ? TextStyle.SMALL_STRONG : TextStyle.STRONG,
                    i == selected ? Theme.TEXT : hover(o) ? Theme.MUTED : Theme.FAINT, Align.CENTER);
            if (click(new Id(options[i], Math.round(o.x()), Math.round(o.y()), layer), o)) {
                selected = i;
            }
        }
        return selected;
    }

    /** Underlined tabs on the left side of the area; returns the selected index. */
    public int tabs(Rect r, int selected, String... names) {
        float x = r.x();
        c.separator(r.x(), r.bottom() - 1, r.w(), Theme.BORDER);
        for (int i = 0; i < names.length; i++) {
            float w = c.width(names[i], TextStyle.STRONG);
            Rect t = new Rect(x - 6, r.y(), w + 12, r.h());
            c.textCentered(names[i], x, r.cy() - 1, TextStyle.STRONG, i == selected ? Theme.TEXT : hover(t) ? Theme.MUTED : Theme.FAINT);
            if (i == selected) {
                c.round(x, r.bottom() - 2.5f, w, 2.5f, 1, Theme.ACCENT);
            }
            if (click(new Id(names[i], Math.round(t.x()), Math.round(t.y()), layer), t)) {
                selected = i;
            }
            x += w + 24;
        }
        return selected;
    }

    /** Box that opens a list of options. */
    public void dropdown(Rect r, List<String> options, int selected, IntConsumer onSelect) {
        Object id = id("dropdown" + options.size(), r);
        float hot = animate(id, hover(r), 18);
        c.round(r.x(), r.y(), r.w(), r.h(), 7, Colors.mix(Theme.RAISED, Theme.HOVER, hot));
        c.label(selected >= 0 && selected < options.size() ? options.get(selected) : "–", r.x() + 11, r.y(), r.w() - 36, r.h(), TextStyle.BODY, Theme.TEXT, Align.LEFT);
        c.icon("chevron-down", r.right() - 16, r.cy(), 15, Theme.MUTED);
        if (click(id, r)) {
            open(new Menu(new Rect(r.x() + shiftX, r.y() + shiftY, r.w(), r.h()), options, selected, onSelect));
        }
    }

    private static final class Menu implements Overlay {
        private final Rect owner;
        private final List<String> options;
        private final int selected;
        private final IntConsumer onSelect;
        private final Scroll scroll = new Scroll();

        Menu(Rect owner, List<String> options, int selected, IntConsumer onSelect) {
            this.owner = owner;
            this.options = options;
            this.selected = selected;
            this.onSelect = onSelect;
            scroll.offset = scroll.shown = Math.max(0, selected * 28 - 84);
        }

        @Override
        public Rect area(Ui ui) {
            float h = Math.min(options.size() * 28 + 8, Math.min(300, ui.height - 20));
            float y = owner.bottom() + 4 + h > ui.height - 6 ? Math.max(6, owner.y() - 4 - h) : owner.bottom() + 4;
            return new Rect(owner.x(), y, owner.w(), h);
        }

        @Override
        public void render(Ui ui) {
            Rect r = area(ui);
            ui.c.shadow(r.x(), r.y() + 4, r.w(), r.h(), 8, 14, 0xA0000000);
            ui.c.round(r.x(), r.y(), r.w(), r.h(), 8, 0xFF2D323D);
            Rect in = r.inset(4);
            ui.beginScroll(scroll, in, options.size() * 28);
            for (int i = 0; i < options.size(); i++) {
                Rect o = new Rect(in.x(), in.y() + i * 28, in.w(), 28);
                if (!ui.c.isVisible(o.x(), o.y(), o.w(), o.h())) {
                    continue;
                }
                if (ui.hover(o)) {
                    ui.c.round(o.x(), o.y(), o.w(), o.h(), 5, 0xFF3E4553);
                }
                ui.c.label(options.get(i), o.x() + 9, o.y(), o.w() - 30, o.h(), TextStyle.BODY, i == selected ? Theme.ACCENT : Theme.TEXT, Align.LEFT);
                if (i == selected) {
                    ui.c.icon("check", o.right() - 14, o.cy(), 14, Theme.ACCENT);
                }
                if (ui.click(ui.id(options.get(i), o), o)) {
                    ui.close(this);
                    onSelect.accept(i);
                }
            }
            ui.endScroll(scroll, in);
        }
    }

    public void textField(TextField field, Rect r, String placeholder, String icon) {
        boolean focused = field == focus;
        boolean h = hover(r);
        c.round(r.x(), r.y(), r.w(), r.h(), 7, 0xFF16181E);
        c.border(r.x(), r.y(), r.w(), r.h(), 7, 1, focused ? Theme.ACCENT : h ? Theme.HOVER : Theme.BORDER);
        float left = 11;
        if (icon != null) {
            c.icon(icon, r.x() + 17, r.y() + Math.min(r.h() / 2, 18), 15, Theme.FAINT);
            left = 32;
        }
        if (pressed && enabled()) {
            if (h) {
                focus = field;
            } else if (focused) {
                focus = null;
            }
        }
        focused = field == focus;
        if (focused) {
            focusSeen = true;
            if (enabled()) {
                inputs.removeIf(i -> {
                    if (focus != field) {
                        return false;
                    }
                    if (i.key == null) {
                        field.type(i.text);
                        return true;
                    }
                    if (i.key.key() == GLFW.GLFW_KEY_ESCAPE || i.key.key() == GLFW.GLFW_KEY_TAB) {
                        focus = null;
                        return true;
                    }
                    return field.key(i.key);
                });
            }
        }
        field.render(this, new Rect(r.x() + left, r.y() + (r.h() > 50 ? 8 : 0), r.w() - left - 10, r.h() - (r.h() > 50 ? 16 : 0)), placeholder, focused, TextStyle.BODY);
    }

    public boolean isFocused(TextField field) {
        return focus == field;
    }

    public void focus(TextField field) {
        focus = field;
        focusSeen = true;
    }

    public boolean isTyping() {
        return focus != null;
    }

    // ----------------------------------------------------------- scrolling

    /** Draws everything until {@link #endScroll} shifted and clipped; content uses normal coordinates. */
    public void beginScroll(Scroll s, Rect view, float contentHeight) {
        s.max = Math.max(0, contentHeight - view.h());
        s.offset -= scrollIn(view) * 48;
        s.offset = Math.max(0, Math.min(s.max, s.offset));
        s.shown += (s.offset - s.shown) * (1 - (float) Math.exp(-22 * delta));
        if (Math.abs(s.offset - s.shown) < 0.5f) {
            s.shown = s.offset;
        }
        c.pushClip(view.x(), view.y(), view.w(), view.h());
        hitClips.add(new float[]{view.x() + shiftX, view.y() + shiftY, view.right() + shiftX, view.bottom() + shiftY});
        // Snapping to whole pixels keeps text sharp while scrolling.
        float o = Math.round(s.shown * c.scale()) / c.scale();
        c.translate(0, -o);
        shiftY -= o;
    }

    public void endScroll(Scroll s, Rect view) {
        float o = Math.round(s.shown * c.scale()) / c.scale();
        c.translate(0, o);
        shiftY += o;
        hitClips.remove(hitClips.size() - 1);
        c.popClip();
        if (s.max > 0) {
            float h = Math.max(26, view.h() * view.h() / (view.h() + s.max));
            float y = view.y() + s.shown / s.max * (view.h() - h);
            Rect track = new Rect(view.right() - 9, view.y(), 11, view.h());
            boolean hot = hover(track) || s.dragging;
            if (pressedIn(track)) {
                s.dragging = true;
            }
            if (!down) {
                s.dragging = false;
            }
            if (s.dragging) {
                s.offset = s.shown = Math.max(0, Math.min(s.max, (my() - view.y() - h / 2) / (view.h() - h) * s.max));
            }
            float w = hot ? 5 : 3;
            c.round(view.right() - w - 1, y, w, h, w / 2, hot ? 0xA0A9B0BF : 0x60A9B0BF);
        }
    }

    // ---------------------------------------------------------- decoration

    public void title(Rect r, String text, String subtitle) {
        c.text(text, r.x(), r.y(), TextStyle.TITLE, Theme.TEXT);
        if (subtitle != null) {
            c.label(subtitle, r.x(), r.y() + 30, r.w(), 18, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        }
    }

    /** Small rounded label; returns its width. */
    public float badge(float x, float cy, String text, int color) {
        float w = c.width(text, TextStyle.CAPTION) + 14;
        c.round(x, cy - 9, w, 18, 9, Colors.alpha(color, 0.18f));
        c.textCentered(text, x + 7, cy, TextStyle.CAPTION, color);
        return w;
    }

    public void progress(Rect r, float value, int color) {
        c.round(r.x(), r.y(), r.w(), r.h(), r.h() / 2, 0xFF16181E);
        float v = Math.max(0, Math.min(1, value));
        if (v > 0) {
            c.round(r.x(), r.y(), Math.max(r.h(), r.w() * v), r.h(), r.h() / 2, color);
        }
    }

    /** Rotating dots shown while something is loading. */
    public void spinner(float cx, float cy, float radius, int color) {
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            float phase = (float) ((time * 1.3 - i / 8.0) % 1);
            c.circle(cx + (float) Math.cos(a) * radius, cy + (float) Math.sin(a) * radius, radius * 0.2f, Colors.alpha(color, 0.2f + 0.8f * (phase < 0 ? phase + 1 : phase)));
        }
    }

    /** Placeholder for an empty list or a missing connection. */
    public void empty(Rect r, String icon, String title, String text) {
        float w = Math.min(380, r.w() - 40);
        float h = c.paragraphHeight(text, TextStyle.BODY, w);
        float y = r.cy() - (h + 84) / 2;
        c.icon(icon, r.cx(), y + 18, 36, Theme.FAINT);
        c.label(title, r.x(), y + 44, r.w(), 24, TextStyle.HEADING, Theme.TEXT, Align.CENTER);
        List<String> lines = c.wrap(text, TextStyle.BODY, w);
        for (int i = 0; i < lines.size(); i++) {
            c.label(lines.get(i), r.x(), y + 72 + i * TextStyle.BODY.lineHeight(), r.w(), TextStyle.BODY.lineHeight(), TextStyle.BODY, Theme.MUTED, Align.CENTER);
        }
    }
}
