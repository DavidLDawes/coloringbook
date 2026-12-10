package ml.fomi.apps.coloringbook;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import java.io.IOException;
import java.io.InputStream;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.fomi.apps.coloringbook.book.Book;
import ml.formi.apps.R;

/**
 * A book's About page: who made it, a short bio, photos of their books, and any links.
 *
 * The page opens only from the book's own menu item, and links open in the browser only
 * after a grown-up answers a sum: books may be used by children.
 */
final class BookAboutDialog {

    private static final String TAG = "BookAboutDialog";
    private static final Random RANDOM = new Random();
    /** Book images are decoded here, off the main thread. */
    private static final ExecutorService IMAGES = Executors.newSingleThreadExecutor();

    private BookAboutDialog() {
    }

    static void show(Activity activity, Book book) {
        Book.About about = book.about;
        if (about == null) return;
        final float density = activity.getResources().getDisplayMetrics().density;
        final int pad = (int) (16 * density);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, pad / 2, pad, pad);

        TextView credit = text(activity, book.credit, 14);
        credit.setTypeface(null, Typeface.ITALIC);
        credit.setTextColor(Color.DKGRAY);
        column.addView(credit);

        if (about.photo != null) {
            ImageView image = new ImageView(activity);
            loadInto(activity, book, about.photo, 480, image, image);
            image.setAdjustViewBounds(true);
            image.setContentDescription(about.name);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    (int) (120 * density), (int) (120 * density));
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            lp.topMargin = pad;
            column.addView(image, lp);
        }

        if (about.name != null) {
            TextView name = text(activity, about.name, 18);
            name.setTypeface(null, Typeface.BOLD);
            name.setGravity(Gravity.CENTER_HORIZONTAL);
            name.setPadding(0, pad / 2, 0, 0);
            column.addView(name);
        }

        TextView bio = text(activity, about.text, 16);
        bio.setPadding(0, pad / 2, 0, 0);
        column.addView(bio);

        if (!about.covers.isEmpty()) {
            TextView label = text(activity, activity.getString(R.string.books_by_author), 16);
            label.setTypeface(null, Typeface.BOLD);
            label.setPadding(0, pad, 0, pad / 2);
            column.addView(label);

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (Book.Cover cover : about.covers) {
                row.addView(coverView(activity, book, cover, density));
            }
            HorizontalScrollView scroller = new HorizontalScrollView(activity);
            scroller.addView(row);
            column.addView(scroller);
        }

        for (Book.Link link : book.links()) {
            Button button = new Button(activity);
            button.setText(link.label);
            button.setOnClickListener(v -> askGrownUp(activity, () -> openLink(activity, link.url)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = pad / 2;
            column.addView(button, lp);
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(column);
        new AlertDialog.Builder(activity)
                .setTitle(about.heading)
                .setView(scroll)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    /** A cover photo with its title; tapping it shows the cover larger. Hidden if it can't be read. */
    private static View coverView(Activity activity, Book book, Book.Cover cover, float density) {
        int width = (int) (96 * density);

        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(0, 0, (int) (12 * density), 0);

        ImageView image = new ImageView(activity);
        loadInto(activity, book, cover.file, 400, image, item);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(cover.title);
        image.setOnClickListener(v -> showLarge(activity, book, cover));
        item.addView(image, new LinearLayout.LayoutParams(width, (int) (144 * density)));

        TextView title = text(activity, cover.title, 12);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        item.addView(title, new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT));
        return item;
    }

    private static void showLarge(Activity activity, Book book, Book.Cover cover) {
        IMAGES.execute(() -> {
            Bitmap bitmap = decode(activity, book, cover.file, 1200);
            activity.runOnUiThread(() -> {
                if (bitmap == null || activity.isFinishing() || activity.isDestroyed()) return;
                ImageView image = new ImageView(activity);
                image.setImageBitmap(bitmap);
                image.setAdjustViewBounds(true);
                image.setContentDescription(cover.title);
                new AlertDialog.Builder(activity)
                        .setTitle(cover.title)
                        .setView(image)
                        .setPositiveButton(R.string.close, null)
                        .show();
            });
        });
    }

    /**
     * Decodes one of the book's images in the background and shows it in {@code image}.
     * If it can't be read, {@code hideIfMissing} (when given) is hidden.
     */
    static void loadInto(Activity activity, Book book, @Nullable String file, int maxPx,
                         ImageView image, @Nullable View hideIfMissing) {
        IMAGES.execute(() -> {
            Bitmap bitmap = decode(activity, book, file, maxPx);
            image.post(() -> {
                if (bitmap != null) {
                    image.setImageBitmap(bitmap);
                } else if (hideIfMissing != null) {
                    hideIfMissing.setVisibility(View.GONE);
                }
            });
        });
    }

    /** Asks a sum a young child is unlikely to answer, then runs the action if it's right. */
    static void askGrownUp(Activity activity, Runnable onPass) {
        final int a = 11 + RANDOM.nextInt(9);   // 11–19
        final int b = 3 + RANDOM.nextInt(7);    // 3–9
        final EditText answer = new EditText(activity);
        answer.setInputType(InputType.TYPE_CLASS_NUMBER);
        int pad = (int) (20 * activity.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(activity);
        box.setPadding(pad, 0, pad, 0);
        box.addView(answer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(activity)
                .setTitle(R.string.grown_ups_only)
                .setMessage(activity.getString(R.string.grown_up_question, a, b))
                .setView(box)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    if (answer.getText().toString().trim().equals(String.valueOf(a * b))) {
                        onPass.run();
                    } else {
                        Toast.makeText(activity, R.string.grown_up_wrong, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void openLink(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.no_browser, Toast.LENGTH_SHORT).show();
        }
    }

    private static TextView text(Activity activity, String s, int sp) {
        TextView view = new TextView(activity);
        view.setText(s);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(Color.BLACK);
        return view;
    }

    /** Decodes one of the book's images, scaled down so neither side is much over maxPx. Slow: not on the main thread. */
    @Nullable
    private static Bitmap decode(Activity activity, Book book, @Nullable String file, int maxPx) {
        if (file == null || book.source == null) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = book.source.open(activity, file)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (options.inSampleSize * 2) >= maxPx) {
                options.inSampleSize *= 2;
            }
            try (InputStream in = book.source.open(activity, file)) {
                return BitmapFactory.decodeStream(in, null, options);
            }
        } catch (IOException e) {
            Log.w(TAG, "Can't read " + file + " of book " + book.code, e);
            return null;
        }
    }
}
