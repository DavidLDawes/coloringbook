#!/usr/bin/env python3
"""Turn a line drawing (PNG or JPG) into a coloring-page SVG for this app.

The app lets you color filled <path> elements that have an id, and draws
paths without an id as they are. So the SVG this writes has, in order:

  1. a white background (no id, not colorable),
  2. one white path with an id per enclosed area of the drawing (colorable),
     largest first, so an area nested in another is drawn on top of it,
  3. small enclosed areas, handled as --small-white says,
  4. the lines, as one black path with no id, on top of everything.

Only <path> elements with plain fill attributes are written: no CSS, no
transforms, no fill-rule (Sharp, the app's SVG parser, ignores it; Potrace
winds holes the opposite way, which nonzero filling needs).

It also writes a preview PNG of what it found: each colorable area in its own
color, small areas circled in red, and removed specks circled in blue.

Usage:
  python tools/png2coloring.py drawing.png                 # writes drawing.svg and drawing.preview.png
  python tools/png2coloring.py drawing.jpg -o app/src/main/assets/drawing.svg
  python tools/png2coloring.py drawing.jpg --small-white color --close-gaps 2

Setup (once): python -m venv tools/.venv
              tools/.venv/Scripts/python -m pip install -r tools/requirements.txt
"""

import argparse
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageOps
from scipy import ndimage

import potrace

FOUR = ndimage.generate_binary_structure(2, 1)   # 4-connected
EIGHT = ndimage.generate_binary_structure(2, 2)  # 8-connected

# Above this many small areas, the drawing probably has shading, hatching or
# scan noise rather than a few eyes and buttons.
MANY_SMALL = 25


def parse_args(argv):
    p = argparse.ArgumentParser(
        description="Turn a line drawing (PNG/JPG) into a coloring-page SVG for the coloring book app.")
    p.add_argument("image", type=Path, help="line drawing: dark lines on a light background")
    p.add_argument("-o", "--output", type=Path, help="SVG to write (default: next to the image)")
    p.add_argument("--preview", type=Path,
                   help="preview PNG to write (default: next to the image, <image>.preview.png)")
    p.add_argument("--size", type=int, default=1000,
                   help="longest side of the SVG, in SVG pixels (default 1000). The app hit-tests "
                        "taps at this resolution")
    p.add_argument("--threshold", default="auto",
                   help="gray level 0-255 below which a pixel is ink, or 'auto' (Otsu's method)")
    p.add_argument("--close-gaps", type=int, default=1, metavar="PX",
                   help="close gaps in lines up to about 2*PX pixels wide, so areas don't leak "
                        "into each other (default 1; 0 turns it off)")
    p.add_argument("--min-dot", default="auto", metavar="PX",
                   help="black specks smaller than this many pixels are removed as noise; "
                        "bigger dots (pupils, freckles) stay as solid black (default auto: tiny)")
    p.add_argument("--min-area", default="auto", metavar="PX",
                   help="enclosed areas smaller than this many pixels count as small areas "
                        "(default auto: 0.01%% of the image)")
    p.add_argument("--small-white", choices=["white", "black", "color"], default="white",
                   help="small enclosed areas: 'white' keeps them as fixed white (eye glints), "
                        "'black' fills them in, 'color' makes them colorable (default white)")
    p.add_argument("--color-background", action="store_true",
                   help="make the area outside the drawing colorable too")
    return p.parse_args(argv)


def load_gray(path):
    """The image as 8-bit gray, transparent parts on white."""
    im = ImageOps.exif_transpose(Image.open(path))
    if im.mode in ("RGBA", "LA", "PA") or (im.mode == "P" and "transparency" in im.info):
        im = im.convert("RGBA")
        white = Image.new("RGBA", im.size, "white")
        white.alpha_composite(im)
        im = white
    return im.convert("L")


def otsu(gray):
    hist = np.bincount(gray.ravel(), minlength=256).astype(float)
    total, levels = hist.sum(), np.arange(256)
    w0 = np.cumsum(hist)
    m0 = np.cumsum(hist * levels)
    w1 = total - w0
    with np.errstate(divide="ignore", invalid="ignore"):
        between = (m0[-1] * w0 / total - m0) ** 2 / (w0 * w1)
    between = np.nan_to_num(between[:-1])
    # A pure black-and-white image ties at every level between its two
    # grays: take the middle of the tied range, not the first.
    best = np.flatnonzero(between >= between.max() * (1 - 1e-9))
    return int(round(best.mean())) + 1


def disk(r):
    y, x = np.ogrid[-r:r + 1, -r:r + 1]
    return x * x + y * y <= r * r + r  # a slightly full disk, so r=1 is a 3x3 plus


def close_gaps(ink, r):
    """Morphological closing, padded so ink at the border isn't eroded away."""
    if r <= 0:
        return ink
    padded = np.pad(ink, r + 1)
    closed = ndimage.binary_closing(padded, structure=disk(r))
    return closed[r + 1:-(r + 1), r + 1:-(r + 1)] | ink


def component_sizes(labels, count):
    return np.bincount(labels.ravel(), minlength=count + 1)


def trace(mask, scale, offset=(0, 0)):
    """SVG path data for the True pixels of mask (Potrace), in output coordinates."""
    if not mask.any():
        return ""
    ox, oy = offset
    # potracer traces the False pixels of a bool array (it inverts on load).
    curves = potrace.Bitmap(~mask).trace(turdsize=0, alphamax=1.0, opticurve=True, opttolerance=0.2)

    def pt(p):
        return f"{(p.x + ox) * scale:.2f} {(p.y + oy) * scale:.2f}"

    parts = []
    for curve in curves:
        parts.append("M" + pt(curve.start_point))
        for seg in curve.segments:
            if seg.is_corner:
                parts.append("L" + pt(seg.c) + "L" + pt(seg.end_point))
            else:
                parts.append("C" + pt(seg.c1) + " " + pt(seg.c2) + " " + pt(seg.end_point))
        parts.append("Z")
    return "".join(parts)


def trace_component(mask, box, scale):
    """Trace one component, cropped to its bounding box (much faster than the whole image)."""
    ys, xs = box
    y0, y1 = max(ys.start - 2, 0), min(ys.stop + 2, mask.shape[0])
    x0, x1 = max(xs.start - 2, 0), min(xs.stop + 2, mask.shape[1])
    return trace(mask[y0:y1, x0:x1], scale, offset=(x0, y0))


def centroid_radius(box):
    ys, xs = box
    cx, cy = (xs.start + xs.stop) / 2, (ys.start + ys.stop) / 2
    return cx, cy, max(xs.stop - xs.start, ys.stop - ys.start) / 2


def main(argv=None):
    args = parse_args(argv)
    out = args.output or args.image.with_suffix(".svg")
    # Next to the source image, not the SVG: an SVG written into the app's assets
    # would otherwise get a preview PNG bundled into the app beside it.
    preview = args.preview or args.image.with_suffix(".preview.png")

    image = load_gray(args.image)
    # Work at a resolution where lines are a few pixels wide: small images are
    # upscaled (smoother traced curves), and coordinates are scaled to --size.
    upscale = 1
    while max(image.size) * upscale < 800 and upscale < 4:
        upscale += 1
    if upscale > 1:
        image = image.resize((image.width * upscale, image.height * upscale), Image.LANCZOS)
    gray = np.asarray(image, dtype=np.uint8)
    h, w = gray.shape
    scale = args.size / max(w, h)
    out_w, out_h = round(w * scale, 2), round(h * scale, 2)

    threshold = otsu(gray) if args.threshold == "auto" else int(args.threshold)
    ink = gray < threshold

    # Black specks: remove noise, keep real dots.
    min_dot = max(4, round(1e-5 * w * h)) if args.min_dot == "auto" else int(args.min_dot)
    labels, n = ndimage.label(ink, structure=EIGHT)
    sizes = component_sizes(labels, n)
    noise_ids = [i for i in range(1, n + 1) if sizes[i] < min_dot]
    ink_boxes = ndimage.find_objects(labels)
    noise_boxes = [ink_boxes[i - 1] for i in noise_ids]
    ink &= ~np.isin(labels, noise_ids)

    ink = close_gaps(ink, args.close_gaps)

    # Enclosed white areas (4-connected, so a diagonal step in a line doesn't leak).
    min_area = max(25, round(1e-4 * w * h)) if args.min_area == "auto" else int(args.min_area)
    white, m = ndimage.label(~ink, structure=FOUR)
    areas = component_sizes(white, m)
    boxes = ndimage.find_objects(white)
    border = set(np.unique(np.concatenate([white[0], white[-1], white[:, 0], white[:, -1]]))) - {0}

    regions, small = [], []
    for i in range(1, m + 1):
        if i in border:
            if args.color_background:
                regions.append(i)
        elif areas[i] >= min_area:
            regions.append(i)
        else:
            small.append(i)

    fixed_white = []
    for i in small:
        if args.small_white == "black":
            ink |= white == i
        elif args.small_white == "color" and areas[i] * scale * scale >= 4:
            regions.append(i)  # at least ~2x2 SVG pixels, so the app's hit map can find it
        else:
            fixed_white.append(i)

    # Dots kept: black components too small to be lines, for the report.
    dot_labels, k = ndimage.label(ink, structure=EIGHT)
    dot_count = int(np.sum(component_sizes(dot_labels, k)[1:] < min_area))

    # Paths. Each area is grown 1px into the ink so no hairline shows between
    # the area and the line drawn over it.
    grow = ndimage.generate_binary_structure(2, 1)
    paths = [f'<path fill="#ffffff" d="M0 0H{out_w}V{out_h}H0Z"/>']
    regions.sort(key=lambda i: -areas[i])
    for number, i in enumerate(regions, 1):
        box = boxes[i - 1]
        ys, xs = box
        y0, y1 = max(ys.start - 2, 0), min(ys.stop + 2, h)
        x0, x1 = max(xs.start - 2, 0), min(xs.stop + 2, w)
        area = white[y0:y1, x0:x1] == i
        grown = ndimage.binary_dilation(area, structure=grow) & (area | ink[y0:y1, x0:x1])
        d = trace(grown, scale, offset=(x0, y0))
        if d:
            paths.append(f'<path id="area-{number}" fill="#ffffff" d="{d}"/>')
    for i in fixed_white:
        d = trace_component(white == i, boxes[i - 1], scale)
        if d:
            paths.append(f'<path fill="#ffffff" d="{d}"/>')
    paths.append(f'<path fill="#000000" d="{trace(ink, scale)}"/>')

    out.write_text(
        f'<?xml version="1.0" encoding="UTF-8"?>\n'
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{out_w}" height="{out_h}" '
        f'viewBox="0 0 {out_w} {out_h}">\n'
        f'<!-- Made by tools/png2coloring.py from {args.image.name} -->\n'
        + "\n".join(paths) + "\n</svg>\n",
        encoding="utf-8")

    # Preview: areas in distinct colors, background light gray, ink black.
    rng = np.random.default_rng(7)
    palette = np.zeros((m + 1, 3), dtype=np.uint8)
    palette[:] = 255
    for i in border:
        palette[i] = (235, 235, 235)
    for i in regions:
        palette[i] = rng.integers(110, 245, 3)
    rgb = palette[white]
    rgb[ink] = 0
    pv = Image.fromarray(rgb)
    draw = ImageDraw.Draw(pv)
    ring = max(6, round(max(w, h) / 120))
    for i in small:
        cx, cy, r = centroid_radius(boxes[i - 1])
        draw.ellipse([cx - r - ring, cy - r - ring, cx + r + ring, cy + r + ring],
                     outline=(230, 0, 0), width=max(2, ring // 3))
    for box in noise_boxes:
        cx, cy, r = centroid_radius(box)
        draw.ellipse([cx - r - ring, cy - r - ring, cx + r + ring, cy + r + ring],
                     outline=(0, 90, 255), width=max(2, ring // 3))
    if max(pv.size) > 1200:
        pv.thumbnail((1200, 1200), Image.LANCZOS)
    pv.save(preview)

    # Report.
    handled = {"white": "kept as fixed white", "black": "filled in black",
               "color": "made colorable where big enough"}[args.small_white]
    print(f"{args.image.name}: {w}x{h} working pixels (upscaled {upscale}x), threshold {threshold}")
    print(f"  colorable areas:    {len(regions)}")
    print(f"  small white areas:  {len(small)} ({handled}; red circles in the preview)")
    print(f"  black dots kept:    {dot_count} (solid black)")
    print(f"  specks removed:     {len(noise_ids)} (under {min_dot} px; blue circles in the preview)")
    print(f"  wrote {out} ({out_w}x{out_h}) and {preview}")
    if not regions:
        print("WARNING: no enclosed areas. Are the lines closed? Try --close-gaps 2 or a higher --threshold.")
    if len(small) > MANY_SMALL:
        print(f"WARNING: {len(small)} small areas: the drawing may have shading, hatching or scan "
              "noise. Check the preview; try --close-gaps 2, a lower --threshold, or --min-area.")
    if len(noise_ids) > 200:
        print(f"WARNING: {len(noise_ids)} specks removed: a noisy scan? Try a lower --threshold.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
