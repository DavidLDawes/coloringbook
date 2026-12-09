package ml.fomi.apps.coloringbook.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Saved sector colors of one picture, one row per sector in sector order,
 * keyed by the picture's asset file name.
 *
 * Call {@link #load()} first; every other method relies on the row ids it reads.
 * Only one thread may use an instance at a time (VectorImageView runs all of
 * them on its database executor).
 */
public class SectorsDAO extends dbsDAO {

    private static final String TABLE = DataBaseHelper.TABLES.SECTORS_TABLE.toString();
    private static final String WHERE_MAP = DataBaseHelper.KEY_MAP + " =?";
    private static final String WHERE_ID = DataBaseHelper.ID_ROW + " =?";

    private final String map;
    private final List<Long> rowIds = new ArrayList<>();

    public SectorsDAO(Context context, String assetName) {
        super(context);
        this.map = assetName;
    }

    /**
     * Before rows were keyed by file name, each picture had a numbered slot,
     * and any picture not listed here shared slot 1 with the beach picture.
     */
    private static String legacyKey(String assetName) {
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

    /** The saved colors, in sector order. Rows saved under a legacy key move to the file name. */
    public List<Integer> load() {
        String legacy = legacyKey(map);
        if (legacy != null
                && DatabaseUtils.queryNumEntries(database, TABLE, WHERE_MAP, new String[]{map}) == 0) {
            ContentValues values = new ContentValues();
            values.put(DataBaseHelper.KEY_MAP, map);
            database.update(TABLE, values, WHERE_MAP, new String[]{legacy});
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
