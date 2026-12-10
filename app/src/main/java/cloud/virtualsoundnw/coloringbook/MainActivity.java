package cloud.virtualsoundnw.coloringbook;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import java.util.List;
import java.util.function.Supplier;

import cloud.virtualsoundnw.coloringbook.book.Book;
import cloud.virtualsoundnw.coloringbook.book.Library;

/**
 * The coloring screen: the palette row at the top, a strip of hues on the right, a strip of
 * shades of the last hue on the left, and the picture in the middle.
 */
public class MainActivity extends AppCompatActivity {

    private static final String PREF_BOOK = "book";
    private static final String PREF_PICTURE = "picture";
    private static final String PREF_SHOW_HELP = "showHelp";

    // Strip colors, bottom to top.
    private static final int[] HUES = {
            0xFFFF0000, 0xFFFF7F00, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF};

    // The zoom slider moves in steps of 0.1×.
    private static final float ZOOM_STEP = 0.1f;
    private static final int ZOOM_STEPS = Math.round((PictureView.MAX_ZOOM - PictureView.MIN_ZOOM) / ZOOM_STEP);

    private PictureView picture;
    private PaletteView palette;
    private ImageView shades;
    private ImageView hues;
    private GradientDrawable shadeGradient;
    private SharedPreferences prefs;

    private List<Book> books;
    private Book book;
    /** The hue the shade strip runs through. */
    private int shadeBase = HUES[0];
    private boolean colorsShown = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        prefs = getPreferences(MODE_PRIVATE);
        picture = findViewById(R.id.picture);
        palette = findViewById(R.id.palette);
        shades = findViewById(R.id.shades);
        hues = findViewById(R.id.hues);

        picture.setColorSource(palette::takeCurrentColor);
        shadeBase = palette.currentColor();
        setUpStrip(hues, () -> HUES, true);
        shadeGradient = setUpStrip(shades, this::shadeColors, false);

        books = Library.load(this);
        openLastPicture();

        if (prefs.getBoolean(PREF_SHOW_HELP, true)) picture.post(this::showHelp);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        picture.cleanup();
    }

    // ── Color strips ─────────────────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")  // a strip is dragged, not clicked
    private GradientDrawable setUpStrip(ImageView strip, Supplier<int[]> colors, boolean setsShadeBase) {
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, colors.get());
        strip.setImageDrawable(gradient);
        strip.setScaleType(ImageView.ScaleType.FIT_XY);
        strip.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) && v.getHeight() > 0) {
                float fromBottom = 1f - event.getY() / v.getHeight();
                int color = Gradients.colorAt(colors.get(), fromBottom);
                palette.pick(color);
                if (setsShadeBase) setShadeBase(color);
            }
            return true;
        });
        return gradient;
    }

    private int[] shadeColors() {
        return new int[]{Color.BLACK, shadeBase, Color.WHITE};
    }

    private void setShadeBase(int color) {
        shadeBase = color;
        shadeGradient.setColors(shadeColors());  // redraws the strip in place
    }

    private void setColorsShown(boolean shown) {
        colorsShown = shown;
        int visibility = shown ? View.VISIBLE : View.GONE;
        palette.setVisibility(visibility);
        shades.setVisibility(visibility);
        hues.setVisibility(visibility);
        invalidateOptionsMenu();
    }

    // ── Books and pictures ───────────────────────────────────────────────────

    private void openLastPicture() {
        String code = prefs.getString(PREF_BOOK, Library.CLASSIC);
        String file = prefs.getString(PREF_PICTURE, null);
        Book last = books.get(0);
        for (Book b : books) {
            if (b.code.equals(code)) last = b;
        }
        Book.Picture first = last.pictures.get(0);
        for (Book.Picture p : last.pictures) {
            if (p.file.equals(file)) first = p;
        }
        openPicture(last, first);
    }

    private void openPicture(Book b, Book.Picture p) {
        book = b;
        picture.load(b, p);
        prefs.edit().putString(PREF_BOOK, b.code).putString(PREF_PICTURE, p.file).apply();
        // The picture's title, with the credit for whoever drew it underneath.
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(p.title);
            getSupportActionBar().setSubtitle(b.creditFor(p));
        }
        invalidateOptionsMenu();
    }

    private void showPicturePicker() {
        String[] titles = new String[book.pictures.size()];
        for (int i = 0; i < titles.length; i++) titles[i] = book.pictures.get(i).title;
        new AlertDialog.Builder(this)
                .setTitle(book.title)
                .setItems(titles, (d, which) -> openPicture(book, book.pictures.get(which)))
                .show();
    }

    /** Each book as its tile, title and credit; picking one opens its first picture. */
    private void showBookPicker() {
        final float density = getResources().getDisplayMetrics().density;
        final int pad = (int) (12 * density);
        final int tile = (int) (56 * density);
        ArrayAdapter<Book> adapter = new ArrayAdapter<Book>(this, 0, books) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                Book b = books.get(position);
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(pad * 2, pad, pad * 2, pad);

                ImageView image = new ImageView(MainActivity.this);
                image.setImageResource(R.mipmap.ic_launcher);  // until the book's tile is read
                if (b.cover != null) BookAboutDialog.loadInto(MainActivity.this, b, b.cover, 256, image, null);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                row.addView(image, new LinearLayout.LayoutParams(tile, tile));

                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(pad, 0, 0, 0);
                TextView title = new TextView(MainActivity.this);
                title.setText(b.title);
                title.setTextSize(18);
                title.setTextColor(Color.BLACK);
                TextView credit = new TextView(MainActivity.this);
                credit.setText(b.credit);
                credit.setTextColor(Color.DKGRAY);
                texts.addView(title);
                texts.addView(credit);
                row.addView(texts);
                return row;
            }
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.books)
                .setAdapter(adapter, (d, which) -> {
                    Book b = books.get(which);
                    openPicture(b, b.pictures.get(0));
                })
                .show();
    }

    // ── Menu ─────────────────────────────────────────────────────────────────

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        menu.findItem(R.id.action_toggle_colors).setTitle(colorsShown ? R.string.hide_colors : R.string.show_colors);
        menu.findItem(R.id.action_books).setVisible(books.size() > 1);
        menu.findItem(R.id.action_book_about).setVisible(book != null && book.about != null);
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_share) {
            share();
        } else if (id == R.id.action_undo) {
            picture.undo();
        } else if (id == R.id.action_toggle_colors) {
            setColorsShown(!colorsShown);
        } else if (id == R.id.action_zoom) {
            showZoomDialog();
        } else if (id == R.id.action_clear_all) {
            confirm(R.string.clear_all_title, R.string.clear_all_message, picture::clearAll);
        } else if (id == R.id.action_color_white) {
            confirm(R.string.color_white_title, R.string.color_white_message, picture::colorWhiteAreas);
        } else if (id == R.id.action_pictures) {
            showPicturePicker();
        } else if (id == R.id.action_books) {
            showBookPicker();
        } else if (id == R.id.action_book_about) {
            BookAboutDialog.show(this, book);
        } else if (id == R.id.action_grays) {
            showGrayDialog();
        } else if (id == R.id.action_about) {
            showAbout();
        } else {
            return super.onOptionsItemSelected(item);
        }
        return true;
    }

    private void share() {
        picture.share(uri -> {
            if (uri == null) {
                Toast.makeText(this, R.string.share_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, getString(R.string.share)));
        });
    }

    private void confirm(int title, int message, Runnable action) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, (d, w) -> action.run())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ── Dialogs ──────────────────────────────────────────────────────────────

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showZoomDialog() {
        final float before = picture.getZoom();
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(8), dp(24), 0);

        final TextView label = new TextView(this);
        label.setText(getString(R.string.zoom_label, before));
        layout.addView(label);

        final SeekBar slider = new SeekBar(this);
        slider.setMax(ZOOM_STEPS);
        slider.setProgress(Math.round((before - PictureView.MIN_ZOOM) / ZOOM_STEP));
        layout.addView(slider);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                float zoom = PictureView.MIN_ZOOM + progress * ZOOM_STEP;
                label.setText(getString(R.string.zoom_label, zoom));
                if (fromUser) picture.setZoom(zoom, false);  // preview while dragging
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        new AlertDialog.Builder(this)
                .setTitle(R.string.zoom)
                .setView(layout)
                .setPositiveButton(android.R.string.ok, (d, w) ->
                        picture.setZoom(PictureView.MIN_ZOOM + slider.getProgress() * ZOOM_STEP, true))
                .setNegativeButton(android.R.string.cancel, (d, w) -> picture.setZoom(before, true))
                .setOnCancelListener(d -> picture.setZoom(before, true))
                .show();
    }

    @SuppressLint("ClickableViewAccessibility")  // the gray strip is dragged, not clicked
    private void showGrayDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(8), dp(24), 0);

        TextView label = new TextView(this);
        label.setText(R.string.pick_gray);
        layout.addView(label);

        LinearLayout swatches = new LinearLayout(this);
        swatches.setPadding(0, dp(8), 0, dp(8));
        swatches.addView(swatch(R.string.black, Color.BLACK, Color.WHITE));
        swatches.addView(swatch(R.string.white, Color.WHITE, Color.BLACK));
        layout.addView(swatches);

        final int[] grays = {Color.BLACK, Color.WHITE};
        ImageView strip = new ImageView(this);
        strip.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, grays));
        strip.setScaleType(ImageView.ScaleType.FIT_XY);
        strip.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) && v.getHeight() > 0) {
                float fromBottom = 1f - event.getY() / v.getHeight();
                pickGray(Gradients.colorAt(grays, fromBottom));
            }
            return true;
        });
        layout.addView(strip, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(120)));

        new AlertDialog.Builder(this)
                .setTitle(R.string.grays)
                .setView(layout)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private TextView swatch(int text, int background, int textColor) {
        TextView swatch = new TextView(this);
        swatch.setText(text);
        swatch.setGravity(Gravity.CENTER);
        GradientDrawable box = new GradientDrawable();
        box.setColor(background);
        box.setStroke(dp(1), Color.GRAY);  // so White shows on a white dialog
        swatch.setBackground(box);
        swatch.setTextColor(textColor);
        swatch.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), 0, dp(2), 0);
        swatch.setLayoutParams(lp);
        swatch.setOnClickListener(v -> pickGray(background));
        return swatch;
    }

    private void pickGray(int gray) {
        palette.pick(gray);
        setShadeBase(gray);
    }

    private void showHelp() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(8), dp(24), 0);
        TextView text = new TextView(this);
        text.setText(R.string.help_text);
        text.setTextSize(16);
        text.setTextColor(Color.BLACK);
        layout.addView(text);
        CheckBox again = new CheckBox(this);
        again.setText(R.string.show_on_start);
        again.setChecked(true);
        again.setOnCheckedChangeListener((b, checked) -> prefs.edit().putBoolean(PREF_SHOW_HELP, checked).apply());
        layout.addView(again);

        new AlertDialog.Builder(this)
                .setTitle(R.string.help_title)
                .setView(layout)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void showAbout() {
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
            // leave it out
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.app_name)
                .setMessage(getString(R.string.about_text, version))
                .setPositiveButton(R.string.close, null)
                .show();
    }
}
