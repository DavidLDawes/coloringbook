package cloud.virtualsoundnw.coloringbook.book;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.core.content.pm.PackageInfoCompat;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the books the app can show: built-in ones in assets/books/&lt;code&gt;/ and
 * downloaded ones in files/books/&lt;code&gt;/. A book that can't be read, needs a newer
 * app, or was removed is left out.
 */
public final class Library {

    private static final String TAG = "Library";
    public static final String CLASSIC = "classic";
    private static final String FOLDER = "books";
    private static final String MANIFEST = "book.json";
    private static final int MAX_MANIFEST = 256 * 1024;

    private Library() {
    }

    /** Classic first, then the other books by title. */
    public static List<Book> load(Context context) {
        long appVersion = appVersion(context);
        List<Book> books = new ArrayList<>();
        Set<String> codes = new HashSet<>();

        String[] builtIn;
        try {
            builtIn = context.getAssets().list(FOLDER);
        } catch (IOException e) {
            builtIn = new String[0];
        }
        if (builtIn == null) builtIn = new String[0];
        for (String dir : builtIn) {
            try (InputStream in = context.getAssets().open(FOLDER + "/" + dir + "/" + MANIFEST)) {
                add(books, codes, dir, read(in), BookSource.assets(FOLDER + "/" + dir), appVersion);
            } catch (IOException e) {
                Log.w(TAG, "No readable book in assets " + dir, e);
            }
        }

        File[] downloaded = new File(context.getFilesDir(), FOLDER).listFiles(File::isDirectory);
        if (downloaded != null) {
            Arrays.sort(downloaded);
            for (File dir : downloaded) {
                try (InputStream in = new FileInputStream(new File(dir, MANIFEST))) {
                    add(books, codes, dir.getName(), read(in), BookSource.directory(dir), appVersion);
                } catch (IOException e) {
                    Log.w(TAG, "No readable book in " + dir, e);
                }
            }
        }

        books.sort(Comparator.comparing((Book b) -> !b.code.equals(CLASSIC))
                .thenComparing(b -> b.title, String.CASE_INSENSITIVE_ORDER));
        return books;
    }

    private static void add(List<Book> books, Set<String> codes, String dir, String json,
                            BookSource source, long appVersion) {
        try {
            Book book = Book.parse(json, source);
            if (!book.code.equals(dir)) {
                Log.w(TAG, "Book " + book.code + " is in folder " + dir + "; skipped");
            } else if (book.status.equals(Book.STATUS_REMOVED)) {
                Log.i(TAG, "Book " + book.code + " was removed");
            } else if (book.minAppVersion > appVersion) {
                Log.i(TAG, "Book " + book.code + " needs app version " + book.minAppVersion);
            } else if (!codes.add(book.code)) {
                Log.w(TAG, "Book " + book.code + " appears twice; the built-in one is kept");
            } else {
                books.add(book);
            }
        } catch (JSONException e) {
            Log.w(TAG, "Book in " + dir + " is not valid", e);
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_MANIFEST) throw new IOException("book.json is too large");
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }

    private static long appVersion(Context context) {
        try {
            return PackageInfoCompat.getLongVersionCode(
                    context.getPackageManager().getPackageInfo(context.getPackageName(), 0));
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }
}
