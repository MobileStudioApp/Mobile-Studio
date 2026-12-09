import { build } from "esbuild";
import { copyFileSync, mkdirSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const out = resolve(here, "../app/src/main/assets/editor");
mkdirSync(out, { recursive: true });

await build({
  entryPoints: [resolve(here, "src/main.js")],
  bundle: true,
  minify: true,
  format: "iife",
  target: ["chrome90"],
  outfile: resolve(out, "editor.js"),
  logLevel: "info",
});

copyFileSync(resolve(here, "index.html"), resolve(out, "index.html"));
