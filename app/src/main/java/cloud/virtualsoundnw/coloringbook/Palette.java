package cloud.virtualsoundnw.coloringbook;

import java.util.Arrays;

/**
 * The palette's colors: the current one and the most recent ones, newest first.
 * Plain Java, so the rules can be unit tested; {@link PaletteView} draws it.
 *
 * A color picked from a strip replaces the current one. Once the current color should be
 * kept (it has painted something, or it came from the row), the next pick moves it into the
 * recent colors instead, so dragging along a strip doesn't fill the row with shades nobody used.
 */
final class Palette {

    static final int RECENT = 8;

    private int current;
    private final int[] recent;
    /** Starts true, so a color restored from the last run is kept too. */
    private boolean keepCurrent = true;

    Palette(int current, int[] recent) {
        if (recent.length != RECENT) throw new IllegalArgumentException("need " + RECENT + " recent colors");
        this.current = current;
        this.recent = recent.clone();
    }

    int current() {
        return current;
    }

    int recent(int i) {
        return recent[i];
    }

    int[] recent() {
        return recent.clone();
    }

    /** The color to paint with; it will be kept when the next pick replaces it. */
    int take() {
        keepCurrent = true;
        return current;
    }

    /** Makes a color picked from a strip or swatch the current one. */
    void pick(int color) {
        if (color == current) return;
        if (keepCurrent) {
            push(current);
            keepCurrent = false;
        }
        current = color;
    }

    /** Makes recent color {@code i} current; the old current color becomes the most recent. */
    void select(int i) {
        int chosen = recent[i];
        System.arraycopy(recent, 0, recent, 1, i);
        recent[0] = current;
        current = chosen;
        // It came from the row, so a strip pick must put it back there, not drop it.
        keepCurrent = true;
    }

    private void push(int color) {
        System.arraycopy(recent, 0, recent, 1, RECENT - 1);
        recent[0] = color;
    }

    @Override
    public String toString() {
        return Integer.toHexString(current) + " " + Arrays.toString(recent);
    }
}
