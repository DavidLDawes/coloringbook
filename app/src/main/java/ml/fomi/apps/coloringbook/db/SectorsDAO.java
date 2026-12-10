package ml.fomi.apps.coloringbook.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Saved sector colors of one picture, one row per sector in sector order,
 * keyed by "&lt;book code&gt;/&lt;file&gt;" (the brush picture by its asset name).
 *
 * When the picture's file hash is known, it is stored too, and a picture whose
 * file has changed starts over: its old colors would land on the wrong areas.
 *
 * Call {@link #load()} first; every other method relies on the row ids it reads.
 * Only one thread may use an instance at a time (VectorImageView runs all of
 * them on its database executor).
 */
public class SectorsDAO extends dbsDAO {

    private static final String TABLE = DataBaseHelper.TABLES.SECTORS_TABLE.toString();
    private static final String PICTURES = DataBaseHelper.TABLES.PICTURES_TABLE.toString();
    private static final String CLASSIC_PREFIX = "classic/";
    private static final String WHERE_MAP = DataBaseHelper.KEY_MAP + " =?";
    private static final String WHERE_ID = DataBaseHelper.ID_ROW + " =?";

    private final String map;
    @Nullable private final String sha256;
    private final List<Long> rowIds = new ArrayList<>();

    /**
     * @param key    the picture's key
     * @param sha256 the picture file's hash, or null if unknown
     */
    public SectorsDAO(Context context, String key, @Nullable String sha256) {
        super(context);
        this.map = key;
        this.sha256 = sha256;
    }

    /**
     * Keys this picture's rows may still be saved under, newest first. Built-in
     * pictures were keyed by bare file name before books, and by a numbered slot
     * before that.
     */
    static List<String> legacyKeys(String key) {
        List<String> keys = new ArrayList<>();
        String file = key;
        if (key.startsWith(CLASSIC_PREFIX)) {
            file = key.substring(CLASSIC_PREFIX.length());
            keys.add(file);
        }
        String slot = legacySlot(file);
        if (slot != null) keys.add(slot);
        return keys;
    }

    /** Before rows were keyed by file name, each picture had a numbered slot,
     * and any picture not listed here shared slot 1 with the beach picture. */
    private static String legacySlot(String assetName) {
        switch (assetName) {
            case "brush7.svg":                      return "0";
            case "Gerald_G_Beach_Trip_2.svg":       return "1";
            case "alien.svg":                       return "2";
            case "ul.svg":                          return "3";
            case "roller-skates-svgrepo-com.svg":   return "4";
            case "skate-panda.svg":                 return "5";
            default:                                return null;
        }
    }

    /**
     * The saved colors, in sector order. Rows saved under an older key move to this
     * one; rows saved for a different version of the file are dropped.
     */
    public List<Integer> load() {
        // One transaction: the rows move to this key and match its file hash, or neither happens.
        database.beginTransaction();
        try {
            if (DatabaseUtils.queryNumEntries(database, TABLE, WHERE_MAP, new String[]{map}) == 0) {
                for (String old : legacyKeys(map)) {
                    ContentValues values = new ContentValues();
                    values.put(DataBaseHelper.KEY_MAP, map);
                    if (database.update(TABLE, values, WHERE_MAP, new String[]{old}) > 0) break;
                }
            }
            if (sha256 != null) checkFileHash();
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }

        List<Integer> colors = new ArrayList<>();
        rowIds.clear();
        try (Cursor cursor = database.query(TABLE,
                new String[]{DataBaseHelper.ID_ROW, DataBaseHelper.COLOR_COLUMN},
                WHERE_MAP, new String[]{map}, null, null, DataBaseHelper.ID_ROW)) {
            while (cursor.moveToNext()) {
                rowIds.add(cursor.getLong(0));
                colors.add(cursor.getInt(1));
            }
        }
        return colors;
    }

    /** Call inside a transaction. */
    private void checkFileHash() {
        String saved = null;
        try (Cursor cursor = database.query(PICTURES, new String[]{DataBaseHelper.SHA256_COLUMN},
                WHERE_MAP, new String[]{map}, null, null, null)) {
            if (cursor.moveToFirst()) saved = cursor.getString(0);
        }
        if (sha256.equals(saved)) return;
        // No hash saved yet: the rows were saved before hashes were, so keep them.
        if (saved != null) database.delete(TABLE, WHERE_MAP, new String[]{map});
        ContentValues values = new ContentValues();
        values.put(DataBaseHelper.KEY_MAP, map);
        values.put(DataBaseHelper.SHA256_COLUMN, sha256);
        database.insertWithOnConflict(PICTURES, null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** Adds rows for the sectors past the saved ones; saved rows are left as they are. */
    public void insertMissing(List<Integer> colors) {
        database.beginTransaction();
        try {
            insertFrom(rowIds.size(), colors);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    /** Replaces every saved row, for when the picture's sector numbering has changed. */
    public void replaceAll(List<Integer> colors) {
        database.beginTransaction();
        try {
            database.delete(TABLE, WHERE_MAP, new String[]{map});
            rowIds.clear();
            insertFrom(0, colors);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    private void insertFrom(int first, List<Integer> colors) {
        ContentValues values = new ContentValues();
        for (int i = first; i < colors.size(); i++) {
            values.put(DataBaseHelper.KEY_MAP, map);
            values.put(DataBaseHelper.COLOR_COLUMN, colors.get(i));
            long id = database.insertOrThrow(TABLE, null, values);
            rowIds.add(id);
        }
    }

    public void update(int sector, int color) {
        if (sector < 0 || sector >= rowIds.size()) return;
        ContentValues values = new ContentValues();
        values.put(DataBaseHelper.COLOR_COLUMN, color);
        database.update(TABLE, values, WHERE_ID, new String[]{String.valueOf(rowIds.get(sector))});
    }

    public void updateBatch(List<Integer> colors) {
        database.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            for (int i = 0; i < colors.size() && i < rowIds.size(); i++) {
                values.put(DataBaseHelper.COLOR_COLUMN, colors.get(i));
                database.update(TABLE, values, WHERE_ID, new String[]{String.valueOf(rowIds.get(i))});
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    public void clearAllWhite() {
        ContentValues values = new ContentValues();
        values.put(DataBaseHelper.COLOR_COLUMN, 0xFFFFFFFF);
        database.update(TABLE, values, WHERE_MAP, new String[]{map});
    }
}
