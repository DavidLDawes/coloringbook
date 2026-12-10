package cloud.virtualsoundnw.coloringbook;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The colors people have painted, one row per area of each picture.
 *
 * A picture is identified by its key ("&lt;book code&gt;/&lt;file&gt;"). When its file's
 * sha256 is known it is stored too, and a picture whose file has changed starts over:
 * its old colors would land on the wrong areas.
 *
 * Every method does disk I/O: call them off the main thread, one thread at a time
 * (PictureView uses a single database thread).
 */
final class ColorStore extends SQLiteOpenHelper {

    private static final String NAME = "colors.db";
    private static final int VERSION = 1;

    private static final String COLORS = "colors";
    private static final String PICTURES = "pictures";
    private static final String PICTURE = "picture";
    private static final String AREA = "area";
    private static final String COLOR = "color";
    private static final String SHA256 = "sha256";

    private static ColorStore instance;

    static synchronized ColorStore get(Context context) {
        if (instance == null) instance = new ColorStore(context.getApplicationContext());
        return instance;
    }

    private ColorStore(Context context) {
        super(context, NAME, null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + COLORS + " (" + PICTURE + " TEXT NOT NULL, " + AREA + " INTEGER NOT NULL, "
                + COLOR + " INTEGER NOT NULL, PRIMARY KEY (" + PICTURE + ", " + AREA + "))");
        db.execSQL("CREATE TABLE " + PICTURES + " (" + PICTURE + " TEXT PRIMARY KEY, " + SHA256 + " TEXT NOT NULL)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // No upgrades yet. When there are: add to the schema, never drop people's colors.
    }

    /**
     * The saved colors of a picture, by area, from area 0 up to the first one never saved.
     *
     * @param sha256 the picture file's hash, or null if unknown
     */
    List<Integer> load(String picture, @Nullable String sha256) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if (sha256 != null) checkFile(db, picture, sha256);
            List<Integer> colors = new ArrayList<>();
            try (Cursor c = db.query(COLORS, new String[]{AREA, COLOR}, PICTURE + " = ?",
                    new String[]{picture}, null, null, AREA)) {
                while (c.moveToNext() && c.getInt(0) == colors.size()) {
                    colors.add(c.getInt(1));
                }
            }
            db.setTransactionSuccessful();
            return colors;
        } finally {
            db.endTransaction();
        }
    }

    private static void checkFile(SQLiteDatabase db, String picture, String sha256) {
        String saved = null;
        try (Cursor c = db.query(PICTURES, new String[]{SHA256}, PICTURE + " = ?",
                new String[]{picture}, null, null, null)) {
            if (c.moveToFirst()) saved = c.getString(0);
        }
        if (sha256.equals(saved)) return;
        if (saved != null) db.delete(COLORS, PICTURE + " = ?", new String[]{picture});
        ContentValues values = new ContentValues();
        values.put(PICTURE, picture);
        values.put(SHA256, sha256);
        db.insertWithOnConflict(PICTURES, null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    void save(String picture, int area, int color) {
        saveFrom(picture, area, List.of(color));
    }

    /** Saves colors for areas {@code first}, {@code first + 1}, … */
    void saveFrom(String picture, int first, List<Integer> colors) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try (SQLiteStatement insert = db.compileStatement("INSERT OR REPLACE INTO " + COLORS
                + " (" + PICTURE + ", " + AREA + ", " + COLOR + ") VALUES (?, ?, ?)")) {
            for (int i = 0; i < colors.size(); i++) {
                insert.bindString(1, picture);
                insert.bindLong(2, first + i);
                insert.bindLong(3, colors.get(i));
                insert.executeInsert();
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Forgets a picture's colors and file hash (for tests and removed books). */
    void forget(String picture) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(COLORS, PICTURE + " = ?", new String[]{picture});
        db.delete(PICTURES, PICTURE + " = ?", new String[]{picture});
    }
}
