import { bindings, defineConfig } from "cf/config";

import * as entrypoint from "./src/index.ts" with { type: "cf-worker" };

export default defineConfig({
  worker: {
    name: "coloringbook-books",
    entrypoint,
    compatibilityDate: "2026-12-09",
    // Permanent: every printed QR code points here.
    domains: ["books.virtualsoundnw.cloud"],
    env: {
      // Private bucket; only this Worker reads it.
      BOOKS: bindings.r2({ name: "coloringbook-books" }),
    },
  },
});
