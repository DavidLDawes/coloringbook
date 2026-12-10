// Uploads a book folder to the books bucket.
//
//   node scripts/upload-book.mjs <book folder> [--local] [--dry-run]
//
// The folder is laid out like the app's built-in books (book.json plus its files), and its
// name must be the book's code. Files go to books/<code>/..., book.json last, so the book
// appears only once everything it lists is there. --local writes to the local bucket that
// `npm run dev` uses.

import { spawnSync } from "node:child_process";
import { createRequire } from "node:module";
import { readFileSync, readdirSync, statSync } from "node:fs";
import { basename, dirname, join, relative, resolve, sep } from "node:path";

const BUCKET = "coloringbook-books";
// Run the project's cf with Node directly: no shell, so paths with spaces stay whole.
const require = createRequire(import.meta.url);
const CF = join(dirname(require.resolve("cf/package.json")), require("cf/package.json").bin.cf);
const CODE = /^[a-z0-9][a-z0-9-]{0,39}$/;
const TYPES = {
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".webp": "image/webp",
};

const args = process.argv.slice(2);
const flags = args.filter((a) => a.startsWith("--"));
const [folder] = args.filter((a) => !a.startsWith("--"));
if (!folder) {
  console.error("usage: node scripts/upload-book.mjs <book folder> [--local] [--dry-run]");
  process.exit(2);
}

const dir = resolve(folder);
const code = basename(dir);
if (!CODE.test(code)) fail(`folder name "${code}" is not a valid book code`);
const book = JSON.parse(readFileSync(join(dir, "book.json"), "utf8"));
if (book.code !== code) fail(`book.json says code "${book.code}", but the folder is "${code}"`);

const files = walk(dir).map((f) => relative(dir, f).split(sep).join("/"));
const ordered = [...files.filter((f) => f !== "book.json"), "book.json"];
for (const file of ordered) {
  const ext = file.slice(file.lastIndexOf(".")).toLowerCase();
  const type = TYPES[ext];
  if (!type) fail(`don't know how to serve ${file}`);
  const key = `books/${code}/${file}`;
  console.log(`${flags.includes("--local") ? "local " : ""}${key}`);
  const result = spawnSync(
    process.execPath,
    [CF, "r2", "objects", "put", key, "--bucket-name", BUCKET, "--file", join(dir, file),
      "--content-type", type, "--quiet", ...flags],
    { stdio: ["ignore", "ignore", "inherit"] },
  );
  if (result.status !== 0) fail(`upload of ${file} failed`);
}
console.log(`Uploaded ${ordered.length} files for ${code}.`);

function walk(d) {
  return readdirSync(d).flatMap((name) => {
    const p = join(d, name);
    return statSync(p).isDirectory() ? walk(p) : [p];
  });
}

function fail(message) {
  console.error(message);
  process.exit(1);
}
