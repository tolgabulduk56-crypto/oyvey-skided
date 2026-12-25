package dev.ultimatechess.client.ui;

/** Area in layout units with helpers to divide it. */
public record Rect(float x, float y, float w, float h) {
    public float right() {
        return x + w;
    }

    public float bottom() {
        return y + h;
    }

    public float cx() {
        return x + w / 2;
    }

    public float cy() {
        return y + h / 2;
    }

    public boolean contains(float px, float py) {
        return px >= x && py >= y && px < x + w && py < y + h;
    }

    public Rect inset(float p) {
        return new Rect(x + p, y + p, Math.max(0, w - 2 * p), Math.max(0, h - 2 * p));
    }

    public Rect inset(float px, float py) {
        return new Rect(x + px, y + py, Math.max(0, w - 2 * px), Math.max(0, h - 2 * py));
    }

    /** The first units from the top. */
    public Rect top(float height) {
        return new Rect(x, y, w, Math.min(h, height));
    }

    /** Everything below the first units. */
    public Rect below(float height) {
        return new Rect(x, y + height, w, Math.max(0, h - height));
    }

    public Rect bottom(float height) {
        return new Rect(x, y + h - height, w, height);
    }

    public Rect above(float height) {
        return new Rect(x, y, w, Math.max(0, h - height));
    }

    public Rect left(float width) {
        return new Rect(x, y, Math.min(w, width), h);
    }

    public Rect after(float width) {
        return new Rect(x + width, y, Math.max(0, w - width), h);
    }

    public Rect right(float width) {
        return new Rect(x + w - width, y, width, h);
    }

    public Rect before(float width) {
        return new Rect(x, y, Math.max(0, w - width), h);
    }

    public Rect column(int index, int count, float gap) {
        float cw = (w - gap * (count - 1)) / count;
        return new Rect(x + index * (cw + gap), y, cw, h);
    }

    public Rect row(int index, float height, float gap) {
        return new Rect(x, y + index * (height + gap), w, height);
    }

    /** Largest centered square. */
    public Rect square() {
        float s = Math.min(w, h);
        return new Rect(x + (w - s) / 2, y + (h - s) / 2, s, s);
    }

    public Rect center(float width, float height) {
        return new Rect(x + (w - width) / 2, y + (h - height) / 2, width, height);
    }

    public Rect move(float dx, float dy) {
        return new Rect(x + dx, y + dy, w, h);
    }
}
