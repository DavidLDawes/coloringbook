import assert from "node:assert/strict";
import { test } from "node:test";

import {
  appLink,
  bookPage,
  contentType,
  escapeHtml,
  isBookCode,
  isBookFile,
  parseBook,
} from "../src/pages.ts";

test("book codes follow the app's rule", () => {
  assert.ok(isBookCode("acme-bakery"));
  assert.ok(isBookCode("classic"));
  assert.ok(!isBookCode("Acme"));
  assert.ok(!isBookCode("-acme"));
  assert.ok(!isBookCode("a".repeat(41)));
  assert.ok(!isBookCode("../etc"));
});

test("book files can't leave the book folder", () => {
  assert.ok(isBookFile("book.json"));
  assert.ok(isBookFile("covers/first.jpg"));
  assert.ok(!isBookFile("../other/book.json"));
  assert.ok(!isBookFile("covers/../../x"));
  assert.ok(!isBookFile("/abs.svg"));
  assert.ok(!isBookFile(".hidden"));
});

test("content types", () => {
  assert.equal(contentType("book.json"), "application/json; charset=utf-8");
  assert.equal(contentType("dog.SVG"), "image/svg+xml");
  assert.equal(contentType("covers/a.jpg"), "image/jpeg");
  assert.equal(contentType("README"), "application/octet-stream");
});

test("parseBook needs a matching code, a title and a credit", () => {
  const ok = JSON.stringify({ code: "acme", title: "Acme", credit: "Pictures by A", cover: "tile.png" });
  assert.deepEqual(parseBook("acme", ok), {
    code: "acme", title: "Acme", credit: "Pictures by A", cover: "tile.png", status: undefined,
  });
  assert.equal(parseBook("other", ok), null);
  assert.equal(parseBook("acme", "{not json"), null);
  assert.equal(parseBook("acme", JSON.stringify({ code: "acme", title: "Acme" })), null);
  const badCover = JSON.stringify({ code: "acme", title: "A", credit: "C", cover: "../x.png" });
  assert.equal(parseBook("acme", badCover)?.cover, undefined);
});

test("the app link opens the book, or the Play Store with the book as referrer", () => {
  const link = appLink("books.example", "acme");
  assert.ok(link.startsWith("intent://books.example/b/acme#Intent;scheme=https;package=cloud.virtualsoundnw.coloringbook;"));
  const fallback = decodeURIComponent(link.match(/S\.browser_fallback_url=([^;]+)/)![1]);
  assert.equal(fallback, "https://play.google.com/store/apps/details?id=cloud.virtualsoundnw.coloringbook&referrer=book%3Dacme");
});

test("book pages escape what the book says", () => {
  assert.equal(escapeHtml(`<a href="x">'&'</a>`), "&lt;a href=&quot;x&quot;&gt;&#39;&amp;&#39;&lt;/a&gt;");
  const page = bookPage("books.example", { code: "acme", title: "<script>", credit: "By A & B" });
  assert.ok(!page.includes("<script>"));
  assert.ok(page.includes("&lt;script&gt;"));
  assert.ok(page.includes("By A &amp; B"));
});
