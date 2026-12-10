// The book server at books.virtualsoundnw.cloud.
//
//   /                              a short home page
//   /b/<code>                      the page a book's QR code opens (when the app doesn't)
//   /books/<code>/<file>           a book's files for the app: book.json, pictures, covers
//   /.well-known/assetlinks.json   lets Android open /b/ links straight in the app
//
// Files live in the private R2 bucket bound as BOOKS, under the same paths
// ("books/<code>/book.json", "well-known/assetlinks.json").

import {
  bookPage,
  contentType,
  homePage,
  isBookCode,
  isBookFile,
  notFoundPage,
  parseBook,
} from "./pages.ts";

// Env (with BOOKS) is generated from cloudflare.config.ts into .cloudflare/types.

const HTML = { "content-type": "text/html; charset=utf-8" };
const SECURITY = {
  "x-content-type-options": "nosniff",
  "referrer-policy": "no-referrer",
};

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response("Method not allowed", { status: 405, headers: { allow: "GET, HEAD" } });
    }
    const url = new URL(request.url);
    const path = url.pathname;

    if (path === "/") {
      return html(homePage(), 200, 3600);
    }
    if (path === "/.well-known/assetlinks.json") {
      return file(request, env, "well-known/assetlinks.json", 3600);
    }

    const landing = path.match(/^\/b\/([^/]+)\/?$/);
    if (landing) {
      const code = landing[1].toLowerCase();
      if (!isBookCode(code)) return html(notFoundPage(), 404, 300);
      const manifest = await env.BOOKS.get(`books/${code}/book.json`);
      const book = manifest && parseBook(code, await manifest.text());
      if (!book || book.status === "removed") return html(notFoundPage(), 404, 300);
      return html(bookPage(url.host, book), 200, 300);
    }

    const asset = path.match(/^\/books\/([^/]+)\/(.+)$/);
    if (asset && isBookCode(asset[1]) && isBookFile(asset[2])) {
      // book.json can change (a new version of the book); pictures are checked by hash.
      const maxAge = asset[2] === "book.json" ? 300 : 3600;
      return file(request, env, `books/${asset[1]}/${asset[2]}`, maxAge);
    }

    return new Response("Not found", { status: 404, headers: SECURITY });
  },
} satisfies ExportedHandler<Env>;

function html(body: string, status: number, maxAge: number): Response {
  return new Response(body, {
    status,
    headers: { ...HTML, ...SECURITY, "cache-control": `public, max-age=${maxAge}` },
  });
}

/** Serves an R2 object, answering conditional requests (If-None-Match) with 304. */
async function file(request: Request, env: Env, key: string, maxAge: number): Promise<Response> {
  const object = await env.BOOKS.get(key, { onlyIf: request.headers });
  if (object === null) {
    return new Response("Not found", { status: 404, headers: SECURITY });
  }
  const headers = new Headers(SECURITY);
  headers.set("content-type", contentType(key));
  headers.set("etag", object.httpEtag);
  headers.set("cache-control", `public, max-age=${maxAge}`);
  if (!("body" in object)) {
    return new Response(null, { status: 304, headers });  // the precondition failed: not modified
  }
  headers.set("content-length", String(object.size));
  return new Response(request.method === "HEAD" ? null : object.body, { headers });
}
