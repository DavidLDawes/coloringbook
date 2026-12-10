package cloud.virtualsoundnw.coloringbook.book;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

public class BookTest {

    private static JSONObject full() throws JSONException {
        return new JSONObject("{"
                + "\"code\": \"jay-palmer\", \"version\": 3, \"title\": \"Monster Games Coloring\","
                + "\"credit\": \"Pictures by Jay Palmer\", \"cover\": \"tile.png\","
                + "\"about\": {\"heading\": \"About the Author\", \"name\": \"Jay Palmer\","
                + "  \"text\": \"Writes children's books.\", \"photo\": \"author.jpg\","
                + "  \"book_covers\": [{\"file\": \"covers/one.jpg\", \"title\": \"One\"}],"
                + "  \"links\": [{\"label\": \"Website\", \"url\": \"https://example.com/jay\"}]},"
                + "\"pictures\": [{\"file\": \"a.svg\", \"title\": \"A\","
                + "  \"sha256\": \"" + "ab".repeat(32) + "\"},"
                + "  {\"file\": \"sub/b.svg\", \"title\": \"B\", \"credit\": \"Picture by someone else\"}]"
                + "}");
    }

    private static Book parse(JSONObject o) throws JSONException {
        return Book.parse(o.toString(), null);
    }

    @Test
    public void readsEveryField() throws JSONException {
        Book b = parse(full());
        assertEquals("jay-palmer", b.code);
        assertEquals(3, b.version);
        assertEquals(Book.STATUS_ACTIVE, b.status);
        assertEquals("tile.png", b.cover);
        assertTrue("books start white unless they say otherwise", b.startWhite);
        assertEquals("About the Author", b.about.heading);
        assertEquals("covers/one.jpg", b.about.covers.get(0).file);
        assertEquals(1, b.links().size());
        assertEquals(2, b.pictures.size());
        assertEquals("ab".repeat(32), b.pictures.get(0).sha256);
        assertNull(b.pictures.get(1).sha256);
        assertEquals("Pictures by Jay Palmer", b.creditFor(b.pictures.get(0)));
        assertEquals("Picture by someone else", b.creditFor(b.pictures.get(1)));
        assertEquals("jay-palmer/sub/b.svg", b.keyFor(b.pictures.get(1)));
    }

    @Test
    public void aboutIsOptional() throws JSONException {
        JSONObject o = full();
        o.remove("about");
        Book b = parse(o);
        assertNull(b.about);
        assertTrue(b.links().isEmpty());
    }

    @Test
    public void retiredBookKeepsPicturesButHidesLinks() throws JSONException {
        Book b = parse(full().put("status", "retired"));
        assertEquals(2, b.pictures.size());
        assertTrue(b.links().isEmpty());
    }

    @Test
    public void randomStart() throws JSONException {
        assertFalse(parse(full().put("start", "random")).startWhite);
    }

    @Test
    public void creditIsRequired() throws JSONException {
        JSONObject o = full();
        o.remove("credit");
        assertThrows(JSONException.class, () -> parse(o));
        assertThrows(JSONException.class, () -> parse(full().put("credit", "  ")));
    }

    @Test
    public void rejectsBadCodes() {
        for (String code : new String[]{"", "Jay", "-jay", "jay_palmer", "a/b", "x".repeat(41)}) {
            assertThrows(code, JSONException.class, () -> parse(full().put("code", code)));
        }
    }

    @Test
    public void fileNamesStayInsideTheBook() {
        for (String file : new String[]{"../x.svg", "a/../../x.svg", "/etc/x.svg", ".hidden.svg",
                "a//b.svg", "a\\b.svg", "a b.svg", "https://example.com/x.svg"}) {
            assertThrows(file, JSONException.class, () -> {
                JSONObject o = full();
                o.getJSONArray("pictures").getJSONObject(0).put("file", file);
                parse(o);
            });
        }
    }

    @Test
    public void linksMustBeHttps() {
        for (String url : new String[]{"http://example.com", "javascript:alert(1)", "intent://x",
                "file:///sdcard/x", "https://", "example.com"}) {
            assertThrows(url, JSONException.class, () -> {
                JSONObject o = full();
                o.getJSONObject("about").getJSONArray("links").getJSONObject(0).put("url", url);
                parse(o);
            });
        }
    }

    @Test
    public void limitsListsAndText() {
        assertThrows(JSONException.class, () -> parse(full().put("pictures", new JSONArray())));
        assertThrows(JSONException.class, () -> {
            JSONObject o = full();
            JSONArray covers = new JSONArray();
            for (int i = 0; i <= Book.MAX_COVERS; i++) {
                covers.put(new JSONObject().put("file", "c" + i + ".jpg").put("title", "C"));
            }
            o.getJSONObject("about").put("book_covers", covers);
            parse(o);
        });
        assertThrows(JSONException.class, () -> {
            JSONObject o = full();
            o.getJSONObject("about").put("text", "x".repeat(Book.MAX_TEXT + 1));
            parse(o);
        });
    }

    @Test
    public void rejectsBadStatusStartAndHash() {
        assertThrows(JSONException.class, () -> parse(full().put("status", "paused")));
        assertThrows(JSONException.class, () -> parse(full().put("start", "black")));
        assertThrows(JSONException.class, () -> {
            JSONObject o = full();
            o.getJSONArray("pictures").getJSONObject(0).put("sha256", "ab".repeat(31));
            parse(o);
        });
    }

    @Test
    public void acceptsUppercaseHashes() throws JSONException {
        // PowerShell's Get-FileHash prints uppercase.
        JSONObject o = full();
        o.getJSONArray("pictures").getJSONObject(0).put("sha256", "AB".repeat(32));
        assertEquals("ab".repeat(32), parse(o).pictures.get(0).sha256);
    }
}
