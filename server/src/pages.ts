// HTML pages and helpers for the book server. No Cloudflare APIs here, so `npm test` runs
// these under plain Node.

export const APP_ID = "cloud.virtualsoundnw.coloringbook";
export const PLAY_URL = `https://play.google.com/store/apps/details?id=${APP_ID}`;

/** A book code: lowercase letters, digits and hyphens (the app's Book.CODE rule). */
const CODE = /^[a-z0-9][a-z0-9-]{0,39}$/;
/** A file path inside a book folder (the app's Book.FILE rule). */
const FILE = /^[A-Za-z0-9_-][A-Za-z0-9._-]*(\/[A-Za-z0-9_-][A-Za-z0-9._-]*)*$/;

export function isBookCode(s: string): boolean {
  return CODE.test(s);
}

export function isBookFile(s: string): boolean {
  return FILE.test(s) && s.length <= 200;
}

const TYPES: Record<string, string> = {
  json: "application/json; charset=utf-8",
  svg: "image/svg+xml",
  png: "image/png",
  jpg: "image/jpeg",
  jpeg: "image/jpeg",
  webp: "image/webp",
  sig: "application/octet-stream",
};

export function contentType(file: string): string {
  const ext = file.slice(file.lastIndexOf(".") + 1).toLowerCase();
  return TYPES[ext] ?? "application/octet-stream";
}

export function escapeHtml(s: string): string {
  return s.replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!,
  );
}

/** The parts of a book.json the landing page shows. */
export interface BookInfo {
  code: string;
  title: string;
  credit: string;
  cover?: string;
  status?: string;
}

/** Reads the landing page fields from book.json text, or null if it isn't a usable book. */
export function parseBook(code: string, json: string): BookInfo | null {
  let b: unknown;
  try {
    b = JSON.parse(json);
  } catch {
    return null;
  }
  if (typeof b !== "object" || b === null) return null;
  const o = b as Record<string, unknown>;
  if (o.code !== code || typeof o.title !== "string" || typeof o.credit !== "string") return null;
  const cover = typeof o.cover === "string" && isBookFile(o.cover) ? o.cover : undefined;
  const status = typeof o.status === "string" ? o.status : undefined;
  return { code, title: o.title, credit: o.credit, cover, status };
}

/**
 * The link the "Open in the app" button uses: Android opens the app at this book, or the
 * Play Store page (which passes the book code on as the install referrer) if the app isn't
 * installed.
 */
export function appLink(host: string, code: string): string {
  const store = `${PLAY_URL}&referrer=${encodeURIComponent(`book=${code}`)}`;
  return (
    `intent://${host}/b/${code}#Intent;scheme=https;package=${APP_ID};` +
    `S.browser_fallback_url=${encodeURIComponent(store)};end`
  );
}

const STYLE = `
  body { font-family: system-ui, sans-serif; margin: 0; background: #fafafa; color: #212121; }
  main { max-width: 32rem; margin: 0 auto; padding: 2rem 1.25rem; text-align: center; }
  img { max-width: 60%; border-radius: 6px; box-shadow: 0 2px 8px rgba(0,0,0,.2); }
  h1 { font-size: 1.6rem; margin: 1.25rem 0 .25rem; }
  .credit { color: #555; font-style: italic; margin: 0 0 1.5rem; }
  .button { display: inline-block; background: #e53935; color: #fff; text-decoration: none;
            padding: .9rem 1.6rem; border-radius: 999px; font-weight: 600; margin: .5rem; }
  .button.secondary { background: #fff; color: #212121; border: 2px solid #212121; }
  .code { color: #555; margin-top: 2rem; font-size: .9rem; }
  footer { color: #777; font-size: .8rem; margin-top: 3rem; }
`;

function page(title: string, body: string): string {
  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>${escapeHtml(title)}</title>
<style>${STYLE}</style>
</head>
<body><main>
${body}
<footer>Coloring Book, published by VirtualSoundNW</footer>
</main></body>
</html>
`;
}

/** The page a book's QR code opens when the app doesn't open it directly. */
export function bookPage(host: string, book: BookInfo): string {
  const cover = book.cover
    ? `<img src="/books/${book.code}/${escapeHtml(book.cover)}" alt="">`
    : "";
  return page(
    book.title,
    `${cover}
<h1>${escapeHtml(book.title)}</h1>
<p class="credit">${escapeHtml(book.credit)}</p>
<p>Free coloring pages in the Coloring Book app for Android.</p>
<a class="button" href="${escapeHtml(appLink(host, book.code))}">Open in the app</a>
<a class="button secondary" href="${escapeHtml(PLAY_URL)}">Get it on Google Play</a>
<p class="code">Book code: <strong>${escapeHtml(book.code)}</strong></p>`,
  );
}

export function homePage(): string {
  return page(
    "Coloring Book",
    `<h1>Coloring Book</h1>
<p>Free coloring pages from local authors and artists, for Android.</p>
<p>Scan the QR code from a book or flyer to open its pages in the app.</p>
<a class="button" href="${escapeHtml(PLAY_URL)}">Get it on Google Play</a>`,
  );
}

export function notFoundPage(): string {
  return page(
    "Not found",
    `<h1>We couldn't find that book</h1>
<p>Check the book code printed under the QR code, or ask the author for a new link.</p>`,
  );
}
