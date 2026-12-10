package ml.fomi.apps.coloringbook.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * Saved colors survive the move to book keys, and are reset only when a picture's file changes.
 * Runs on a device against the real database; it clears the saved colors first.
 */
@RunWith(AndroidJUnit4.class)
public class SectorsDAOTest {

    private static final String BEACH = "classic/Gerald_G_Beach_Trip_2.svg";
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);
    private static final List<Integer> COLORS = List.of(0xFFFF0000, 0xFF00FF00, 0xFF0000FF);

    private Context context;
    private SectorsDAO db;

    @Before
    public void clear() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        db = new SectorsDAO(context, "unused", null);
        db.database.delete(DataBaseHelper.TABLES.SECTORS_TABLE.toString(), null, null);
        db.database.delete(DataBaseHelper.TABLES.PICTURES_TABLE.toString(), null, null);
    }

    /** Saves rows the way older versions did: the key in a column declared INTEGER. */
    private void saveUnder(Object key, List<Integer> colors) {
        for (int color : colors) {
            ContentValues values = new ContentValues();
            if (key instanceof Integer) {
                values.put(DataBaseHelper.KEY_MAP, (Integer) key);
            } else {
                values.put(DataBaseHelper.KEY_MAP, (String) key);
            }
            values.put(DataBaseHelper.COLOR_COLUMN, color);
            db.database.insertOrThrow(DataBaseHelper.TABLES.SECTORS_TABLE.toString(), null, values);
        }
    }

    private int rowsUnder(String key) {
        try (Cursor c = db.database.rawQuery("SELECT COUNT(*) FROM sectors WHERE map = ?", new String[]{key})) {
            c.moveToFirst();
            return c.getInt(0);
        }
    }

    private String savedHash(String key) {
        try (Cursor c = db.database.rawQuery("SELECT sha256 FROM pictures WHERE map = ?", new String[]{key})) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    @Test
    public void rowsUnderTheFileNameMoveToTheBookKey() {
        saveUnder("Gerald_G_Beach_Trip_2.svg", COLORS);
        assertEquals(COLORS, new SectorsDAO(context, BEACH, HASH_A).load());
        assertEquals(3, rowsUnder(BEACH));
        assertEquals(0, rowsUnder("Gerald_G_Beach_Trip_2.svg"));
        assertEquals(HASH_A, savedHash(BEACH));
    }

    @Test
    public void rowsUnderTheOldNumberedSlotMoveToTheBookKey() {
        saveUnder(1, COLORS);  // stored as an integer, as the oldest versions did
        assertEquals(COLORS, new SectorsDAO(context, BEACH, HASH_A).load());
        assertEquals(3, rowsUnder(BEACH));
    }

    @Test
    public void fileNameWinsOverTheOlderSlot() {
        saveUnder("Gerald_G_Beach_Trip_2.svg", COLORS);
        saveUnder(1, List.of(0xFF000000));
        assertEquals(COLORS, new SectorsDAO(context, BEACH, HASH_A).load());
    }

    @Test
    public void sameHashKeepsColors() {
        saveUnder(BEACH, COLORS);
        new SectorsDAO(context, BEACH, HASH_A).load();
        assertEquals(COLORS, new SectorsDAO(context, BEACH, HASH_A).load());
    }

    @Test
    public void changedHashResetsColors() {
        saveUnder(BEACH, COLORS);
        new SectorsDAO(context, BEACH, HASH_A).load();
        assertTrue(new SectorsDAO(context, BEACH, HASH_B).load().isEmpty());
        assertEquals(0, rowsUnder(BEACH));
        assertEquals(HASH_B, savedHash(BEACH));
    }

    @Test
    public void unknownHashChangesNothing() {
        saveUnder(BEACH, COLORS);
        assertEquals(COLORS, new SectorsDAO(context, BEACH, null).load());
        assertNull(savedHash(BEACH));
    }

    @Test
    public void otherBooksDontTakeClassicColors() {
        saveUnder("alien.svg", COLORS);
        assertTrue(new SectorsDAO(context, "jay-palmer/alien.svg", HASH_A).load().isEmpty());
        assertEquals(3, rowsUnder("alien.svg"));
    }

    @Test
    public void updatesGoToTheMovedRows() {
        saveUnder("Gerald_G_Beach_Trip_2.svg", COLORS);
        SectorsDAO dao = new SectorsDAO(context, BEACH, HASH_A);
        dao.load();
        dao.update(1, 0xFFFFFFFF);
        List<Integer> expected = new ArrayList<>(COLORS);
        expected.set(1, 0xFFFFFFFF);
        assertEquals(expected, new SectorsDAO(context, BEACH, HASH_A).load());
    }
}
