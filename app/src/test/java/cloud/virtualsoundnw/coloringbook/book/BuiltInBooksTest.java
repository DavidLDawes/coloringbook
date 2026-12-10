package cloud.virtualsoundnw.coloringbook.book;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/** Every book shipped in the app parses, sits in a folder named after its code, and has all its files. */
public class BuiltInBooksTest {

    // Unit tests run in the module folder.
    private static final String[] SOURCE_SETS = {"src/main/assets/books", "src/debug/assets/books"};

    private static List<File> bookFolders() {
        List<File> folders = new ArrayList<>();
        for (String set : SOURCE_SETS) {
            File[] dirs = new File(set).listFiles(File::isDirectory);
            if (dirs != null) folders.addAll(List.of(dirs));
        }
        return folders;
    }

    @Test
    public void classicBookIsBuiltIn() {
        assertTrue(new File("src/main/assets/books/" + Library.CLASSIC + "/book.json").isFile());
    }

    @Test
    public void builtInBooksAreComplete() throws Exception {
        List<File> folders = bookFolders();
        assertTrue("no books found; is the working directory the app module?", folders.size() > 0);
        for (File dir : folders) {
            String json = new String(Files.readAllBytes(new File(dir, "book.json").toPath()), StandardCharsets.UTF_8);
            Book book = Book.parse(json, null);
            assertEquals(dir + ": code must match the folder", dir.getName(), book.code);

            for (Book.Picture p : book.pictures) {
                File f = new File(dir, p.file);
                assertTrue(f + " is missing", f.isFile());
                assertTrue(dir + ": built-in pictures need a sha256", p.sha256 != null);
                String actual = sha256(f);
                if (!actual.equals(p.sha256)) {
                    fail(f + ": sha256 in book.json is out of date; the file's sha256 is " + actual);
                }
            }
            List<String> images = new ArrayList<>();
            if (book.cover != null) images.add(book.cover);
            if (book.about != null) {
                if (book.about.photo != null) images.add(book.about.photo);
                for (Book.Cover c : book.about.covers) images.add(c.file);
            }
            for (String image : images) {
                assertTrue(new File(dir, image) + " is missing", new File(dir, image).isFile());
            }
        }
    }

    private static String sha256(File f) throws IOException, NoSuchAlgorithmException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f.toPath()));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(String.format("%02x", b));
        return hex.toString();
    }
}
