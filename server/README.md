# Book server

A Cloudflare Worker at **https://books.virtualsoundnw.cloud** that serves coloring books to the app and the pages
their QR codes open. The book files are in the private R2 bucket `coloringbook-books`, which only this Worker reads.

| Path | What it serves |
|---|---|
| `/` | A short home page with the Google Play link |
| `/b/<code>` | A book's QR code page: cover, title, credit, **Open in the app** and **Get it on Google Play** |
| `/books/<code>/<file>` | A book's files for the app: `book.json`, pictures, covers |
| `/.well-known/assetlinks.json` | Lets Android open `/b/` links straight in the app (not uploaded yet: it needs the app's Play signing key) |

**The hostname and the `/b/<code>` paths are permanent.** Printed QR codes point at them for years, so never
change them, and never reuse a book code.

"Open in the app" opens the app at the book, or, if the app isn't installed, the Play Store with
`referrer=book=<code>`, so the app can open the book after it's installed.

## Setup

Needs Node.js 22.23 or newer. From this folder:

```sh
npm install
npx cf auth login        # once; opens Cloudflare in the browser
```

`cf` is Cloudflare's CLI, installed in this folder by `npm install`.

## Add or update a book

A book folder is laid out like the app's built-in books: `book.json` plus the files it lists, in a folder named
after the book's code. Upload it:

```sh
node scripts/upload-book.mjs path/to/acme-bakery            # live
node scripts/upload-book.mjs path/to/acme-bakery --local    # the local bucket that `npm run dev` uses
```

Files are uploaded first and `book.json` last, so a book appears only once its pictures are there. Re-uploading
replaces the files. To take a book down, set `"status": "removed"` in its `book.json` and upload it again: the
QR code page then says the book wasn't found.

## Develop and deploy

```sh
npm test            # page helpers, under plain Node
npm run typecheck
npm run dev         # local server with a local bucket, at http://localhost:5173 (Vite's default;
                    # add -- --port 8787 for another port)
npm run deploy      # build and deploy the live Worker
```

Configuration is in `cloudflare.config.ts`: the Worker's name, its custom domain and the bucket binding.
