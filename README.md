# Coloring Book
There is an example for using SVG images in Android

Used libraries from:  
https://github.com/Pixplicity/sharp  
https://github.com/chrisbanes/PhotoView  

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

## Making new coloring pages

`tools/png2coloring.py` turns a line drawing (PNG or JPG, dark lines on a light background) into an SVG the app
can color. Each enclosed area becomes a colorable path with an `id`, and the lines become one black path on top.

```sh
python -m venv tools/.venv                                   # once
tools/.venv/Scripts/python -m pip install -r tools/requirements.txt

tools/.venv/Scripts/python tools/png2coloring.py drawing.jpg -o app/src/main/assets/drawing.svg
```

It prints what it found and writes `drawing.preview.png`, with each colorable area in its own color, small
enclosed areas circled in red and removed specks circled in blue. Check the preview, then adjust:

- `--close-gaps PX` (default 1): closes small gaps in lines so neighboring areas don't merge. Raise it if two
  areas that should be separate share one color in the preview.
- `--threshold N` (default: automatic): gray level below which a pixel is ink. Lower it for gray shading or
  paper texture, raise it for faint lines.
- `--small-white white|black|color` (default `white`): what to do with small enclosed areas, such as the glint
  in an eye. `white` leaves them white and not colorable, `black` fills them in, and `color` makes them
  colorable (they can be tapped when zoomed in).
- `--min-dot PX` and `--min-area PX`: the size limits for specks removed as noise and for "small" areas.
  Black dots above the speck size, such as pupils, are kept as solid black.

Then add the file to `COLORING_FILES` and `COLORING_FILE_NAMES` in `MainActivity`. Clean, closed outlines
work best; photos and shaded drawings don't.
