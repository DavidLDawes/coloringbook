package cloud.virtualsoundnw.coloringbook.book;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A book of coloring pictures, read from its {@code book.json}: the pictures, a credit line
 * for whoever drew them, and an optional About page about the author or business.
 *
 * Built-in books come from the app's assets; downloaded ones will come from app storage.
 * {@link #parse} accepts only what the app can show safely: file names stay inside the
 * book's folder, links are https, and text and list sizes are limited.
 */
public final class Book {

    public static final String STATUS_ACTIVE = "active";
    /** The customer stopped: keep showing the pictures, but not the links. */
    public static final String STATUS_RETIRED = "retired";
    /** Taken down: don't show the book at all. */
    public static final String STATUS_REMOVED = "removed";

    static final int MAX_PICTURES = 200;
    static final int MAX_COVERS = 6;
    static final int MAX_LINKS = 5;
    static final int MAX_TITLE = 60;
    static final int MAX_CREDIT = 100;
    static final int MAX_TEXT = 2000;

    private static final Pattern CODE = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}");
    // Relative paths made of plain names; no segment may start with '.', so no "..".
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9._-]*(/[A-Za-z0-9_-][A-Za-z0-9._-]*)*");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    public final String code;
    public final int version;
    public final String status;
    public final int minAppVersion;
    public final String title;
    public final String credit;
    @Nullable public final String cover;
    /** New pictures start white; otherwise each area gets a random color. */
    public final boolean startWhite;
    @Nullable public final About about;
    public final List<Picture> pictures;
    /** Where the book's files are; null for a book parsed only to check it. */
    @Nullable public final BookSource source;

    public static final class Picture {
        public final String file;
        public final String title;
        /** Set when the credit differs from the book's. */
        @Nullable public final String credit;
        /** Hash of the file; when it changes, the picture's saved colors are reset. */
        @Nullable public final String sha256;

        Picture(String file, String title, @Nullable String credit, @Nullable String sha256) {
            this.file = file;
            this.title = title;
            this.credit = credit;
            this.sha256 = sha256;
        }
    }

    public static final class About {
        public final String heading;
        @Nullable public final String name;
        public final String text;
        @Nullable public final String photo;
        public final List<Cover> covers;
        public final List<Link> links;

        About(String heading, @Nullable String name, String text, @Nullable String photo,
              List<Cover> covers, List<Link> links) {
            this.heading = heading;
            this.name = name;
            this.text = text;
            this.photo = photo;
            this.covers = covers;
            this.links = links;
        }
    }

    /** A photo of one of the author's published books. */
    public static final class Cover {
        public final String file;
        public final String title;

        Cover(String file, String title) {
            this.file = file;
            this.title = title;
        }
    }

    public static final class Link {
        public final String label;
        public final String url;

        Link(String label, String url) {
            this.label = label;
            this.url = url;
        }
    }

    private Book(JSONObject o, @Nullable BookSource source) throws JSONException {
        this.source = source;
        code = o.getString("code");
        if (!CODE.matcher(code).matches()) throw new JSONException("bad code: " + code);
        version = o.optInt("version", 1);
        status = o.optString("status", STATUS_ACTIVE);
        if (!status.equals(STATUS_ACTIVE) && !status.equals(STATUS_RETIRED) && !status.equals(STATUS_REMOVED)) {
            throw new JSONException("bad status: " + status);
        }
        minAppVersion = o.optInt("min_app_version", 0);
        title = text(o, "title", MAX_TITLE, true);
        credit = text(o, "credit", MAX_CREDIT, true);
        cover = file(o, "cover", false);
        String start = o.optString("start", "white");
        if (!start.equals("white") && !start.equals("random")) throw new JSONException("bad start: " + start);
        startWhite = start.equals("white");

        JSONObject a = o.optJSONObject("about");
        about = a == null ? null : parseAbout(a);

        JSONArray p = o.getJSONArray("pictures");
        if (p.length() == 0 || p.length() > MAX_PICTURES) throw new JSONException("pictures: " + p.length());
        List<Picture> list = new ArrayList<>();
        for (int i = 0; i < p.length(); i++) {
            JSONObject e = p.getJSONObject(i);
            String sha = e.has("sha256") ? e.getString("sha256").toLowerCase(Locale.ROOT) : null;
            if (sha != null && !SHA256.matcher(sha).matches()) throw new JSONException("bad sha256: " + sha);
            list.add(new Picture(file(e, "file", true), text(e, "title", MAX_TITLE, true),
                    text(e, "credit", MAX_CREDIT, false), sha));
        }
        pictures = Collections.unmodifiableList(list);
    }

    private static About parseAbout(JSONObject a) throws JSONException {
        List<Cover> covers = new ArrayList<>();
        JSONArray c = a.optJSONArray("book_covers");
        if (c != null) {
            if (c.length() > MAX_COVERS) throw new JSONException("book_covers: " + c.length());
            for (int i = 0; i < c.length(); i++) {
                JSONObject e = c.getJSONObject(i);
                covers.add(new Cover(file(e, "file", true), text(e, "title", MAX_TITLE, true)));
            }
        }
        List<Link> links = new ArrayList<>();
        JSONArray l = a.optJSONArray("links");
        if (l != null) {
            if (l.length() > MAX_LINKS) throw new JSONException("links: " + l.length());
            for (int i = 0; i < l.length(); i++) {
                JSONObject e = l.getJSONObject(i);
                links.add(new Link(text(e, "label", MAX_TITLE, true), httpsUrl(e.getString("url"))));
            }
        }
        return new About(text(a, "heading", MAX_TITLE, true), text(a, "name", MAX_TITLE, false),
                text(a, "text", MAX_TEXT, true), file(a, "photo", false),
                Collections.unmodifiableList(covers), Collections.unmodifiableList(links));
    }

    /** Parses and checks a book.json. */
    @NonNull
    public static Book parse(String json, @Nullable BookSource source) throws JSONException {
        return new Book(new JSONObject(json), source);
    }

    /** Links are shown only while the book is active. */
    public List<Link> links() {
        if (about == null || !status.equals(STATUS_ACTIVE)) return Collections.emptyList();
        return about.links;
    }

    /** The credit line shown with a picture. */
    public String creditFor(Picture picture) {
        return picture.credit != null ? picture.credit : credit;
    }

    /** The key a picture's saved colors are stored under. */
    public String keyFor(Picture picture) {
        return code + "/" + picture.file;
    }

    @Nullable
    private static String text(JSONObject o, String name, int max, boolean required) throws JSONException {
        if (!o.has(name)) {
            if (required) throw new JSONException("missing " + name);
            return null;
        }
        String s = o.getString(name).trim();
        if (s.isEmpty() && required) throw new JSONException("empty " + name);
        if (s.length() > max) throw new JSONException(name + " is longer than " + max);
        return s.isEmpty() ? null : s;
    }

    @Nullable
    private static String file(JSONObject o, String name, boolean required) throws JSONException {
        String f = text(o, name, 200, required);
        if (f != null && !FILE.matcher(f).matches()) throw new JSONException("bad file name: " + f);
        return f;
    }

    private static String httpsUrl(String url) throws JSONException {
        try {
            URI uri = new URI(url);
            if ("https".equals(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isEmpty()) {
                return url;
            }
        } catch (URISyntaxException ignored) {
            // fall through
        }
        throw new JSONException("links must be https: " + url);
    }
}
