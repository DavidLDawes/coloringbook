package cloud.virtualsoundnw.coloringbook;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * A row of color boxes: the current color first, in a wider box, then the colors used
 * most recently. Tapping a recent color makes it current. The rules for which colors stay
 * in the row are in {@link Palette}.
 */
public class PaletteView extends View {

    private static final int CURRENT_WIDTH = 2;  // the current box, in box widths
    private static final String PREFS = "palette";

    private static final int DEFAULT_CURRENT = 0xFFF44336;
    private static final int[] DEFAULT_RECENT = {
            0xFFFF9800, 0xFFFFEB3B, 0xFF4CAF50, 0xFF03A9F4,
            0xFF3F51B5, 0xFF9C27B0, 0xFFE91E63, 0xFF795548,
    };

    private final Palette palette;
    private int touchedBox = -1;

    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    public PaletteView(Context context) {
        this(context, null);
    }

    public PaletteView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        outline.setStyle(Paint.Style.STROKE);
        outline.setColor(Color.BLACK);
        palette = restore();
        setContentDescription(context.getString(R.string.palette_description));
    }

    int currentColor() {
        return palette.current();
    }

    /** The color to paint with. */
    int takeCurrentColor() {
        return palette.take();
    }

    /** Makes a color picked from a strip or swatch the current one. */
    void pick(int color) {
        palette.pick(color);
        changed();
    }

    private void changed() {
        save();
        invalidate();
    }

    // ── Drawing and touch ────────────────────────────────────────────────────

    private float unit() {
        return (float) getWidth() / (CURRENT_WIDTH + Palette.RECENT);
    }

    /** -1 for the current box, 0.. for recent colors. */
    private int boxAt(float x) {
        int units = (int) (x / unit());
        return units < CURRENT_WIDTH ? -1 : Math.min(Palette.RECENT - 1, units - CURRENT_WIDTH);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float unit = unit();
        float gap = 3 * density;
        float radius = 6 * density;
        float top = gap;
        float bottom = getHeight() - gap;

        box.set(gap, top, CURRENT_WIDTH * unit - gap, bottom);
        drawBox(canvas, palette.current(), 3 * density, radius);
        for (int i = 0; i < Palette.RECENT; i++) {
            float left = (CURRENT_WIDTH + i) * unit;
            box.set(left + gap, top, left + unit - gap, bottom);
            drawBox(canvas, palette.recent(i), 1.5f * density, radius);
        }
    }

    private void drawBox(Canvas canvas, int color, float stroke, float radius) {
        fill.setColor(color);
        canvas.drawRoundRect(box, radius, radius, fill);
        outline.setStrokeWidth(stroke);
        canvas.drawRoundRect(box, radius, radius, outline);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                int i = boxAt(event.getX());
                if (i >= 0 && i != touchedBox) {  // once per box while sliding
                    palette.select(i);
                    changed();
                }
                touchedBox = i;
                return true;
            case MotionEvent.ACTION_UP:
                touchedBox = -1;
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                touchedBox = -1;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {  // lint: a view that handles touches must override this
        return super.performClick();
    }

    // ── Saved between runs ───────────────────────────────────────────────────

    private void save() {
        StringBuilder list = new StringBuilder();
        for (int c : palette.recent()) {
            if (list.length() > 0) list.append(',');
            list.append(c);
        }
        prefs().edit().putInt("current", palette.current()).putString("recent", list.toString()).apply();
    }

    private Palette restore() {
        SharedPreferences prefs = prefs();
        int[] recent = DEFAULT_RECENT.clone();
        String saved = prefs.getString("recent", null);
        if (saved != null) {
            String[] parts = saved.split(",");
            for (int i = 0; i < recent.length && i < parts.length; i++) {
                try {
                    recent[i] = Integer.parseInt(parts[i]);
                } catch (NumberFormatException ignored) {
                    // keep the default for this box
                }
            }
        }
        return new Palette(prefs.getInt("current", DEFAULT_CURRENT), recent);
    }

    private SharedPreferences prefs() {
        return getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
