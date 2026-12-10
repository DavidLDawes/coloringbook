# Coloring Book
There is an example for using SVG images in Android

Used libraries from:  
https://github.com/Pixplicity/sharp  
https://github.com/chrisbanes/PhotoView  

## How To Import .png/.jpg Files

You can turn a line drawing (dark lines on a light background, PNG or JPG) into a coloring page. The converter,
`tools/png2coloring.py`, makes every enclosed area of the drawing a region you can tap to color, and keeps the lines
black on top.

**1. One-time setup** (needs Python 3), from the repo root:

```powershell
# PowerShell
python -m venv tools\.venv
tools\.venv\Scripts\python -m pip install -r tools\requirements.txt
```

```sh
# Git Bash
python -m venv tools/.venv
tools/.venv/Scripts/python -m pip install -r tools/requirements.txt
```

**2. Pick a drawing.** Clean, closed outlines work best: coloring-book pages, clip art, ink drawings, scans with
a white background. Photos, pencil shading and cross-hatching don't work. Make sure you have the rights to use it.

**3. Convert it** straight into the app's assets. Use a lowercase file name without spaces:

```powershell
tools\.venv\Scripts\python tools\png2coloring.py C:\path\to\dog.jpg -o app\src\main\assets\books\classic\dog.svg
```

It prints a summary, for example:

```
dog.jpg: 900x900 working pixels (upscaled 1x), threshold 128
  colorable areas:    31
  small white areas:  6 (kept as fixed white; red circles in the preview)
  black dots kept:    4 (solid black)
  specks removed:     39 (under 8 px; blue circles in the preview)
```

**4. Check the preview**, `dog.preview.png`, written next to the source image. Each colorable area has its own
color, the outside of the drawing is light gray, small enclosed areas are circled in red, and specks removed
as noise are circled in blue. If something looks wrong, run step 3 again with one of these options:

| You see in the preview | Try |
|---|---|
| Two areas that should be separate have one color, or an area is gray like the outside (a gap in a line let it leak) | `--close-gaps 2` (or 3) |
| Lines are broken up or missing (faint or gray lines) | `--threshold 180` (higher counts more gray as line) |
| Lots of small areas or noise (shading, paper texture) | `--threshold 90` (lower), or `--min-area 400` |
| A tiny white area you want colorable, such as an eye's iris | `--small-white color` |
| Tiny white areas you would rather have black | `--small-white black` |
| A real dot was removed as a speck (blue circle) | `--min-dot 2` |

Run `tools\.venv\Scripts\python tools\png2coloring.py --help` for every option.

**5. Add it to the picture menu.** Pictures come in books. Each book is a folder under `app/src/main/assets/books/`
with a `book.json` that lists its pictures in menu order. Add an entry to the Classic book's
`app/src/main/assets/books/classic/book.json`:

```json
{
  "file": "dog.svg",
  "title": "Dog",
  "credit": "Picture by Jane Doe",
  "sha256": "…"
}
```

- `credit` is shown under the title. Leave it out to use the book's credit line.
- `sha256` is the file's hash: `sha256sum app/src/main/assets/books/classic/dog.svg` in Git Bash, or
  `Get-FileHash app\src\main\assets\books\classic\dog.svg` in PowerShell. `./gradlew testDebugUnitTest`
  checks every built-in book and, if a hash is wrong, prints the right one.

Colors are saved per book and file name. When a picture's file changes, update its `sha256`: the app then starts
that picture over, since the old colors would land on the wrong areas.

For a book of its own, copy the Classic folder's layout into a new folder named after the book's `code`, and give
it a `title` and `credit`. A book can also have an About page; see the debug-only sample book in
`app/src/debug/assets/books/sample/book.json` for every field.

**6. Build and install** with a phone or emulator connected: `./gradlew installDebug` in Git Bash (the repo has
no `gradlew.bat`, so PowerShell can't run it), or **Run** in Android Studio.

**7. Open it** from the menu: **Select image**, then your picture. In the Classic book a picture the app hasn't
seen before opens with random colors; choose **Clear all** for a white page to color. Other books start white
unless their `book.json` says `"start": "random"`.

**Picture credits** for the Classic book:

| Picture | Source |
|---|---|
| Beach Trip | Gerald_G, [Openclipart](http://openclipart.org/detail/8420/beach-trip-by-gerald_g-8420), public domain |
| Alien | laurent, [Openclipart](http://openclipart.org/detail/4979/little-green-alien-by-laurent), public domain |
| Skate Panda | pianoBrad, [Openclipart](https://openclipart.org/detail/187797/skating-panda-coloring-page-by-pianobrad-187797), public domain |
| Skates | SVG Repo (`roller-skates-svgrepo-com.svg`); license not recorded |
| UL | From the original Coloring Book app by fomirius; source and license not recorded |

**Tap-to-Sector Flow**

PhotoViewAttacher delivers (x, y) as 0.0–1.0 fractions of drawable size
→ PhilImageView.onPhotoTap()
→ VectorImageView.getSector(x, y)
lX = round(x * actW)        // scale to SVG pixel coords
lY = round(y * actH)
sector = ((bitmapMap.getPixel(lX, lY) << 16) >>> 16) - 1
→ setSectorColor(sector, color)  // update in-memory + async DB write
→ updatePicture()                // redraw all paths with current colors

**Key Mechanisms**

**Hit-map** bitmap (createMap(), line 250): Each sector path is drawn with color i+1 and alpha=0xFF, anti-aliasing OFF.
This creates a lookup table where pixel color encodes sector ID. The bit extraction (pixel << 16) >>> 16 isolates the
lower 16 bits (green+blue channels), supporting up to 65534 sectors.

**SVG element classification** (`VectorImageView.SvgCollector`): every filled path with an `id`
attribute is a colorable sector. Everything else keeps the paint it was drawn with: paths without an `id`, and
the outline (stroke) of any path. All shapes are kept in drawing order, with SVG transforms applied, so
`updatePicture()` redraws them as they appear in the file. Only `<path>` elements are redrawn.

**Coordinate consistency**: actW/actH are set from sharpDrawable.getPicture().getWidth()/getHeight() in createMap(), and
bitmapMap is created at exactly those dimensions. getSector() uses the same actW/actH for scaling — no mismatch
possible.

**Edge bounds**: Math.round(1.0f * actW) = actW, which fails lX < bitmapMap.getWidth(), so taps at the exact right/bottom
edge return -1 (invalid). This is correct — avoids off-by-one out-of-bounds.

**Overall**: The design of encoding sector IDs as pixel colors in a hidden bitmap is a clean O(1)
hit-test approach, and the anti-aliasing-off setting prevents ambiguous boundary pixels.
