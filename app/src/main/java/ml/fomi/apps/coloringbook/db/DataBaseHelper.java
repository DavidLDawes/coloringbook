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
    // 2: adds the pictures table.
    private static final int DATABASE_VERSION = 2;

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

    public static final String CREATE_PICTURES_TABLE = "CREATE TABLE "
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
        }
    }

    @Override
    public void onCreate(SQLiteDatabase sqLiteDatabase) {
        sqLiteDatabase.execSQL(CREATE_SECTORS_TABLE);
        sqLiteDatabase.execSQL(CREATE_PICTURES_TABLE);
    }

    @Override
    public void onUpgrade(SQLiteDatabase sqLiteDatabase, int oldVersion, int newVersion) {
        // Keep people's colors: add what's new, never drop the sectors table.
        if (oldVersion < 2) sqLiteDatabase.execSQL(CREATE_PICTURES_TABLE);
    }
}
