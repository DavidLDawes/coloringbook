package ml.fomi.apps.coloringbook;

import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.widget.SeekBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDialog;
import androidx.appcompat.widget.AppCompatCheckBox;
import androidx.appcompat.widget.Toolbar;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnTouchListener;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Objects;

import ml.fomi.apps.coloringbook.book.Book;
import ml.fomi.apps.coloringbook.book.Library;

import ml.formi.apps.R;

public class MainActivity extends AppCompatActivity implements OnTouchListener {

    // Which picture was open last, so the app reopens it.
    private static final String PREF_BOOK = "book";
    private static final String PREF_PICTURE = "picture";

    // SeekBar range: 0–170 maps to zoom 1.0×–18.0× in 0.1× steps
    private static final float ZOOM_MIN   = 1.0f;
    private static final float ZOOM_STEP  = 0.1f;
    private static final int   ZOOM_STEPS = 170;   // (18.0 - 1.0) / 0.1

    private PhilImageView centerImageView;
    private BrushImageView brushImageView;

    private ImageView imageViewLeft;
    private ImageView imageViewRight;

    private boolean brushVisible = true;

    private int currentPixelColor = 0;

    private Menu mainMenu;

    private List<Book> books;
    private Book book;

    SharedPreferences sPref;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        Objects.requireNonNull(getSupportActionBar()).setDisplayShowHomeEnabled(true);
        getSupportActionBar().setLogo(R.mipmap.ic_launcher);
        getSupportActionBar().setDisplayUseLogoEnabled(true);

        imageViewLeft  = findViewById(R.id.imageView_left);
        imageViewRight = findViewById(R.id.imageView_right);

        final GradientDrawable drawableLeft = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xFF000000, 0xFF00FF00, 0xFFFFFFFF});
        drawableLeft.setShape(GradientDrawable.RECTANGLE);
        drawableLeft.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        imageViewLeft.setImageDrawable(drawableLeft);

        final GradientDrawable drawableRight = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xFFFF0000, 0xFFFF7F00,
                        0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF,
                        0xFF0000FF, 0xFFFF00FF});
        drawableRight.setShape(GradientDrawable.RECTANGLE);
        drawableRight.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        imageViewRight.setImageDrawable(drawableRight);

        imageViewRight.setOnTouchListener((v, event) -> {
            touchView(v, event);
            updateLeftGradient();
            return true;
        });

        imageViewLeft.setOnTouchListener(this);

        brushImageView = findViewById(R.id.imageView_brush);
        centerImageView = findViewById(R.id.imageView_center);
        centerImageView.setOnImageCommandsListener(brushImageView);
        centerImageView.setOnImageCallbackListener(centerImageView);

        sPref = getPreferences(MODE_PRIVATE);
        books = Library.load(this);
        brushImageView.loadAsset("brush7.svg");
        openLastPicture();

        centerImageView.post(this::helpOnStartWindow);
    }

    // ── Books and pictures ───────────────────────────────────────────────────

    private void openLastPicture() {
        String code = sPref.getString(PREF_BOOK, Library.CLASSIC);
        String file = sPref.getString(PREF_PICTURE, null);
        Book last = books.get(0);
        for (Book b : books) {
            if (b.code.equals(code)) last = b;
        }
        Book.Picture picture = last.pictures.get(0);
        for (Book.Picture p : last.pictures) {
            if (p.file.equals(file)) picture = p;
        }
        openPicture(last, picture);
    }

    private void openPicture(Book b, Book.Picture picture) {
        book = b;
        centerImageView.loadPicture(b, picture);
        sPref.edit().putString(PREF_BOOK, b.code).putString(PREF_PICTURE, picture.file).apply();
        // The picture's title, with the credit line for whoever drew it underneath.
        Objects.requireNonNull(getSupportActionBar()).setTitle(picture.title);
        getSupportActionBar().setSubtitle(b.creditFor(picture));
        invalidateOptionsMenu();
    }

    private void showPicturePicker() {
        String[] titles = new String[book.pictures.size()];
        for (int i = 0; i < titles.length; i++) titles[i] = book.pictures.get(i).title;
        new AlertDialog.Builder(this)
                .setTitle(book.title)
                .setItems(titles, (dialog, which) -> openPicture(book, book.pictures.get(which)))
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
                Bitmap cover = BookAboutDialog.decode(MainActivity.this, b, b.cover, 256);
                if (cover != null) {
                    image.setImageBitmap(cover);
                } else {
                    image.setImageResource(R.mipmap.ic_launcher);
                }
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                row.addView(image, new LinearLayout.LayoutParams(tile, tile));

                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(pad, 0, 0, 0);
                TextView title = new TextView(MainActivity.this);
                title.setText(b.title);
                title.setTextSize(18);
                TextView credit = new TextView(MainActivity.this);
                credit.setText(b.credit);
                texts.addView(title);
                texts.addView(credit);
                row.addView(texts);
                return row;
            }
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.select_book)
                .setAdapter(adapter, (dialog, which) -> {
                    Book b = books.get(which);
                    openPicture(b, b.pictures.get(0));
                })
                .show();
    }

    // ── Color-picker visibility ──────────────────────────────────────────────

    private void setBrushVisible(boolean visible) {
        brushVisible = visible;
        int v = visible ? View.VISIBLE : View.GONE;
        brushImageView.setVisibility(v);
        imageViewLeft.setVisibility(v);
        imageViewRight.setVisibility(v);
        if (mainMenu != null) {
            mainMenu.findItem(R.id.action_toggle_brush)
                    .setTitle(visible ? R.string.hide_brush : R.string.show_brush);
        }
    }

    // ── Zoom dialog ──────────────────────────────────────────────────────────

    private void showZoomDialog() {
        float currentZoom = centerImageView.getZoom();
        float maxZoom     = centerImageView.getMaxZoom();

        // Build a simple layout: label + SeekBar
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);

        final TextView label = new TextView(this);
        label.setText(getString(R.string.zoom_label, currentZoom));
        layout.addView(label);

        final SeekBar seekBar = new SeekBar(this);
        seekBar.setMax(ZOOM_STEPS);
        int initialProgress = Math.round((currentZoom - ZOOM_MIN) / ZOOM_STEP);
        seekBar.setProgress(Math.max(0, Math.min(ZOOM_STEPS, initialProgress)));
        layout.addView(seekBar);

        // Preview zoom live as the user drags
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float zoom = ZOOM_MIN + progress * ZOOM_STEP;
                label.setText(getString(R.string.zoom_label, zoom));
                if (fromUser) {
                    centerImageView.setZoom(zoom, false);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        new AlertDialog.Builder(this)
                .setTitle(R.string.set_zoom)
                .setView(layout)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    float zoom = ZOOM_MIN + seekBar.getProgress() * ZOOM_STEP;
                    centerImageView.setZoom(zoom, true);
                })
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> {
                    // Restore the zoom that was active when the dialog opened
                    centerImageView.setZoom(currentZoom, true);
                })
                .setOnCancelListener(dialog -> centerImageView.setZoom(currentZoom, true))
                .show();
    }

    // ── Gray colors dialog ───────────────────────────────────────────────────

    private void showGrayColorsDialog() {
        final float density = getResources().getDisplayMetrics().density;
        final int pad = (int) (16 * density);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);

        TextView label = new TextView(this);
        label.setText(R.string.select_gray);
        layout.addView(label);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, pad / 2, 0, pad / 2);
        buttons.addView(makeSwatch(R.string.b, Color.BLACK, Color.WHITE, 0, pad / 4));
        buttons.addView(makeSwatch(R.string.w, Color.WHITE, Color.BLACK, pad / 4, 0));
        layout.addView(buttons);

        // Black at the bottom, white at the top, as on the old main-screen strip.
        ImageView grayGradient = new ImageView(this);
        grayGradient.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (120 * density)));
        grayGradient.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{Color.BLACK, Color.WHITE}));
        grayGradient.setScaleType(ImageView.ScaleType.FIT_XY);
        grayGradient.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE)
                    && v.getHeight() > 0) {
                float fromTop = Math.max(0f, Math.min(1f, event.getY() / v.getHeight()));
                int level = Math.round(255 * (1f - fromTop));
                pickColor(Color.rgb(level, level, level));
                updateLeftGradient();
            } else if (action == MotionEvent.ACTION_UP) {
                v.performClick();
            }
            return true;
        });
        layout.addView(grayGradient);

        new AlertDialog.Builder(this)
                .setTitle(R.string.gray_colors)
                .setView(layout)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private TextView makeSwatch(int textRes, int background, int textColor, int marginStart, int marginEnd) {
        TextView swatch = new TextView(this);
        swatch.setText(textRes);
        swatch.setBackgroundColor(background);
        swatch.setTextColor(textColor);
        swatch.setGravity(Gravity.CENTER);
        int p = (int) (12 * getResources().getDisplayMetrics().density);
        swatch.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(marginStart);
        lp.setMarginEnd(marginEnd);
        swatch.setLayoutParams(lp);
        swatch.setOnClickListener(v -> {
            pickColor(background);
            updateLeftGradient();
        });
        return swatch;
    }

    // ── Color selection helpers ──────────────────────────────────────────────

    private void pickColor(int color) {
        currentPixelColor = color;
        brushImageView.pushColor(color);
    }

    /** Rebuilds the left shade strip as black → current color → white. */
    private void updateLeftGradient() {
        imageViewLeft.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{Color.BLACK, currentPixelColor, Color.WHITE}));
    }

    // ────────────────────────────────────────────────────────────────────────

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        touchView(v, event);
        return true;
    }

    private int samplePixelFromView(View v, int x, int y) {
        Bitmap bitmap = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bitmap));
        int color = bitmap.getPixel(x, y);
        bitmap.recycle();
        return color;
    }

    private void touchView(View v, MotionEvent event) {
        final int fieldWidth = 15;
        int y    = (int) event.getY();
        int yImg = v.getMeasuredHeight();
        int x    = (int) event.getX();
        int xImg = v.getMeasuredWidth();

        if ((y >= -fieldWidth) && (y < (yImg + fieldWidth)) && (x >= -fieldWidth) && (x < (xImg + fieldWidth))) {
            if (y >= 0 && y < yImg && x >= 0 && x < xImg) {
                pickColor(samplePixelFromView(v, x, y));
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        centerImageView.cleanup();
        brushImageView.cleanup();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        mainMenu = menu;
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        menu.findItem(R.id.action_select_book).setVisible(books.size() > 1);
        menu.findItem(R.id.action_book_about).setVisible(book != null && book.about != null);
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_share) {
            centerImageView.doShare(uri -> {
                if (uri != null) {
                    Intent myShareIntent = new Intent(Intent.ACTION_SEND);
                    myShareIntent.setType("image/png");
                    myShareIntent.putExtra(Intent.EXTRA_STREAM, uri);
                    myShareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(myShareIntent, "Share to ..."));
                }
            });
            return true;
        } else if (itemId == R.id.action_undo) {
            centerImageView.undoColor();
            return true;
        } else if (itemId == R.id.action_toggle_brush) {
            setBrushVisible(!brushVisible);
            return true;
        } else if (itemId == R.id.action_set_zoom) {
            showZoomDialog();
            return true;
        } else if (itemId == R.id.action_clear_all) {
            new AlertDialog.Builder(this)
                    .setTitle("Clearing all cells")
                    .setMessage("Do you really want to clear all cells? All cells will be white.")
                    .setIcon(android.R.drawable.ic_dialog_alert)
                    .setPositiveButton(android.R.string.yes, (dialog, whichButton) -> {
                        brushImageView.clearAll();
                        centerImageView.clearAll();
                        Toast.makeText(MainActivity.this, "All cells cleared!", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(android.R.string.no, null).show();
            return true;
        } else if (itemId == R.id.action_color_white_cells) {
            new AlertDialog.Builder(this)
                    .setTitle("Coloring all cells.")
                    .setMessage("Do you really want to color all white cells? All white cells will be painted random color.")
                    .setIcon(android.R.drawable.ic_dialog_alert)
                    .setPositiveButton(android.R.string.yes, (dialog, whichButton) -> {
                        brushImageView.colorAllWhite();
                        centerImageView.colorAllWhite();
                        Toast.makeText(MainActivity.this, "All white cells colored!", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(android.R.string.no, null).show();
            return true;
        } else if (itemId == R.id.action_select_image) {
            showPicturePicker();
            return true;
        } else if (itemId == R.id.action_select_book) {
            showBookPicker();
            return true;
        } else if (itemId == R.id.action_book_about) {
            BookAboutDialog.show(this, book);
            return true;
        } else if (itemId == R.id.action_gray_colors) {
            showGrayColorsDialog();
            return true;
        } else if (itemId == R.id.action_about) {
            AboutWindow();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public void AboutWindow() {
        final Dialog aboutWindow = new Dialog(this);
        LinearLayout linearLayout = (LinearLayout) getLayoutInflater().inflate(R.layout.about_dialog, null);
        aboutWindow.requestWindowFeature(Window.FEATURE_NO_TITLE);
        aboutWindow.setContentView(linearLayout);
        final TextView tx = linearLayout.findViewById(R.id.about_textView);
        String[] about_ar = getResources().getStringArray(R.array.text_about);
        tx.setAutoLinkMask(Linkify.EMAIL_ADDRESSES);
        tx.setText(String.join("", about_ar));
        linearLayout.setOnTouchListener((view, motionEvent) -> {
            aboutWindow.dismiss();
            return false;
        });
        aboutWindow.show();
    }

    public void helpOnStartWindow() {
        final String isShowStr = "isShowPref";
        boolean isShow = sPref.getBoolean(isShowStr, true);
        if (isShow) {
            final AppCompatDialog helpWindow = new AppCompatDialog(this);
            final LinearLayout linearLayout = (LinearLayout) getLayoutInflater().inflate(R.layout.help_on_start, null);
            helpWindow.requestWindowFeature(Window.FEATURE_NO_TITLE);
            helpWindow.setContentView(linearLayout);
            final AppCompatCheckBox checkBox = linearLayout.findViewById(R.id.help_view_checkBox);
            checkBox.setChecked(isShow);
            checkBox.setOnCheckedChangeListener((compoundButton, b) -> {
                SharedPreferences.Editor editor = sPref.edit();
                editor.putBoolean(isShowStr, b);
                editor.apply();
            });
            linearLayout.setOnTouchListener((view, motionEvent) -> {
                helpWindow.dismiss();
                return false;
            });
            helpWindow.show();
        }
    }
}
