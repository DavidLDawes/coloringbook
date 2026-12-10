package cloud.virtualsoundnw.coloringbook.book;

import android.content.Context;

import com.pixplicity.sharp.Sharp;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Where a book's files are: a folder in the app's assets, or one in app storage. */
public abstract class BookSource {

    /** Opens one of the book's files. The caller closes the stream. */
    public abstract InputStream open(Context context, String file) throws IOException;

    /** A Sharp loader for one of the book's pictures; Sharp opens and closes the file. */
    public abstract Sharp svg(Context context, String file);

    public static BookSource assets(String folder) {
        return new BookSource() {
            @Override
            public InputStream open(Context context, String file) throws IOException {
                return context.getAssets().open(folder + "/" + file);
            }

            @Override
            public Sharp svg(Context context, String file) {
                return Sharp.loadAsset(context.getAssets(), folder + "/" + file);
            }
        };
    }

    public static BookSource directory(File folder) {
        return new BookSource() {
            @Override
            public InputStream open(Context context, String file) throws IOException {
                return new FileInputStream(new File(folder, file));
            }

            @Override
            public Sharp svg(Context context, String file) {
                return Sharp.loadFile(new File(folder, file));
            }
        };
    }
}
