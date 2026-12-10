package ml.fomi.apps.coloringbook.db;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Created by Rius on 29.03.17.
 *
 */
public class DataBaseHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "regions-db";
    // Still 1: a version bump would make installing an older build crash (no downgrade path).
    // New tables are added in onOpen() with CREATE TABLE IF NOT EXISTS instead.
    private static final int DATABASE_VERSION = 1;

    //public static final String SECTORS_TABLE = "regions";
    //public static final String BRUSH_TABLE = "brush";

    public static final String ID_ROW = "id";
    public static final String KEY_MAP = "map";
    public static final String COLOR_COLUMN = "color";
    public static final String SHA256_COLUMN = "sha256";

    public enum TABLES {
        SECTORS_TABLE("sectors"),
        /** The file hash each picture's saved colors belong to. */
        PICTURES_TABLE("pictures");

        private final String str;

        TABLES(String str) {
            this.str = str;
        }

        @org.jetbrains.annotations.Contract(pure = true)
        @Override
        public String toString() {
            return str;
        }
    }

    public static final String CREATE_SECTORS_TABLE = "CREATE TABLE "
            + TABLES.SECTORS_TABLE + "(" + ID_ROW + " INTEGER PRIMARY KEY AUTOINCREMENT, "
            + KEY_MAP + " INTEGER, "
            + COLOR_COLUMN + " TEXT"
            + ")";

    public static final String CREATE_PICTURES_TABLE = "CREATE TABLE IF NOT EXISTS "
            + TABLES.PICTURES_TABLE + "(" + KEY_MAP + " TEXT PRIMARY KEY, "
            + SHA256_COLUMN + " TEXT NOT NULL"
            + ")";

    private static DataBaseHelper instance;

    public static synchronized DataBaseHelper getHelper(Context context) {
        if (instance == null)
            instance = new DataBaseHelper(context.getApplicationContext());
        return instance;
    }

    private DataBaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        if (!db.isReadOnly()) {
            // Enable foreign key constraints
            db.execSQL("PRAGMA foreign_keys=ON;");
            db.execSQL(CREATE_PICTURES_TABLE);
        }
    }

    @Override
    public void onCreate(SQLiteDatabase sqLiteDatabase) {
        sqLiteDatabase.execSQL(CREATE_SECTORS_TABLE);
    }

    @Override
    public void onUpgrade(SQLiteDatabase sqLiteDatabase, int oldVersion, int newVersion) {
        // Never drop the sectors table: it holds people's colors.
    }
}
