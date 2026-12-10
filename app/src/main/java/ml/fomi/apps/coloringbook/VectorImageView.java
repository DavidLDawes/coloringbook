package ml.fomi.apps.coloringbook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.PictureDrawable;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import android.util.AttributeSet;
import android.util.Log;
import android.widget.ImageView;

import com.pixplicity.sharp.OnSvgElementListener;
import com.pixplicity.sharp.Sharp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.fomi.apps.coloringbook.book.Book;
import ml.fomi.apps.coloringbook.db.SectorsDAO;
import ml.formi.apps.R;

/**
 * Created by Rius on 29.03.17.
 * An SVG picture whose sectors (filled elements that have an id) can be recolored.
 *
 * Threading: Sharp parses on a background thread and reports each element to a
 * {@link SvgCollector} made for that load. The collector's results are handed
 * to the view on the main thread, and only then become visible; everything
 * else here runs on the main thread. Database work runs on {@link #DB}, one
 * thread for the whole app, so writes keep their order even across activity
 * restarts.
 */
public abstract class VectorImageView extends AppCompatImageView {

    private static final String TAG = "VectorImageView";

    /** Returned by the hit tests when a point is on no sector. */
    static final int NO_SECTOR = -1;

    private static final ExecutorService DB = Executors.newSingleThreadExecutor();

    /** One drawn element, in drawing order. */
    private static final class Shape {
        final Path path;    // in picture coordinates
        final Paint paint;  // copy of the paint Sharp drew it with (fill or stroke)
        final int sector;   // NO_SECTOR for elements that keep their own color

        Shape(Path path, Paint paint, int sector) {
            this.path = path;
            this.paint = paint;
            this.sector = sector;
        }
    }

    private OnImageCommandsListener onImageCommandsListener;
    private OnImageCallbackListener onImageCallbackListener;

    private PictureDrawable sharpDrawable;
    private Bitmap bitmapMap;
    private List<Shape> shapes = Collections.emptyList();
    private List<Path> sectorPaths = Collections.emptyList();
    private List<Float> brushSectors = Collections.emptyList();
    private ArrayList<Integer> sectorsColors = new ArrayList<>();
    private SectorsDAO sectorsDAO;

    /** Bumped by every load and by cleanup, so a superseded load's result is dropped. */
    private int loadGeneration = 0;
    private boolean ready = false;

    private final Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();

    public VectorImageView(Context context) {
        super(context);
    }

    public VectorImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public VectorImageView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** True once a picture has loaded; taps and color changes are ignored before that. */
    boolean isReady() {
        return ready;
    }

    /** Loads an SVG from the app's assets; its colors are saved under the asset name. */
    public void loadAsset(String assetName) {
        load(Sharp.loadAsset(getContext().getAssets(), assetName), assetName, null, false);
    }

    /** Loads one of a book's pictures. */
    public void loadPicture(Book book, Book.Picture picture) {
        if (book.source == null) throw new IllegalArgumentException("book has no source");
        load(book.source.svg(getContext(), picture.file), book.keyFor(picture), picture.sha256, book.startWhite);
    }

    /**
     * @param key        what the picture's colors are saved under
     * @param sha256     the file's hash, or null if unknown; a changed file resets its colors
     * @param startWhite unsaved areas start white instead of a random color
     */
    protected void load(Sharp sharp, String key, @Nullable String sha256, boolean startWhite) {
        final int generation = ++loadGeneration;
        ready = false;

        SvgCollector collector = new SvgCollector(new SectorsDAO(getContext(), key, sha256), startWhite);
        sharp.setOnElementListener(collector);
        sharp.getDrawable(this, sd -> {
            if (generation != loadGeneration) return;  // superseded, or the view was cleaned up
            show(sd, collector);
        });
    }

    private void show(PictureDrawable sd, SvgCollector c) {
        sharpDrawable = sd;
        shapes = c.shapes;
        sectorPaths = c.sectorPaths;
        brushSectors = c.brushSectors;
        sectorsColors = c.colors;
        sectorsDAO = c.dao;

        if (c.loadFailed) {
            Log.e(TAG, "Saved colors could not be read; this session's colors won't be saved.");
            sectorsDAO = null;
        } else if (c.rewrite) {
            final List<Integer> snapshot = new ArrayList<>(sectorsColors);
            DB.execute(() -> c.dao.replaceAll(snapshot));
        } else if (c.saved < sectorsColors.size()) {
            final List<Integer> snapshot = new ArrayList<>(sectorsColors);
            DB.execute(() -> c.dao.insertMissing(snapshot));
        }

        setImageDrawable(sharpDrawable);
        createMap();
        updatePicture();
        ready = true;

        if (onImageCallbackListener != null)
            onImageCallbackListener.imageCallback();
    }

    /**
     * Receives one load's elements on Sharp's parse thread. Nothing here is
     * shared with the view until the main thread takes the results in show().
     */
    private final class SvgCollector implements OnSvgElementListener {
        final SectorsDAO dao;
        final boolean startWhite;
        final List<Shape> shapes = new ArrayList<>();
        final List<Path> sectorPaths = new ArrayList<>();
        final List<Float> brushSectors = new ArrayList<>();
        final ArrayList<Integer> colors = new ArrayList<>();
        int saved;
        boolean rewrite;
        boolean loadFailed;

        private List<Integer> savedColors = Collections.emptyList();
        private String lastFillId;

        // Older versions made a sector of every element with an id, its stroke
        // included, and drew the stroke filled over the fill, so the stroke's
        // color is the one people saw. legacyVisible.get(s) is the old index
        // whose color sector s shows.
        private int legacyCount;
        private final List<Integer> legacyVisible = new ArrayList<>();

        SvgCollector(SectorsDAO dao, boolean startWhite) {
            this.dao = dao;
            this.startWhite = startWhite;
        }

        @Override
        public void onSvgStart(@NonNull Canvas canvas, @Nullable RectF bounds) {
            // Read on the database thread, after any writes still queued for this picture.
            try {
                savedColors = DB.submit(dao::load).get();
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Reading saved colors failed", e);
                loadFailed = true;
            }
        }

        @Override
        public <T> T onSvgElement(@Nullable String id, @NonNull T element, @Nullable RectF elementBounds,
                                  @NonNull Canvas canvas, @Nullable RectF canvasBounds, @Nullable Paint paint) {
            if (paint == null || !(element instanceof Path)) return element;

            // Sharp applies SVG transforms with canvas.concat(), so the path is in
            // the element's own coordinates: bake the current matrix into a copy.
            Matrix matrix = canvas.getMatrix();
            Path path = new Path((Path) element);
            path.transform(matrix);
            Paint copy = new Paint(paint);
            copy.setStrokeWidth(matrix.mapRadius(paint.getStrokeWidth()));

            int sector = NO_SECTOR;
            boolean fill = paint.getStyle() != Paint.Style.STROKE;
            if (id != null) {
                int legacyIndex = legacyCount++;
                if (fill) {
                    sector = sectorPaths.size();
                    sectorPaths.add(path);
                    legacyVisible.add(legacyIndex);
                    lastFillId = id;
                    float left = elementBounds != null ? elementBounds.left : -1;
                    float width = canvasBounds != null ? canvasBounds.width() : -1;
                    brushSectors.add(left / width);
                } else if (id.equals(lastFillId)) {
                    legacyVisible.set(legacyVisible.size() - 1, legacyIndex);  // outline of that fill
                }
            }
            shapes.add(new Shape(path, copy, sector));
            return element;
        }

        @Override
        public <T> void onSvgElementDrawn(@Nullable String id, @NonNull T element,
                                          @NonNull Canvas canvas, @Nullable Paint paint) {
        }

        @Override
        public void onSvgEnd(@NonNull Canvas canvas, @Nullable RectF bounds) {
            int count = sectorPaths.size();
            saved = savedColors.size();
            // Saved in the old numbering: there are fewer sectors now than old
            // ones, and the rows cover them all. Rows past legacyCount are
            // duplicates an older version inserted and never read.
            rewrite = legacyCount > count && saved >= legacyCount;
            for (int i = 0; i < count; i++) {
                if (rewrite) {
                    colors.add(savedColors.get(legacyVisible.get(i)));
                } else if (i < saved) {
                    colors.add(savedColors.get(i));
                } else {
                    colors.add(startWhite ? Color.WHITE : randomColor());
                }
            }
        }
    }

    private int randomColor() {
        return Color.argb(255, random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }

    /**
     * Look up the sector at the given SVG-space pixel coordinates.
     * The caller is responsible for converting view/screen coordinates into
     * SVG-space pixels (e.g. via the inverse of the PhotoView display matrix).
     *
     * @param svgX X coordinate in SVG pixel space
     * @param svgY Y coordinate in SVG pixel space
     * @return sector index (≥ 0), or NO_SECTOR if outside all sectors
     */
    int getSector(float svgX, float svgY) {
        if (bitmapMap == null) return NO_SECTOR;
        int lX = (int) Math.floor(svgX);
        int lY = (int) Math.floor(svgY);
        if (lX >= 0 && lY >= 0 && lX < bitmapMap.getWidth() && lY < bitmapMap.getHeight()) {
            int sector = (bitmapMap.getPixel(lX, lY) & 0xFFFFFF) - 1;
            return sector < sectorsColors.size() ? sector : NO_SECTOR;
        }
        return NO_SECTOR;
    }

    int getSector(final ImageView imageView, float x, float y) {
        float paddingEventX = x / imageView.getWidth();

        int sectorId = NO_SECTOR;
        for (float fl : brushSectors) {
            if (paddingEventX < fl) break;
            sectorId++;
        }
        return sectorId;
    }

    void setSectorColor(int i, int c) {
        if (i < 0 || i >= sectorsColors.size() || sectorsColors.get(i) == c) return;
        sectorsColors.set(i, c);
        final SectorsDAO dao = sectorsDAO;
        if (dao != null) DB.execute(() -> dao.update(i, c));
    }

    /** The sector's color; for NO_SECTOR, sector 0's. Black before a picture has loaded. */
    int getColorFromSector(int i) {
        if (sectorsColors.isEmpty()) return Color.BLACK;
        if (i < 0 || i >= sectorsColors.size()) return sectorsColors.get(0);
        return sectorsColors.get(i);
    }

    int getSizeSectors() {
        return sectorsColors.size();
    }

    void setOnImageCommandsListener(OnImageCommandsListener onImageCommandsListener) {
        this.onImageCommandsListener = onImageCommandsListener;
    }

    OnImageCommandsListener getOnImageCommandsListener() {
        return onImageCommandsListener;
    }

    interface OnImageCommandsListener {
        int getCurrentColor();
    }

    public void setOnImageCallbackListener(OnImageCallbackListener onImageCallbackListener) {
        this.onImageCallbackListener = onImageCallbackListener;
    }

    interface OnImageCallbackListener {
        void imageCallback();
    }

    private void createMap() {
        Picture picture = sharpDrawable.getPicture();

        // Draw each sector path as a solid filled region with its index+1 as the color.
        // Anti-aliasing is OFF so boundary pixels are unambiguously one sector or another.
        // We draw directly onto a fresh bitmap — NOT via sharpDrawable.draw() — so only
        // filled interiors are encoded, never strokes or SVG decoration.
        Paint paint = new Paint();
        paint.setAntiAlias(false);
        paint.setStyle(Paint.Style.FILL);

        if (bitmapMap != null) bitmapMap.recycle();
        bitmapMap = Bitmap.createBitmap(picture.getWidth(), picture.getHeight(), Bitmap.Config.ARGB_8888);
        bitmapMap.eraseColor(Color.TRANSPARENT);

        Canvas bitmapCanvas = new Canvas(bitmapMap);
        for (int i = 0; i < sectorPaths.size(); i++) {
            // Encode sector index as color: sector 0 → 0x00000001, sector 1 → 0x00000002, …
            // Alpha must be 0xFF so the pixel is opaque and readable via getPixel().
            paint.setColor((i + 1) | 0xFF000000);
            bitmapCanvas.drawPath(sectorPaths.get(i), paint);
        }
    }

    public Bitmap getShareBitmap(Drawable drawable) {
        int w = getResources().getDimensionPixelSize(ml.formi.apps.R.dimen.share_image_width_px);
        int iw = drawable.getIntrinsicWidth();
        int ih = drawable.getIntrinsicHeight();
        float ar = (float) iw / w;
        int ah = (int) (ih / ar);
        int aw = (int) (iw / ar);

        Bitmap btm = Bitmap.createBitmap(aw, ah, Bitmap.Config.ARGB_8888);
        btm.eraseColor(0xFFFFFFFF);
        Canvas canvas = new Canvas(btm);
        int p = getResources().getDimensionPixelSize(R.dimen.share_image_padding_px);
        drawable.setBounds(p, p, aw - p, ah - p);
        drawable.draw(canvas);
        return btm;
    }

    /** Call when the view is going away: drops any load still in progress. */
    public void cleanup() {
        loadGeneration++;
        ready = false;
    }

    public void clearAll() {
        if (!ready) return;
        Collections.fill(sectorsColors, Color.WHITE);
        final SectorsDAO dao = sectorsDAO;
        if (dao != null) DB.execute(dao::clearAllWhite);
        updatePicture();
    }

    public void colorAllWhite() {
        if (!ready) return;
        for (int i = 0; i < sectorsColors.size(); i++) {
            if (sectorsColors.get(i) == Color.WHITE) {
                sectorsColors.set(i, randomColor());
            }
        }
        final SectorsDAO dao = sectorsDAO;
        final List<Integer> snapshot = new ArrayList<>(sectorsColors);
        if (dao != null) DB.execute(() -> dao.updateBatch(snapshot));
        updatePicture();
    }

    public void updatePicture() {
        if (sharpDrawable == null) return;
        Picture picture = sharpDrawable.getPicture();
        Canvas canvas = picture.beginRecording(picture.getWidth(), picture.getHeight());
        for (Shape shape : shapes) {
            if (shape.sector == NO_SECTOR) {
                canvas.drawPath(shape.path, shape.paint);
            } else {
                drawPaint.set(shape.paint);
                drawPaint.setShader(null);  // a gradient fill would hide the chosen color
                drawPaint.setColor(sectorsColors.get(shape.sector));
                canvas.drawPath(shape.path, drawPaint);
            }
        }
        picture.endRecording();
        invalidate();
    }
}
