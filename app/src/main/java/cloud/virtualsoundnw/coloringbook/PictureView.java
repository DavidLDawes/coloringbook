package cloud.virtualsoundnw.coloringbook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
import android.graphics.RectF;
import android.graphics.drawable.PictureDrawable;
import android.net.Uri;
import android.os.Environment;
import android.util.AttributeSet;
import android.util.Log;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.content.FileProvider;

import com.github.DavidLDawes.photoview.OnMatrixChangedListener;
import com.github.DavidLDawes.photoview.OnPhotoTapListener;
import com.github.DavidLDawes.photoview.PhotoViewAttacher;
import com.pixplicity.sharp.OnSvgElementListener;
import com.pixplicity.sharp.Sharp;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cloud.virtualsoundnw.coloringbook.book.Book;

/**
 * Shows one picture and lets people color it: tap an area to fill it with the current color,
 * pinch or double-tap to zoom.
 *
 * An area is a filled SVG element that has an id. The picture is redrawn from its shapes
 * with each area in its own color, and taps are matched to areas through a hidden bitmap
 * in which every area is drawn in a color that encodes its number.
 *
 * Threading: Sharp parses on a background thread and reports each element to a
 * {@link Collector} made for that load; the results reach the view on the main thread.
 * Saved colors are read and written on {@link #DB}, one thread for the whole app, so writes
 * keep their order.
 */
public class PictureView extends AppCompatImageView implements OnPhotoTapListener, OnMatrixChangedListener {

    /** Supplies the color a tap paints with. */
    interface ColorSource {
        int takeCurrentColor();
    }

    /** Receives the shareable file, or null if it couldn't be written. */
    interface ShareCallback {
        void onShareReady(@Nullable Uri uri);
    }

    private static final String TAG = "PictureView";
    static final int NO_AREA = -1;

    static final float MIN_ZOOM = 1f;
    static final float MAX_ZOOM = 18f;
    private static final float MID_ZOOM = 6f;

    private static final int SHARE_WIDTH = 1920;
    private static final int SHARE_MARGIN = 20;

    private static final ExecutorService DB = Executors.newSingleThreadExecutor();
    private static final ExecutorService FILES = Executors.newSingleThreadExecutor();

    /** One drawn element, in drawing order. */
    private static final class Shape {
        final Path path;    // in picture coordinates
        final Paint paint;  // a copy of the paint Sharp drew it with
        final int area;     // NO_AREA for elements that keep their own color

        Shape(Path path, Paint paint, int area) {
            this.path = path;
            this.paint = paint;
            this.area = area;
        }
    }

    private final PhotoViewAttacher zoom;
    private final Matrix display = new Matrix();
    private final Matrix displayInverse = new Matrix();
    private final Paint areaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();

    private ColorSource colorSource = () -> Color.BLACK;

    private PictureDrawable drawable;
    private Bitmap areaMap;
    private List<Shape> shapes = Collections.emptyList();
    private List<Path> areaPaths = Collections.emptyList();
    private List<Integer> colors = new ArrayList<>();
    /** Where this picture's colors are saved; null if they can't be. */
    @Nullable private String saveKey;

    /** Bumped by every load and by {@link #cleanup}, so a superseded load is dropped. */
    private int generation;
    private boolean ready;

    // One step of undo: the area last colored and the color it had.
    private int undoArea = NO_AREA;
    private int undoColor;

    public PictureView(Context context) {
        this(context, null);
    }

    public PictureView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        // The attacher zooms and pans through the image matrix, which ImageView applies
        // only in MATRIX mode.
        setScaleType(ScaleType.MATRIX);
        zoom = new PhotoViewAttacher(this);
        // Largest first: each setter checks min < medium < max against the current values.
        zoom.setMaximumScale(MAX_ZOOM);
        zoom.setMediumScale(MID_ZOOM);
        zoom.setMinimumScale(MIN_ZOOM);
        zoom.setOnPhotoTapListener(this);
        zoom.setOnMatrixChangeListener(this);
    }

    void setColorSource(ColorSource source) {
        colorSource = source;
    }

    // ── Loading ──────────────────────────────────────────────────────────────

    void load(Book book, Book.Picture picture) {
        if (book.source == null) throw new IllegalArgumentException("book has no source");
        final int thisLoad = ++generation;
        ready = false;
        undoArea = NO_AREA;

        Collector collector = new Collector(ColorStore.get(getContext()), book.keyFor(picture),
                picture.sha256, book.startWhite);
        Sharp sharp = book.source.svg(getContext(), picture.file);
        sharp.setOnElementListener(collector);
        sharp.getDrawable(this, d -> {
            if (thisLoad == generation) show(d, collector);
        });
    }

    private void show(PictureDrawable d, Collector c) {
        drawable = d;
        shapes = c.shapes;
        areaPaths = c.areaPaths;
        colors = c.colors;
        saveKey = c.readFailed ? null : c.key;

        if (c.readFailed) {
            Log.e(TAG, "Saved colors could not be read; this picture's colors won't be saved.");
        } else if (c.saved < colors.size()) {
            // Save the starting colors of areas seen for the first time.
            final ColorStore store = c.store;
            final String key = c.key;
            final int first = c.saved;
            final List<Integer> fresh = new ArrayList<>(colors.subList(first, colors.size()));
            DB.execute(() -> store.saveFrom(key, first, fresh));
        }

        setImageDrawable(d);
        buildAreaMap();
        redraw();
        zoom.update();
        ready = true;
    }

    /**
     * Collects one load's elements on Sharp's parse thread. Nothing here is shared with
     * the view until {@link #show} takes the results on the main thread.
     */
    private final class Collector implements OnSvgElementListener {
        final ColorStore store;
        final String key;
        @Nullable final String sha256;
        final boolean startWhite;

        final List<Shape> shapes = new ArrayList<>();
        final List<Path> areaPaths = new ArrayList<>();
        final List<Integer> colors = new ArrayList<>();
        List<Integer> savedColors = Collections.emptyList();
        int saved;
        boolean readFailed;

        Collector(ColorStore store, String key, @Nullable String sha256, boolean startWhite) {
            this.store = store;
            this.key = key;
            this.sha256 = sha256;
            this.startWhite = startWhite;
        }

        @Override
        public void onSvgStart(@NonNull Canvas canvas, @Nullable RectF bounds) {
            // Read on the database thread, after any writes still queued for this picture.
            try {
                savedColors = DB.submit(() -> store.load(key, sha256)).get();
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Reading saved colors failed", e);
                readFailed = true;
            }
        }

        @Override
        @SuppressWarnings("deprecation")  // Canvas.getMatrix: Sharp's transforms are only on the canvas
        public <T> T onSvgElement(@Nullable String id, @NonNull T element, @Nullable RectF elementBounds,
                                  @NonNull Canvas canvas, @Nullable RectF canvasBounds, @Nullable Paint paint) {
            if (paint == null || !(element instanceof Path)) return element;

            // Sharp applies SVG transforms to the canvas, so the path is in the element's
            // own coordinates: keep a copy moved into picture coordinates.
            Matrix matrix = canvas.getMatrix();
            Path path = new Path((Path) element);
            path.transform(matrix);
            Paint copy = new Paint(paint);
            copy.setStrokeWidth(matrix.mapRadius(paint.getStrokeWidth()));

            // Each element is reported once for its fill and once for its outline;
            // only a fill with an id is a colorable area.
            int area = NO_AREA;
            if (id != null && paint.getStyle() != Paint.Style.STROKE) {
                area = areaPaths.size();
                areaPaths.add(path);
            }
            shapes.add(new Shape(path, copy, area));
            return element;
        }

        @Override
        public <T> void onSvgElementDrawn(@Nullable String id, @NonNull T element,
                                          @NonNull Canvas canvas, @Nullable Paint paint) {
        }

        @Override
        public void onSvgEnd(@NonNull Canvas canvas, @Nullable RectF bounds) {
            saved = Math.min(savedColors.size(), areaPaths.size());
            for (int i = 0; i < areaPaths.size(); i++) {
                if (i < saved) {
                    colors.add(savedColors.get(i));
                } else {
                    colors.add(startWhite ? Color.WHITE : randomColor());
                }
            }
        }
    }

    /** Draws every area into {@link #areaMap} in a color that encodes its number plus one. */
    private void buildAreaMap() {
        Picture picture = drawable.getPicture();
        if (areaMap != null) areaMap.recycle();
        areaMap = Bitmap.createBitmap(Math.max(1, picture.getWidth()), Math.max(1, picture.getHeight()),
                Bitmap.Config.ARGB_8888);
        areaMap.eraseColor(Color.TRANSPARENT);

        // No anti-aliasing: an edge pixel must belong to one area, not a blend of two.
        Paint paint = new Paint();
        paint.setStyle(Paint.Style.FILL);
        Canvas canvas = new Canvas(areaMap);
        for (int i = 0; i < areaPaths.size(); i++) {
            paint.setColor(0xFF000000 | (i + 1));
            canvas.drawPath(areaPaths.get(i), paint);
        }
    }

    /** The area at a point in picture coordinates, or NO_AREA. */
    int areaAt(float x, float y) {
        if (areaMap == null) return NO_AREA;
        int px = (int) Math.floor(x);
        int py = (int) Math.floor(y);
        if (px < 0 || py < 0 || px >= areaMap.getWidth() || py >= areaMap.getHeight()) return NO_AREA;
        int area = (areaMap.getPixel(px, py) & 0xFFFFFF) - 1;
        return area < colors.size() ? area : NO_AREA;
    }

    /** Re-records the picture with each area in its current color. */
    private void redraw() {
        if (drawable == null) return;
        Picture picture = drawable.getPicture();
        Canvas canvas = picture.beginRecording(picture.getWidth(), picture.getHeight());
        for (Shape shape : shapes) {
            if (shape.area == NO_AREA) {
                canvas.drawPath(shape.path, shape.paint);
            } else {
                areaPaint.set(shape.paint);
                areaPaint.setShader(null);  // a gradient fill would hide the chosen color
                areaPaint.setColor(colors.get(shape.area));
                canvas.drawPath(shape.path, areaPaint);
            }
        }
        picture.endRecording();
        invalidate();
    }

    // ── Coloring ─────────────────────────────────────────────────────────────

    @Override
    public void onPhotoTap(ImageView view, float x, float y) {
        if (!ready) return;  // the picture, or the next one, is still loading
        // x and y are fractions of the displayed picture; turn them into view pixels,
        // then undo the zoom and pan to get picture coordinates.
        RectF shown = zoom.getDisplayRect();
        if (shown == null) return;
        float[] point = {shown.left + x * shown.width(), shown.top + y * shown.height()};
        displayInverse.mapPoints(point);

        int area = areaAt(point[0], point[1]);
        if (area == NO_AREA) return;
        undoArea = area;
        undoColor = colors.get(area);
        setAreaColor(area, colorSource.takeCurrentColor());
        redraw();
    }

    @Override
    public void onMatrixChanged(RectF rect) {
        if (zoom == null) return;  // called while the attacher is being set up
        zoom.getDisplayMatrix(display);
        display.invert(displayInverse);
    }

    private void setAreaColor(int area, int color) {
        if (colors.get(area) == color) return;
        colors.set(area, color);
        final String key = saveKey;
        if (key != null) {
            final ColorStore store = ColorStore.get(getContext());
            DB.execute(() -> store.save(key, area, color));
        }
    }

    void undo() {
        if (!ready || undoArea == NO_AREA) return;
        setAreaColor(undoArea, undoColor);
        undoArea = NO_AREA;
        redraw();
    }

    /** Makes every area white. Not undoable. */
    void clearAll() {
        if (!ready) return;
        undoArea = NO_AREA;
        Collections.fill(colors, Color.WHITE);
        saveAll();
        redraw();
    }

    /** Gives every white area a random color. Not undoable. */
    void colorWhiteAreas() {
        if (!ready) return;
        undoArea = NO_AREA;
        for (int i = 0; i < colors.size(); i++) {
            if (colors.get(i) == Color.WHITE) colors.set(i, randomColor());
        }
        saveAll();
        redraw();
    }

    private void saveAll() {
        final String key = saveKey;
        if (key == null) return;
        final ColorStore store = ColorStore.get(getContext());
        final List<Integer> snapshot = new ArrayList<>(colors);
        DB.execute(() -> store.saveFrom(key, 0, snapshot));
    }

    private int randomColor() {
        return Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }

    // ── Zoom ─────────────────────────────────────────────────────────────────

    float getZoom() {
        return zoom.getScale();
    }

    /** Zooms around the middle of the picture as it is shown now. */
    void setZoom(float scale, boolean animate) {
        float clamped = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, scale));
        RectF shown = zoom.getDisplayRect();
        if (shown != null) {
            zoom.setScale(clamped, shown.centerX(), shown.centerY(), animate);
        } else {
            zoom.setScale(clamped, animate);
        }
    }

    // ── Sharing ──────────────────────────────────────────────────────────────

    /** Writes the picture as a PNG for sharing; the callback runs on the main thread. */
    void share(ShareCallback callback) {
        if (!ready) {
            callback.onShareReady(null);
            return;
        }
        // A copy, because a tap re-records the view's picture while this one is drawn.
        final Picture picture = new Picture(drawable.getPicture());
        final Context context = getContext();
        FILES.execute(() -> {
            Uri uri = null;
            Bitmap bitmap = null;
            try {
                float scale = (float) (SHARE_WIDTH - 2 * SHARE_MARGIN) / Math.max(1, picture.getWidth());
                int height = Math.round(picture.getHeight() * scale) + 2 * SHARE_MARGIN;
                bitmap = Bitmap.createBitmap(SHARE_WIDTH, height, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(Color.WHITE);
                canvas.drawPicture(picture, new RectF(SHARE_MARGIN, SHARE_MARGIN,
                        SHARE_WIDTH - SHARE_MARGIN, height - SHARE_MARGIN));

                // One file, overwritten each time, so shared pictures don't pile up.
                File file = new File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "coloring.png");
                try (FileOutputStream out = new FileOutputStream(file)) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
            } catch (Exception e) {
                Log.e(TAG, "Saving the picture to share failed", e);
            } finally {
                if (bitmap != null) bitmap.recycle();
            }
            final Uri result = uri;
            post(() -> callback.onShareReady(result));
        });
    }

    /** Call when the view is going away: stops zoom handling and drops any load in progress. */
    void cleanup() {
        zoom.cleanup();
        generation++;
        ready = false;
    }
}
